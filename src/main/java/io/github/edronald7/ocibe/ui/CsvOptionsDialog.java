package io.github.edronald7.ocibe.ui;

import io.github.edronald7.ocibe.core.i18n.I18n;
import io.github.edronald7.ocibe.core.oci.Entry;
import io.github.edronald7.ocibe.core.preview.CsvSniffer;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.List;

/** Opciones de lectura de CSV/texto con vista previa que se recalcula al instante. */
final class CsvOptionsDialog extends Modal {

    private final CsvSniffer.Sample sample;
    private CsvSniffer.CsvOptions opts;
    private CsvSniffer.CsvOptions result;
    private final GridPane preview = new GridPane();
    private final Label previewTitle = Fx.label("", "form-label");
    private final Label mismatch = Fx.label(I18n.t("Las filas tienen distinto número de columnas: probablemente no es el separador correcto."), "warn-text", "small");

    CsvOptionsDialog(Window owner, Entry entry, CsvSniffer.Sample sample) {
        super(owner, I18n.t("Abrir archivo de texto"), 680, 680);
        this.sample = sample;
        this.opts = sample.detected();
        head(I18n.t("Abrir archivo de texto"), entry.name() + " · " + Fx.bytes(entry.size()) + (entry.key().endsWith(".gz") ? " · gzip detectado" : ""));

        body.getChildren().add(Fx.note(I18n.t("✓ Detectado automáticamente a partir de las primeras líneas. Revisa la vista previa."), "ok"));

        ToggleGroup sepGroup = new ToggleGroup();
        HBox seps = new HBox(6);
        char detected = opts.delimiter();
        Object[][] defs = {{';', I18n.t("; punto y coma")}, {',', I18n.t(", coma")}, {'\t', "Tab"}, {'|', I18n.t("| barra")}, {CsvSniffer.NO_DELIMITER, I18n.t("Texto plano")}};
        for (Object[] d : defs) {
            char c = (char) d[0];
            String label = (String) d[1] + (c == detected ? I18n.t(" (detectado)") : "");
            ToggleButton t = new ToggleButton(label);
            t.getStyleClass().add("sep-toggle");
            t.setToggleGroup(sepGroup);
            t.setUserData(c);
            t.setSelected(c == detected);
            seps.getChildren().add(t);
        }
        sepGroup.selectedToggleProperty().addListener((o, a, b) -> {
            if (b == null) {
                a.setSelected(true);
                return;
            }
            opts = opts.withDelimiter((char) b.getUserData());
            render();
        });

        ComboBox<String> enc = new ComboBox<>();
        enc.getItems().addAll("UTF-8", "ISO-8859-1", "UTF-16");
        enc.setValue(opts.encoding());
        enc.setOnAction(e -> opts = opts.withEncoding(enc.getValue()));
        ComboBox<String> quote = new ComboBox<>();
        quote.getItems().addAll(I18n.t("\" (doble)"), I18n.t("' (simple)"), I18n.t("Ninguna"));
        quote.setValue(opts.quote() == '\'' ? I18n.t("' (simple)") : I18n.t("\" (doble)"));
        quote.setOnAction(e -> {
            opts = opts.withQuote(switch (quote.getValue().charAt(0)) {
                case '\'' -> '\'';
                case 'N' -> (char) 0;
                default -> '"';
            });
            render();
        });
        ComboBox<String> dec = new ComboBox<>();
        dec.getItems().addAll(I18n.t(". (punto)"), I18n.t(", (coma)"));
        dec.setValue(opts.decimal() == ',' ? I18n.t(", (coma)") : I18n.t(". (punto)"));
        dec.setOnAction(e -> opts = opts.withDecimal(dec.getValue().charAt(0)));
        for (ComboBox<String> c : List.of(enc, quote, dec)) {
            c.setMaxWidth(Double.MAX_VALUE);
        }
        GridPane g = new GridPane();
        g.setHgap(12);
        g.addRow(0, field(I18n.t("Codificación"), enc), field(I18n.t("Comillas"), quote), field("Decimal", dec));
        for (int i = 0; i < 3; i++) {
            javafx.scene.layout.ColumnConstraints cc = new javafx.scene.layout.ColumnConstraints();
            cc.setPercentWidth(33.3);
            g.getColumnConstraints().add(cc);
        }
        CheckBox header = new CheckBox(I18n.t("La primera fila es la cabecera"));
        header.setSelected(opts.header());
        header.selectedProperty().addListener((o, a, b) -> {
            opts = opts.withHeader(b);
            render();
        });

        preview.getStyleClass().add("list-box");
        ScrollPane sp = new ScrollPane(preview);
        sp.setPrefHeight(200);
        sp.setStyle("-fx-background-color: -c-surface; -fx-border-color: -c-border; -fx-border-radius: 8;");
        mismatch.setWrapText(true);

        body.getChildren().addAll(new VBox(8, Fx.label(I18n.t("Separador"), "form-label"), seps), g, header,
                new VBox(8, previewTitle, sp, mismatch));

        Button cancel = Fx.button(I18n.t("Cancelar"));
        cancel.setOnAction(e -> close());
        Button open = Fx.button(I18n.t("Abrir"), "btn-primary");
        open.setDefaultButton(true);
        open.setOnAction(e -> {
            result = opts;
            close();
        });
        footer.getChildren().addAll(Fx.label(I18n.t("Se lee la copia local en temp/ (gzip se descomprime al vuelo)"), "muted", "small"), Fx.spacer(), cancel, open);
        render();
    }

    private static VBox field(String label, javafx.scene.Node n) {
        return new VBox(6, Fx.label(label, "form-label"), n);
    }

    private void render() {
        preview.getChildren().clear();
        List<List<String>> rows = new ArrayList<>();
        for (String l : sample.lines()) {
            rows.add(CsvSniffer.split(l, opts.delimiter(), opts.quote() == 0 ? '\u0000' : opts.quote()));
        }
        int cols = rows.stream().mapToInt(List::size).max().orElse(0);
        boolean bad = opts.delimiter() != CsvSniffer.NO_DELIMITER
                && (cols <= 1 || rows.stream().anyMatch(r -> r.size() != rows.get(0).size()));
        mismatch.setVisible(bad);
        mismatch.setManaged(bad);
        previewTitle.setText(opts.plainText() ? I18n.t("Vista previa · texto plano") : I18n.t("Vista previa · ") + cols + I18n.t(" columnas"));
        for (int r = 0; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            for (int c = 0; c < cols; c++) {
                Label cell = Fx.label(c < row.size() ? row.get(c) : "", "mono");
                boolean head = r == 0 && opts.header() && !opts.plainText();
                cell.setStyle("-fx-padding: 6 10 6 10; -fx-border-color: transparent transparent -c-subtle transparent;"
                        + (head ? "-fx-font-weight: bold; -fx-background-color: -c-bg;" : ""));
                cell.setMaxWidth(Double.MAX_VALUE);
                preview.add(cell, c, r);
            }
        }
    }

    CsvSniffer.CsvOptions pick() {
        showAndWait();
        return result;
    }
}
