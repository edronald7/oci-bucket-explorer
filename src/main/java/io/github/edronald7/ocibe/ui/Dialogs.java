package io.github.edronald7.ocibe.ui;

import io.github.edronald7.ocibe.core.i18n.I18n;
import io.github.edronald7.ocibe.core.oci.DeltaService;
import io.github.edronald7.ocibe.core.oci.Entry;
import io.github.edronald7.ocibe.core.oci.OciPath;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.Function;

/** Diálogos pequeños: PAR, historial Delta, selector de carpeta y log de tareas. */
final class Dialogs {

    private Dialogs() {
    }

    /** Crear un Pre-Authenticated Request de solo lectura. */
    static final class ParDialog extends Modal {
        ParDialog(AppContext ctx, Window owner, String region, String bucket, String key) {
            super(owner, I18n.t("Crear enlace pre-autenticado"), 560, 380);
            head(I18n.t("Crear enlace pre-autenticado (PAR)"), bucket + "/" + key);
            ComboBox<String> exp = new ComboBox<>();
            exp.getItems().addAll("1 hora", "1 día", "7 días", "30 días");
            exp.setValue("1 día");
            // los valores internos se quedan en español (los usa el switch); solo se traduce lo que se ve
            exp.setConverter(new javafx.util.StringConverter<>() {
                @Override
                public String toString(String v) {
                    return v == null ? "" : I18n.t(v);
                }

                @Override
                public String fromString(String v) {
                    return v;
                }
            });
            TextField url = new TextField();
            url.setEditable(false);
            url.getStyleClass().add("mono");
            Button copy = Fx.button(I18n.t("Copiar"));
            copy.setDisable(true);
            copy.setOnAction(e -> Fx.copy(url.getText()));
            body.getChildren().addAll(
                    new VBox(6, Fx.label(I18n.t("Caduca en"), "form-label"), exp),
                    Fx.note(I18n.t("Cualquiera con el enlace podrá descargar este objeto hasta que caduque. Acceso de solo lectura."), "warn"),
                    new VBox(6, Fx.label(I18n.t("Enlace"), "form-label"), Fx.row(8, url, copy)));
            javafx.scene.layout.HBox.setHgrow(url, Priority.ALWAYS);
            Button create = Fx.button(I18n.t("Crear enlace"), "btn-primary");
            Button close = Fx.button(I18n.t("Cerrar"));
            close.setOnAction(e -> close());
            create.setOnAction(e -> {
                Duration d = switch (exp.getValue()) {
                    case "1 hora" -> Duration.ofHours(1);
                    case "7 días" -> Duration.ofDays(7);
                    case "30 días" -> Duration.ofDays(30);
                    default -> Duration.ofDays(1);
                };
                create.setDisable(true);
                Fx.run(() -> ctx.os().createReadPar(region, bucket, key, Instant.now().plus(d)), u -> {
                    url.setText(u);
                    copy.setDisable(false);
                    Fx.copy(u);
                    create.setText(I18n.t("Copiado al portapapeles"));
                }, err -> {
                    create.setDisable(false);
                    Fx.error(stage, I18n.t("No se pudo crear el PAR"), err);
                });
            });
            footer.getChildren().addAll(Fx.spacer(), close, create);
        }
    }

    /** Historial de versiones de una tabla Delta (últimos 50 commits). */
    static final class DeltaHistoryDialog extends Modal {
        DeltaHistoryDialog(AppContext ctx, Window owner, String region, String bucket, String folder) {
            super(owner, I18n.t("Historial Delta"), 860, 520);
            head(I18n.t("Historial de versiones"), bucket + "/" + folder);
            TableView<DeltaService.Commit> t = new TableView<>();
            t.getColumns().add(col(I18n.t("Versión"), 80, c -> Fx.num(c.version())));
            t.getColumns().add(col(I18n.t("Fecha"), 140, c -> Fx.date(c.timestamp())));
            t.getColumns().add(col(I18n.t("Operación"), 130, DeltaService.Commit::operation));
            t.getColumns().add(col(I18n.t("Usuario / motor"), 170, DeltaService.Commit::user));
            t.getColumns().add(col(I18n.t("Parámetros"), 300, DeltaService.Commit::parameters));
            t.setPlaceholder(Fx.label(I18n.t("Leyendo _delta_log…"), "muted"));
            VBox.setVgrow(t, Priority.ALWAYS);
            body.getChildren().add(t);
            body.setFillWidth(true);
            t.setPrefHeight(360);
            Button close = Fx.button(I18n.t("Cerrar"));
            close.setOnAction(e -> close());
            footer.getChildren().addAll(Fx.label(I18n.t("Se leen solo los JSON de commit (unos KB cada uno)."), "muted", "small"), Fx.spacer(), close);
            Fx.run(() -> ctx.delta().history(region, bucket, folder, 50), list -> {
                t.getItems().setAll(list);
                t.setPlaceholder(Fx.label(I18n.t("No hay commits legibles"), "muted"));
            }, err -> t.setPlaceholder(Fx.label("Error: " + Fx.message(err), "danger-text")));
        }

