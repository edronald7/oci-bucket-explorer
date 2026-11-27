package io.github.edronald7.ocibe.ui;

/** Punto de entrada público al asistente desde {@code App} (el asistente es interno del paquete ui). */
public final class StartupFlow {

    private StartupFlow() {
    }

    /** Muestra el asistente de primera ejecución. Devuelve false si el usuario lo cierra sin guardar. */
    public static boolean runFirstSetup(AppContext ctx) {
        return new SetupWizard(ctx, null, false).showAndWait();
    }
}
