package io.github.edronald7.ocibe;

import io.github.edronald7.ocibe.core.i18n.I18n;
import io.github.edronald7.ocibe.core.settings.Settings;
import io.github.edronald7.ocibe.core.settings.SettingsStore;
import io.github.edronald7.ocibe.ui.AppContext;
import io.github.edronald7.ocibe.ui.Brand;
import io.github.edronald7.ocibe.ui.Theme;
import io.github.edronald7.ocibe.ui.Fx;
import io.github.edronald7.ocibe.ui.MainWindow;
import io.github.edronald7.ocibe.ui.StartupFlow;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.stage.Stage;

public final class App extends Application {

    @Override
    public void start(Stage stage) {
        SettingsStore store = new SettingsStore();
        Settings settings;
        try {
            settings = store.load();
        } catch (RuntimeException e) {
            Fx.error(null, I18n.t("La configuración guardada no es válida; se usará una nueva"), e);
            settings = new Settings();
        }
        io.github.edronald7.ocibe.core.i18n.I18n.init(settings.language);
        AppContext ctx = new AppContext(store, settings);
        ctx.setHostServices(getHostServices());
        Theme.init(settings.theme);
        // Splash breve mientras arranca (assets/splash); luego asistente (primera vez) o ventana principal.
        Stage splash = Brand.splash();
        splash.show();
        // Hilo propio en lugar de una animación: en macOS las animaciones se pausan si la ventana queda tapada.
        Thread t = new Thread(() -> {
            try {
                Thread.sleep(1200);
            } catch (InterruptedException ignored) {
                // seguir
            }
            Platform.runLater(() -> {
                splash.close();
                if (!store.exists() && !StartupFlow.runFirstSetup(ctx)) {
                    Platform.exit();
                    return;
                }
                new MainWindow(ctx, stage).show();
            });
        }, "splash");
        t.setDaemon(true);
        t.start();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
