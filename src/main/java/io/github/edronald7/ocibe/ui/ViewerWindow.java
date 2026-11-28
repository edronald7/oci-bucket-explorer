package io.github.edronald7.ocibe.ui;

import io.github.edronald7.ocibe.core.i18n.I18n;
import io.github.edronald7.ocibe.core.oci.Entry;
import io.github.edronald7.ocibe.core.preview.CsvSniffer;
import io.github.edronald7.ocibe.core.preview.PreviewEngine;
import io.github.edronald7.ocibe.core.preview.TempManager;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** Visor de datos (Datos, Esquema, Metadata, SQL). Solo lectura. */
final class ViewerWindow {

    private static final int PAGE = 200;
    private static final int SQL_MAX_ROWS = 10_000;
    private static final int TEXT_MAX_BYTES = 5 * 1024 * 1024;

    private enum Mode { PARQUET, CSV, FOOTER, TEXT }

    private final AppContext ctx;
    private final Stage stage = new Stage();
    private final String bucket;
    private final Entry entry;
    private final Path file;
    private final Mode mode;
    private final CsvSniffer.CsvOptions csv;
    private final long downloadMs;
    private PreviewEngine engine;

    // estado de la pestaña Datos
    private String filter = "";
    private String orderCol;
    private boolean orderDesc;
    private long offset;
    private long matching = -1;
    private final TableView<List<String>> dataTable = new TableView<>();
    private final Label matchLabel = Fx.label("", "muted", "small");
    private final Label rangeLabel = Fx.label("", "muted", "small");
    private final Button prevBtn = Fx.button(I18n.t("Anteriores"), "small-btn");
    private final Button nextBtn = Fx.button(I18n.t("Siguientes ") + PAGE, "small-btn");
    private final Label subtitle = Fx.label("", "muted", "small");
    private boolean applyingSort;

    private ViewerWindow(AppContext ctx, Stage owner, String bucket, Entry entry, Path file, Mode mode,
                         CsvSniffer.CsvOptions csv, long downloadMs) {
        this.ctx = ctx;
        this.bucket = bucket;
        this.entry = entry;
        this.file = file;
        this.mode = mode;
        this.csv = csv;
        this.downloadMs = downloadMs;
        stage.initOwner(owner);
        stage.setTitle(entry.name() + I18n.t(" — Vista previa"));
    }

    static ViewerWindow parquet(AppContext ctx, Stage owner, String bucket, Entry e, Path f, long ms) {
        return new ViewerWindow(ctx, owner, bucket, e, f, Mode.PARQUET, null, ms);
    }

    static ViewerWindow csv(AppContext ctx, Stage owner, String bucket, Entry e, Path f, CsvSniffer.CsvOptions o, long ms) {
        return new ViewerWindow(ctx, owner, bucket, e, f, Mode.CSV, o, ms);
    }

    static ViewerWindow text(AppContext ctx, Stage owner, String bucket, Entry e, Path f, long ms) {
        return new ViewerWindow(ctx, owner, bucket, e, f, Mode.TEXT, null, ms);
    }

    static ViewerWindow footerOnly(AppContext ctx, Stage owner, String bucket, Entry e, Path f) {
        return new ViewerWindow(ctx, owner, bucket, e, f, Mode.FOOTER, null, 0);
    }

    void show() {
        BorderPane root = new BorderPane();
        root.setStyle("-fx-background-color: -c-surface;");
        root.setTop(header());
        root.setBottom(footer());
        Scene scene = new Scene(root, 1280, 800);
        Fx.style(root);
        stage.setScene(scene);
        stage.setOnHidden(e -> {
            if (engine != null) {
                engine.close();
            }
            if (mode == Mode.FOOTER) {
                try {
                    Files.deleteIfExists(file);
                } catch (Exception ignored) {
                    // se limpia al salir
                }
            }
        });
        stage.show();

        if (mode == Mode.TEXT) {
            root.setCenter(textView());
            return;
        }
        root.setCenter(MainCenter.loading());
        Fx.run(() -> {
            engine = switch (mode) {
                case PARQUET -> PreviewEngine.parquet(file);
                case FOOTER -> PreviewEngine.parquetFooterOnly(file);
                default -> PreviewEngine.csv(file, csv);
            };
            return engine.columns();
        }, cols -> {
            subtitle.setText(subtitleText(cols.size(), -1));
            root.setCenter(tabs());
        }, err -> {
            root.setCenter(MainCenter.message(I18n.t("No se pudo abrir el archivo: ") + Fx.message(err)
                    + (mode == Mode.CSV ? I18n.t("\nPrueba con otro separador o codificación.") : "")));
        });
    }

