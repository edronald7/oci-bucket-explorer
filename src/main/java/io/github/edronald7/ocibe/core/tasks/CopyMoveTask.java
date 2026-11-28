package io.github.edronald7.ocibe.core.tasks;

import io.github.edronald7.ocibe.core.i18n.I18n;
import com.oracle.bmc.model.BmcException;
import io.github.edronald7.ocibe.core.oci.ObjectStorageService;

import java.util.List;
import java.util.Objects;

/**
 * Copiar o mover (también renombrar carpetas). Mover = copiar + eliminar el origen solo tras confirmar la copia.
 * Dentro del mismo bucket y región, mover usa RenameObject (operación de metadatos, mucho más rápida).
 */
public class CopyMoveTask extends BulkTask {

    public enum Conflict { SKIP, OVERWRITE, SKIP_IDENTICAL }

    private final ObjectStorageService os;
    private final String srcRegion;
    private final String srcBucket;
    private final List<Item> items;
    private final String basePrefix;
    private final String dstRegion;
    private final String dstBucket;
    private final String dstPrefix;
    private final boolean move;
    private final Conflict conflict;

    /**
     * @param basePrefix prefijo que se reemplaza por {@code dstPrefix} en cada clave
     *                   (normalmente la carpeta actual; al renombrar una carpeta, la propia carpeta)
     */
    public CopyMoveTask(ObjectStorageService os, String kind, String title, String subtitle,
                        String srcRegion, String srcBucket, List<Item> items, String basePrefix,
                        String dstRegion, String dstBucket, String dstPrefix, boolean move, Conflict conflict) {
        super(kind, title, subtitle);
        this.os = os;
        this.srcRegion = srcRegion;
        this.srcBucket = srcBucket;
        this.items = List.copyOf(items);
        this.basePrefix = basePrefix == null ? "" : basePrefix;
        this.dstRegion = dstRegion;
        this.dstBucket = dstBucket;
        this.dstPrefix = dstPrefix == null ? "" : dstPrefix;
        this.move = move;
        this.conflict = conflict;
    }

    public String destinationKey(String srcKey) {
        String rel = srcKey.startsWith(basePrefix) ? srcKey.substring(basePrefix.length()) : srcKey;
        return dstPrefix + rel;
    }

    @Override
    protected void count() throws Exception {
        countItems(os, srcRegion, srcBucket, items);
    }

    /** Antes de copiar (p. ej. crear el bucket destino). */
    protected void prepare() throws Exception {
    }

    /** Después de copiar, solo si no se canceló. */
    protected void finish() throws Exception {
    }

    @Override
    protected void run(int threads) throws Exception {
        prepare();
        if (isCancelled()) {
            return;
        }
        copyAll(threads);
        if (!isCancelled()) {
            finish();
        }
    }

    private void copyAll(int threads) throws Exception {
        boolean sameBucket = Objects.equals(srcRegion, dstRegion) && Objects.equals(srcBucket, dstBucket);
        forEachObject(os, srcRegion, srcBucket, items, threads, (key, size, md5) -> {
            String dst = destinationKey(key);
            if (sameBucket && dst.equals(key)) {
                throw new IllegalArgumentException(I18n.t("origen y destino son el mismo objeto"));
            }
            if (conflict == Conflict.SKIP_IDENTICAL) {
                ObjectStorageService.ObjectHead h = os.head(dstRegion, dstBucket, dst);
                if (h != null && identical(h, size, md5)) {
                    if (move) {
                        os.delete(srcRegion, srcBucket, key);
                    }
                    return false;
                }
            }
            boolean overwrite = conflict != Conflict.SKIP;
            try {
                if (move && sameBucket) {
                    os.rename(srcRegion, srcBucket, key, dst, overwrite);
                    return true;
                }
                String wr = os.startCopy(srcRegion, srcBucket, key, dstRegion, dstBucket, dst, overwrite);
                os.awaitWorkRequest(srcRegion, wr, this::isCancelled);
            } catch (BmcException e) {
                if (e.getStatusCode() == 412 && conflict == Conflict.SKIP) {
                    return false; // ya existe en destino
                }
                throw e;
            }
            if (move) {
                os.delete(srcRegion, srcBucket, key);
            }
            return true;
        });
    }

    private static boolean identical(ObjectStorageService.ObjectHead h, long size, String md5) {
        if (md5 != null && h.md5() != null) {
            return md5.equals(h.md5());
        }
        return h.size() == size;
    }
}
