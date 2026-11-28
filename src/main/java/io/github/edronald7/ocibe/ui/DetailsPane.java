package io.github.edronald7.ocibe.ui;

import io.github.edronald7.ocibe.core.i18n.I18n;
import io.github.edronald7.ocibe.core.oci.DeltaService;
import io.github.edronald7.ocibe.core.oci.Entry;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/** Panel derecho: se adapta a lo seleccionado (archivo, parquet grande, carpeta, tabla Delta, varios). */
final class DetailsPane {

    private record SizeResult(long objects, long bytes) {
    }

    private final MainWindow main;
    private final VBox root = new VBox();
    private final Label title = Fx.label("", "mono", "bold");
    private final VBox body = new VBox(16);
    private final Map<String, SizeResult> sizeCache = new ConcurrentHashMap<>();
    private List<Entry> showing = List.of();
    private AtomicBoolean sizeCancel;

    DetailsPane(MainWindow main) {
        this.main = main;
        root.getStyleClass().add("details");
        root.setPrefWidth(300);
        root.setMinWidth(260);
        title.setWrapText(true);
        VBox head = new VBox(6, Fx.label(I18n.t("DETALLES"), "section-title"), title);
        head.setPadding(new Insets(16));
        head.setStyle("-fx-border-color: transparent transparent -c-soft transparent;");
        body.setPadding(new Insets(16));
        ScrollPane sp = new ScrollPane(body);
        sp.setFitToWidth(true);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(sp, Priority.ALWAYS);
        root.getChildren().addAll(head, sp);
    }

    Node node() {
        return root;
    }

    void refreshIfShowing(Entry e) {
        if (showing.size() == 1 && showing.get(0) == e) {
            update(showing);
        }
    }

    void update(List<Entry> sel) {
        if (sizeCancel != null && (sel.size() != 1 || !sel.equals(showing))) {
            sizeCancel.set(true);
            sizeCancel = null;
        }
        showing = sel;
        body.getChildren().clear();
        if (main.bucket == null) {
            title.setText("");
            body.getChildren().add(Fx.label(I18n.t("Elige un bucket para empezar."), "muted"));
            return;
        }
        if (sel.isEmpty()) {
            showCurrentFolder();
        } else if (sel.size() > 1) {
            showMultiple(sel);
        } else if (sel.get(0).isFolder()) {
            showFolder(sel.get(0));
        } else {
            showFile(sel.get(0));
        }
    }

    // ------------------------------------------------------------ variantes

    private void showCurrentFolder() {
        title.setText(main.prefix.isEmpty() ? main.bucket + "/" : main.prefix);
        body.getChildren().add(grid(I18n.t("Ubicación"), I18n.t("Carpeta actual"), "Bucket", main.bucket, I18n.t("Región"), main.region));
        body.getChildren().add(Fx.label(I18n.t("Selecciona un elemento para ver sus detalles. Doble clic abre carpetas y archivos."), "muted", "small"));
        body.getChildren().get(1).setStyle("-fx-wrap-text: true;");
        body.getChildren().add(actions(false, null));
        if (main.prefix.isEmpty()) {
            Button rep = wide(I18n.t("Replicar o mover este bucket…"), Icons.MOVE);
            rep.setOnAction(e -> main.replicateBucket(main.bucket));
            Label hint = Fx.label(I18n.t("Copia completa a otra región o compartment, con estimación de duración y progreso."), "muted", "small");
            hint.setWrapText(true);
            body.getChildren().add(new VBox(6, rep, hint));
        }
    }

    private void showMultiple(List<Entry> sel) {
        long files = sel.stream().filter(e -> !e.isFolder()).count();
        long folders = sel.size() - files;
        long bytes = sel.stream().filter(e -> !e.isFolder()).mapToLong(Entry::size).sum();
        title.setText(sel.size() + I18n.t(" elementos seleccionados"));
        body.getChildren().add(grid(I18n.t("Archivos"), Fx.num(files), I18n.t("Carpetas"), Fx.num(folders),
                I18n.t("Tamaño"), folders > 0 ? Fx.bytes(bytes) + I18n.t(" + carpetas") : Fx.bytes(bytes)));
        Button copy = wide(I18n.t("Copiar a…"), Icons.COPY);
        copy.setOnAction(e -> main.copyMove(false));
        Button move = wide(I18n.t("Mover a…"), Icons.MOVE);
        move.setOnAction(e -> main.copyMove(true));
        Button del = wide(I18n.t("Eliminar…"), Icons.TRASH);
        del.getStyleClass().setAll("button", "btn-ghost-danger");
        del.setOnAction(e -> main.delete());
        body.getChildren().addAll(new VBox(6, copy, move, del), actions(true, null));
    }

