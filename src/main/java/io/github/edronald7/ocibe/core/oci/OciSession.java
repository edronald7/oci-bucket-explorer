package io.github.edronald7.ocibe.core.oci;

import io.github.edronald7.ocibe.core.i18n.I18n;
import com.oracle.bmc.ConfigFileReader;
import com.oracle.bmc.Region;
import com.oracle.bmc.auth.AuthenticationDetailsProvider;
import com.oracle.bmc.auth.ConfigFileAuthenticationDetailsProvider;
import com.oracle.bmc.auth.SimpleAuthenticationDetailsProvider;
import com.oracle.bmc.auth.SimplePrivateKeySupplier;
import com.oracle.bmc.identity.IdentityClient;
import com.oracle.bmc.identity.model.Compartment;
import com.oracle.bmc.identity.model.RegionSubscription;
import com.oracle.bmc.identity.requests.GetTenancyRequest;
import com.oracle.bmc.identity.requests.ListCompartmentsRequest;
import com.oracle.bmc.identity.requests.ListRegionSubscriptionsRequest;
import com.oracle.bmc.identity.responses.ListCompartmentsResponse;
import com.oracle.bmc.objectstorage.ObjectStorageClient;
import com.oracle.bmc.objectstorage.requests.GetNamespaceRequest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Conexión a OCI a partir de un perfil de ~/.oci/config. Mantiene un cliente de Object Storage por región.
 * Nunca lee ni copia las claves: el SDK las usa directamente desde la ruta del config.
 */
public final class OciSession implements AutoCloseable {

    public record ProfileInfo(String profile, String tenancy, String user, String region, String fingerprint) {
    }

    public record CompartmentInfo(String id, String name, String parentId, int depth) {
    }

    public record RegionInfo(String regionId, boolean home) {
    }

    private final String configPath;
    private final String profile;
    private final ProfileInfo info;
    private final AuthenticationDetailsProvider provider;
    private final Map<String, ObjectStorageClient> clients = new ConcurrentHashMap<>();
    private volatile IdentityClient identity;
    private volatile String namespace;

    public OciSession(String configPath, String profile) {
        this(configPath, profile, null, null, null);
    }

