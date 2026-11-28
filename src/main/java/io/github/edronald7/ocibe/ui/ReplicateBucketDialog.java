package io.github.edronald7.ocibe.ui;

import io.github.edronald7.ocibe.core.i18n.I18n;
import io.github.edronald7.ocibe.core.oci.ObjectStorageService;
import io.github.edronald7.ocibe.core.settings.Settings;
import io.github.edronald7.ocibe.core.tasks.CopyMoveTask;
import io.github.edronald7.ocibe.core.tasks.ReplicateBucketTask;
import io.github.edronald7.ocibe.core.tasks.TransferEstimate;
import javafx.animation.PauseTransition;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Replicar o mover un bucket completo a otra región o compartment, con estimación de duración.
 * Caso especial: mover dentro de la misma región conservando el nombre = cambio de compartment instantáneo.
 */
final class ReplicateBucketDialog extends Modal {

    /** Resultado: la tarea a ejecutar y si el usuario quiere verla en primer plano. */
    record Result(ReplicateBucketTask task, boolean foreground, boolean instantMove) {
    }

    private static final Pattern BUCKET_NAME = Pattern.compile("^[A-Za-z0-9_.-]{1,256}$");

    private final AppContext ctx;
    private final String srcRegion;
    private final String srcBucket;
    private final ToggleButton copyT = new ToggleButton(I18n.t("Replicar (copiar)"));
    private final ToggleButton moveT = new ToggleButton(I18n.t("Mover"));
    private final Label title = Fx.label("", "h2");
    private final Label srcInfo = Fx.label(I18n.t("Leyendo el bucket…"), "small");
    private final ComboBox<String> regionBox = new ComboBox<>();
    private final ComboBox<Settings.CompartmentRef> compBox = new ComboBox<>();
    private final TextField nameField = new TextField();
    private final Label destStatus = Fx.label("", "small");
    private final ToggleGroup conflict = new ToggleGroup();
    private final VBox conflictBox = new VBox(8);
    private final ComboBox<Integer> threadsBox = new ComboBox<>();
    private final Label estimate = Fx.label("", "h3");
    private final Label estimateRange = Fx.label("", "small", "muted");
    private final Label estimateAssumptions = Fx.label("", "small", "muted");
    private final VBox estimateCard = new VBox(4);
    private final Label instantNote = Fx.note(I18n.t("Movimiento instantáneo: OCI cambia el compartment del bucket (UpdateBucket). No se copian datos y el nombre no cambia."), "ok");
    private final Label crossNote = Fx.note(I18n.t("Copia entre regiones del lado del servidor (CopyObject): los datos no pasan por tu equipo, pero OCI puede cobrar la transferencia entre regiones."), "info");
    private final Label moveNote = Fx.note(I18n.t("Mover = copiar cada objeto y eliminarlo del origen solo después de confirmar su copia. Si cancelas a mitad, lo ya movido queda en destino y el resto sigue en el origen."), "warn");
    private final Label versionNote = Fx.note(I18n.t("El bucket origen tiene versionado: solo se copia la versión actual de cada objeto."), "warn");
    private final Label archiveNote = Fx.note(I18n.t("El bucket origen es Archive: los objetos archivados no se pueden copiar sin restaurarlos antes; aparecerán como errores."), "warn");
    private final CheckBox deleteSource = new CheckBox(I18n.t("Eliminar el bucket de origen cuando quede vacío"));
    private final TextField confirmField = new TextField();
    private final VBox deleteBox = new VBox(8);
    private final ToggleGroup runMode = new ToggleGroup();
    private final RadioButton foreground = new RadioButton(I18n.t("En primer plano: ventana de progreso que bloquea la principal (puedes pasarla a segundo plano)"));
    private final RadioButton background = new RadioButton(I18n.t("En segundo plano: sigue en la cola de tareas mientras navegas"));
    private final Label error = Fx.note("", "danger");
    private final Button primary = Fx.button(I18n.t("Replicar"), "btn-primary");

    private ObjectStorageService.BucketDetails src;
    private ObjectStorageService.BucketDetails dst;
    private boolean dstChecked;
    private int checkGen;
    private Result result;

