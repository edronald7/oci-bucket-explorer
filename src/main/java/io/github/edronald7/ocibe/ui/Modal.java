package io.github.edronald7.ocibe.ui;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

/** Ventana modal con la estructura común de los diálogos: cabecera, cuerpo y pie. */
public class Modal {

    protected final Stage stage = new Stage();
    protected final BorderPane root = new BorderPane();
    protected final VBox body = new VBox(16);
    protected final HBox footer = new HBox(10);

    public Modal(Window owner, String title, double width, double height) {
        stage.initOwner(owner);
        stage.initModality(Modality.WINDOW_MODAL);
        stage.setTitle(title);
        body.getStyleClass().add("dialog-body");
        footer.getStyleClass().add("dialog-footer");
        footer.setAlignment(Pos.CENTER_LEFT);
        ScrollPane sp = new ScrollPane(body);
        sp.setFitToWidth(true);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        sp.getStyleClass().add("dialog-body");
        sp.setStyle("-fx-padding: 0;");
        root.setCenter(sp);
        root.setBottom(footer);
        root.setStyle("-fx-background-color: -c-surface;");
        Scene scene = new Scene(root, width, height);
        Fx.style(root);
        scene.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ESCAPE) {
                stage.close();
            }
        });
        stage.setScene(scene);
    }

    protected void head(String title, String subtitle) {
        VBox h = new VBox(4);
        h.getStyleClass().add("dialog-head");
        Label t = Fx.label(title, "h2");
        t.setWrapText(true);
        h.getChildren().add(t);
        if (subtitle != null) {
            Label s = Fx.label(subtitle, "mono", "muted");
            s.setWrapText(true);
            h.getChildren().add(s);
        }
        root.setTop(h);
    }

    protected void head(Node node) {
        root.setTop(node);
    }

    public void showAndWait() {
        stage.showAndWait();
    }

    public void show() {
        stage.show();
    }

    public void close() {
        stage.close();
    }

    public Stage stage() {
        return stage;
    }
}