    // ------------------------------------------------------------ estructura

    private Node header() {
        Button back = new Button();
        back.getStyleClass().setAll("button", "icon-btn");
        back.setGraphic(Icons.stroke(Icons.BACK, 18, Color.web("#59636E")));
        back.setAccessibleText(I18n.t("Cerrar visor"));
        back.setOnAction(e -> stage.close());
        String badgeCls = switch (mode) {
            case PARQUET, FOOTER -> "badge-parquet";
            case CSV -> "badge-csv";
            case TEXT -> "badge-text";
        };
        String badgeText = switch (mode) {
            case PARQUET -> "PARQUET";
            case FOOTER -> I18n.t("PARQUET · SOLO FOOTER");
            case CSV -> "CSV";
            case TEXT -> I18n.t("TEXTO");
        };
        HBox titleRow = Fx.row(8, Fx.badge(badgeText, badgeCls), Fx.label(entry.name(), "mono", "bold"));
        subtitle.setText(subtitleText(-1, -1));
        VBox text = new VBox(3, titleRow, subtitle);
        HBox.setHgrow(text, Priority.ALWAYS);
        HBox h = new HBox(16, back, text);
        h.setAlignment(Pos.CENTER_LEFT);
        h.setPadding(new Insets(12, 20, 12, 20));
        h.setStyle("-fx-border-color: transparent transparent -c-border transparent;");
        if (mode == Mode.PARQUET || mode == Mode.CSV) {
            Button export = Fx.button(I18n.t("Exportar a CSV"));
            export.setGraphic(Icons.stroke(Icons.DOWNLOAD, 14, Color.web("#1B1F24")));
            export.setOnAction(e -> exportView());
            h.getChildren().add(export);
        }
        return h;
    }

    private String subtitleText(int cols, long rows) {
        String parent = entry.key().contains("/") ? entry.key().substring(0, entry.key().lastIndexOf('/') + 1) : "";
        StringBuilder sb = new StringBuilder(bucket).append('/').append(parent).append(" · ").append(Fx.bytes(entry.size()));
        if (rows >= 0) {
            sb.append(" · ").append(Fx.num(rows)).append(I18n.t(" filas"));
        }
        if (cols >= 0) {
            sb.append(" · ").append(cols).append(I18n.t(" columnas"));
        }
        sb.append(mode == Mode.FOOTER ? I18n.t(" · solo se leyó el footer, los datos no se descargaron") : I18n.t(" · copia local en temp/ (se borra al cerrar)"));
        return sb.toString();
    }

    private Node footer() {
        String left = mode == Mode.FOOTER
                ? I18n.t("Metadata leída con 2 peticiones de rango (sin descargar el archivo)")
                : (downloadMs > 0 ? I18n.t("Descargado en ") + String.format(Fx.locale(), "%.1f", downloadMs / 1000.0) + " s · " : I18n.t("Copia de esta sesión · "))
                + "temp/" + TempManager.displayName(file);
        HBox f = Fx.row(16, new Label(left), Fx.spacer(), new Label(I18n.t("Solo lectura · los cambios nunca se escriben en el bucket")));
        f.getStyleClass().add("statusbar");
        f.setPadding(new Insets(0, 20, 0, 20));
        return f;
    }

    private Node tabs() {
        TabPane tp = new TabPane();
        tp.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        if (mode != Mode.FOOTER) {
            tp.getTabs().add(new Tab(I18n.t("Datos"), dataTab()));
        }
        tp.getTabs().add(new Tab(I18n.t("Esquema"), schemaTab()));
        if (mode == Mode.PARQUET || mode == Mode.FOOTER) {
            tp.getTabs().add(new Tab("Metadata", metaTab()));
        }
        if (mode != Mode.FOOTER) {
            tp.getTabs().add(new Tab("SQL", sqlTab()));
        }
        return tp;
    }

    // ------------------------------------------------------------ Datos