    ReplicateBucketDialog(AppContext ctx, Window owner, String srcRegion, String srcCompartmentId, String srcBucket,
                          List<Settings.CompartmentRef> compartments) {
        super(owner, I18n.t("Replicar o mover bucket"), 760, 860);
        this.ctx = ctx;
        this.srcRegion = srcRegion;
        this.srcBucket = srcBucket;

        ToggleGroup mode = new ToggleGroup();
        copyT.setToggleGroup(mode);
        moveT.setToggleGroup(mode);
        copyT.setSelected(true);
        mode.selectedToggleProperty().addListener((o, a, b) -> {
            if (b == null) {
                a.setSelected(true);
            }
            refresh();
        });
        HBox seg = new HBox(copyT, moveT);
        seg.getStyleClass().add("segmented");
        seg.setMaxWidth(320);
        for (ToggleButton t : List.of(copyT, moveT)) {
            HBox.setHgrow(t, Priority.ALWAYS);
            t.setMaxWidth(Double.MAX_VALUE);
        }
        Label sub = Fx.label(srcBucket + " · " + srcRegion, "mono", "muted");
        VBox h = new VBox(10, title, sub, seg);
        h.getStyleClass().add("dialog-head");
        head(h);

        // origen
        srcInfo.setWrapText(true);
        VBox srcCard = new VBox(6, srcInfo, Fx.label(I18n.t("Valores aproximados que calcula OCI (GetBucket): no se recorre el bucket para estimar."), "muted", "small"));
        srcCard.getStyleClass().addAll("card", "card-subtle");

        // destino
        List<String> regions = new ArrayList<>(ctx.settings().current().regions);
        if (!regions.contains(srcRegion)) {
            regions.add(0, srcRegion);
        }
        for (com.oracle.bmc.Region r : com.oracle.bmc.Region.values()) {
            if (r.getRegionId() != null && !regions.contains(r.getRegionId())) {
                regions.add(r.getRegionId());
            }
        }
        regionBox.getItems().setAll(regions);
        regionBox.setValue(regions.size() > 1 && ctx.settings().current().regions.size() > 1
                ? ctx.settings().current().regions.stream().filter(r -> !r.equals(srcRegion)).findFirst().orElse(srcRegion) : srcRegion);
        compBox.getItems().setAll(compartments);
        compartments.stream().filter(c -> c.id.equals(srcCompartmentId)).findFirst().ifPresentOrElse(compBox::setValue,
                () -> { if (!compartments.isEmpty()) compBox.setValue(compartments.get(0)); });
        regionBox.setMaxWidth(Double.MAX_VALUE);
        compBox.setMaxWidth(Double.MAX_VALUE);
        nameField.getStyleClass().add("mono");
        nameField.setText(srcBucket);
        GridPane g = new GridPane();
        g.setHgap(12);
        g.setVgap(12);
        g.addRow(0, field(I18n.t("Región destino"), regionBox), field(I18n.t("Compartment destino"), compBox));
        g.add(field(I18n.t("Nombre del bucket destino"), nameField), 0, 1, 2, 1);
        ColumnConstraints half = new ColumnConstraints();
        half.setPercentWidth(50);
        g.getColumnConstraints().addAll(half, half);
        destStatus.setWrapText(true);
        PauseTransition debounce = new PauseTransition(Duration.millis(450));
        debounce.setOnFinished(e -> checkDestination());
        nameField.textProperty().addListener((o, a, b) -> {
            dstChecked = false;
            refresh();
            debounce.playFromStart();
        });
        regionBox.setOnAction(e -> {
            dstChecked = false;
            refresh();
            checkDestination();
        });
        compBox.setOnAction(e -> refresh());

        RadioButton skip = radio(I18n.t("Omitir"), CopyMoveTask.Conflict.SKIP);
        RadioButton over = radio(I18n.t("Sobrescribir"), CopyMoveTask.Conflict.OVERWRITE);
        RadioButton ident = radio(I18n.t("Omitir si es idéntico (MD5)"), CopyMoveTask.Conflict.SKIP_IDENTICAL);
        ident.setSelected(true);
        conflictBox.getChildren().addAll(Fx.label(I18n.t("SI EL OBJETO YA EXISTE EN EL DESTINO"), "section-title"), Fx.row(18, skip, over, ident),
                Fx.label(I18n.t("«Omitir si es idéntico» permite reanudar una replicación interrumpida sin volver a copiar lo ya copiado."), "muted", "small"));

        threadsBox.getItems().addAll(16, 32, 64);
        threadsBox.setValue(32);
        threadsBox.setOnAction(e -> refresh());
        HBox threadsRow = Fx.row(10, Fx.label(I18n.t("Operaciones en paralelo"), "form-label"), threadsBox,
                Fx.label(I18n.t("Más hilos = más rápido con muchos objetos pequeños (respetando los límites de la API)."), "muted", "small"));

        estimateCard.getStyleClass().add("card");
        estimateAssumptions.setWrapText(true);
        estimateCard.getChildren().addAll(Fx.label(I18n.t("DURACIÓN ESTIMADA"), "section-title"), estimate, estimateRange, estimateAssumptions);

        confirmField.getStyleClass().add("mono");
        confirmField.setPromptText(I18n.t("Escribe ") + srcBucket + I18n.t(" para confirmar"));
        confirmField.textProperty().addListener((o, a, b) -> refresh());
        deleteSource.selectedProperty().addListener((o, a, b) -> refresh());
        deleteBox.getChildren().addAll(deleteSource, confirmField);

        foreground.setToggleGroup(runMode);
        background.setToggleGroup(runMode);
        foreground.setSelected(true);
        VBox runBox = new VBox(8, Fx.label(I18n.t("CÓMO EJECUTAR"), "section-title"), foreground, background);

        error.setVisible(false);
        error.setManaged(false);
        body.getChildren().addAll(
                new VBox(8, Fx.label(I18n.t("ORIGEN"), "section-title"), srcCard),
                new VBox(10, Fx.label(I18n.t("DESTINO"), "section-title"), g, destStatus),
                instantNote, conflictBox, threadsRow, estimateCard, crossNote, moveNote, versionNote, archiveNote, deleteBox, runBox, error);

        Button cancel = Fx.button(I18n.t("Cancelar"));
        cancel.setOnAction(e -> close());
        primary.setOnAction(e -> submit());
        footer.getChildren().addAll(Fx.label(I18n.t("La copia se hace en OCI; puedes cerrar esta ventana sin detenerla."), "muted", "small"), Fx.spacer(), cancel, primary);

        loadSource();
        checkDestination();
        refresh();
    }

