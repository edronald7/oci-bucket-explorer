package io.github.edronald7.ocibe.core.tasks;

import io.github.edronald7.ocibe.core.i18n.I18n;
import io.github.edronald7.ocibe.core.oci.ObjectStorageService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/** Subida de archivos y carpetas locales a un prefijo (multipart para archivos grandes). */
public final class UploadTask extends BulkTask {

    private record LocalFile(Path path, String key, long size) {
    }

    private final ObjectStorageService os;
    private final String region;
    private final String bucket;
    private final String prefix;
    private final List<Path> sources;
    private final List<LocalFile> files = new ArrayList<>();

    public UploadTask(ObjectStorageService os, String region, String bucket, String prefix, List<Path> sources) {
        super("SUBIR", sources.size() + I18n.t(" elemento(s) → ") + bucket + "/" + prefix, region);
        this.os = os;
        this.region = region;
        this.bucket = bucket;
        this.prefix = prefix == null ? "" : prefix;
        this.sources = List.copyOf(sources);
    }

    @Override
    protected void count() throws IOException {
        long bytes = 0;
        for (Path src : sources) {
            if (Files.isDirectory(src)) {
                Path base = src.getParent() == null ? src : src.getParent();
                try (Stream<Path> s = Files.walk(src)) {
                    for (Path p : s.filter(Files::isRegularFile).toList()) {
                        long sz = Files.size(p);
                        files.add(new LocalFile(p, prefix + base.relativize(p).toString().replace('\\', '/'), sz));
                        bytes += sz;
                    }
                }
            } else if (Files.isRegularFile(src)) {
                long sz = Files.size(src);
                files.add(new LocalFile(src, prefix + src.getFileName(), sz));
                bytes += sz;
            }
        }
        totalObjects.set(files.size());
        totalBytes.set(bytes);
    }

    @Override
    protected void run(int threads) throws Exception {
        if (files.isEmpty()) {
            count();
        }
        // UploadManager ya paraleliza las partes de cada archivo: pocos archivos a la vez.
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, Math.min(4, threads)));
        try {
            for (LocalFile f : files) {
                pool.execute(() -> {
                    try {
                        waitIfPaused();
                        if (isCancelled()) {
                            return;
                        }
                        os.upload(region, bucket, f.key(), f.path());
                        doneObjects.incrementAndGet();
                        doneBytes.addAndGet(f.size());
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } catch (Exception e) {
                        fail(f.path().toString(), e);
                    }
                });
            }
        } finally {
            pool.shutdown();
            pool.awaitTermination(7, TimeUnit.DAYS);
        }
    }
}
