package io.github.edronald7.ocibe.core.tasks;

import io.github.edronald7.ocibe.core.i18n.I18n;
import com.oracle.bmc.model.BmcException;
import io.github.edronald7.ocibe.core.oci.ObjectStorageService;

import java.util.List;

/**
 * Replica (o mueve) un bucket completo a otro bucket, en otra región o compartment.
 * Fases: crear el bucket destino si hace falta → copiar todos los objetos del lado del servidor (CopyObject)
 * → si es "mover", eliminar cada objeto de origen tras confirmar su copia → opcionalmente eliminar el bucket origen.
 */
public final class ReplicateBucketTask extends CopyMoveTask {

    private final ObjectStorageService os;
    private final String srcRegion;
    private final String srcBucket;
    private final String dstRegion;
    private final String dstCompartmentId;
    private final String dstBucket;
    private final boolean createDestination;
    private final String storageTier;
    private final boolean move;
    private final boolean deleteSourceBucket;

    public ReplicateBucketTask(ObjectStorageService os, String srcRegion, String srcBucket,
                               String dstRegion, String dstCompartmentId, String dstBucket, boolean createDestination,
                               String storageTier, boolean move, Conflict conflict, boolean deleteSourceBucket) {
        super(os, move ? "MOVER BUCKET" : "REPLICAR",
                srcBucket + " (" + srcRegion + ") → " + dstBucket + " (" + dstRegion + ")",
                move ? I18n.t("Mover bucket completo") : I18n.t("Replicar bucket completo"),
                srcRegion, srcBucket, List.of(new Item("", true, -1)), "",
                dstRegion, dstBucket, "", move, conflict);
        this.os = os;
        this.srcRegion = srcRegion;
        this.srcBucket = srcBucket;
        this.dstRegion = dstRegion;
        this.dstCompartmentId = dstCompartmentId;
        this.dstBucket = dstBucket;
        this.createDestination = createDestination;
        this.storageTier = storageTier;
        this.move = move;
        this.deleteSourceBucket = deleteSourceBucket;
    }

    @Override
    protected void count() throws Exception {
        setPhase(I18n.t("Contando objetos del bucket origen"));
        super.count();
    }

    @Override
    protected void prepare() {
        if (createDestination) {
            setPhase(I18n.t("Creando el bucket destino ") + dstBucket + I18n.t(" en ") + dstRegion);
            try {
                os.createBucket(dstRegion, dstCompartmentId, dstBucket, storageTier);
            } catch (BmcException e) {
                if (e.getStatusCode() != 409) { // 409: ya existe (p. ej. reintento)
                    throw e;
                }
                log(I18n.t("El bucket destino ya existía; se continúa"));
            }
        }
        setPhase(move ? I18n.t("Moviendo objetos (copia verificada + eliminación del origen)") : I18n.t("Copiando objetos del lado del servidor"));
    }

    @Override
    protected void finish() {
        if (!move || !deleteSourceBucket) {
            setPhase(I18n.t("Terminado"));
            return;
        }
        if (errors() > 0) {
            setPhase(I18n.t("No se elimina el bucket origen: hubo ") + errors() + I18n.t(" errores"));
            return;
        }
        setPhase(I18n.t("Eliminando el bucket origen ") + srcBucket);
        if (os.anyUnder(srcRegion, srcBucket, null)) {
            setPhase(I18n.t("El bucket origen no quedó vacío (¿objetos nuevos o versiones?); no se elimina"));
            return;
        }
        try {
            os.deleteBucket(srcRegion, srcBucket);
            setPhase(I18n.t("Terminado · bucket origen eliminado"));
        } catch (BmcException e) {
            setPhase(I18n.t("No se pudo eliminar el bucket origen: ") + e.getServiceCode() + " (" + e.getStatusCode() + ")");
        }
    }
}
