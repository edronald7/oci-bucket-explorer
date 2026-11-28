package io.github.edronald7.ocibe.ui;

import io.github.edronald7.ocibe.core.i18n.I18n;
import io.github.edronald7.ocibe.core.preview.TempManager;
import io.github.edronald7.ocibe.core.tasks.BulkTask;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.List;

/** Confirmar salida y limpiar temp/ (borrado por defecto). */
final class ExitDialog extends Modal {

    private final AppContext ctx;
    private final CheckBox keep = new CheckBox(I18n.t("Conservar para la próxima sesión"));
    private boolean confirmed;

    ExitDialog(AppContext ctx, Window owner) {
        super(owner, I18n.t("Salir"), 560, 480);
        this.ctx = ctx;
        head(I18n.t("¿Salir de OCI Bucket Explorer?"), null);

        long active = ctx.tasks().activeCount();
        if (active > 0) {
            BulkTask cur = ctx.tasks().current();
            String detail = cur == null ? "" : " (" + cur.kind().toLowerCase() + (cur.progress() >= 0 ? ", " + Math.round(cur.progress() * 100) + "%" : "") + ")";
            body.getChildren().add(Fx.note(active + (active == 1 ? I18n.t(" tarea activa") : I18n.t(" tareas activas")) + detail
                    + I18n.t(". Se detendrán al salir. Lo ya procesado queda hecho en OCI."), "warn"));
        }

        List<TempManager.TempFile> files = ctx.temp().files();
        if (!files.isEmpty()) {
            long total = files.stream().mapToLong(TempManager.TempFile::size).sum();
            VBox listBox = new VBox();
            listBox.getStyleClass().add("list-box");
            files.stream().limit(8).forEach(f -> {
                HBox row = Fx.row(8, Fx.label(TempManager.displayName(f.path()), "mono"), Fx.spacer(), Fx.label(Fx.bytes(f.size()), "muted", "small"));
                row.getStyleClass().add("list-box-row");
                listBox.getChildren().add(row);
            });
            if (files.size() > 8) {
                Label more = Fx.label("… y " + (files.size() - 8) + I18n.t(" más"), "muted", "small");
                more.setStyle("-fx-padding: 8 12 8 12;");
                listBox.getChildren().add(more);
            }
            body.getChildren().addAll(
                    new VBox(8,
                            Fx.label(I18n.t("Archivos de vista previa en temp/ · ") + files.size() + (files.size() == 1 ? I18n.t(" archivo · ") : I18n.t(" archivos · ")) + Fx.bytes(total), "bold"),
                            listBox,
                            Fx.label(I18n.t("Son copias locales que nunca se subieron a ningún sitio."), "muted", "small")),
                    keep);
        } else {
            keep.setVisible(false);
            keep.setManaged(false);
        }

        Button stay = Fx.button(I18n.t("Seguir trabajando"));
        stay.setOnAction(e -> close());
        Button exit = Fx.button(files.isEmpty() ? I18n.t("Salir") : I18n.t("Borrar y salir"), "btn-primary");
        keep.selectedProperty().addListener((o, a, b) -> exit.setText(b ? I18n.t("Salir y conservar") : I18n.t("Borrar y salir")));
        exit.setOnAction(e -> {
            if (!keep.isSelected()) {
                ctx.temp().clear();
            }
            confirmed = true;
            close();
        });
        footer.getChildren().addAll(Fx.spacer(), stay, exit);
        stage.setOnShown(e -> exit.requestFocus());
    }

    boolean showAndConfirm() {
        showAndWait();
        return confirmed;
    }
}
