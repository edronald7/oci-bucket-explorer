package io.github.edronald7.ocibe.core.tasks;

import io.github.edronald7.ocibe.core.i18n.I18n;
import io.github.edronald7.ocibe.core.oci.ObjectStorageService;

import java.nio.file.Path;
import java.util.List;

/** Descarga objetos/carpetas a un directorio local conservando la estructura relativa. */
public final class DownloadTask extends BulkTask {

    private final ObjectStorageService os;
    private final String region;
    private final String bucket;
    private final List<Item> items;
    private final String basePrefix;
    private final Path targetDir;

    public DownloadTask(ObjectStorageService os, String region, String bucket, List<Item> items, String basePrefix, Path targetDir) {
        super("DESCARGAR", bucket + "/" + basePrefix + " → " + targetDir, region);
        this.os = os;
        this.region = region;
        this.bucket = bucket;
        this.items = List.copyOf(items);
        this.basePrefix = basePrefix == null ? "" : basePrefix;
        this.targetDir = targetDir;
    }

    @Override
    protected void count() throws Exception {
        countItems(os, region, bucket, items);
    }

    @Override
    protected void run(int threads) throws Exception {
        forEachObject(os, region, bucket, items, Math.min(threads, 8), (key, size, md5) -> {
            if (key.endsWith("/")) {
                return false; // marcador de carpeta
            }
            String rel = key.startsWith(basePrefix) ? key.substring(basePrefix.length()) : key;
            Path target = targetDir.resolve(rel).normalize();
            if (!target.startsWith(targetDir)) {
                throw new IllegalArgumentException(I18n.t("ruta fuera del destino: ") + key);
            }
            os.download(region, bucket, key, target);
            return true;
        });
    }
}
