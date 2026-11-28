package io.github.edronald7.ocibe.ui;

import io.github.edronald7.ocibe.core.i18n.I18n;
import io.github.edronald7.ocibe.core.settings.IniConfig;
import io.github.edronald7.ocibe.core.settings.Settings;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/**
 * Agregar un compartment a mano (alias + OCID) sin pasar por el asistente. Pensado para usuarios sin permiso
 * de listar compartments: el OCID se copia de la consola y "Verificar" comprueba que se pueden listar sus buckets.
 */
final class AddCompartmentDialog extends Modal {

    private final TextField alias = new TextField();
    private final TextField ocid = new TextField();
    private final CheckBox makeDefault = new CheckBox(I18n.t("Abrir este compartment por defecto al iniciar"));
    private final Label status = Fx.label("", "small");
    private Settings.CompartmentRef result;

    AddCompartmentDialog(AppContext ctx, Window owner, String region) {
        super(owner, I18n.t("Agregar compartment"), 600, 500);
        head(I18n.t("Agregar compartment"), I18n.t("Perfil ") + ctx.settings().profile + I18n.t(" · se guarda en config.ini"));
        alias.setPromptText("datalake-prod");
        ocid.setPromptText("ocid1.compartment.oc1..aaaa…");
        ocid.getStyleClass().add("mono");
        status.setWrapText(true);
        Label hint = Fx.label(I18n.t("Copia el OCID desde la consola: Identity → Compartments → (tu compartment) → OCID. ")
                + I18n.t("El alias es el nombre que verás en el selector."), "muted", "small");
        hint.setWrapText(true);
        Label iniHint = Fx.label(I18n.t("También puedes escribirlos directamente en ") + ctx.store().iniFile()
                + I18n.t(" como  compartment.<alias> = <ocid>"), "muted", "small");
        iniHint.setWrapText(true);
        Button verify = Fx.button(I18n.t("Verificar acceso en ") + region);
        verify.setOnAction(e -> {
            String id = ocid.getText().trim();
            if (!IniConfig.COMPARTMENT_OCID.matcher(id).matches()) {
                setStatus(I18n.t("El OCID debe tener la forma ocid1.compartment.oc1..xxxx"), "danger-text");
                return;
            }
            setStatus(I18n.t("Listando buckets…"), "muted");
            Fx.run(() -> ctx.os().listBuckets(region, id).size(),
                    n -> setStatus(I18n.t("✓ Acceso correcto · ") + n + (n == 1 ? " bucket" : " buckets") + I18n.t(" en ") + region, "ok-text"),
                    err -> setStatus("✗ " + Fx.message(err), "danger-text"));
        });
        body.getChildren().addAll(
                new VBox(6, Fx.label("Alias", "form-label"), alias),
                new VBox(6, Fx.label("OCID", "form-label"), ocid, hint),
                makeDefault, Fx.row(10, verify), status, iniHint);

        Button cancel = Fx.button(I18n.t("Cancelar"));
        cancel.setOnAction(e -> close());
        Button save = Fx.button(I18n.t("Agregar"), "btn-primary");
        save.setDefaultButton(true);
        save.setOnAction(e -> {
            String id = ocid.getText().trim();
            if (!IniConfig.COMPARTMENT_OCID.matcher(id).matches()) {
                setStatus(I18n.t("El OCID debe tener la forma ocid1.compartment.oc1..xxxx (o el OCID del tenancy para la raíz)."), "danger-text");
                return;
            }
            String name = IniConfig.sanitizeAlias(alias.getText().isBlank() ? id.substring(id.length() - 8) : alias.getText());
            if (ctx.settings().current().compartments.stream().anyMatch(c -> c.name.equals(name) && !c.id.equals(id))) {
                setStatus(I18n.t("Ya hay un compartment con el alias «") + name + "».", "danger-text");
                return;
            }
            result = new Settings.CompartmentRef(id, name);
            close();
        });
        footer.getChildren().addAll(Fx.spacer(), cancel, save);
    }

    private void setStatus(String text, String cls) {
        status.getStyleClass().removeAll("ok-text", "danger-text", "muted");
        status.getStyleClass().add(cls);
        status.setText(text);
    }

    Settings.CompartmentRef showAndGet() {
        showAndWait();
        return result;
    }

    boolean makeDefault() {
        return makeDefault.isSelected();
    }
}