        private static <T> TableColumn<T, String> col(String name, double w, Function<T, String> f) {
            TableColumn<T, String> c = new TableColumn<>(name);
            c.setPrefWidth(w);
            c.setCellValueFactory(x -> new ReadOnlyStringWrapper(f.apply(x.getValue())));
            return c;
        }
    }

    /** Navegador de carpetas por niveles para elegir destino. */
    static final class FolderPicker extends Modal {
        private String prefix;
        private String chosen;
        private final ListView<Entry> list = new ListView<>();
        private final Label path = Fx.label("", "mono");

        FolderPicker(AppContext ctx, Window owner, String region, String bucket, String start) {
            super(owner, I18n.t("Elegir carpeta de destino"), 560, 520);
            head(I18n.t("Elegir carpeta"), bucket);
            this.prefix = start == null ? "" : start;
            list.setCellFactory(lv -> new javafx.scene.control.ListCell<>() {
                @Override
                protected void updateItem(Entry e, boolean empty) {
                    super.updateItem(e, empty);
                    setText(empty || e == null ? null : e.name());
                    setGraphic(empty || e == null ? null : Icons.folder(14));
                }
            });
            list.setOnMouseClicked(e -> {
                if (e.getClickCount() == 2 && list.getSelectionModel().getSelectedItem() != null) {
                    prefix = list.getSelectionModel().getSelectedItem().key();
                    load(ctx, region, bucket);
                }
            });
            list.setPrefHeight(320);
            Button up = Fx.button(I18n.t("Subir un nivel"));
            up.setGraphic(Icons.icon(Icons.UP));
            up.setOnAction(e -> {
                prefix = OciPath.parentOf(prefix);
                load(ctx, region, bucket);
            });
            body.getChildren().addAll(Fx.row(8, up, path), list,
                    Fx.label(I18n.t("Doble clic para entrar. Solo se listan las subcarpetas del nivel (hasta 1.000)."), "muted", "small"));
            Button cancel = Fx.button(I18n.t("Cancelar"));
            cancel.setOnAction(e -> close());
            Button ok = Fx.button(I18n.t("Usar esta carpeta"), "btn-primary");
            ok.setOnAction(e -> {
                chosen = prefix;
                close();
            });
            footer.getChildren().addAll(Fx.spacer(), cancel, ok);
            load(ctx, region, bucket);
        }

        private void load(AppContext ctx, String region, String bucket) {
            path.setText("/" + prefix);
            list.getItems().clear();
            list.setPlaceholder(Fx.label(I18n.t("Cargando…"), "muted"));
            String p = prefix;
            Fx.run(() -> ctx.os().listFolders(region, bucket, p, 1000), page -> {
                if (p.equals(prefix)) {
                    list.getItems().setAll(page.entries());
                    list.setPlaceholder(Fx.label(I18n.t("Sin subcarpetas"), "muted"));
                }
            }, err -> list.setPlaceholder(Fx.label("Error: " + Fx.message(err), "danger-text")));
        }

        String pick() {
            showAndWait();
            return chosen;
        }
    }

    /** Log de una tarea. */
    static void showLog(Window owner, String title, List<String> lines) {
        Modal m = new Modal(owner, "Log", 760, 480);
        m.head(title, null);
        TextArea ta = new TextArea(String.join("\n", lines));
        ta.setEditable(false);
        ta.getStyleClass().add("mono");
        ta.setPrefHeight(340);
        VBox.setVgrow(ta, Priority.ALWAYS);
        m.body.getChildren().add(ta);
        Button copy = Fx.button(I18n.t("Copiar"));
        copy.setOnAction(e -> Fx.copy(ta.getText()));
        Button close = Fx.button(I18n.t("Cerrar"), "btn-primary");
        close.setOnAction(e -> m.close());
        m.footer.getChildren().addAll(Fx.spacer(), copy, close);
        m.show();
    }
}
