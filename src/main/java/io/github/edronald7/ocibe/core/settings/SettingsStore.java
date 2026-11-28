package io.github.edronald7.ocibe.core.settings;

import io.github.edronald7.ocibe.core.i18n.I18n;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;

/**
 * Persistencia: preferencias en settings.json y datos de conexión por perfil en config.ini (mismo directorio).
 */
public final class SettingsStore {

    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    private final Path file;
    private final Path ini;

    /** Ruta por defecto, o la indicada con -Docibe.settings=/ruta/settings.json (útil para pruebas). */
    public SettingsStore() {
        this(System.getProperty("ocibe.settings") != null
                ? Path.of(System.getProperty("ocibe.settings"))
                : Path.of(System.getProperty("user.home"), ".oci-bucket-explorer", "settings.json"));
    }

    public SettingsStore(Path file) {
        this.file = file;
        this.ini = file.toAbsolutePath().resolveSibling("config.ini");
    }

    public Path file() {
        return file;
    }

    public Path iniFile() {
        return ini;
    }

    public long iniLastModified() {
        try {
            return Files.isRegularFile(ini) ? Files.getLastModifiedTime(ini).toMillis() : 0;
        } catch (IOException e) {
            return 0;
        }
    }

    /** ¿Hay configuración previa (settings.json o config.ini con algún perfil)? Si no, se muestra el asistente. */
    public boolean exists() {
        if (Files.isRegularFile(file)) {
            return true;
        }
        try {
            return !IniConfig.read(ini).isEmpty();
        } catch (IOException e) {
            return false;
        }
    }

    public Settings load() {
        Settings s = new Settings();
        if (Files.isRegularFile(file)) {
            try {
                s = MAPPER.readValue(file.toFile(), Settings.class);
            } catch (IOException e) {
                throw new UncheckedIOException(I18n.t("No se pudo leer ") + file, e);
            }
        }
        reloadIni(s);
        migrateLegacy(s);
        return s;
    }

    /** Vuelve a leer config.ini (p. ej. tras editarlo a mano). */
    public void reloadIni(Settings s) {
        try {
            s.connections.clear();
            s.connections.putAll(IniConfig.read(ini));
        } catch (IOException e) {
            throw new UncheckedIOException(I18n.t("No se pudo leer ") + ini, e);
        }
    }

    /** settings.json de versiones anteriores guardaba regiones y compartments: se pasan al perfil activo. */
    private void migrateLegacy(Settings s) {
        boolean legacy = (s.regions != null && !s.regions.isEmpty()) || (s.compartments != null && !s.compartments.isEmpty());
        if (!legacy || s.connections.containsKey(s.profile)) {
            return;
        }
        Settings.Connection c = s.current();
        if (s.regions != null) {
            c.regions = new ArrayList<>(s.regions);
        }
        c.region = s.defaultRegion;
        if (s.compartments != null) {
            c.compartments = new ArrayList<>(s.compartments);
        }
        c.defaultCompartmentId = s.defaultCompartmentId;
        s.regions = null;
        s.compartments = null;
        s.defaultRegion = null;
        s.defaultCompartmentId = null;
        save(s);
    }

    public void save(Settings settings) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            MAPPER.writeValue(file.toFile(), settings);
            IniConfig.write(ini, settings.connections);
        } catch (IOException e) {
            throw new UncheckedIOException(I18n.t("No se pudo guardar la configuración en ") + file.getParent(), e);
        }
    }

    /** Guarda solo config.ini (p. ej. al agregar un compartment desde la ventana principal). */
    public void saveIni(Map<String, Settings.Connection> connections) {
        try {
            IniConfig.write(ini, connections);
        } catch (IOException e) {
            throw new UncheckedIOException(I18n.t("No se pudo guardar ") + ini, e);
        }
    }
}