    private static VBox field(String label, javafx.scene.Node n) {
        return new VBox(6, Fx.label(label, "form-label"), n);
    }

    private RadioButton radio(String text, CopyMoveTask.Conflict v) {
        RadioButton r = new RadioButton(text);
        r.setToggleGroup(conflict);
        r.setUserData(v);
        return r;
    }

    private boolean isMove() {
        return moveT.isSelected();
    }

    private String dstName() {
        return nameField.getText() == null ? "" : nameField.getText().trim();
    }

    private boolean sameRegion() {
        return Objects.equals(regionBox.getValue(), srcRegion);
    }

    /** Mover en la misma región conservando el nombre: es un cambio de compartment. */
    private boolean instantMove() {
        return isMove() && sameRegion() && dstName().equals(srcBucket);
    }

    private void loadSource() {
        Fx.run(() -> ctx.os().bucketDetails(srcRegion, srcBucket), d -> {
            src = d;
            if (d == null) {
                srcInfo.setText(I18n.t("No se encontró el bucket de origen."));
            } else {
                srcInfo.setText("≈ " + (d.approxCount() < 0 ? "?" : Fx.num(d.approxCount())) + I18n.t(" objetos · ≈ ")
                        + Fx.bytes(d.approxSize()) + I18n.t(" · clase ") + d.storageTier() + (d.versioned() ? I18n.t(" · versionado") : ""));
            }
            refresh();
        }, err -> {
            srcInfo.setText(I18n.t("No se pudo leer el bucket: ") + Fx.message(err));
            srcInfo.getStyleClass().add("danger-text");
        });
    }

    private void checkDestination() {
        String r = regionBox.getValue();
        String n = dstName();
        int g = ++checkGen;
        if (r == null || !BUCKET_NAME.matcher(n).matches()) {
            dstChecked = false;
            refresh();
            return;
        }
        destStatus.setText(I18n.t("Comprobando el destino…"));
        Fx.run(() -> ctx.os().bucketDetails(r, n), d -> {
            if (g != checkGen) {
                return;
            }
            dst = d;
            dstChecked = true;
            refresh();
        }, err -> {
            if (g != checkGen) {
                return;
            }
            dstChecked = false;
            destStatus.setText(I18n.t("No se pudo comprobar el destino: ") + Fx.message(err));
        });
    }

    private String compartmentName(String id) {
        return compBox.getItems().stream().filter(c -> c.id.equals(id)).map(c -> c.name).findFirst().orElse(I18n.t("otro compartment"));
    }

