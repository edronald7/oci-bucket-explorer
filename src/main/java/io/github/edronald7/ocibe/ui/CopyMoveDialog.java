package io.github.edronald7.ocibe.ui;

import io.github.edronald7.ocibe.core.i18n.I18n;
import io.github.edronald7.ocibe.core.oci.OciPath;
import io.github.edronald7.ocibe.core.settings.Settings;
import io.github.edronald7.ocibe.core.tasks.BulkTask;
import io.github.edronald7.ocibe.core.tasks.CopyMoveTask;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/** Copiar / mover con modo avanzado (otra región o compartment). */
final class CopyMoveDialog extends Modal {

    record Destination(String region, String compartmentId, String bucket, String prefix) {
    }

    private final AppContext ctx;
    private final String srcRegion;
    private final String srcBucket;
    private final String basePrefix;
    private final List<BulkTask.Item> items;

    private final ToggleButton copyT = new ToggleButton(I18n.t("Copiar"));
    private final ToggleButton moveT = new ToggleButton(I18n.t("Mover"));
    private final Label title = Fx.label("", "h2");
    private final Label countLabel = Fx.label("", "small");
    private final CheckBox advanced = new CheckBox(I18n.t("Modo avanzado (otra región o compartment)"));
    private final ComboBox<String> regionBox = new ComboBox<>();
    private final ComboBox<Settings.CompartmentRef> compBox = new ComboBox<>();
    private final ComboBox<String> bucketBox = new ComboBox<>();
    private final TextField folderField = new TextField();
    private final Label result = Fx.label("", "small", "muted");
    private final ToggleGroup conflict = new ToggleGroup();
    private final Label crossNote = Fx.note(I18n.t("Copia entre regiones: OCI la ejecuta del lado del servidor (CopyObject). Los datos no pasan por tu equipo, pero se puede cobrar la transferencia entre regiones."), "info");
    private final Label moveNote = Fx.note(I18n.t("Mover = copiar + eliminar el origen. Cada objeto se elimina del origen solo después de confirmar que la copia terminó. Si cancelas a mitad, lo ya movido queda en destino y el resto sigue en el origen."), "warn");
    private final Label error = Fx.note("", "danger");
    private final Button primary = Fx.button(I18n.t("Copiar"), "btn-primary");
    private final AtomicBoolean countCancel = new AtomicBoolean();
    private final Destination preset;
    private long counted = -1;
    private long countedBytes = -1;
    private boolean submitted;