    private Node dataTab() {
        TextField filterField = new TextField();
        filterField.getStyleClass().add("mono");
        filterField.setPromptText(I18n.t("Filtro SQL, ej. tienda = 'T-014' AND monto > 100   (Enter para aplicar)"));
        filterField.setOnAction(e -> {
            filter = filterField.getText().trim();
            offset = 0;
            loadData(true);
        });
        HBox.setHgrow(filterField, Priority.ALWAYS);
        HBox fbox = Fx.row(8, Icons.stroke(Icons.FILTER, 14, Color.web("#59636E")), filterField);
        fbox.getStyleClass().add("search-box");
        fbox.setPrefWidth(460);
        prevBtn.setOnAction(e -> {
            offset = Math.max(0, offset - PAGE);
            loadData(false);
        });
        nextBtn.setOnAction(e -> {
            offset += PAGE;
            loadData(false);
        });
        HBox bar = Fx.row(10, fbox, matchLabel, Fx.spacer(), rangeLabel, prevBtn, nextBtn);
        bar.setPadding(new Insets(10, 20, 10, 20));
        bar.setStyle("-fx-background-color: -c-surface-2; -fx-border-color: transparent transparent -c-soft transparent;");

        dataTable.getStyleClass().add("data-table");
        dataTable.setPlaceholder(Fx.label(I18n.t("Cargando…"), "muted"));
        dataTable.setSortPolicy(t -> {
            if (applyingSort) {
                return true;
            }
            TableColumn<List<String>, ?> c = t.getSortOrder().isEmpty() ? null : t.getSortOrder().get(0);
            String col = c == null ? null : (String) c.getUserData();
            boolean desc = c != null && c.getSortType() == TableColumn.SortType.DESCENDING;
            if (!java.util.Objects.equals(col, orderCol) || desc != orderDesc) {
                orderCol = col;
                orderDesc = desc;
                offset = 0;
                loadData(false);
            }
            return true;
        });
        VBox.setVgrow(dataTable, Priority.ALWAYS);
        loadData(true);
        return new VBox(bar, dataTable);
    }

    private void loadData(boolean recount) {
        prevBtn.setDisable(true);
        nextBtn.setDisable(true);
        String f = filter;
        Fx.run(() -> {
            long count = recount || matching < 0 ? engine.count(f) : matching;
            return new Object[]{count, engine.page(f, orderCol, orderDesc, PAGE, offset)};
        }, res -> {
            matching = (long) res[0];
            PreviewEngine.ResultPage page = (PreviewEngine.ResultPage) res[1];
            if (dataTable.getColumns().isEmpty()) {
                dataTable.getColumns().setAll(buildColumns(page.columns(), true));
            }
            dataTable.getItems().setAll(page.rows());
            dataTable.setPlaceholder(Fx.label(f.isEmpty() ? I18n.t("El archivo no tiene filas") : I18n.t("Ninguna fila cumple el filtro"), "muted"));
            String order = orderCol == null ? "" : I18n.t(" · ordenado por ") + orderCol + (orderDesc ? " ▼" : " ▲");
            matchLabel.setText(f.isEmpty() ? Fx.num(matching) + I18n.t(" filas") + order : Fx.num(matching) + I18n.t(" filas coinciden") + order);
            if (f.isEmpty()) {
                subtitle.setText(subtitleText(page.columns().size(), matching));
            }
            long to = Math.min(offset + page.rows().size(), matching);
            rangeLabel.setText(matching == 0 ? "" : I18n.t("Mostrando ") + Fx.num(offset + 1) + "–" + Fx.num(to));
            prevBtn.setDisable(offset == 0);
            nextBtn.setDisable(to >= matching);
        }, err -> {
            dataTable.getItems().clear();
            dataTable.setPlaceholder(Fx.label("Error: " + Fx.message(err), "danger-text"));
            matchLabel.setText("");
            prevBtn.setDisable(offset == 0);
        });
    }