    private void refresh() {
        boolean move = isMove();
        boolean instant = instantMove();
        title.setText(move ? I18n.t("Mover bucket") : I18n.t("Replicar bucket"));

        // estado del destino
        destStatus.getStyleClass().removeAll("ok-text", "warn-text", "danger-text");
        if (!BUCKET_NAME.matcher(dstName()).matches()) {
            destStatus.setText(I18n.t("Nombre no válido: letras, números, guion, guion bajo y punto."));
            destStatus.getStyleClass().add("danger-text");
        } else if (dstChecked) {
            if (instant) {
                destStatus.setText(I18n.t("Se cambiará el compartment de ") + srcBucket + " a «" + (compBox.getValue() == null ? "?" : compBox.getValue().name) + "».");
                destStatus.getStyleClass().add("ok-text");
            } else if (dst == null) {
                destStatus.setText(I18n.t("✓ No existe: se creará en «") + (compBox.getValue() == null ? "?" : compBox.getValue().name) + I18n.t("» con clase ") + (src == null ? "Standard" : src.storageTier()) + ".");
                destStatus.getStyleClass().add("ok-text");
            } else if (sameRegion() && dstName().equals(srcBucket)) {
                destStatus.setText(I18n.t("Es el mismo bucket de origen. Elige otro nombre u otra región."));
                destStatus.getStyleClass().add("danger-text");
            } else {
                destStatus.setText(I18n.t("Ya existe en «") + compartmentName(dst.compartmentId()) + "» (≈ " + Fx.num(Math.max(0, dst.approxCount()))
                        + I18n.t(" objetos): los objetos se copiarán dentro según la regla de conflictos."));
                destStatus.getStyleClass().add("warn-text");
            }
        }

        show(instantNote, instant);
        boolean copies = !instant;
        show(conflictBox, copies && dst != null);
        show(estimateCard, copies);
        show(crossNote, copies && !sameRegion());
        show(moveNote, copies && move);
        show(versionNote, copies && src != null && src.versioned());
        show(archiveNote, copies && src != null && "Archive".equalsIgnoreCase(src.storageTier()));
        show(deleteBox, copies && move);
        show(confirmField, copies && move && deleteSource.isSelected());
        show(foreground.getParent(), copies);

        if (copies && src != null && src.approxCount() >= 0) {
            TransferEstimate.Result est = TransferEstimate.estimate(src.approxCount(), src.approxSize(), !sameRegion(), threadsBox.getValue());
            estimate.setText("≈ " + TransferEstimate.format(est.typicalSeconds()));
            estimateRange.setText(I18n.t("Entre ") + TransferEstimate.format(est.lowSeconds()) + " y " + TransferEstimate.format(est.highSeconds())
                    + I18n.t(" · se recalcula con la velocidad real al empezar"));
            estimateAssumptions.setText(est.assumptions());
        } else if (copies) {
            estimate.setText(I18n.t("Calculando…"));
            estimateRange.setText("");
        }

        String n = src == null || src.approxCount() < 0 ? "" : " ≈ " + Fx.num(src.approxCount()) + I18n.t(" objetos");
        primary.setText(instant ? I18n.t("Mover bucket al compartment") : (move ? I18n.t("Mover") : I18n.t("Replicar")) + n);
        String err = validate();
        error.setText(err == null ? "" : err);
        boolean showErr = err != null && dstChecked;
        error.setVisible(showErr);
        error.setManaged(showErr);
        primary.setDisable(err != null);
    }

    private static void show(javafx.scene.Node n, boolean v) {
        if (n != null) {
            n.setVisible(v);
            n.setManaged(v);
        }
    }

    private String validate() {
        if (src == null) {
            return I18n.t("No se pudo leer el bucket de origen.");
        }
        if (!BUCKET_NAME.matcher(dstName()).matches()) {
            return I18n.t("Nombre de bucket no válido.");
        }
        if (!dstChecked) {
            return I18n.t("Comprobando el destino…");
        }
        if (compBox.getValue() == null) {
            return I18n.t("Elige un compartment de destino.");
        }
        if (instantMove()) {
            return compBox.getValue().id.equals(src.compartmentId()) ? I18n.t("El bucket ya está en ese compartment.") : null;
        }
        if (sameRegion() && dstName().equals(srcBucket)) {
            return I18n.t("El destino es el mismo bucket de origen.");
        }
        if (isMove() && deleteSource.isSelected() && !srcBucket.equals(confirmField.getText() == null ? "" : confirmField.getText().trim())) {
            return I18n.t("Escribe el nombre del bucket de origen para confirmar su eliminación.");
        }
        return null;
    }

    private void submit() {
        if (validate() != null) {
            return;
        }
        if (instantMove()) {
            String target = compBox.getValue().id;
            primary.setDisable(true);
            primary.setText(I18n.t("Moviendo…"));
            Fx.run(() -> {
                ctx.os().moveBucketToCompartment(srcRegion, srcBucket, target);
                return null;
            }, ok -> {
                result = new Result(null, false, true);
                close();
            }, err -> {
                Fx.error(stage, I18n.t("No se pudo cambiar el compartment"), err);
                refresh();
            });
            return;
        }
        ReplicateBucketTask t = new ReplicateBucketTask(ctx.os(), srcRegion, srcBucket, regionBox.getValue(), compBox.getValue().id,
                dstName(), dst == null, src.storageTier(), isMove(),
                dst == null ? CopyMoveTask.Conflict.OVERWRITE : (CopyMoveTask.Conflict) conflict.getSelectedToggle().getUserData(),
                isMove() && deleteSource.isSelected());
        t.setThreads(threadsBox.getValue());
        if (src.approxCount() >= 0) {
            t.presetApproximateTotals(src.approxCount(), Math.max(0, src.approxSize()));
        }
        ctx.tasks().submit(t);
        result = new Result(t, foreground.isSelected(), false);
        close();
    }

    Result showAndGet() {
        showAndWait();
        return result;
    }
}