    CopyMoveDialog(AppContext ctx, Window owner, String srcRegion, String srcBucket, String basePrefix,
                   List<BulkTask.Item> items, boolean move, Destination preset, List<Settings.CompartmentRef> compartments) {
        super(owner, I18n.t("Copiar o mover"), 720, 780);
        this.ctx = ctx;
        this.srcRegion = srcRegion;
        this.srcBucket = srcBucket;
        this.basePrefix = basePrefix == null ? "" : basePrefix;
        this.items = items;
        this.preset = preset;

        // cabecera con selector segmentado
        ToggleGroup mode = new ToggleGroup();
        copyT.setToggleGroup(mode);
        moveT.setToggleGroup(mode);
        (move ? moveT : copyT).setSelected(true);
        mode.selectedToggleProperty().addListener((o, a, b) -> {
            if (b == null) {
                a.setSelected(true);
            }
            refresh();
        });
        HBox seg = new HBox(copyT, moveT);
        seg.getStyleClass().add("segmented");
        seg.setMaxWidth(260);
        HBox.setHgrow(copyT, Priority.ALWAYS);
        HBox.setHgrow(moveT, Priority.ALWAYS);
        copyT.setMaxWidth(Double.MAX_VALUE);
        moveT.setMaxWidth(Double.MAX_VALUE);
        VBox h = new VBox(14, title, seg);
        h.getStyleClass().add("dialog-head");
        head(h);

        // origen
        String srcText = items.size() == 1
                ? srcBucket + "/" + items.get(0).key()
                : srcBucket + "/" + this.basePrefix + "  (" + items.size() + I18n.t(" elementos seleccionados)");
        Label src = Fx.label(srcText, "mono");
        src.setWrapText(true);
        VBox srcCard = new VBox(6, src, countLabel);
        srcCard.getStyleClass().addAll("card", "card-subtle");

        // destino
        List<String> regions = new ArrayList<>(ctx.settings().current().regions);
        if (!regions.contains(srcRegion)) {
            regions.add(0, srcRegion);
        }
        regionBox.getItems().setAll(regions);
        regionBox.setValue(preset.region());
        compBox.getItems().setAll(compartments);
        compartments.stream().filter(c -> c.id.equals(preset.compartmentId())).findFirst().ifPresent(compBox::setValue);
        regionBox.setMaxWidth(Double.MAX_VALUE);
        compBox.setMaxWidth(Double.MAX_VALUE);
        bucketBox.setMaxWidth(Double.MAX_VALUE);
        GridPane adv = new GridPane();
        adv.setHgap(12);
        adv.addRow(0, field(I18n.t("Región"), regionBox), field("Compartment", compBox));
        adv.getColumnConstraints().addAll(half(), half());
        adv.visibleProperty().bind(advanced.selectedProperty());
        adv.managedProperty().bind(advanced.selectedProperty());
        advanced.selectedProperty().addListener((o, a, b) -> {
            if (!b) {
                regionBox.setValue(preset.region());
                compartments.stream().filter(c -> c.id.equals(preset.compartmentId())).findFirst().ifPresent(compBox::setValue);
            }
            refresh();
        });
        regionBox.setOnAction(e -> loadBuckets(null));
        compBox.setOnAction(e -> loadBuckets(null));
        bucketBox.setOnAction(e -> refresh());

        folderField.getStyleClass().add("mono");
        folderField.setText(preset.prefix());
        folderField.textProperty().addListener((o, a, b) -> refresh());
        Button browse = Fx.button(I18n.t("Examinar…"));
        browse.setOnAction(e -> {
            if (bucketBox.getValue() != null) {
                String p = new Dialogs.FolderPicker(ctx, stage, regionBox.getValue(), bucketBox.getValue(), folderPrefix()).pick();
                if (p != null) {
                    folderField.setText(p);
                }
            }
        });
        HBox.setHgrow(folderField, Priority.ALWAYS);

        HBox destHead = Fx.row(0, Fx.label(I18n.t("DESTINO"), "section-title"), Fx.spacer(), advanced);
        VBox dest = new VBox(10, destHead, adv, field("Bucket", bucketBox), field(I18n.t("Carpeta de destino"), Fx.row(8, folderField, browse)), result);

        // conflictos
        RadioButton skip = radio(I18n.t("Omitir"), CopyMoveTask.Conflict.SKIP);
        RadioButton over = radio(I18n.t("Sobrescribir"), CopyMoveTask.Conflict.OVERWRITE);
        RadioButton ident = radio(I18n.t("Omitir si es idéntico (MD5)"), CopyMoveTask.Conflict.SKIP_IDENTICAL);
        skip.setSelected(true);
        VBox conflicts = new VBox(8, Fx.label(I18n.t("SI EL OBJETO YA EXISTE EN DESTINO"), "section-title"), Fx.row(18, skip, over, ident));

        error.setVisible(false);
        error.setManaged(false);
        body.getChildren().addAll(new VBox(8, Fx.label(I18n.t("ORIGEN"), "section-title"), srcCard), dest, conflicts, crossNote, moveNote, error);

        Button cancel = Fx.button(I18n.t("Cancelar"));
        cancel.setOnAction(e -> close());
        primary.setOnAction(e -> submit());
        footer.getChildren().addAll(Fx.label(I18n.t("Se ejecuta en segundo plano. Puedes seguir navegando."), "muted", "small"), Fx.spacer(), cancel, primary);
        stage.setOnHidden(e -> countCancel.set(true));

        loadBuckets(preset.bucket());
        startCount();
        refresh();
    }

    private static javafx.scene.layout.ColumnConstraints half() {
        javafx.scene.layout.ColumnConstraints c = new javafx.scene.layout.ColumnConstraints();
        c.setPercentWidth(50);
        return c;
    }

    private static VBox field(String label, javafx.scene.Node control) {
        VBox v = new VBox(6, Fx.label(label, "form-label"), control);
        v.setPadding(new Insets(0));
        return v;
    }

    private RadioButton radio(String text, CopyMoveTask.Conflict value) {
        RadioButton r = new RadioButton(text);
        r.setToggleGroup(conflict);
        r.setUserData(value);
        return r;
    }

    private boolean isMove() {
        return moveT.isSelected();
    }

    private String folderPrefix() {
        return OciPath.normalizePrefix(folderField.getText());
    }

    private void loadBuckets(String select) {
        String r = regionBox.getValue();
        Settings.CompartmentRef c = compBox.getValue();
        if (r == null || c == null) {
            return;
        }
        String keep = select != null ? select : bucketBox.getValue();
        bucketBox.getItems().clear();
        bucketBox.setPromptText(I18n.t("Cargando…"));
        Fx.run(() -> ctx.os().listBuckets(r, c.id), list -> {
            if (!Objects.equals(r, regionBox.getValue()) || compBox.getValue() != c) {
                return;
            }
            bucketBox.getItems().setAll(list);
            bucketBox.setPromptText(list.isEmpty() ? I18n.t("Sin buckets") : I18n.t("Elige un bucket"));
            if (keep != null && list.contains(keep)) {
                bucketBox.setValue(keep);
            }
            refresh();
        }, err -> bucketBox.setPromptText("Error: " + Fx.message(err)));
    }

