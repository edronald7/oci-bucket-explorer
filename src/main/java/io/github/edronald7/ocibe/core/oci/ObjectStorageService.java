package io.github.edronald7.ocibe.core.oci;

import com.oracle.bmc.model.BmcException;
import com.oracle.bmc.model.Range;
import com.oracle.bmc.objectstorage.ObjectStorageClient;
import com.oracle.bmc.objectstorage.model.BucketSummary;
import com.oracle.bmc.objectstorage.model.CopyObjectDetails;
import com.oracle.bmc.objectstorage.model.CreatePreauthenticatedRequestDetails;
import com.oracle.bmc.objectstorage.model.ListObjects;
import com.oracle.bmc.objectstorage.model.ObjectSummary;
import com.oracle.bmc.objectstorage.model.RenameObjectDetails;
import com.oracle.bmc.objectstorage.model.WorkRequest;
import com.oracle.bmc.objectstorage.requests.CopyObjectRequest;
import com.oracle.bmc.objectstorage.requests.CreatePreauthenticatedRequestRequest;
import com.oracle.bmc.objectstorage.requests.DeleteObjectRequest;
import com.oracle.bmc.objectstorage.requests.GetBucketRequest;
import com.oracle.bmc.objectstorage.requests.GetObjectRequest;
import com.oracle.bmc.objectstorage.requests.GetWorkRequestRequest;
import com.oracle.bmc.objectstorage.requests.HeadObjectRequest;
import com.oracle.bmc.objectstorage.requests.ListBucketsRequest;
import com.oracle.bmc.objectstorage.requests.ListObjectsRequest;
import com.oracle.bmc.objectstorage.requests.PutObjectRequest;
import com.oracle.bmc.objectstorage.requests.RenameObjectRequest;
import com.oracle.bmc.objectstorage.responses.GetObjectResponse;
import com.oracle.bmc.objectstorage.responses.HeadObjectResponse;
import com.oracle.bmc.objectstorage.responses.ListBucketsResponse;
import com.oracle.bmc.objectstorage.transfer.UploadConfiguration;
import com.oracle.bmc.objectstorage.transfer.UploadManager;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Operaciones sobre Object Storage. Todas las llamadas son bloqueantes: se invocan siempre fuera del hilo de JavaFX.
 */
public final class ObjectStorageService {

    /** Campos mínimos que pedimos al listar, para que cada página pese lo menos posible. */
    private static final String LIST_FIELDS = "name,size,timeModified,storageTier,md5";

    public record BucketInfo(String name, String storageTier) {
    }

    public record ObjectHead(long size, String etag, String md5, Instant modified, String contentType, String storageTier) {
    }

    /** Callback para recorridos de prefijo completos. Devuelve false para detener. */
    @FunctionalInterface
    public interface ObjectVisitor {
        boolean visit(ObjectSummary o) throws Exception;
    }

    private final OciSession session;

    public ObjectStorageService(OciSession session) {
        this.session = session;
    }

    public OciSession session() {
        return session;
    }

    public String namespace() {
        return session.namespace();
    }

    private ObjectStorageClient os(String region) {
        return session.os(region);
    }

    // ---------------------------------------------------------------- buckets

