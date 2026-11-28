package io.github.edronald7.ocibe.core.preview;

import io.github.edronald7.ocibe.core.i18n.I18n;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Carpeta temporal para vistas previas. Los archivos son copias locales de solo lectura: nunca se suben.
 */
public final class TempManager {

    public record TempFile(Path path, long size) {
    }

    private volatile Path dir;

    public TempManager(String dir) {
        setDir(dir);
    }

    public void setDir(String dir) {
        this.dir = Path.of(dir).toAbsolutePath().normalize();
    }

    public Path dir() {
        return dir;
    }

    /** Ruta local para un objeto, con el nombre del objeto para que sea reconocible. */
    public Path pathFor(String bucket, String key) throws IOException {
        Files.createDirectories(dir);
        String name = key.substring(key.lastIndexOf('/') + 1);
        String safeBucket = bucket.replaceAll("[^A-Za-z0-9._-]", "_");
        Path p = dir.resolve(safeBucket + "__" + Integer.toHexString(key.hashCode()) + "__" + name).normalize();
        if (!p.startsWith(dir)) {
            throw new IOException(I18n.t("Nombre de archivo no válido: ") + key);
        }
        return p;
    }

    public List<TempFile> files() {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> s = Files.walk(dir)) {
            return s.filter(Files::isRegularFile)
                    .map(p -> new TempFile(p, sizeOf(p)))
                    .sorted(Comparator.comparing(t -> t.path().getFileName().toString()))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public long totalBytes() {
        return files().stream().mapToLong(TempFile::size).sum();
    }

    /** Nombre visible: sin el prefijo interno "bucket__hash__". */
    public static String displayName(Path p) {
        String n = p.getFileName().toString();
        String[] parts = n.split("__", 3);
        return parts.length == 3 ? parts[2] : n;
    }

    public void clear() {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> s = Files.walk(dir)) {
            s.sorted(Comparator.reverseOrder())
                    .filter(p -> !p.equals(dir))
                    .forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (IOException ignored) {
                            // si algo queda bloqueado se intenta en el próximo cierre
                        }
                    });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static long sizeOf(Path p) {
        try {
            return Files.size(p);
        } catch (IOException e) {
            return 0;
        }
    }
}
