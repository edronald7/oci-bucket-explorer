package io.github.edronald7.ocibe.ui;

import io.github.edronald7.ocibe.core.settings.SettingsStore;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Labeled;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.stage.Stage;
import javafx.stage.Window;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Herramienta de desarrollo (no es un test automático): abre la UI, ejecuta un guion de clics y guarda capturas.
 * Uso: SnapshotRunner <dirSalida> <settings.json> <wizard|main|viewer|csv|tasks|exit> [pasos...]
 * Pasos: "wait:ms", "shot:nombre", "click:texto" (botón cuyo texto empieza así), "tab:texto", "exit".
 * Los modos viewer/csv/tasks/exit usan datos locales generados (no llaman a OCI).
 */
public final class SnapshotRunner {

    public static void main(String[] args) throws InterruptedException {
        File out = new File(args[0]);
        out.mkdirs();
        SettingsStore store = new SettingsStore(Path.of(args[1]));
        String mode = args[2];
        List<String> steps = new ArrayList<>(List.of(args).subList(3, args.length));
        Platform.startup(() -> {
            AppContext ctx = new AppContext(store, store.load());
            io.github.edronald7.ocibe.core.i18n.I18n.init(ctx.settings().language);
            Theme.init(ctx.settings().theme);
            runSteps(out, steps, 0);
            try {
                switch (mode) {
                    case "wizard" -> new SetupWizard(ctx, null, false).showAndWait();
                    case "main" -> new MainWindow(ctx, new Stage()).show();
                    default -> LocalDemos.open(mode, ctx, out.toPath());
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
        // Mantener viva la JVM sin bloquear el hilo principal (en macOS es el hilo de AppKit). El guion termina con "exit".
        Thread keepAlive = new Thread(() -> {
            try {
                Thread.sleep(Long.MAX_VALUE);
            } catch (InterruptedException ignored) {
                // fin
            }
        });
        keepAlive.setDaemon(false);
        keepAlive.start();
    }

    /** Pasos en un hilo propio: las Timeline de JavaFX se detienen en macOS si la ventana está tapada. */
    private static void runSteps(File out, List<String> steps, int ignored) {
        Thread t = new Thread(() -> {
            for (String s : steps) {
                try {
                    Thread.sleep(s.startsWith("wait:") ? Long.parseLong(s.substring(5)) : 300);
                    java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
                    Platform.runLater(() -> {
                        try {
                            if (s.startsWith("shot:")) {
                                shot(out, s.substring(5));
                            } else if (s.startsWith("click:")) {
                                click(s.substring(6));
                            } else if (s.startsWith("clickcss:")) {
                                // clickcss:.selector:índice → dispara el n-ésimo botón que coincide (ventana principal)
                                String[] parts = s.substring(9).split(":");
                                List<javafx.scene.Node> found = new ArrayList<>();
                                for (Window w : new ArrayList<>(Window.getWindows())) {
                                    if (w.getScene() != null) {
                                        found.addAll(w.getScene().getRoot().lookupAll(parts[0]));
                                    }
                                }
                                int idx = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
                                if (idx < found.size() && found.get(idx) instanceof Button b) {
                                    b.fire();
                                    System.out.println("clickcss " + s);
                                } else {
                                    System.out.println("NO ENCONTRADO css: " + s + " (" + found.size() + ")");
                                }
                            } else if (s.startsWith("uri:") || s.startsWith("treefilter:") || s.startsWith("listfilter:")) {
                                // escribe en la barra de ruta o en un filtro y lo aplica (Enter)
                                String sel = s.startsWith("uri:") ? ".path-box .text-field"
                                        : s.startsWith("treefilter:") ? ".sidebar .filter-row-field" : ".filter-row-bar .filter-row-field";
                                String text = s.substring(s.indexOf(':') + 1);
                                for (Window w : new ArrayList<>(Window.getWindows())) {
                                    if (w.getScene() != null && w.getScene().getRoot().lookup(sel) instanceof javafx.scene.control.TextField tf) {
                                        tf.setText(text);
                                        tf.fireEvent(new javafx.event.ActionEvent());
                                        System.out.println("texto " + sel + " = " + text);
                                    }
                                }
                            } else if (s.equals("scroll:bottom")) {
                                for (Window w : new ArrayList<>(Window.getWindows())) {
                                    if (w.getScene() != null) {
                                        w.getScene().getRoot().lookupAll(".scroll-pane").forEach(n -> ((javafx.scene.control.ScrollPane) n).setVvalue(1));
                                    }
                                }
                            } else if (s.startsWith("theme:")) {
                                Theme.setMode(Theme.Mode.parse(s.substring(6)));
                                System.out.println("theme " + s.substring(6) + " dark=" + Theme.isDark());
                            } else if (s.startsWith("tab:")) {
                                selectTab(s.substring(4));
                            } else if (s.equals("exit")) {
                                System.out.flush();
                                Runtime.getRuntime().halt(0);
                            }
                        } catch (Exception ex) {
                            ex.printStackTrace();
                        } finally {
                            done.countDown();
                        }
                    });
                    done.await();
                    System.out.flush();
                } catch (InterruptedException e) {
                    return;
                }
            }
        }, "snapshot-steps");
        t.setDaemon(true);
        t.start();
    }

    private static void shot(File out, String name) throws Exception {
        List<Window> windows = new ArrayList<>(Window.getWindows());
        for (int w = 0; w < windows.size(); w++) {
            Window win = windows.get(w);
            if (win.getScene() == null || !win.isShowing()) {
                continue;
            }
            WritableImage img = win.getScene().snapshot(null);
            File f = new File(out, name + (windows.size() > 1 ? "-" + w : "") + ".png");
            ImageIO.write(toBuffered(img), "png", f);
            System.out.println("shot " + f + " " + (win instanceof Stage st ? st.getTitle() : ""));
        }
    }

    private static void click(String text) {
        // la ventana más reciente primero (diálogos encima)
        List<Window> windows = new ArrayList<>(Window.getWindows());
        for (int w = windows.size() - 1; w >= 0; w--) {
            Window win = windows.get(w);
            if (win.getScene() != null && win.isShowing() && clickIn(win.getScene().getRoot(), text)) {
                System.out.println("click " + text);
                return;
            }
        }
        System.out.println("NO ENCONTRADO: " + text);
    }

    private static void selectTab(String text) {
        for (Window win : new ArrayList<>(Window.getWindows())) {
            if (win.getScene() != null && selectTabIn(win.getScene().getRoot(), text)) {
                System.out.println("tab " + text);
                return;
            }
        }
        System.out.println("NO ENCONTRADO tab: " + text);
    }

    private static boolean selectTabIn(Node n, String text) {
        if (n instanceof javafx.scene.control.TabPane tp) {
            for (javafx.scene.control.Tab t : tp.getTabs()) {
                if (t.getText().startsWith(text)) {
                    tp.getSelectionModel().select(t);
                    return true;
                }
            }
        }
        if (n instanceof Parent p) {
            for (Node c : p.getChildrenUnmodifiable()) {
                if (selectTabIn(c, text)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean clickIn(Node n, String text) {
        if (n instanceof Button b && !b.isDisabled() && b.isVisible() && matches(b, text)) {
            b.fire();
            return true;
        }
        if (n instanceof Parent p) {
            for (Node c : p.getChildrenUnmodifiable()) {
                if (clickIn(c, text)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean matches(Button b, String text) {
        if (b.getText() != null && b.getText().startsWith(text)) {
            return true;
        }
        if (b.getGraphic() instanceof Parent p) {
            return containsLabel(p, text);
        }
        return text.equals(b.getAccessibleText());
    }

    private static boolean containsLabel(Parent p, String text) {
        for (Node c : p.getChildrenUnmodifiable()) {
            if (c instanceof Labeled l && l.getText() != null && l.getText().startsWith(text)) {
                return true;
            }
            if (c instanceof Parent pp && containsLabel(pp, text)) {
                return true;
            }
        }
        return false;
    }

    private static BufferedImage toBuffered(WritableImage img) {
        int w = (int) img.getWidth();
        int h = (int) img.getHeight();
        BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        PixelReader r = img.getPixelReader();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                bi.setRGB(x, y, r.getArgb(x, y));
            }
        }
        return bi;
    }
}