    public List<String> listBuckets(String region, String compartmentId) {
        List<String> out = new ArrayList<>();
        String page = null;
        do {
            ListBucketsResponse r = os(region).listBuckets(ListBucketsRequest.builder()
                    .namespaceName(namespace())
                    .compartmentId(compartmentId)
                    .limit(1000)
                    .page(page)
                    .build());
            for (BucketSummary b : r.getItems()) {
                out.add(b.getName());
            }
            page = r.getOpcNextPage();
        } while (page != null);
        out.sort(String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    /** Datos de un bucket; los contadores son aproximados (los calcula OCI, sin recorrer el bucket). */
    public record BucketDetails(String name, String compartmentId, String storageTier, long approxCount, long approxSize,
                                boolean versioned, boolean replicationSource) {
    }

    /** GetBucket con approximateCount/approximateSize. Devuelve null si no existe en esa región. */
    public BucketDetails bucketDetails(String region, String bucket) {
        try {
            var b = os(region).getBucket(GetBucketRequest.builder()
                    .namespaceName(namespace()).bucketName(bucket)
                    .fields(List.of(GetBucketRequest.Fields.ApproximateCount, GetBucketRequest.Fields.ApproximateSize))
                    .build()).getBucket();
            return new BucketDetails(b.getName(), b.getCompartmentId(),
                    b.getStorageTier() == null ? "Standard" : b.getStorageTier().getValue(),
                    b.getApproximateCount() == null ? -1 : b.getApproximateCount(),
                    b.getApproximateSize() == null ? -1 : b.getApproximateSize(),
                    b.getVersioning() != null && b.getVersioning() != com.oracle.bmc.objectstorage.model.Bucket.Versioning.Disabled,
                    Boolean.TRUE.equals(b.getReplicationEnabled()));
        } catch (BmcException e) {
            if (e.getStatusCode() == 404) {
                return null;
            }
            throw e;
        }
    }

    public void createBucket(String region, String compartmentId, String name, String storageTier) {
        os(region).createBucket(com.oracle.bmc.objectstorage.requests.CreateBucketRequest.builder()
                .namespaceName(namespace())
                .createBucketDetails(com.oracle.bmc.objectstorage.model.CreateBucketDetails.builder()
                        .name(name)
                        .compartmentId(compartmentId)
                        .storageTier("Archive".equalsIgnoreCase(storageTier)
                                ? com.oracle.bmc.objectstorage.model.CreateBucketDetails.StorageTier.Archive
                                : com.oracle.bmc.objectstorage.model.CreateBucketDetails.StorageTier.Standard)
                        .publicAccessType(com.oracle.bmc.objectstorage.model.CreateBucketDetails.PublicAccessType.NoPublicAccess)
                        .build())
                .build());
    }

    /** Cambia el compartment de un bucket (misma región): instantáneo, no copia datos. */
    public void moveBucketToCompartment(String region, String bucket, String compartmentId) {
        os(region).updateBucket(com.oracle.bmc.objectstorage.requests.UpdateBucketRequest.builder()
                .namespaceName(namespace()).bucketName(bucket)
                .updateBucketDetails(com.oracle.bmc.objectstorage.model.UpdateBucketDetails.builder().compartmentId(compartmentId).build())
                .build());
    }

    public void deleteBucket(String region, String bucket) {
        os(region).deleteBucket(com.oracle.bmc.objectstorage.requests.DeleteBucketRequest.builder()
                .namespaceName(namespace()).bucketName(bucket).build());
    }

    public String bucketStorageTier(String region, String bucket) {
        var b = os(region).getBucket(GetBucketRequest.builder().namespaceName(namespace()).bucketName(bucket).build()).getBucket();
        return b.getStorageTier() == null ? null : b.getStorageTier().getValue();
    }

    // ---------------------------------------------------------------- listado por nivel

    /**
     * Lista UNA página de UN nivel: delimiter "/" hace que el servidor agrupe todo lo que hay debajo de cada
     * subcarpeta en un único prefijo, así que nunca se recorren subniveles.
     *
     * @param filter texto que se concatena al prefijo (filtro resuelto en el servidor)
     */
    public LevelPage listLevel(String region, String bucket, String prefix, String filter, String start, int limit, boolean showHidden) {
        return listLevel(region, bucket, prefix, filter, start, limit, MAX_REQUESTS_PER_PAGE, showHidden, false, null, () -> false);
    }

    /**
     * Lista UN nivel de forma progresiva. OCI aplica el limit a los objetos que recorre, no a las carpetas que
     * devuelve, así que se repiten peticiones (saltando el contenido de cada carpeta ya listada) hasta juntar
     * {@code target} elementos, gastar {@code maxRequests} peticiones o terminar el nivel, lo que ocurra primero.
     *
     * @param foldersOnly solo carpetas (árbol lateral): pide únicamente el nombre y descarta los objetos
     * @param onBatch     recibe cada lote en cuanto llega, para mostrarlo mientras se sigue cargando (puede ser null)
     */
    public LevelPage listLevel(String region, String bucket, String prefix, String filter, String start, int target,
                               int maxRequests, boolean showHidden, boolean foldersOnly,
                               java.util.function.Consumer<List<Entry>> onBatch, BooleanSupplier cancelled) {
        String p = (prefix == null ? "" : prefix) + (filter == null ? "" : filter);
        List<Entry> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        int hidden = 0;
        int requests = 0;
        String next = start;
        do {
            ListObjects lo = os(region).listObjects(ListObjectsRequest.builder()
                    .namespaceName(namespace())
                    .bucketName(bucket)
                    .prefix(p.isEmpty() ? null : p)
                    .delimiter("/")
                    .start(next)
                    .limit(1000)
                    .fields(foldersOnly ? "name" : LIST_FIELDS)
                    .build()).getListObjects();
            requests++;
            List<Entry> batch = new ArrayList<>();
            List<String> prefixes = lo.getPrefixes() == null ? List.of() : lo.getPrefixes();
            for (String pre : prefixes) {
                if (seen.add(pre)) {
                    batch.add(Entry.folder(pre));
                }
            }
            if (!foldersOnly && lo.getObjects() != null) {
                for (ObjectSummary o : lo.getObjects()) {
                    if (o.getName().equals(prefix) || !seen.add(o.getName())) {
                        continue; // marcador de la propia carpeta o repetido
                    }
                    Entry e = toEntry(o);
                    if (!showHidden && e.isHidden()) {
                        hidden++;
                        continue;
                    }
                    batch.add(e);
                }
            }
            out.addAll(batch);
            if (onBatch != null && !batch.isEmpty()) {
                onBatch.accept(batch);
            }
            next = nextStart(lo.getNextStartWith(), prefixes);
        } while (next != null && out.size() < target && requests < maxRequests && !cancelled.getAsBoolean());
        return new LevelPage(out, next, hidden, requests);
    }

    /** Tope de peticiones para llenar una página: el coste por clic sigue acotado aunque las carpetas sean enormes. */
    static final int MAX_REQUESTS_PER_PAGE = 25;

    /**
     * Siguiente {@code start}: si OCI devolvió un nextStartWith DENTRO de una carpeta ya listada (habitual cuando la
     * carpeta tiene más de 1.000 objetos), se salta todo su contenido empezando justo después de ella.
     */
    static String nextStart(String nextStartWith, List<String> prefixes) {
        if (nextStartWith == null) {
            return null;
        }
        for (int i = prefixes.size() - 1; i >= 0; i--) {
            String pre = prefixes.get(i);
            if (nextStartWith.startsWith(pre)) {
                String after = skipPast(pre);
                return after.compareTo(nextStartWith) > 0 ? after : nextStartWith;
            }
        }
        return nextStartWith;
    }

    /** Primer nombre posible después de todo lo que empieza por "carpeta/": "/" (0x2F) pasa a ser "0" (0x30). */
    static String skipPast(String folderPrefix) {
        return folderPrefix.substring(0, folderPrefix.length() - 1) + "0";
    }

    private static Entry toEntry(ObjectSummary o) {
        return new Entry(o.getName(), false,
                o.getSize() == null ? 0 : o.getSize(),
                o.getTimeModified() == null ? null : o.getTimeModified().toInstant(),
                o.getStorageTier() == null ? null : o.getStorageTier().getValue(),
                o.getMd5());
    }

    /** Solo las subcarpetas de un nivel (árbol lateral y selector de carpeta). */
    public LevelPage listFolders(String region, String bucket, String prefix, int limit) {
        return listFolders(region, bucket, prefix, null, limit);
    }

    public LevelPage listFolders(String region, String bucket, String prefix, String start, int limit) {
        return listLevel(region, bucket, prefix, null, start, limit, MAX_REQUESTS_PER_PAGE, true, true, null, () -> false);
    }

    /** ¿Existe al menos un objeto bajo el prefijo? (1 petición, limit=1). */
    public boolean anyUnder(String region, String bucket, String prefix) {
        ListObjects lo = os(region).listObjects(ListObjectsRequest.builder()
                .namespaceName(namespace()).bucketName(bucket).prefix(prefix).limit(1).fields("name").build()).getListObjects();
        return lo.getObjects() != null && !lo.getObjects().isEmpty();
    }

    /**
     * Recorre TODOS los objetos bajo un prefijo (sin delimiter), página a página. Solo para operaciones
     * explícitas del usuario (contar, copiar, eliminar…), nunca para navegar.
     */
    public void walk(String region, String bucket, String prefix, BooleanSupplier cancelled, ObjectVisitor visitor) throws Exception {
        String start = null;
        do {
            if (cancelled.getAsBoolean()) {
                return;
            }
            ListObjects lo = os(region).listObjects(ListObjectsRequest.builder()
                    .namespaceName(namespace())
                    .bucketName(bucket)
                    .prefix(prefix == null || prefix.isEmpty() ? null : prefix)
                    .start(start)
                    .limit(1000)
                    .fields(LIST_FIELDS)
                    .build()).getListObjects();
            if (lo.getObjects() != null) {
                for (ObjectSummary o : lo.getObjects()) {
                    if (cancelled.getAsBoolean() || !visitor.visit(o)) {
                        return;
                    }
                }
            }
            start = lo.getNextStartWith();
        } while (start != null);
    }

    // ---------------------------------------------------------------- objetos

    public ObjectHead head(String region, String bucket, String key) {
        try {
            HeadObjectResponse r = os(region).headObject(HeadObjectRequest.builder()
                    .namespaceName(namespace()).bucketName(bucket).objectName(key).build());
            return new ObjectHead(r.getContentLength() == null ? 0 : r.getContentLength(), r.getETag(), r.getContentMd5(),
                    r.getLastModified() == null ? null : r.getLastModified().toInstant(), r.getContentType(),
                    r.getStorageTier() == null ? null : r.getStorageTier().getValue());
        } catch (BmcException e) {
            if (e.getStatusCode() == 404) {
                return null;
            }
            throw e;
        }
    }

    public void createFolder(String region, String bucket, String folderKey) {
        String key = folderKey.endsWith("/") ? folderKey : folderKey + "/";
        os(region).putObject(PutObjectRequest.builder()
                .namespaceName(namespace()).bucketName(bucket).objectName(key)
                .contentLength(0L)
                .putObjectBody(new ByteArrayInputStream(new byte[0]))
                .build());
    }

    public void rename(String region, String bucket, String from, String to, boolean overwrite) {
        RenameObjectDetails.Builder d = RenameObjectDetails.builder().sourceName(from).newName(to);
        if (!overwrite) {
            d.newObjIfNoneMatchETag("*");
        }
        os(region).renameObject(RenameObjectRequest.builder()
                .namespaceName(namespace()).bucketName(bucket).renameObjectDetails(d.build()).build());
    }

    public void delete(String region, String bucket, String key) {
        try {
            os(region).deleteObject(DeleteObjectRequest.builder().namespaceName(namespace()).bucketName(bucket).objectName(key).build());
        } catch (BmcException e) {
            if (e.getStatusCode() != 404) {
                throw e;
            }
        }
    }

    /**
     * Copia del lado del servidor (CopyObject). Devuelve el id del work request; los datos nunca pasan por el equipo.
     */
    public String startCopy(String srcRegion, String srcBucket, String srcKey,
                            String dstRegion, String dstBucket, String dstKey, boolean overwrite) {
        CopyObjectDetails.Builder d = CopyObjectDetails.builder()
                .sourceObjectName(srcKey)
                .destinationRegion(dstRegion)
                .destinationNamespace(namespace())
                .destinationBucket(dstBucket)
                .destinationObjectName(dstKey);
        if (!overwrite) {
            d.destinationObjectIfNoneMatchETag("*");
        }
        return os(srcRegion).copyObject(CopyObjectRequest.builder()
                .namespaceName(namespace()).bucketName(srcBucket).copyObjectDetails(d.build()).build()).getOpcWorkRequestId();
    }

    /** Espera a que termine un work request. Lanza excepción si falla. */
    public void awaitWorkRequest(String region, String workRequestId, BooleanSupplier cancelled) throws InterruptedException {
        long sleep = 250;
        while (true) {
            WorkRequest wr = os(region).getWorkRequest(GetWorkRequestRequest.builder().workRequestId(workRequestId).build()).getWorkRequest();
            WorkRequest.Status s = wr.getStatus();
            if (s == WorkRequest.Status.Completed) {
                return;
            }
            if (s == WorkRequest.Status.Failed || s == WorkRequest.Status.Canceled) {
                throw new IllegalStateException("Work request " + s + ": " + workRequestId);
            }
            if (cancelled.getAsBoolean()) {
                throw new InterruptedException("cancelado");
            }
            Thread.sleep(sleep);
            sleep = Math.min(sleep * 2, 4000);
        }
    }

    /** Descarga un objeto completo a un archivo local. */
    public void download(String region, String bucket, String key, Path target) throws IOException {
        Files.createDirectories(target.toAbsolutePath().getParent());
        GetObjectResponse r = os(region).getObject(GetObjectRequest.builder()
                .namespaceName(namespace()).bucketName(bucket).objectName(key).build());
        try (InputStream in = r.getInputStream()) {
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Lee un rango de bytes [start, end] (inclusive). */
    public byte[] readRange(String region, String bucket, String key, long start, long end) throws IOException {
        GetObjectResponse r = os(region).getObject(GetObjectRequest.builder()
                .namespaceName(namespace()).bucketName(bucket).objectName(key)
                .range(new Range(start, end))
                .build());
        try (InputStream in = r.getInputStream()) {
            return in.readAllBytes();
        }
    }

    /** Abre un stream del objeto (opcionalmente solo los primeros {@code maxBytes}). */
    public InputStream open(String region, String bucket, String key, Long maxBytes) {
        GetObjectRequest.Builder b = GetObjectRequest.builder().namespaceName(namespace()).bucketName(bucket).objectName(key);
        if (maxBytes != null) {
            b.range(new Range(0L, maxBytes - 1));
        }
        return os(region).getObject(b.build()).getInputStream();
    }

    public void upload(String region, String bucket, String key, Path file) {
        UploadManager um = new UploadManager(os(region), UploadConfiguration.builder()
                .allowMultipartUploads(true)
                .allowParallelUploads(true)
                .build());
        PutObjectRequest req = PutObjectRequest.builder()
                .namespaceName(namespace()).bucketName(bucket).objectName(key).build();
        um.upload(UploadManager.UploadRequest.builder(file.toFile()).allowOverwrite(true).build(req));
    }

    /** Crea un PAR de solo lectura para un objeto y devuelve la URL completa. */
    public String createReadPar(String region, String bucket, String key, Instant expires) {
        var par = os(region).createPreauthenticatedRequest(CreatePreauthenticatedRequestRequest.builder()
                .namespaceName(namespace())
                .bucketName(bucket)
                .createPreauthenticatedRequestDetails(CreatePreauthenticatedRequestDetails.builder()
                        .name("ocibe-" + System.currentTimeMillis())
                        .objectName(key)
                        .accessType(CreatePreauthenticatedRequestDetails.AccessType.ObjectRead)
                        .timeExpires(Date.from(expires))
                        .build())
                .build()).getPreauthenticatedRequest();
        String uri = par.getAccessUri();
        if (uri.startsWith("http")) {
            return uri;
        }
        return "https://objectstorage." + (region == null ? session.profileRegion() : region) + ".oraclecloud.com" + uri;
    }
}
