package io.github.edronald7.ocibe;

/**
 * Punto de entrada para el jar ejecutable: JavaFX exige que la clase main no extienda Application
 * cuando se ejecuta desde el classpath.
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        setDockIcon();
        App.main(args);
    }

    /** Icono del Dock (macOS) / barra de tareas: JavaFX solo pone el de la ventana. */
    private static void setDockIcon() {
        try {
            if (java.awt.Taskbar.isTaskbarSupported()
                    && java.awt.Taskbar.getTaskbar().isSupported(java.awt.Taskbar.Feature.ICON_IMAGE)) {
                var in = Launcher.class.getResourceAsStream("/io/github/edronald7/ocibe/assets/icons/app-512.png");
                if (in != null) {
                    java.awt.Taskbar.getTaskbar().setIconImage(javax.imageio.ImageIO.read(in));
                }
            }
        } catch (Throwable ignored) {
            // sin AWT o sin soporte: se queda el icono por defecto
        }
    }
}
