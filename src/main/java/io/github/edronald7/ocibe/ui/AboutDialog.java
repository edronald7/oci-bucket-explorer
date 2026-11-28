package io.github.edronald7.ocibe.ui;

import io.github.edronald7.ocibe.core.i18n.I18n;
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
        super(owner, I18n.t("Acerca de OCI Bucket Explorer"), 560, 600);
        VBox head = new VBox(10, Brand.logo(64), Fx.label(I18n.t("Versión ") + version(), "muted", "small"));
        head.setAlignment(Pos.CENTER_LEFT);
        head.getStyleClass().add("dialog-head");
        head(head);

        Label desc = Fx.label(I18n.t("Explorador de escritorio para buckets de OCI Object Storage pensado para datalakes: ")
                + I18n.t("navegación por nivel, operaciones del lado del servidor y vista previa de parquet y CSV."));
        desc.setWrapText(true);

        HostServices host = ctx.hostServices();
        Hyperlink mail = link(SUPPORT_EMAIL, () -> open(host, mailto(), SUPPORT_EMAIL));
        Hyperlink repo = link(REPO_URL.replace("https://", ""), () -> open(host, REPO_URL, REPO_URL));
        Hyperlink issues = link(I18n.t("Reportar un problema (GitHub Issues)"), () -> open(host, REPO_URL + "/issues", REPO_URL + "/issues"));

        GridPane g = new GridPane();
        g.setHgap(16);
        g.setVgap(10);
        g.addRow(0, Fx.label(I18n.t("Autor"), "muted", "small"), Fx.label("edronald7"));
        g.addRow(1, Fx.label(I18n.t("Soporte"), "muted", "small"), mail);
        g.addRow(2, Fx.label(I18n.t("Código fuente"), "muted", "small"), repo);
        g.addRow(3, Fx.label(I18n.t("Problemas"), "muted", "small"), issues);
        g.addRow(4, Fx.label(I18n.t("Licencia"), "muted", "small"), Fx.label(I18n.t("MIT · software libre, se distribuye sin garantía")));

        Label support = Fx.label(I18n.t("Para pedir soporte escribe a ") + SUPPORT_EMAIL + I18n.t(". El botón «Escribir a soporte» abre tu correo ")
                + I18n.t("con la versión de la app, Java y el sistema operativo ya incluidos (no se envían credenciales ni datos de OCI)."), "small");
        support.setWrapText(true);
        Label trademark = Fx.label(I18n.t("Proyecto independiente: no está afiliado ni respaldado por Oracle. ")
                + I18n.t("Oracle y OCI son marcas de Oracle Corporation."), "muted", "small");
        trademark.setWrapText(true);

        body.getChildren().addAll(desc, g, Fx.note(support.getText(), "info"), trademark);

        Button copy = Fx.button(I18n.t("Copiar información técnica"));
        copy.setOnAction(e -> {
            Fx.copy(diagnostics());
            copy.setText(I18n.t("Copiado"));
        });
        Button write = Fx.button(I18n.t("Escribir a soporte"), "btn-primary");
        write.setOnAction(e -> open(host, mailto(), SUPPORT_EMAIL));
        Button close = Fx.button(I18n.t("Cerrar"));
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
            Fx.info(stage, I18n.t("Copiado al portapapeles"), fallbackCopy);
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
                + I18n.t("\nSO ") + System.getProperty("os.name") + " " + System.getProperty("os.version") + " " + System.getProperty("os.arch")
                + I18n.t("\nTema ") + Theme.mode().label() + (Theme.isDark() ? I18n.t(" (oscuro)") : I18n.t(" (claro)"));
    }

    private static String mailto() {
        String subject = "OCI Bucket Explorer " + version() + I18n.t(" · Soporte");
        String body = I18n.t("Hola,\n\n[Describe el problema y los pasos para reproducirlo]\n\n---\n") + diagnostics() + "\n";
        return "mailto:" + SUPPORT_EMAIL + "?subject=" + enc(subject) + "&body=" + enc(body);
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