    private void startCount() {
        boolean anyFolder = items.stream().anyMatch(BulkTask.Item::folder);
        if (!anyFolder) {
            counted = items.size();
            countedBytes = items.stream().mapToLong(i -> Math.max(0, i.size())).sum();
            countLabel.setText("✓ " + Fx.num(counted) + I18n.t(" objetos · ") + Fx.bytes(countedBytes));
            countLabel.getStyleClass().add("ok-text");
            return;
        }
        if (!ctx.settings().countBeforeOps) {
            countLabel.setText(I18n.t("Sin conteo previo (desactivado en Preferencias): se contará al ejecutar."));
            countLabel.getStyleClass().add("muted");
            return;
        }
        AtomicLong n = new AtomicLong();
        AtomicLong b = new AtomicLong();
        AtomicLong last = new AtomicLong();
        countLabel.setText(I18n.t("Contando objetos…"));
        Fx.run(() -> {
            for (BulkTask.Item it : items) {
                if (it.folder()) {
                    ctx.os().walk(srcRegion, srcBucket, it.key(), countCancel::get, o -> {
                        n.incrementAndGet();
                        b.addAndGet(o.getSize() == null ? 0 : o.getSize());
                        long now = System.currentTimeMillis();
                        if (now - last.get() > 250) {
                            last.set(now);
                            Platform.runLater(() -> countLabel.setText(I18n.t("Contando… ") + Fx.num(n.get()) + I18n.t(" objetos · ") + Fx.bytes(b.get())));
                        }
                        return true;
                    });
                } else {
                    n.incrementAndGet();
                    b.addAndGet(Math.max(0, it.size()));
                }
            }
            return !countCancel.get();
        }, done -> {
            if (done) {
                counted = n.get();
                countedBytes = b.get();
                countLabel.setText(I18n.t("✓ Conteo terminado: ") + Fx.num(counted) + I18n.t(" objetos · ") + Fx.bytes(countedBytes));
                countLabel.getStyleClass().add("ok-text");
                refresh();
            }
        }, err -> countLabel.setText(I18n.t("No se pudo contar: ") + Fx.message(err)));
    }

    private void refresh() {
        boolean move = isMove();
        String what = items.size() == 1 ? (items.get(0).folder() ? I18n.t("1 carpeta") : I18n.t("1 objeto")) : items.size() + I18n.t(" elementos");
        title.setText((move ? I18n.t("Mover ") : I18n.t("Copiar ")) + what);
        String verb = move ? I18n.t("Mover") : I18n.t("Copiar");
        primary.setText(counted >= 0 ? verb + " " + Fx.num(counted) + (counted == 1 ? I18n.t(" objeto") : I18n.t(" objetos")) : verb);
        boolean cross = !Objects.equals(regionBox.getValue(), srcRegion);
        crossNote.setVisible(cross);
        crossNote.setManaged(cross);
        moveNote.setVisible(move);
        moveNote.setManaged(move);
        String b = bucketBox.getValue();
        if (b != null) {
            String first = items.get(0).key();
            String rel = first.startsWith(basePrefix) ? first.substring(basePrefix.length()) : first;
            result.setText(I18n.t("Resultado: ") + b + "/" + folderPrefix() + rel + (items.size() > 1 ? " …" : ""));
        } else {
            result.setText("");
        }
        String err = validate();
        error.setText(err == null ? "" : err);
        error.setVisible(err != null && b != null);
        error.setManaged(err != null && b != null);
        primary.setDisable(err != null);
    }

    private String validate() {
        String b = bucketBox.getValue();
        if (b == null) {
            return I18n.t("Elige un bucket de destino");
        }
        String dst = folderPrefix();
        boolean sameBucket = Objects.equals(regionBox.getValue(), srcRegion) && b.equals(srcBucket);
        if (sameBucket && dst.equals(basePrefix)) {
            return I18n.t("El destino es la misma carpeta de origen.");
        }
        if (sameBucket) {
            for (BulkTask.Item it : items) {
                if (it.folder() && dst.startsWith(it.key())) {
                    return I18n.t("No se puede copiar o mover una carpeta dentro de sí misma (") + it.key() + ").";
                }
            }
        }
        return null;
    }

    private void submit() {
        if (validate() != null) {
            return;
        }
        boolean move = isMove();
        String dstRegion = regionBox.getValue();
        String dstBucket = bucketBox.getValue();
        String dstPrefix = folderPrefix();
        String what = items.size() == 1 ? items.get(0).key() : basePrefix + " (" + items.size() + I18n.t(" elementos)");
        CopyMoveTask t = new CopyMoveTask(ctx.os(), move ? "MOVER" : "COPIAR",
                srcBucket + "/" + what + " → " + dstBucket + "/" + dstPrefix,
                Objects.equals(srcRegion, dstRegion) ? srcRegion : srcRegion + " → " + dstRegion,
                srcRegion, srcBucket, items, basePrefix, dstRegion, dstBucket, dstPrefix, move,
                (CopyMoveTask.Conflict) conflict.getSelectedToggle().getUserData());
        if (counted >= 0) {
            t.presetTotals(counted, countedBytes);
        }
        countCancel.set(true);
        ctx.tasks().submit(t);
        submitted = true;
        close();
    }

    boolean showAndSubmit() {
        showAndWait();
        return submitted;
    }
}
