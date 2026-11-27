package io.github.edronald7.ocibe.ui;

import io.github.edronald7.ocibe.core.oci.DeltaService;
import io.github.edronald7.ocibe.core.oci.ObjectStorageService;
import io.github.edronald7.ocibe.core.oci.OciSession;
import io.github.edronald7.ocibe.core.preview.TempManager;
import io.github.edronald7.ocibe.core.settings.Settings;
import io.github.edronald7.ocibe.core.settings.SettingsStore;
import io.github.edronald7.ocibe.core.tasks.TaskManager;

/** Estado compartido de la aplicación. */
public final class AppContext {

    private final SettingsStore store;
    private Settings settings;
    private OciSession session;
    private ObjectStorageService os;
    private DeltaService delta;
    private final TaskManager tasks;
    private final TempManager temp;
    private javafx.application.HostServices hostServices;

    public AppContext(SettingsStore store, Settings settings) {
        this.store = store;
        this.settings = settings;
        this.tasks = new TaskManager(() -> this.settings.threads);
        this.temp = new TempManager(settings.tempDir);
    }

    /** Para abrir enlaces y el cliente de correo (null fuera de la Application, p. ej. en pruebas). */
    public javafx.application.HostServices hostServices() {
        return hostServices;
    }

    public void setHostServices(javafx.application.HostServices hs) {
        this.hostServices = hs;
    }

    public Settings settings() {
        return settings;
    }

    public void saveSettings(Settings s) {
        this.settings = s;
        store.save(s);
        temp.setDir(s.tempDir);
    }

    public void saveSettings() {
        saveSettings(settings);
    }

    public SettingsStore store() {
        return store;
    }

    /** Abre (o reabre) la sesión con el perfil indicado. No hace llamadas de red. */
    public void connect(String profile) {
        if (session != null) {
            session.close();
        }
        Settings.Connection c = settings.connections.get(profile);
        session = c == null
                ? new OciSession(settings.configPath, profile)
                : new OciSession(settings.configPath, profile, c.tenancyId, c.region, c.namespace);
        os = new ObjectStorageService(session);
        delta = new DeltaService(os);
    }

    public OciSession session() {
        return session;
    }

    public ObjectStorageService os() {
        return os;
    }

    public DeltaService delta() {
        return delta;
    }

    public TaskManager tasks() {
        return tasks;
    }

    public TempManager temp() {
        return temp;
    }

    public void shutdown() {
        tasks.shutdown();
        if (session != null) {
            session.close();
        }
    }
}
