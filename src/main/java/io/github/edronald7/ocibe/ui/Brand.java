package io.github.edronald7.ocibe.ui;

import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Recursos de marca de assets/ (ver assets/README.md): iconos de ventana, logo y splash.
 * Hasta 48 px se usan los icons/small-* (sin texto, más legibles); a partir de ahí icons/app-*.
 */
public final class Brand {

    private static final String BASE = "/io/github/edronald7/ocibe/assets/";
    private static final Map<String, Image> CACHE = new ConcurrentHashMap<>();
    private static List<Image> windowIcons;

    private Brand() {
    }

    public static Image image(String path) {
        return CACHE.computeIfAbsent(path, p -> {
            InputStream in = Brand.class.getResourceAsStream(BASE + p);
            return in == null ? null : new Image(in);
        });
    }

    /** Iconos de ventana en varios tamaños: el sistema operativo elige el más adecuado. */
    public static List<Image> windowIcons() {
        if (windowIcons == null) {
            windowIcons = java.util.stream.Stream.of(
                            "icons/small-16.png", "icons/small-24.png", "icons/small-32.png", "icons/small-48.png",
                            "icons/app-64.png", "icons/app-128.png", "icons/app-256.png", "icons/app-512.png")
                    .map(Brand::image).filter(java.util.Objects::nonNull).toList();
        }
        return windowIcons;
    }

    public static void applyIcons(Stage stage) {
        if (stage.getIcons().isEmpty()) {
            stage.getIcons().setAll(windowIcons());
        }
    }

    /** Icono de la app sin texto, para la cabecera (nítido en pantallas HiDPI). */
    public static ImageView mark(double size) {
        ImageView v = new ImageView(image(size <= 24 ? "icons/small-48.png" : "icons/small-96.png"));
        v.setFitWidth(size);
        v.setFitHeight(size);
        v.setSmooth(true);
        return v;
    }

    /** Logo horizontal; cambia solo entre la versión para fondo claro y la de fondo oscuro. */
    public static ImageView logo(double height) {
        ImageView v = new ImageView();
        v.setFitHeight(height);
        v.setPreserveRatio(true);
        v.setSmooth(true);
        Runnable pick = () -> v.setImage(image(Theme.isDark() ? "logos/horizontal-dark.png" : "logos/horizontal-light.png"));
        pick.run();
        Theme.darkProperty().addListener((o, a, b) -> pick.run());
        return v;
    }

    /** Ventana de presentación sin bordes, centrada (se cierra con close()). */
    public static Stage splash() {
        Image img = image("splash/splash.png");
        Stage s = new Stage(StageStyle.UNDECORATED);
        applyIcons(s);
        Rectangle2D screen = Screen.getPrimary().getVisualBounds();
        double w = Math.min(720, screen.getWidth() * 0.6);
        ImageView v = new ImageView(img);
        v.setFitWidth(w);
        v.setPreserveRatio(true);
        v.setSmooth(true);
        StackPane root = new StackPane(v);
        root.setStyle("-fx-background-color: #08283F;");
        Scene scene = new Scene(root, w, img == null ? w * 9 / 16 : w * img.getHeight() / img.getWidth(), Color.web("#08283F"));
        s.setScene(scene);
        s.setTitle("OCI Bucket Explorer");
        s.centerOnScreen();
        return s;
    }
}
