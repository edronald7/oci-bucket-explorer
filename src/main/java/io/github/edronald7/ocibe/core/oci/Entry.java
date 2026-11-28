package io.github.edronald7.ocibe.core.oci;

import io.github.edronald7.ocibe.core.i18n.I18n;
import java.time.Instant;
import java.util.Locale;

/**
 * Un elemento del nivel actual: una "carpeta" (prefijo común) o un objeto.
 */
public final class Entry {

    public enum Kind { FOLDER, PARQUET, CSV, TEXT, OTHER }

    private final String key;
    private final boolean folder;
    private final long size;
    private final Instant modified;
    private final String storageTier;
    private final String md5;
    private volatile Boolean delta;

    public Entry(String key, boolean folder, long size, Instant modified, String storageTier, String md5) {
        this.key = key;
        this.folder = folder;
        this.size = size;
        this.modified = modified;
        this.storageTier = storageTier;
        this.md5 = md5;
    }

    public static Entry folder(String prefix) {
        return new Entry(prefix, true, -1, null, null, null);
    }

    /** Clave completa en el bucket (las carpetas terminan en "/"). */
    public String key() {
        return key;
    }

    /** Nombre visible dentro del nivel, sin el prefijo padre. */
    public String name() {
        String k = folder ? key.substring(0, key.length() - 1) : key;
        int i = k.lastIndexOf('/');
        String n = i >= 0 ? k.substring(i + 1) : k;
        return folder ? n + "/" : n;
    }

    public boolean isFolder() {
        return folder;
    }

    public long size() {
        return size;
    }

    public Instant modified() {
        return modified;
    }

    public String storageTier() {
        return storageTier;
    }

    public String md5() {
        return md5;
    }

    /** null = no comprobado todavía. */
    public Boolean delta() {
        return delta;
    }

    public void setDelta(Boolean delta) {
        this.delta = delta;
    }

    public Kind kind() {
        return kindOf(key, folder);
    }

    public static Kind kindOf(String key, boolean folder) {
        if (folder) {
            return Kind.FOLDER;
        }
        String n = key.toLowerCase(Locale.ROOT);
        if (n.endsWith(".parquet")) {
            return Kind.PARQUET;
        }
        if (n.endsWith(".csv") || n.endsWith(".csv.gz") || n.endsWith(".tsv") || n.endsWith(".tsv.gz")) {
            return Kind.CSV;
        }
        if (n.endsWith(".txt") || n.endsWith(".txt.gz") || n.endsWith(".log") || n.endsWith(".json")
                || n.endsWith(".md") || n.endsWith(".crc") || n.endsWith(".yaml") || n.endsWith(".yml")) {
            return Kind.TEXT;
        }
        return Kind.OTHER;
    }

    public String typeLabel() {
        String n = key.toLowerCase(Locale.ROOT);
        return switch (kind()) {
            case FOLDER -> Boolean.TRUE.equals(delta) ? I18n.t("Tabla Delta") : I18n.t("Carpeta");
            case PARQUET -> "Parquet";
            case CSV -> n.endsWith(".gz") ? "CSV (gzip)" : "CSV";
            case TEXT -> n.endsWith(".gz") ? I18n.t("Texto (gzip)") : n.endsWith(".json") ? "JSON" : I18n.t("Texto");
            case OTHER -> n.endsWith(".gz") ? I18n.t("Comprimido (gzip)") : I18n.t("Objeto");
        };
    }

    /** Objetos de control de Spark/Hadoop que se ocultan por defecto. */
    public boolean isHidden() {
        if (folder) {
            return false;
        }
        String n = name();
        return n.equals("_SUCCESS") || n.endsWith(".crc") || n.startsWith("_committed_") || n.startsWith("_started_");
    }
}
