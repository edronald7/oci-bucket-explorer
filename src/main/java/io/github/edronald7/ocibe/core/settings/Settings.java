package io.github.edronald7.ocibe.core.settings;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.ArrayList;
import java.util.List;

/**
 * Preferencias de la app en ~/.oci-bucket-explorer/settings.json. Los datos de conexión de cada perfil
 * (tenancy, región, namespace, regiones y compartments) viven en config.ini, editable a mano: ver {@link IniConfig}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class Settings {

    public String configPath = System.getProperty("user.home") + "/.oci/config";
    public String profile = "DEFAULT";

    /** Solo lectura de settings.json antiguos: se migran a config.ini. */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    public String defaultRegion;
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    public List<String> regions;
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    public String defaultCompartmentId;
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    public List<CompartmentRef> compartments;

    public String tempDir = defaultTempDir();
    public int maxPreviewMb = 100;

    /** Solo lectura de versiones anteriores (antes: elementos por página); ya no se usa. */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    public Integer pageSize;

    /** Árbol lateral: carpetas por carga y tope de peticiones por carga ("Mostrar más…" continúa). */
    public int treeBatch = 10;
    public int treeMaxRequests = 15;
    /** Lista central: elementos por carga y tope de peticiones por carga ("Cargar más…" continúa). */
    public int listBatch = 25;
    public int listMaxRequests = 30;
    /** Idioma de la interfaz: "es", "en" o vacío = según el sistema operativo. */
    public String language = "";
    public boolean detectDelta = true;
    public boolean countBeforeOps = true;
    public boolean showHidden = false;
    public int threads = 16;
    /** SYSTEM (sigue al sistema operativo), LIGHT o DARK. */
    public String theme = "SYSTEM";

    public List<Favorite> favorites = new ArrayList<>();

    /** Datos de conexión por perfil. Se leen y escriben en config.ini, no en settings.json. */
    @JsonIgnore
    public java.util.Map<String, Connection> connections = new java.util.LinkedHashMap<>();

    public Connection connection(String profileName) {
        return connections.computeIfAbsent(profileName, k -> new Connection());
    }

    /** Conexión del perfil activo. */
    public Connection current() {
        return connection(profile);
    }

    public static class Connection {
        /** null = el tenancy de ~/.oci/config. */
        public String tenancyId;
        /** Región de conexión y por defecto; null = la del perfil de ~/.oci/config. */
        public String region;
        /** null = se detecta con GetNamespace. */
        public String namespace;
        /** Regiones que aparecen en el selector (vacío = solo la región de conexión). */
        public List<String> regions = new ArrayList<>();
        /** Compartments agregados (alias + OCID). */
        public List<CompartmentRef> compartments = new ArrayList<>();
        public String defaultCompartmentId;
    }

    public static String defaultTempDir() {
        return System.getProperty("user.dir") + "/temp";
    }

    @JsonIgnore
    public long maxPreviewBytes() {
        return maxPreviewMb * 1024L * 1024L;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CompartmentRef {
        public String id;
        public String name;

        public CompartmentRef() {
        }

        public CompartmentRef(String id, String name) {
            this.id = id;
            this.name = name;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Favorite {
        public String label;
        public String region;
        public String compartmentId;
        public String bucket;
        public String prefix;

        public Favorite() {
        }

        public Favorite(String label, String region, String compartmentId, String bucket, String prefix) {
            this.label = label;
            this.region = region;
            this.compartmentId = compartmentId;
            this.bucket = bucket;
            this.prefix = prefix;
        }
    }
}
