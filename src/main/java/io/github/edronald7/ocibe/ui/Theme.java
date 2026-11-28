package io.github.edronald7.ocibe.ui;

import io.github.edronald7.ocibe.core.i18n.I18n;
import javafx.application.ColorScheme;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.scene.Parent;
import javafx.stage.Window;

/**
 * Tema claro/oscuro. En modo SYSTEM sigue al sistema operativo en vivo (JavaFX 22+: Platform.Preferences);
 * el usuario puede fijar claro u oscuro con el botón de la cabecera. El CSS cambia con la clase "dark" en la raíz.
 */
public final class Theme {

    public enum Mode {
        SYSTEM("Según el sistema"), LIGHT("Claro"), DARK("Oscuro");

        private final String label;

        Mode(String label) {
            this.label = label;
        }

        public String label() {
            return I18n.t(label);
        }

        public Mode next() {
            return values()[(ordinal() + 1) % values().length];
        }

        public static Mode parse(String s) {
            try {
                return s == null ? SYSTEM : valueOf(s.toUpperCase());
            } catch (IllegalArgumentException e) {
                return SYSTEM;
            }
        }
    }

    private static final SimpleBooleanProperty DARK = new SimpleBooleanProperty(false);
    private static Mode mode = Mode.SYSTEM;
    private static boolean listening;

    private Theme() {
    }

    /** Llamar en el hilo de JavaFX una vez arrancado el toolkit. */
    public static void init(String modeName) {
        mode = Mode.parse(modeName);
        if (!listening) {
            listening = true;
            try {
                Platform.getPreferences().colorSchemeProperty().addListener((o, a, b) -> recompute());
            } catch (RuntimeException | LinkageError e) {
                // plataforma sin preferencias de color: se queda en claro salvo que el usuario elija oscuro
            }
        }
        recompute();
    }

    public static Mode mode() {
        return mode;
    }

    public static void setMode(Mode m) {
        mode = m;
        recompute();
    }

    public static boolean isDark() {
        return DARK.get();
    }

    public static ReadOnlyBooleanProperty darkProperty() {
        return DARK;
    }

    /** ¿El sistema está en oscuro? (independiente del modo elegido) */
    public static boolean systemIsDark() {
        try {
            return Platform.getPreferences().getColorScheme() == ColorScheme.DARK;
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    private static void recompute() {
        boolean d = switch (mode) {
            case DARK -> true;
            case LIGHT -> false;
            case SYSTEM -> systemIsDark();
        };
        DARK.set(d);
        for (Window w : Window.getWindows()) {
            if (w.getScene() != null && w.getScene().getRoot() != null) {
                apply(w.getScene().getRoot());
            }
        }
    }

    public static void apply(Parent root) {
        root.getStyleClass().remove("dark");
        if (DARK.get()) {
            root.getStyleClass().add("dark");
        }
    }
}
