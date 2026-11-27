package io.github.edronald7.ocibe.ui;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.paint.Paint;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

/** Iconos de trazo (24×24) escalados al tamaño pedido. */
public final class Icons {

    public static final String FOLDER = "M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z";
    public static final String FILE = "M14 3H6a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V9z M14 3v6h6";
    public static final String BUCKET = "M4 5a8 3 0 1 0 16 0a8 3 0 1 0-16 0 M4 5v14c0 1.7 3.6 3 8 3s8-1.3 8-3V5 M4 12c0 1.7 3.6 3 8 3s8-1.3 8-3";
    public static final String DRIVE = "M5 6h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z M7 14h.01 M11 14h6";
    public static final String BACK = "M15 18l-6-6 6-6";
    public static final String FORWARD = "M9 18l6-6-6-6";
    public static final String UP = "M12 19V5 M5 12l7-7 7 7";
    public static final String REFRESH = "M21 12a9 9 0 1 1-3-6.7L21 8 M21 3v5h-5";
    public static final String SEARCH = "M4 11a7 7 0 1 0 14 0a7 7 0 1 0-14 0 M21 21l-4.3-4.3";
    public static final String GEAR = "M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6 M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z";
    public static final String POWER = "M12 2v10 M18.4 6.6a9 9 0 1 1-12.8 0";
    public static final String SPINNER = "M21 12a9 9 0 1 1-6.2-8.6";
    public static final String NEW_FOLDER = FOLDER + " M12 10v6 M9 13h6";
    public static final String UPLOAD = "M12 16V4 M6 10l6-6 6 6 M4 20h16";
    public static final String DOWNLOAD = "M12 4v12 M6 10l6 6 6-6 M4 20h16";
    public static final String COPY = "M11 9h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2h-8a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2z M5 15H4a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1h10a1 1 0 0 1 1 1v1";
    public static final String MOVE = "M5 12h14 M13 6l6 6-6 6";
    public static final String RENAME = "M12 20h9 M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4z";
    public static final String TRASH = "M3 6h18 M8 6V4h8v2 M6 6l1 14h10l1-14";
    public static final String EYE = "M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12z M9 12a3 3 0 1 0 6 0a3 3 0 1 0-6 0";
    public static final String LINK = "M10 13a5 5 0 0 0 7.5.5l3-3a5 5 0 0 0-7-7l-1.7 1.7 M14 11a5 5 0 0 0-7.5-.5l-3 3a5 5 0 0 0 7 7l1.7-1.7";
    public static final String STAR = "M12 3l2.8 5.7 6.2.9-4.5 4.4 1 6.2L12 17.3 6.5 20.2l1-6.2L3 9.6l6.2-.9z";
    public static final String PLUS = "M12 5v14 M5 12h14";
    public static final String CLOSE = "M6 6l12 12 M18 6L6 18";
    public static final String CHECK = "M5 12l5 5L20 7";
    public static final String WARN = "M12 3l10 18H2z M12 10v5 M12 18h.01";
    public static final String SHIELD = "M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z M9 12l2 2 4-4";
    public static final String PLAY = "M6 4l14 8-14 8z";
    public static final String INFO = "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18 M12 11v5 M12 8h.01";
    public static final String SUN = "M12 7a5 5 0 1 0 0 10a5 5 0 1 0 0-10 M12 1v2 M12 21v2 M4.2 4.2l1.4 1.4 M18.4 18.4l1.4 1.4 M1 12h2 M21 12h2 M4.2 19.8l1.4-1.4 M18.4 5.6l1.4-1.4";
    public static final String MOON = "M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8z";
    public static final String AUTO_THEME = "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18 M12 3v18 M12 7h4 M12 11h5 M12 15h4";
    public static final String FILTER = "M3 5h18l-7 8v6l-4 2v-8z";

    private Icons() {
    }

    public static Node stroke(String path, double size, Paint color) {
        return stroke(path, size, color, 2);
    }

    public static Node stroke(String path, double size, Paint color, double width) {
        SVGPath p = new SVGPath();
        p.setContent(path);
        p.setFill(Color.TRANSPARENT);
        p.setStroke(color);
        // Los colores neutros y de acento siguen al tema claro/oscuro vía CSS (la hoja de estilos manda sobre el setter).
        String cls = themeClass(color);
        if (cls != null) {
            p.getStyleClass().add(cls);
        }
        p.setStrokeWidth(width);
        p.setStrokeLineCap(StrokeLineCap.ROUND);
        p.setStrokeLineJoin(StrokeLineJoin.ROUND);
        return scaled(p, size);
    }

    public static Node filled(String path, double size, Paint fill, Paint stroke) {
        SVGPath p = new SVGPath();
        p.setContent(path);
        p.setFill(fill);
        p.setStroke(stroke);
        p.setStrokeWidth(1.5);
        p.setStrokeLineJoin(StrokeLineJoin.ROUND);
        return scaled(p, size);
    }

    public static Node folder(double size) {
        return filled(FOLDER, size, Color.web("#F3C969"), Color.web("#B07A0C"));
    }

    public static Node file(double size) {
        return stroke(FILE, size, Color.web("#59636E"), 1.8);
    }

    public static Node icon(String path) {
        return stroke(path, 16, Color.web("#4B545E"));
    }

    private static String themeClass(Paint color) {
        if (!(color instanceof Color c)) {
            return null;
        }
        String hex = String.format("#%02X%02X%02X", Math.round(c.getRed() * 255), Math.round(c.getGreen() * 255), Math.round(c.getBlue() * 255));
        return switch (hex) {
            case "#59636E", "#4B545E", "#8A939C" -> "icon-muted";
            case "#1B1F24" -> "icon-text";
            case "#1F5FD1", "#174AA6" -> "icon-accent";
            case "#B42318" -> "icon-danger";
            case "#1B3A6B" -> "icon-info";
            default -> null;
        };
    }

    private static Node scaled(SVGPath p, double size) {
        double s = size / 24.0;
        p.setScaleX(s);
        p.setScaleY(s);
        // Group fija el layout al tamaño visual escalado
        Group g = new Group(p);
        g.setAutoSizeChildren(false);
        javafx.scene.layout.StackPane box = new javafx.scene.layout.StackPane(g);
        box.setMinSize(size, size);
        box.setPrefSize(size, size);
        box.setMaxSize(size, size);
        box.setMouseTransparent(true);
        return box;
    }
}
