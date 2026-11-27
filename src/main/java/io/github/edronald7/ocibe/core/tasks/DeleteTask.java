package io.github.edronald7.ocibe.core.tasks;

import io.github.edronald7.ocibe.core.oci.ObjectStorageService;

import java.util.List;

/** Eliminación recursiva de objetos y carpetas. */
public final class DeleteTask extends BulkTask {

    private final ObjectStorageService os;
    private final String region;
    private final String bucket;
    private final List<Item> items;

    public DeleteTask(ObjectStorageService os, String title, String subtitle, String region, String bucket, List<Item> items) {
        super("ELIMINAR", title, subtitle);
        this.os = os;
        this.region = region;
        this.bucket = bucket;
        this.items = List.copyOf(items);
    }

    @Override
    protected void count() throws Exception {
        countItems(os, region, bucket, items);
    }

    @Override
    protected void run(int threads) throws Exception {
        // Borrar mientras se lista es seguro: la paginación continúa por clave (nextStartWith).
        forEachObject(os, region, bucket, items, threads, (key, size, md5) -> {
            os.delete(region, bucket, key);
            return true;
        });
    }
}
