package io.github.edronald7.ocibe.core.settings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * config.ini de la app, con el mismo estilo que ~/.oci/config: una sección por perfil.
 * <pre>
 * [DEFAULT]
 * tenancy   = ocid1.tenancy.oc1..aaaa
 * region    = sa-santiago-1
 * namespace = minamespace
 * regions   = sa-santiago-1, us-ashburn-1
 * default_compartment = datalake-prod
 * compartment.datalake-prod = ocid1.compartment.oc1..aaaa
 * compartment.datalake-dev  = ocid1.compartment.oc1..bbbb
 * </pre>
 * Al guardar se conservan los comentarios y las claves desconocidas; solo se reescriben las claves que gestiona la app.
 */
public final class IniConfig {

    public static final Pattern COMPARTMENT_OCID = Pattern.compile("^ocid1\\.(compartment|tenancy)\\.[a-z0-9-]+\\.[a-z0-9-]*\\.[a-z0-9]+$");

    private static final String HEADER = """
            # OCI Bucket Explorer — datos de conexión por perfil (mismos nombres de perfil que ~/.oci/config).
            # Puedes editar este archivo a mano; la app lo relee al volver a la ventana principal.
            #
            #   tenancy             OCID del tenancy (vacío = el de ~/.oci/config)
            #   region              región de conexión y por defecto (vacío = la de ~/.oci/config)
            #   namespace           namespace de Object Storage (vacío = se detecta al conectar)
            #   regions             regiones del selector, separadas por comas
            #   default_compartment alias u OCID del compartment que se abre al iniciar
            #   compartment.<alias> OCID del compartment. El alias es el nombre que verás en la app.
            #                       OCI identifica los compartments por OCID; el alias es solo tuyo.
            #
            # Ejemplo:
            #   [DEFAULT]
            #   region = sa-santiago-1
            #   regions = sa-santiago-1, us-ashburn-1
            #   default_compartment = datalake-prod
            #   compartment.datalake-prod = ocid1.compartment.oc1..aaaaaaaa
            """;

    private IniConfig() {
    }

    // ------------------------------------------------------------ lectura

