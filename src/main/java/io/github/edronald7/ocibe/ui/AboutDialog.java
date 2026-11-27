package io.github.edronald7.ocibe.ui;

import javafx.application.HostServices;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** "Acerca de": versión, autor, soporte, código fuente y licencia. */
final class AboutDialog extends Modal {

    static final String SUPPORT_EMAIL = "edronald7@gmail.com";
    static final String REPO_URL = "https://github.com/edronald7/oci-bucket-explorer";

    AboutDialog(AppContext ctx, Window owner) {
        super(owner, "Acerca de OCI Bucket Explorer", 560, 600);
        VBox head = new VBox(10, Brand.logo(64), Fx.label("Versión " + version(), "muted", "small"));
        head.setAlignment(Pos.CENTER_LEFT);
        head.getStyleClass().add("dialog-head");
        head(head);

        Label desc = Fx.label("Explorador de escritorio para buckets de OCI Object Storage pensado para datalakes: "
                + "navegación por nivel, operaciones del lado del servidor y vista previa de parquet y CSV.");
        desc.setWrapText(true);

        HostServices host = ctx.hostServices();
        Hyperlink mail = link(SUPPORT_EMAIL, () -> open(host, mailto(), SUPPORT_EMAIL));
        Hyperlink repo = link(REPO_URL.replace("https://", ""), () -> open(host, REPO_URL, REPO_URL));
        Hyperlink issues = link("Reportar un problema (GitHub Issues)", () -> open(host, REPO_URL + "/issues", REPO_URL + "/issues"));

        GridPane g = new GridPane();
        g.setHgap(16);
        g.setVgap(10);
        g.addRow(0, Fx.label("Autor", "muted", "small"), Fx.label("edronald7"));
        g.addRow(1, Fx.label("Soporte", "muted", "small"), mail);
        g.addRow(2, Fx.label("Código fuente", "muted", "small"), repo);
        g.addRow(3, Fx.label("Problemas", "muted", "small"), issues);
        g.addRow(4, Fx.label("Licencia", "muted", "small"), Fx.label("MIT · software libre, se distribuye sin garantía"));

        Label support = Fx.label("Para pedir soporte escribe a " + SUPPORT_EMAIL + ". El botón «Escribir a soporte» abre tu correo "
                + "con la versión de la app, Java y el sistema operativo ya incluidos (no se envían credenciales ni datos de OCI).", "small");
        support.setWrapText(true);
        Label trademark = Fx.label("Proyecto independiente: no está afiliado ni respaldado por Oracle. "
                + "Oracle y OCI son marcas de Oracle Corporation.", "muted", "small");
        trademark.setWrapText(true);

        body.getChildren().addAll(desc, g, Fx.note(support.getText(), "info"), trademark);

        Button copy = Fx.button("Copiar información técnica");
        copy.setOnAction(e -> {
            Fx.copy(diagnostics());
            copy.setText("Copiado");
        });
        Button write = Fx.button("Escribir a soporte", "btn-primary");
        write.setOnAction(e -> open(host, mailto(), SUPPORT_EMAIL));
        Button close = Fx.button("Cerrar");
        close.setOnAction(e -> close());
        footer.getChildren().addAll(copy, Fx.spacer(), close, write);
    }

    private static Hyperlink link(String text, Runnable action) {
        Hyperlink h = new Hyperlink(text);
        h.setMnemonicParsing(false);
        h.getStyleClass().add("link");
        h.setOnAction(e -> action.run());
        return h;
    }

    /** Abre el enlace con el navegador o el cliente de correo; si no hay, lo copia al portapapeles. */
    private void open(HostServices host, String uri, String fallbackCopy) {
        if (host != null) {
            host.showDocument(uri);
        } else {
            Fx.copy(fallbackCopy);
            Fx.info(stage, "Copiado al portapapeles", fallbackCopy);
        }
    }

    static String version() {
        String v = AboutDialog.class.getPackage().getImplementationVersion();
        return v == null ? "desarrollo" : v;
    }

    static String diagnostics() {
        return "OCI Bucket Explorer " + version()
                + "\nJava " + System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")"
                + "\nJavaFX " + System.getProperty("javafx.runtime.version", "?")
                + "\nSO " + System.getProperty("os.name") + " " + System.getProperty("os.version") + " " + System.getProperty("os.arch")
                + "\nTema " + Theme.mode().label() + (Theme.isDark() ? " (oscuro)" : " (claro)");
    }

    private static String mailto() {
        String subject = "OCI Bucket Explorer " + version() + " · Soporte";
        String body = "Hola,\n\n[Describe el problema y los pasos para reproducirlo]\n\n---\n" + diagnostics() + "\n";
        return "mailto:" + SUPPORT_EMAIL + "?subject=" + enc(subject) + "&body=" + enc(body);
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