    private void showFile(Entry e) {
        title.setText(e.name());
        long max = main.ctx().settings().maxPreviewBytes();
        body.getChildren().add(grid(I18n.t("Tipo"), e.typeLabel(), I18n.t("Tamaño"), Fx.bytes(e.size()), I18n.t("Modificado"), Fx.date(e.modified()),
                I18n.t("Clase"), e.storageTier() == null ? "—" : e.storageTier()));

        Entry.Kind k = e.kind();
        boolean archived = e.storageTier() != null && e.storageTier().equalsIgnoreCase("Archive");
        if (archived) {
            body.getChildren().add(Fx.note(I18n.t("Objeto en Archive: hay que restaurarlo antes de poder leerlo."), "warn"));
        } else if (k != Entry.Kind.OTHER && e.size() <= max) {
            Button open = Fx.button(I18n.t("Abrir vista previa"), "btn-primary");
            open.setGraphic(Icons.stroke(Icons.EYE, 15, Color.WHITE));
            open.setMaxWidth(Double.MAX_VALUE);
            open.setOnAction(ev -> main.preview(e));
            Label note = Fx.label(I18n.t("Se descargará a temp/ (") + Fx.bytes(e.size()) + I18n.t(") solo para verlo. Se borra al cerrar la app y nunca se sube a ningún sitio."), "muted", "small");
            note.setWrapText(true);
            body.getChildren().add(new VBox(8, open, note));
        } else if (k == Entry.Kind.PARQUET) {
            Button meta = Fx.button(I18n.t("Ver esquema y metadata"), "btn-outline-accent");
            meta.setMaxWidth(Double.MAX_VALUE);
            meta.setOnAction(ev -> main.preview(e));
            body.getChildren().add(new VBox(8,
                    Fx.note(I18n.t("Supera el límite de ") + main.ctx().settings().maxPreviewMb + I18n.t(" MB para vista previa. Puedes ver su esquema y metadata leyendo solo el footer del parquet (unos KB)."), "warn"),
                    meta));
        } else if (k != Entry.Kind.OTHER) {
            body.getChildren().add(Fx.note(I18n.t("Supera el límite de ") + main.ctx().settings().maxPreviewMb
                    + I18n.t(" MB para vista previa. Puedes cambiar el límite en Configuración o descargarlo."), "warn"));
        } else {
            body.getChildren().add(Fx.label(I18n.t("Formato sin vista previa. Formatos soportados: parquet, csv, csv.gz, txt, txt.gz, log, json."), "muted", "small"));
            ((Label) body.getChildren().get(body.getChildren().size() - 1)).setWrapText(true);
        }
        body.getChildren().add(actions(true, e));
    }

    private void showFolder(Entry e) {
        title.setText(e.name());
        body.getChildren().add(grid(I18n.t("Tipo"), e.typeLabel(), I18n.t("Ruta"), e.key()));

        Button open = wide(I18n.t("Abrir carpeta"), Icons.FOLDER);
        open.setOnAction(ev -> main.openFolder(e.key()));
        body.getChildren().add(open);

        body.getChildren().add(sizeBlock(e));

        if (Boolean.TRUE.equals(e.delta())) {
            body.getChildren().add(deltaCard(e));
        } else if (e.delta() == null && main.ctx().settings().detectDelta && !e.name().equals("_delta_log/")) {
            String r = main.region;
            String b = main.bucket;
            Fx.run(() -> main.ctx().delta().isDeltaTable(r, b, e.key()), d -> {
                e.setDelta(d);
                refreshIfShowing(e);
            }, err -> e.setDelta(false));
        }
        body.getChildren().add(actions(true, null));
    }

    private Node sizeBlock(Entry e) {
        SizeResult cached = sizeCache.get(main.bucket + "/" + e.key());
        if (cached != null) {
            return grid(I18n.t("Objetos"), Fx.num(cached.objects()), I18n.t("Tamaño total"), Fx.bytes(cached.bytes()));
        }
        Label txt = Fx.label(I18n.t("El tamaño y el número de objetos no se calculan automáticamente: habría que recorrer todo el prefijo."), "muted", "small");
        txt.setWrapText(true);
        Button calc = wide(I18n.t("Calcular tamaño (en segundo plano)"), Icons.REFRESH);
        VBox box = new VBox(8, txt, calc);
        calc.setOnAction(ev -> {
            AtomicBoolean cancel = new AtomicBoolean();
            sizeCancel = cancel;
            AtomicLong n = new AtomicLong();
            AtomicLong bytes = new AtomicLong();
            Label progress = Fx.label(I18n.t("Contando…"), "small");
            Button stop = Fx.button(I18n.t("Cancelar"), "small-btn");
            stop.setOnAction(x -> cancel.set(true));
            box.getChildren().setAll(Fx.row(8, progress, Fx.spacer(), stop));
            String r = main.region;
            String b = main.bucket;
            String key = b + "/" + e.key();
            AtomicLong lastUi = new AtomicLong();
            Fx.run(() -> {
                main.ctx().os().walk(r, b, e.key(), cancel::get, o -> {
                    n.incrementAndGet();
                    bytes.addAndGet(o.getSize() == null ? 0 : o.getSize());
                    long now = System.currentTimeMillis();
                    if (now - lastUi.get() > 250) {
                        lastUi.set(now);
                        Platform.runLater(() -> progress.setText(I18n.t("Contando… ") + Fx.num(n.get()) + I18n.t(" objetos · ") + Fx.bytes(bytes.get())));
                    }
                    return true;
                });
                return !cancel.get();
            }, done -> {
                if (done) {
                    sizeCache.put(key, new SizeResult(n.get(), bytes.get()));
                    box.getChildren().setAll(grid(I18n.t("Objetos"), Fx.num(n.get()), I18n.t("Tamaño total"), Fx.bytes(bytes.get())));
                } else {
                    box.getChildren().setAll(txt, calc);
                }
            }, err -> {
                box.getChildren().setAll(txt, calc);
                Fx.error(main.stage(), I18n.t("No se pudo calcular el tamaño"), err);
            });
        });
        return box;
    }