    /**
     * @param tenancyOverride OCID del tenancy a usar en lugar del del perfil (null = el del perfil)
     * @param regionOverride  región de conexión en lugar de la del perfil (null = la del perfil)
     * @param namespace       namespace ya conocido; evita la llamada GetNamespace (null = se detecta)
     */
    public OciSession(String configPath, String profile, String tenancyOverride, String regionOverride, String namespace) {
        this.configPath = expand(configPath);
        this.profile = profile;
        try {
            ConfigFileReader.ConfigFile cfg = ConfigFileReader.parse(this.configPath, profile);
            String tenancy = blank(tenancyOverride) ? cfg.get("tenancy") : tenancyOverride.trim();
            String region = blank(regionOverride) ? cfg.get("region") : regionOverride.trim();
            this.info = new ProfileInfo(profile, tenancy, cfg.get("user"), region, cfg.get("fingerprint"));
            if (blank(tenancyOverride) || tenancyOverride.trim().equals(cfg.get("tenancy"))) {
                this.provider = new ConfigFileAuthenticationDetailsProvider(cfg);
            } else {
                // Misma clave y usuario del perfil, otro tenancy: el SDK firma con el tenancy indicado.
                SimpleAuthenticationDetailsProvider.SimpleAuthenticationDetailsProviderBuilder b = SimpleAuthenticationDetailsProvider.builder()
                        .tenantId(tenancy)
                        .userId(cfg.get("user"))
                        .fingerprint(cfg.get("fingerprint"))
                        .privateKeySupplier(new SimplePrivateKeySupplier(expand(cfg.get("key_file"))));
                if (cfg.get("pass_phrase") != null) {
                    b.passphraseCharacters(cfg.get("pass_phrase").toCharArray());
                }
                this.provider = b.build();
            }
            this.namespace = blank(namespace) ? null : namespace.trim();
        } catch (IOException e) {
            throw new UncheckedIOException(I18n.t("No se pudo leer ") + this.configPath, e);
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    public static String expand(String path) {
        if (path != null && path.startsWith("~")) {
            return System.getProperty("user.home") + path.substring(1);
        }
        return path;
    }

    /** Perfiles definidos en el archivo de configuración, en orden de aparición. */
    public static List<String> listProfiles(String configPath) {
        Path p = Path.of(expand(configPath));
        List<String> out = new ArrayList<>();
        if (!Files.isRegularFile(p)) {
            return out;
        }
        try {
            for (String line : Files.readAllLines(p)) {
                String t = line.trim();
                if (t.startsWith("[") && t.endsWith("]")) {
                    out.add(t.substring(1, t.length() - 1).trim());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    public static ProfileInfo readProfile(String configPath, String profile) {
        try {
            ConfigFileReader.ConfigFile cfg = ConfigFileReader.parse(expand(configPath), profile);
            return new ProfileInfo(profile, cfg.get("tenancy"), cfg.get("user"), cfg.get("region"), cfg.get("fingerprint"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public String profile() {
        return profile;
    }

    public ProfileInfo info() {
        return info;
    }

    public String tenancyId() {
        return info.tenancy();
    }

    public String profileRegion() {
        return info.region();
    }

    public ObjectStorageClient os(String regionId) {
        String r = regionId == null ? info.region() : regionId;
        return clients.computeIfAbsent(r, id -> {
            ObjectStorageClient c = ObjectStorageClient.builder().build(provider);
            c.setRegion(Region.fromRegionCodeOrId(id));
            return c;
        });
    }

    private IdentityClient identity() {
        if (identity == null) {
            synchronized (this) {
                if (identity == null) {
                    IdentityClient c = IdentityClient.builder().build(provider);
                    c.setRegion(Region.fromRegionCodeOrId(info.region()));
                    identity = c;
                }
            }
        }
        return identity;
    }

    public String namespace() {
        if (namespace == null) {
            namespace = os(null).getNamespace(GetNamespaceRequest.builder().build()).getValue();
        }
        return namespace;
    }

    public String tenancyName() {
        return identity().getTenancy(GetTenancyRequest.builder().tenancyId(tenancyId()).build()).getTenancy().getName();
    }

    public List<RegionInfo> subscribedRegions() {
        List<RegionSubscription> items = identity().listRegionSubscriptions(
                ListRegionSubscriptionsRequest.builder().tenancyId(tenancyId()).build()).getItems();
        List<RegionInfo> out = new ArrayList<>();
        for (RegionSubscription s : items) {
            if (s.getStatus() == RegionSubscription.Status.Ready) {
                out.add(new RegionInfo(s.getRegionName(), Boolean.TRUE.equals(s.getIsHomeRegion())));
            }
        }
        out.sort(Comparator.comparing((RegionInfo r) -> !r.home()).thenComparing(RegionInfo::regionId));
        return out;
    }

    /** Compartments accesibles en orden jerárquico (la raíz primero). */
    public List<CompartmentInfo> compartments() {
        List<Compartment> all = new ArrayList<>();
        String page = null;
        do {
            ListCompartmentsResponse r = identity().listCompartments(ListCompartmentsRequest.builder()
                    .compartmentId(tenancyId())
                    .compartmentIdInSubtree(true)
                    .accessLevel(ListCompartmentsRequest.AccessLevel.Accessible)
                    .lifecycleState(Compartment.LifecycleState.Active)
                    .limit(1000)
                    .page(page)
                    .build());
            all.addAll(r.getItems());
            page = r.getOpcNextPage();
        } while (page != null);

        Map<String, List<Compartment>> byParent = new HashMap<>();
        for (Compartment c : all) {
            byParent.computeIfAbsent(c.getCompartmentId(), k -> new ArrayList<>()).add(c);
        }
        List<CompartmentInfo> out = new ArrayList<>();
        String rootName;
        try {
            rootName = tenancyName() + I18n.t(" (raíz)");
        } catch (RuntimeException e) {
            rootName = I18n.t("(raíz)");
        }
        out.add(new CompartmentInfo(tenancyId(), rootName, null, 0));
        addChildren(tenancyId(), 1, byParent, out);
        return out;
    }

    private static void addChildren(String parent, int depth, Map<String, List<Compartment>> byParent, List<CompartmentInfo> out) {
        List<Compartment> children = new ArrayList<>(byParent.getOrDefault(parent, List.of()));
        children.sort(Comparator.comparing(Compartment::getName, String.CASE_INSENSITIVE_ORDER));
        for (Compartment c : children) {
            out.add(new CompartmentInfo(c.getId(), c.getName(), parent, depth));
            addChildren(c.getId(), depth + 1, byParent, out);
        }
    }

    @Override
    public void close() {
        clients.values().forEach(c -> {
            try {
                c.close();
            } catch (Exception ignored) {
                // cierre best-effort
            }
        });
        clients.clear();
        if (identity != null) {
            try {
                identity.close();
            } catch (Exception ignored) {
                // cierre best-effort
            }
        }
    }
}