    public static Map<String, Settings.Connection> read(Path file) throws IOException {
        Map<String, Settings.Connection> out = new LinkedHashMap<>();
        if (!Files.isRegularFile(file)) {
            return out;
        }
        Settings.Connection cur = null;
        String defaultComp = null;
        for (String raw : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String line = stripComment(raw).trim();
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                if (cur != null) {
                    resolveDefault(cur, defaultComp);
                }
                cur = new Settings.Connection();
                defaultComp = null;
                out.put(line.substring(1, line.length() - 1).trim(), cur);
                continue;
            }
            int eq = line.indexOf('=');
            if (cur == null || eq < 0) {
                continue;
            }
            String key = line.substring(0, eq).trim();
            String value = line.substring(eq + 1).trim();
            if (value.isEmpty()) {
                continue;
            }
            switch (key.toLowerCase()) {
                case "tenancy" -> cur.tenancyId = value;
                case "region" -> cur.region = value;
                case "namespace" -> cur.namespace = value;
                case "regions" -> cur.regions = new ArrayList<>(Arrays.stream(value.split(","))
                        .map(String::trim).filter(x -> !x.isEmpty()).distinct().toList());
                case "default_compartment" -> defaultComp = value;
                default -> {
                    if (key.toLowerCase().startsWith("compartment.") && key.length() > "compartment.".length()) {
                        cur.compartments.add(new Settings.CompartmentRef(value, key.substring("compartment.".length()).trim()));
                    }
                }
            }
        }
        if (cur != null) {
            resolveDefault(cur, defaultComp);
        }
        return out;
    }

    private static void resolveDefault(Settings.Connection c, String value) {
        if (value == null) {
            return;
        }
        c.defaultCompartmentId = c.compartments.stream()
                .filter(x -> x.name.equals(value) || x.id.equals(value))
                .map(x -> x.id).findFirst().orElse(value.startsWith("ocid1.") ? value : null);
    }

    private static String stripComment(String line) {
        String t = line.trim();
        if (t.startsWith("#") || t.startsWith(";")) {
            return "";
        }
        // comentario al final de la línea: " # …" o " ; …" (los OCID no contienen esos caracteres)
        for (String mark : new String[]{" #", " ;", "\t#", "\t;"}) {
            int i = line.indexOf(mark);
            if (i >= 0) {
                line = line.substring(0, i);
            }
        }
        return line;
    }

    // ------------------------------------------------------------ escritura

    public static void write(Path file, Map<String, Settings.Connection> profiles) throws IOException {
        List<String> lines = Files.isRegularFile(file)
                ? new ArrayList<>(Files.readAllLines(file, StandardCharsets.UTF_8))
                : new ArrayList<>(HEADER.lines().toList());

        for (Map.Entry<String, Settings.Connection> e : profiles.entrySet()) {
            List<String> managed = managedLines(e.getValue());
            int header = findSection(lines, e.getKey());
            if (header < 0) {
                if (managed.isEmpty()) {
                    continue;
                }
                if (!lines.isEmpty() && !lines.get(lines.size() - 1).isBlank()) {
                    lines.add("");
                }
                lines.add("[" + e.getKey() + "]");
                lines.addAll(managed);
                continue;
            }
            int end = header + 1;
            while (end < lines.size() && !isSection(lines.get(end))) {
                end++;
            }
            int insertAt = -1;
            for (int i = end - 1; i > header; i--) {
                if (isManaged(lines.get(i))) {
                    lines.remove(i);
                    end--;
                    insertAt = i;
                }
            }
            if (insertAt < 0) {
                insertAt = end;
                while (insertAt > header + 1 && lines.get(insertAt - 1).isBlank()) {
                    insertAt--;
                }
            }
            lines.addAll(insertAt, managed);
        }
        Files.createDirectories(file.toAbsolutePath().getParent());
        Files.write(file, lines, StandardCharsets.UTF_8);
    }

    private static List<String> managedLines(Settings.Connection c) {
        List<String> out = new ArrayList<>();
        if (c.tenancyId != null) {
            out.add("tenancy = " + c.tenancyId);
        }
        if (c.region != null) {
            out.add("region = " + c.region);
        }
        if (c.namespace != null) {
            out.add("namespace = " + c.namespace);
        }
        if (c.regions != null && !c.regions.isEmpty()) {
            out.add("regions = " + String.join(", ", c.regions));
        }
        if (c.defaultCompartmentId != null) {
            String alias = c.compartments.stream().filter(x -> x.id.equals(c.defaultCompartmentId)).map(x -> x.name).findFirst()
                    .orElse(c.defaultCompartmentId);
            out.add("default_compartment = " + alias);
        }
        for (Settings.CompartmentRef ref : c.compartments) {
            out.add("compartment." + ref.name + " = " + ref.id);
        }
        return out;
    }

    private static int findSection(List<String> lines, String name) {
        for (int i = 0; i < lines.size(); i++) {
            String t = lines.get(i).trim();
            if (t.equals("[" + name + "]")) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isSection(String line) {
        String t = line.trim();
        return t.startsWith("[") && t.endsWith("]");
    }

    private static boolean isManaged(String line) {
        String t = line.trim().toLowerCase();
        if (t.startsWith("#") || t.startsWith(";")) {
            return false;
        }
        int eq = t.indexOf('=');
        if (eq < 0) {
            return false;
        }
        String key = t.substring(0, eq).trim();
        return key.equals("tenancy") || key.equals("region") || key.equals("namespace") || key.equals("regions")
                || key.equals("default_compartment") || key.startsWith("compartment.");
    }

    /** Alias válido para usar como clave: sin "=", "[", "]" ni comentarios. */
    public static String sanitizeAlias(String alias) {
        String a = alias == null ? "" : alias.trim().replaceAll("[=\\[\\]#;]", "-").replaceAll("\\s+", "-");
        return a.isEmpty() ? "compartment" : a;
    }
}