    private Node deltaCard(Entry e) {
        VBox card = new VBox(10);
        card.getStyleClass().addAll("card", "card-delta");
        Label head = Fx.label(I18n.t("Tabla Delta detectada"), "bold");
        head.setStyle("-fx-text-fill: -c-delta-text;");
        head.setGraphic(Fx.badge("DELTA", "badge-delta"));
        Label loading = Fx.label(I18n.t("Leyendo _delta_log…"), "muted", "small");
        Button history = Fx.button(I18n.t("Ver historial de versiones"));
        history.setStyle("-fx-border-color: -c-delta; -fx-text-fill: -c-delta-text; -fx-font-weight: bold;");
        history.setMaxWidth(Double.MAX_VALUE);
        String r = main.region;
        String b = main.bucket;
        history.setOnAction(ev -> new Dialogs.DeltaHistoryDialog(main.ctx(), main.stage(), r, b, e.key()).show());
        card.getChildren().addAll(head, loading, history);
        Fx.run(() -> main.ctx().delta().info(r, b, e.key()), (DeltaService.DeltaInfo info) -> {
            if (info.version() < 0) {
                card.getChildren().set(1, Fx.label(I18n.t("Sin commits legibles en _delta_log"), "muted", "small"));
                return;
            }
            DeltaService.Commit c = info.lastCommit();
            card.getChildren().set(1, grid(I18n.t("Versión"), Fx.num(info.version()),
                    I18n.t("Último commit"), c == null ? "—" : Fx.date(c.timestamp()),
                    I18n.t("Operación"), c == null ? "—" : c.operation()));
        }, err -> card.getChildren().set(1, Fx.label(I18n.t("No se pudo leer el log: ") + Fx.message(err), "danger-text", "small")));
        return card;
    }

    // ------------------------------------------------------------ piezas

    private Node actions(boolean selection, Entry file) {
        VBox v = new VBox(2);
        v.setStyle("-fx-border-color: -c-soft transparent transparent transparent; -fx-padding: 12 0 0 0;");
        Button uri = link(I18n.t("Copiar URI oci://"), Icons.COPY);
        uri.setOnAction(e -> main.copyUris());
        v.getChildren().add(uri);
        if (file != null) {
            Button par = link(I18n.t("Crear enlace pre-autenticado (PAR)…"), Icons.LINK);
            par.setOnAction(e -> main.createPar(file));
            v.getChildren().add(par);
        }
        if (selection) {
            Button dl = link(I18n.t("Descargar a…"), Icons.DOWNLOAD);
            dl.setOnAction(e -> main.download(main.selected()));
            v.getChildren().add(dl);
        }
        return v;
    }

    private static Button link(String text, String icon) {
        Button b = new Button(text);
        b.getStyleClass().setAll("button", "btn-ghost");
        b.setGraphic(Icons.stroke(icon, 14, Color.web("#59636E")));
        b.setMaxWidth(Double.MAX_VALUE);
        b.setStyle("-fx-alignment: center-left;");
        return b;
    }

    private static Button wide(String text, String icon) {
        Button b = new Button(text);
        b.setGraphic(Icons.stroke(icon, 14, Color.web("#1B1F24")));
        b.setMaxWidth(Double.MAX_VALUE);
        return b;
    }

    static GridPane grid(String... kv) {
        GridPane g = new GridPane();
        g.setHgap(8);
        g.setVgap(8);
        for (int i = 0; i + 1 < kv.length; i += 2) {
            Label k = Fx.label(kv[i], "muted", "small");
            k.setMinWidth(92);
            Label v = Fx.label(kv[i + 1], "small");
            v.setWrapText(true);
            g.addRow(i / 2, k, v);
        }
        return g;
    }
}
