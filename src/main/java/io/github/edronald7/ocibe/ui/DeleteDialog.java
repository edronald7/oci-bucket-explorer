package io.github.edronald7.ocibe.ui;

import io.github.edronald7.ocibe.core.i18n.I18n;
import io.github.edronald7.ocibe.core.oci.Entry;
import io.github.edronald7.ocibe.core.tasks.BulkTask;
import io.github.edronald7.ocibe.core.tasks.DeleteTask;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Window;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Eliminar. Con carpetas: conteo previo y confirmación escribiendo el nombre (irreversible).
 * Solo objetos sueltos: confirmación simple y borrado directo.
 */
final class DeleteDialog extends Modal {

    private final AppContext ctx;
    private final String region;
    private final String bucket;
    private final List<Entry> entries;
    private final boolean hasFolders;
    private final String expected;
    private final Button confirm = Fx.button(I18n.t("Eliminar"), "btn-danger");
    private final Label countLabel = Fx.label("", "mono", "small");
    private final AtomicBoolean cancel = new AtomicBoolean();
    private long objects = -1;
    private long bytes = -1;
    private boolean confirmed;
    private boolean asTask;

    DeleteDialog(AppContext ctx, Window owner, String region, String bucket, String prefix, List<Entry> entries) {
        super(owner, I18n.t("Eliminar"), 560, 520);
        this.ctx = ctx;
        this.region = region;
        this.bucket = bucket;
        this.entries = entries;
        this.hasFolders = entries.stream().anyMatch(Entry::isFolder);
        Entry first = entries.get(0);
        this.expected = entries.size() == 1 ? stripSlash(first.name()) : I18n.t("eliminar");

        String what = entries.size() == 1
                ? (first.isFolder() ? I18n.t("la carpeta ") : "") + first.name()
                : entries.size() + I18n.t(" elementos");
        Label t = Fx.label(I18n.t("Eliminar ") + what, "h2");
        t.setWrapText(true);
        Label icon = new Label();
        icon.setGraphic(Icons.stroke(Icons.TRASH, 20, Color.web("#B42318")));
        icon.setStyle("-fx-background-color: -c-danger-soft; -fx-background-radius: 20; -fx-min-width: 40; -fx-min-height: 40; -fx-alignment: center;");
        VBox h = new VBox(Fx.row(12, icon, t));
        h.getStyleClass().add("dialog-head");
        head(h);

        VBox warn = new VBox(6);
        warn.getStyleClass().addAll("note", "note-danger");
        Label irr = Fx.label(hasFolders ? I18n.t("Esta acción es irreversible. Se eliminará recursivamente todo su contenido:") : I18n.t("Esta acción es irreversible."), "bold");
        irr.setStyle("-fx-text-fill: -c-danger-text;");
        irr.setWrapText(true);
        countLabel.setStyle("-fx-text-fill: -c-danger-text;");
        warn.getChildren().addAll(irr, countLabel);

        Label path = Fx.label(I18n.t("Ruta: oci://") + bucket + "/" + (entries.size() == 1 ? first.key() : prefix)
                + I18n.t("\nSi el bucket tiene versionado activado, los objetos pasan a versiones anteriores en lugar de borrarse."), "muted", "small");
        path.setWrapText(true);

        TextField input = new TextField();
        input.getStyleClass().add("mono");
        input.textProperty().addListener((o, a, b) -> updateConfirm(b));
        Label prompt = new Label();
        prompt.setGraphic(Fx.row(4, Fx.label(I18n.t("Escribe"), "form-label"), Fx.badge(expected, "badge-server"), Fx.label(I18n.t("para confirmar"), "form-label")));
        body.getChildren().addAll(warn, path, new VBox(8, prompt, input));

        Button cancelBtn = Fx.button(I18n.t("Cancelar"));
        cancelBtn.setOnAction(e -> close());
        confirm.setOnAction(e -> submit());
        confirm.setDisable(true);
        footer.getChildren().addAll(Fx.label(hasFolders ? I18n.t("Se ejecuta en la cola de tareas") : "", "muted", "small"), Fx.spacer(), cancelBtn, confirm);
        stage.setOnHidden(e -> cancel.set(true));
        stage.setOnShown(e -> input.requestFocus());
        count();
    }

    private static String stripSlash(String s) {
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    private void count() {
        if (!hasFolders) {
            objects = entries.size();
            bytes = entries.stream().mapToLong(Entry::size).sum();
            showCount(false);
            return;
        }
        countLabel.setText(I18n.t("Contando objetos…"));
        AtomicLong n = new AtomicLong();
        AtomicLong b = new AtomicLong();
        AtomicLong last = new AtomicLong();
        Fx.run(() -> {
            for (Entry e : entries) {
                if (e.isFolder()) {
                    ctx.os().walk(region, bucket, e.key(), cancel::get, o -> {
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
                    b.addAndGet(e.size());
                }
            }
            return !cancel.get();
        }, done -> {
            if (done) {
                objects = n.get();
                bytes = b.get();
                showCount(true);
            }
        }, err -> countLabel.setText(I18n.t("No se pudo contar: ") + Fx.message(err)));
    }

    private void showCount(boolean folders) {
        countLabel.setText(Fx.num(objects) + (objects == 1 ? I18n.t(" objeto · ") : I18n.t(" objetos · ")) + Fx.bytes(bytes));
        confirm.setText(I18n.t("Eliminar ") + Fx.num(objects) + (objects == 1 ? I18n.t(" objeto") : I18n.t(" objetos")));
        updateConfirm(null);
    }

    private String typed;

    private void updateConfirm(String text) {
        if (text != null) {
            typed = text;
        }
        confirm.setDisable(typed == null || !typed.trim().equals(expected));
    }

    private void submit() {
        if (hasFolders) {
            List<BulkTask.Item> items = entries.stream().map(e -> new BulkTask.Item(e.key(), e.isFolder(), e.size())).toList();
            String what = entries.size() == 1 ? entries.get(0).key() : entries.size() + I18n.t(" elementos");
            DeleteTask t = new DeleteTask(ctx.os(), bucket + "/" + what, region, region, bucket, items);
            if (objects >= 0) {
                t.presetTotals(objects, bytes);
            }
            cancel.set(true);
            ctx.tasks().submit(t);
            asTask = true;
            confirmed = true;
            close();
            return;
        }
        confirm.setDisable(true);
        confirm.setText(I18n.t("Eliminando…"));
        Fx.run(() -> {
            for (Entry e : entries) {
                ctx.os().delete(region, bucket, e.key());
            }
            return null;
        }, ok -> {
            confirmed = true;
            close();
        }, err -> {
            Fx.error(stage, I18n.t("No se pudo eliminar"), err);
            showCount(false);
        });
    }

    boolean showAndConfirm() {
        showAndWait();
        return confirmed;
    }

    boolean submittedAsTask() {
        return asTask;
    }
}
