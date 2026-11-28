package io.github.edronald7.ocibe.core.oci;

import io.github.edronald7.ocibe.core.i18n.I18n;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ruta tipo {@code oci://bucket@namespace/prefijo/}.
 */
public record OciPath(String bucket, String namespace, String prefix) {

    private static final Pattern URI = Pattern.compile("^oci://([^@/]+)(?:@([^/]+))?/?(.*)$");

    public static OciPath parse(String text) {
        String t = text == null ? "" : text.trim();
        Matcher m = URI.matcher(t);
        if (m.matches()) {
            return new OciPath(m.group(1), m.group(2), normalizePrefix(m.group(3)));
        }
        // También se acepta "bucket/prefijo/"
        if (!t.isEmpty() && !t.contains("://")) {
            int i = t.indexOf('/');
            String bucket = i < 0 ? t : t.substring(0, i);
            String prefix = i < 0 ? "" : t.substring(i + 1);
            return new OciPath(bucket, null, normalizePrefix(prefix));
        }
        throw new IllegalArgumentException(I18n.t("Ruta no válida. Usa oci://bucket@namespace/prefijo/"));
    }

    /** Las rutas a carpeta siempre terminan en "/"; la raíz es "". */
    public static String normalizePrefix(String p) {
        if (p == null || p.isBlank()) {
            return "";
        }
        String s = p.startsWith("/") ? p.substring(1) : p;
        return s.endsWith("/") ? s : s + "/";
    }

    public static String format(String bucket, String namespace, String key) {
        return "oci://" + bucket + (namespace != null ? "@" + namespace : "") + "/" + (key == null ? "" : key);
    }

    public static String parentOf(String prefix) {
        if (prefix == null || prefix.isEmpty()) {
            return "";
        }
        String p = prefix.endsWith("/") ? prefix.substring(0, prefix.length() - 1) : prefix;
        int i = p.lastIndexOf('/');
        return i < 0 ? "" : p.substring(0, i + 1);
    }
}
