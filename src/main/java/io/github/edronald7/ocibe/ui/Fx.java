package io.github.edronald7.ocibe.ui;

import io.github.edronald7.ocibe.core.i18n.I18n;
import com.oracle.bmc.model.BmcException;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.stage.Window;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Utilidades de UI: trabajo en segundo plano, formatos y diálogos simples. */
public final class Fx {

    /** Locale del idioma de la interfaz (números con . o , según el idioma). */
    public static Locale locale() {
        return I18n.locale();
    }

    private static final ExecutorService IO = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "ocibe-io");
        t.setDaemon(true);
        return t;
    });

    private static DateTimeFormatter dateFormat() {
        return DateTimeFormatter.ofPattern(I18n.isEnglish() ? "yyyy-MM-dd HH:mm" : "dd/MM/yyyy HH:mm").withZone(ZoneId.systemDefault());
    }

    private Fx() {
    }

    public static ExecutorService io() {
        return IO;
    }

    /** Ejecuta {@code work} fuera del hilo de JavaFX y entrega el resultado en él. */
    public static <T> Task<T> run(Callable<T> work, Consumer<T> ok, Consumer<Throwable> err) {
        Task<T> task = new Task<>() {
            @Override
            protected T call() throws Exception {
                return work.call();
            }
        };
        task.setOnSucceeded(e -> {
            if (ok != null) {
                ok.accept(task.getValue());
            }
        });
        task.setOnFailed(e -> {
            if (err != null) {
                err.accept(task.getException());
            }
        });
        IO.execute(task);
        return task;
    }

    public static void later(Runnable r) {
        if (Platform.isFxApplicationThread()) {
            r.run();
        } else {
            Platform.runLater(r);
        }
    }

    // ------------------------------------------------------------ formatos

    public static String num(long n) {
        return NumberFormat.getIntegerInstance(locale()).format(n);
    }

    public static String bytes(long b) {
        if (b < 0) {
            return "—";
        }
        if (b < 1024) {
            return b + " B";
        }
        String[] units = {"KB", "MB", "GB", "TB", "PB"};
        double v = b;
        int i = -1;
        do {
            v /= 1024;
            i++;
        } while (v >= 1024 && i < units.length - 1);
        DecimalFormat f = new DecimalFormat(v >= 100 ? "0" : "0.0", DecimalFormatSymbols.getInstance(locale()));
        return f.format(v) + " " + units[i];
    }

    public static String date(Instant i) {
        return i == null ? "—" : dateFormat().format(i);
    }

    public static String message(Throwable t) {
        Throwable c = t;
        while (c.getCause() != null && !(c instanceof BmcException)) {
            c = c.getCause();
        }
        if (c instanceof BmcException b) {
            String hint = switch (b.getStatusCode()) {
                case 401 -> I18n.t(" · OCI no reconoce la combinación usuario + tenancy + clave del perfil.");
                case 404 -> "NamespaceNotFound".equals(b.getServiceCode())
                        ? I18n.t(" · OCI responde así cuando no tienes permiso sobre los buckets de ese compartment.")
                        : I18n.t(" · No existe o no tienes permisos para verlo.");
                case 409 -> I18n.t(" · Conflicto: el recurso ya existe o está cambiando.");
                case 412 -> I18n.t(" · El objeto ya existe en el destino.");
                case 429 -> I18n.t(" · Demasiadas peticiones, inténtalo en unos segundos.");
                default -> "";
            };
            // El mensaje del SDK incluye request id, endpoint y consejos genéricos: nos quedamos con la primera frase.
            String m = b.getMessage() == null ? "" : b.getMessage();
            int cut = m.indexOf(" (opc-request-id");
            if (cut < 0) {
                cut = m.indexOf('\n');
            }
            if (cut > 0) {
                m = m.substring(0, cut);
            }
            m = m.replaceFirst("^Error returned by ", "");
            if (m.length() > 220) {
                m = m.substring(0, 220) + "…";
            }
            return b.getServiceCode() + " (" + b.getStatusCode() + ")" + (m.isBlank() ? "" : ": " + m) + hint;
        }
        return c.getMessage() == null ? c.getClass().getSimpleName() : c.getMessage();
    }

    // ------------------------------------------------------------ diálogos

    public static void error(Window owner, String header, Throwable t) {
        Alert a = new Alert(Alert.AlertType.ERROR);
        a.initOwner(owner);
        a.setTitle("Error");
        a.setHeaderText(header);
        TextArea ta = new TextArea(message(t));
        ta.setEditable(false);
        ta.setWrapText(true);
        ta.setPrefRowCount(4);
        a.getDialogPane().setContent(ta);
        style(a.getDialogPane());
        a.showAndWait();
    }

    public static void info(Window owner, String header, String text) {
        Alert a = new Alert(Alert.AlertType.INFORMATION, text, ButtonType.OK);
        a.initOwner(owner);
        a.setHeaderText(header);
        style(a.getDialogPane());
        a.showAndWait();
    }

    /** Hoja de estilos + tema actual + iconos de la app en la ventana que contenga este nodo raíz. */
    public static void style(javafx.scene.Parent p) {
        p.getStylesheets().add(Fx.class.getResource("/io/github/edronald7/ocibe/app.css").toExternalForm());
        Theme.apply(p);
        Runnable icons = () -> {
            if (p.getScene() != null && p.getScene().getWindow() instanceof javafx.stage.Stage st) {
                Brand.applyIcons(st);
            }
        };
        p.sceneProperty().addListener((o, a, sc) -> {
            if (sc != null) {
                sc.windowProperty().addListener((o2, a2, w) -> icons.run());
            }
            icons.run();
        });
        if (p.getScene() != null) {
            p.getScene().windowProperty().addListener((o2, a2, w) -> icons.run());
        }
        icons.run();
    }

    public static void copy(String text) {
        ClipboardContent c = new ClipboardContent();
        c.putString(text);
        Clipboard.getSystemClipboard().setContent(c);
    }

    // ------------------------------------------------------------ piezas

    public static Region spacer() {
        Region r = new Region();
        HBox.setHgrow(r, Priority.ALWAYS);
        return r;
    }

    public static Label label(String text, String... classes) {
        Label l = new Label(text);
        l.getStyleClass().addAll(classes);
        return l;
    }

    public static Button button(String text, String... classes) {
        Button b = new Button(text);
        b.setMnemonicParsing(false);
        b.getStyleClass().addAll(classes);
        return b;
    }

    public static Label badge(String text, String cls) {
        Label l = label(text, "badge", cls);
        l.setMinWidth(Region.USE_PREF_SIZE);
        return l;
    }

    public static HBox row(double spacing, javafx.scene.Node... nodes) {
        HBox h = new HBox(spacing, nodes);
        h.setAlignment(Pos.CENTER_LEFT);
        return h;
    }

    /** Caja de aviso coloreada: info, warn, danger, ok. */
    public static Label note(String text, String kind) {
        Label l = label(text, "note", "note-" + kind);
        l.setWrapText(true);
        l.setMaxWidth(Double.MAX_VALUE);
        l.setMinHeight(Region.USE_PREF_SIZE);
        return l;
    }
}