    private List<TableColumn<List<String>, String>> buildColumns(List<PreviewEngine.Column> cols, boolean sortable) {
        List<TableColumn<List<String>, String>> out = new java.util.ArrayList<>();
        TableColumn<List<String>, String> idx = new TableColumn<>("#");
        idx.setSortable(false);
        idx.setPrefWidth(56);
        idx.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                setText(empty || getTableRow() == null ? null : Fx.num((sortable ? offset : 0) + getIndex() + 1));
                if (!getStyleClass().contains("null-cell")) {
                    getStyleClass().addAll("null-cell", "num-cell");
                }
            }
        });
        out.add(idx);
        for (int i = 0; i < cols.size(); i++) {
            PreviewEngine.Column col = cols.get(i);
            int ix = i;
            TableColumn<List<String>, String> c = new TableColumn<>();
            VBox head = new VBox(2, Fx.label(col.name(), "col-name"), Fx.label(col.type(), "col-type"));
            c.setGraphic(head);
            c.setUserData(col.name());
            c.setSortable(sortable);
            int chars = Math.max(col.name().length(), col.type().length());
            if (col.type().startsWith("timestamp")) {
                chars = Math.max(chars, 26);
            }
            c.setPrefWidth(Math.max(100, Math.min(280, chars * 8.5 + 28)));
            c.setCellValueFactory(x -> new ReadOnlyStringWrapper(ix < x.getValue().size() ? x.getValue().get(ix) : null));
            boolean numeric = isNumeric(col.type());
            c.setCellFactory(x -> new TableCell<>() {
                @Override
                protected void updateItem(String v, boolean empty) {
                    super.updateItem(v, empty);
                    getStyleClass().remove("null-cell");
                    if (numeric && !getStyleClass().contains("num-cell")) {
                        getStyleClass().add("num-cell");
                    }
                    if (empty) {
                        setText(null);
                        return;
                    }
                    if (v == null) {
                        setText("null");
                        getStyleClass().add("null-cell");
                    } else {
                        setText(v);
                    }
                }
            });
            out.add(c);
        }
        return out;
    }

    private static boolean isNumeric(String type) {
        String t = type.toLowerCase(Locale.ROOT);
        return t.contains("int") || t.startsWith("decimal") || t.equals("double") || t.equals("float") || t.equals("real")
                || t.equals("hugeint") || t.equals("numeric");
    }

    private void exportView() {
        if (engine == null) {
            return;
        }
        Path target = chooseCsv(entry.name().replaceAll("\\.(parquet|csv|txt)(\\.gz)?$", "") + (filter.isEmpty() ? "" : "_filtrado") + ".csv");
        if (target == null) {
            return;
        }
        String f = filter;
        Fx.run(() -> {
            engine.exportView(f, orderCol, orderDesc, target);
            return null;
        }, ok -> Fx.info(stage, I18n.t("Exportado"), I18n.t("Guardado en ") + target), err -> Fx.error(stage, I18n.t("No se pudo exportar"), err));
    }

    private Path chooseCsv(String suggested) {
        FileChooser fc = new FileChooser();
        fc.setTitle(I18n.t("Exportar a CSV"));
        fc.setInitialFileName(suggested);
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV", "*.csv"));
        File f = fc.showSaveDialog(stage);
        return f == null ? null : f.toPath();
    }

    // ------------------------------------------------------------ Esquema

    private Node schemaTab() {
        TableView<String[]> t = new TableView<>();
        t.setPlaceholder(Fx.label(I18n.t("Cargando…"), "muted"));
        boolean pq = mode == Mode.PARQUET || mode == Mode.FOOTER;
        if (pq) {
            t.getColumns().addAll(List.of(col("#", 50, r -> r[0]), col(I18n.t("Columna"), 220, r -> r[1]), col(I18n.t("Tipo físico"), 220, r -> r[2]),
                    col(I18n.t("Tipo lógico"), 240, r -> r[3]), col(I18n.t("Nulos"), 100, r -> r[4])));
        } else {
            t.getColumns().addAll(List.of(col("#", 50, r -> r[0]), col(I18n.t("Columna"), 260, r -> r[1]), col(I18n.t("Tipo inferido"), 240, r -> r[2])));
        }
        Fx.run(() -> {
            List<String[]> rows = new java.util.ArrayList<>();
            if (pq) {
                int i = 1;
                for (PreviewEngine.SchemaRow s : engine.parquetSchema()) {
                    rows.add(new String[]{String.valueOf(i++), s.name(), s.physical(), s.logical(), s.nullable()});
                }
            } else {
                int i = 1;
                for (PreviewEngine.Column c : engine.columns()) {
                    rows.add(new String[]{String.valueOf(i++), c.name(), c.type()});
                }
            }
            return rows;
        }, rows -> t.getItems().setAll(rows), err -> t.setPlaceholder(Fx.label("Error: " + Fx.message(err), "danger-text")));
        VBox v = new VBox(t);
        v.setPadding(new Insets(20));
        VBox.setVgrow(t, Priority.ALWAYS);
        return v;
    }

    private static TableColumn<String[], String> col(String name, double w, Function<String[], String> f) {
        TableColumn<String[], String> c = new TableColumn<>(name);
        c.setPrefWidth(w);
        c.setCellValueFactory(x -> new ReadOnlyStringWrapper(f.apply(x.getValue())));
        return c;
    }

    // ------------------------------------------------------------ Metadata

    private Node metaTab() {
        GridPane cards = new GridPane();
        cards.setHgap(12);
        TableView<String[]> stats = new TableView<>();
        stats.getColumns().addAll(List.of(col(I18n.t("Columna"), 200, r -> r[0]), col(I18n.t("Mín"), 220, r -> r[1]), col(I18n.t("Máx"), 220, r -> r[2]),
                col(I18n.t("Nulos"), 110, r -> r[3]), col(I18n.t("Codificación"), 220, r -> r[4])));
        stats.setPlaceholder(Fx.label(I18n.t("Cargando…"), "muted"));
        Label note = Fx.label(I18n.t("Leído solo del footer del archivo. Funciona también con parquets de más de ") + ctx.settings().maxPreviewMb
                + I18n.t(" MB porque no requiere descargarlos completos."), "muted", "small");
        note.setWrapText(true);
        Fx.run(() -> new Object[]{engine.fileMeta(), engine.stats()}, res -> {
            PreviewEngine.FileMeta m = (PreviewEngine.FileMeta) res[0];
            @SuppressWarnings("unchecked")
            List<PreviewEngine.ColumnStats> st = (List<PreviewEngine.ColumnStats>) res[1];
            String[][] items = {
                    {I18n.t("Filas"), Fx.num(m.rows())}, {"Row groups", Fx.num(m.rowGroups())}, {I18n.t("Compresión"), nz(m.compression())},
                    {I18n.t("Formato"), "Parquet v" + nz(m.formatVersion())}, {I18n.t("Creado por"), shortCreatedBy(m.createdBy())}};
            for (int i = 0; i < items.length; i++) {
                VBox c = new VBox(4, Fx.label(items[i][0], "muted", "small"), Fx.label(items[i][1], i == 4 ? "mono" : "stat-value"));
                c.getStyleClass().add("card");
                c.setPrefWidth(200);
                ((Label) c.getChildren().get(1)).setWrapText(true);
                cards.add(c, i, 0);
            }
            if (mode == Mode.FOOTER) {
                subtitle.setText(subtitleText(-1, m.rows()));
            }
            stats.getItems().setAll(st.stream().map(s -> new String[]{s.name(), s.min(), s.max(), s.nulls(), s.encodings()}).toList());
        }, err -> stats.setPlaceholder(Fx.label("Error: " + Fx.message(err), "danger-text")));
        VBox.setVgrow(stats, Priority.ALWAYS);
        VBox v = new VBox(20, cards, note, stats);
        v.setPadding(new Insets(20));
        return v;
    }

    private static String nz(String s) {
        return s == null ? "—" : s;
    }

    private static String shortCreatedBy(String s) {
        if (s == null) {
            return "—";
        }
        int i = s.indexOf(" (build");
        return i > 0 ? s.substring(0, i) : s;
    }

    // ------------------------------------------------------------ SQL

    private Node sqlTab() {
        TextArea sql = new TextArea("SELECT *\nFROM " + (I18n.isEnglish() ? "file" : "archivo") + "\nLIMIT 100;");
        sql.getStyleClass().add("mono");
        sql.setPrefRowCount(5);
        TableView<List<String>> result = new TableView<>();
        result.getStyleClass().add("data-table");
        result.setPlaceholder(Fx.label(I18n.t("Escribe una consulta y pulsa Ejecutar (Ctrl+Enter)"), "muted"));
        Label info = Fx.label("Ctrl + Enter", "muted", "small");
        Button run = Fx.button(I18n.t("Ejecutar"), "btn-primary");
        run.setGraphic(Icons.filled(Icons.PLAY, 12, Color.WHITE, Color.WHITE));
        Button export = Fx.button(I18n.t("Exportar resultado a CSV"), "small-btn");
        export.setDisable(true);
        Runnable exec = () -> {
            String q = sql.getText();
            run.setDisable(true);
            info.setText(I18n.t("Ejecutando…"));
            Fx.run(() -> engine.sql(q, SQL_MAX_ROWS), page -> {
                run.setDisable(false);
                result.getColumns().setAll(buildColumns(page.columns(), false));
                result.getItems().setAll(page.rows());
                info.setText(Fx.num(page.rows().size()) + (page.rows().size() >= SQL_MAX_ROWS ? I18n.t("+ filas (mostrando las primeras ") + Fx.num(SQL_MAX_ROWS) + ")" : I18n.t(" filas"))
                        + " · " + page.elapsedMs() + " ms");
                export.setDisable(false);
            }, err -> {
                run.setDisable(false);
                info.setText("");
                result.getItems().clear();
                result.setPlaceholder(Fx.label(Fx.message(err), "danger-text"));
            });
        };
        run.setOnAction(e -> exec.run());
        sql.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER && e.isShortcutDown()) {
                exec.run();
                e.consume();
            }
        });
        export.setOnAction(e -> {
            Path target = chooseCsv("resultado.csv");
            if (target != null) {
                String q = sql.getText();
                Fx.run(() -> {
                    engine.exportSql(q, target);
                    return null;
                }, ok -> Fx.info(stage, I18n.t("Exportado"), I18n.t("Guardado en ") + target), err -> Fx.error(stage, I18n.t("No se pudo exportar"), err));
            }
        });
        Label hint = Fx.label(I18n.t("Consulta DuckDB sobre la copia local · la tabla se llama «archivo»"), "muted", "small");
        VBox top = new VBox(10, hint, sql, Fx.row(10, run, info, Fx.spacer(), export));
        top.setPadding(new Insets(16, 20, 16, 20));
        top.setStyle("-fx-background-color: -c-surface-2; -fx-border-color: transparent transparent -c-border transparent;");
        VBox.setVgrow(result, Priority.ALWAYS);
        return new VBox(top, result);
    }

    // ------------------------------------------------------------ Texto plano

    private Node textView() {
        TextArea ta = new TextArea(I18n.t("Cargando…"));
        ta.setEditable(false);
        ta.getStyleClass().add("mono");
        Label note = Fx.label("", "muted", "small");
        Fx.run(() -> {
            byte[] bytes = CsvSniffer.head(file, TEXT_MAX_BYTES + 1);
            boolean truncated = bytes.length > TEXT_MAX_BYTES;
            byte[] shown = truncated ? java.util.Arrays.copyOf(bytes, TEXT_MAX_BYTES) : bytes;
            String enc = CsvSniffer.sniff(file, 1).detected().encoding();
            return new Object[]{new String(shown, Charset.forName(enc)), truncated, enc};
        }, res -> {
            ta.setText((String) res[0]);
            note.setText(I18n.t("Codificación ") + res[2] + ((boolean) res[1] ? I18n.t(" · se muestran los primeros 5 MB") : ""));
            subtitle.setText(subtitleText(-1, -1));
        }, err -> ta.setText(I18n.t("No se pudo leer: ") + Fx.message(err)));
        VBox.setVgrow(ta, Priority.ALWAYS);
        VBox v = new VBox(8, note, ta);
        v.setPadding(new Insets(16, 20, 16, 20));
        return v;
    }

    /** Estados de carga/error centrados. */
    private static final class MainCenter {
        static Node loading() {
            return message(I18n.t("Abriendo con DuckDB…"));
        }

        static Node message(String text) {
            Label l = Fx.label(text, "muted");
            l.setWrapText(true);
            l.setMaxWidth(560);
            VBox v = new VBox(l);
            v.setAlignment(Pos.CENTER);
            ScrollPane sp = new ScrollPane(v);
            sp.setFitToWidth(true);
            sp.setFitToHeight(true);
            return sp;
        }
    }
}
