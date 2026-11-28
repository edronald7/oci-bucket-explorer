package io.github.edronald7.ocibe.core.tasks;

import io.github.edronald7.ocibe.core.i18n.I18n;
/**
 * Estimación aproximada de la duración de una copia del lado del servidor. Modelo simple y explícito:
 * cada objeto tiene un coste fijo (CopyObject + seguimiento del work request) repartido entre los hilos, y los
 * bytes están limitados por un ancho de banda agregado. Se usa el mayor de los dos y un rango de ×0,5 a ×2.
 * La cola de tareas recalcula el tiempo restante con la velocidad real en cuanto empieza.
 */
public final class TransferEstimate {

    public record Result(long typicalSeconds, long lowSeconds, long highSeconds, String assumptions) {
    }

    /** Segundos por objeto (petición + work request) dentro de la misma región / entre regiones. */
    static final double PER_OBJECT_SAME = 0.6;
    static final double PER_OBJECT_CROSS = 1.2;
    /** Bytes/s agregados que suele sostener la copia del lado del servidor. */
    static final double BW_SAME = 400.0 * 1024 * 1024;
    static final double BW_CROSS = 80.0 * 1024 * 1024;

    private TransferEstimate() {
    }

    public static Result estimate(long objects, long bytes, boolean crossRegion, int threads) {
        long n = Math.max(0, objects);
        long b = Math.max(0, bytes);
        int t = Math.max(1, threads);
        double perObject = crossRegion ? PER_OBJECT_CROSS : PER_OBJECT_SAME;
        double bw = crossRegion ? BW_CROSS : BW_SAME;
        double byObjects = n * perObject / t;
        double byBytes = b / bw;
        double listing = n / 1000.0 * 0.3; // una página de listado (1.000 objetos) ≈ 0,3 s
        long typical = Math.round(Math.max(byObjects, byBytes) + listing);
        String assumptions = String.format(I18n.locale(), I18n.t("Supuestos: %.1f s por objeto entre %d hilos y ~%d MB/s agregados (%s)."),
                perObject, t, Math.round(bw / 1024 / 1024), crossRegion ? I18n.t("entre regiones") : I18n.t("misma región"));
        return new Result(typical, Math.round(typical * 0.5), typical * 2, assumptions);
    }

    public static String format(long seconds) {
        if (seconds < 60) {
            return Math.max(1, seconds) + " s";
        }
        long m = seconds / 60;
        if (m < 60) {
            return m + " min";
        }
        long h = m / 60;
        if (h < 48) {
            return h + " h" + (m % 60 == 0 ? "" : " " + (m % 60) + " min");
        }
        return (h / 24) + I18n.t(" días ") + (h % 24) + " h";
    }
}
