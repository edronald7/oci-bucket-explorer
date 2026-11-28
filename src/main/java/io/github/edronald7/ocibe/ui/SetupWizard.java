package io.github.edronald7.ocibe.ui;

import io.github.edronald7.ocibe.core.i18n.I18n;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.edronald7.ocibe.core.oci.OciSession;
import io.github.edronald7.ocibe.core.settings.Settings;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Asistente de configuración en 4 pasos (también se usa para editar). */
final class SetupWizard {

    private static final String[] TITLES = {"Conexión", "Regiones y compartments", "Carpeta temporal", "Preferencias"};
    private static final String[] SUBS = {"Perfil de ~/.oci/config", "Por defecto y favoritos", "Para vistas previas", "Listado y operaciones"};

    private final AppContext ctx;
    private final boolean editMode;
    private final Settings s;
    private final Stage stage = new Stage();
    private final VBox steps = new VBox(4);
    private final VBox content = new VBox(24);
    private final Label stepLabel = Fx.label("", "muted", "small");
    private final Button backBtn = Fx.button(I18n.t("Atrás"));
    private final Button nextBtn = Fx.button(I18n.t("Continuar"), "btn-primary");
    private int step = 1;
    private boolean saved;

    // paso 1
    private final TextField configField = new TextField();
    private final ComboBox<String> profileBox = new ComboBox<>();
    private final VBox profileInfo = new VBox(12);
    private final Label testResult = new Label();
    private final TextField tenancyField = new TextField();
    private final ComboBox<String> connRegion = new ComboBox<>();
    private final TextField namespaceField = new TextField();
    private final VBox diagBox = new VBox(8);
    // paso 2
    private final javafx.collections.ObservableList<String> regionList = javafx.collections.FXCollections.observableArrayList();
    private final ComboBox<String> defaultRegion = new ComboBox<>();
    private final javafx.collections.ObservableList<Settings.CompartmentRef> compList = javafx.collections.FXCollections.observableArrayList();
    private final ToggleGroup defaultCompGroup = new ToggleGroup();
    private final Map<String, Label> compStatus = new LinkedHashMap<>();
    private final VBox regionRows = new VBox(6);
    private final VBox compRows = new VBox(6);
    private final VBox compMessages = new VBox(8);
    private String step2For;
    private String defaultCompId;
    // paso 3
    private final TextField tempField = new TextField();
    private final ComboBox<Integer> maxPreview = new ComboBox<>();
    // paso 4
    private final javafx.scene.control.Spinner<Integer> treeBatch = new javafx.scene.control.Spinner<>(1, 500, 10);
    private final javafx.scene.control.Spinner<Integer> treeMaxReq = new javafx.scene.control.Spinner<>(1, 200, 15);
    private final javafx.scene.control.Spinner<Integer> listBatch = new javafx.scene.control.Spinner<>(1, 5000, 25);
    private final javafx.scene.control.Spinner<Integer> listMaxReq = new javafx.scene.control.Spinner<>(1, 300, 30);
    private final ComboBox<String> languageBox = new ComboBox<>();
    private final CheckBox detectDelta = new CheckBox();
    private final CheckBox countFirst = new CheckBox(I18n.t("Contar objetos antes de copiar, mover o eliminar carpetas"));
    private final CheckBox showHidden = new CheckBox();
    private final ComboBox<Integer> threads = new ComboBox<>();
    private final ComboBox<Theme.Mode> themeBox = new ComboBox<>();
    /** Idioma: en Preferencias y, para el primer arranque, también en la barra lateral del asistente. */
    private final ComboBox<String> sideLanguageBox = new ComboBox<>();
    private final Window owner;
    private final int startStep;
    private SetupWizard reopened;

    SetupWizard(AppContext ctx, Window owner, boolean editMode) {
        this(ctx, owner, editMode, copyOf(ctx.settings()), 1);
    }

    /** Reabre el asistente con el estado ya escrito (al cambiar de idioma, para redibujarlo en el nuevo idioma). */
    private SetupWizard(AppContext ctx, Window owner, boolean editMode, Settings state, int startStep) {
        this.ctx = ctx;
        this.editMode = editMode;
        this.owner = owner;
        this.startStep = startStep;
        this.s = state;
        if (owner != null) {
            stage.initOwner(owner);
            stage.initModality(Modality.WINDOW_MODAL);
        }
        stage.setTitle(editMode ? I18n.t("Configuración") : I18n.t("Configuración inicial"));

        BorderPane root = new BorderPane();
        root.setLeft(sidebar());
        ScrollPane sp = new ScrollPane(content);
        sp.setFitToWidth(true);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        content.setPadding(new Insets(40, 56, 40, 56));
        content.setMaxWidth(780);
        content.setStyle("-fx-background-color: -c-bg;");
        sp.setStyle("-fx-background: -c-bg;");
        BorderPane center = new BorderPane(sp);
        HBox foot = Fx.row(10, stepLabel, Fx.spacer(), backBtn, nextBtn);
        foot.setPadding(new Insets(16, 56, 16, 56));
        foot.setStyle("-fx-background-color: -c-surface; -fx-border-color: -c-border transparent transparent transparent;");
        center.setBottom(foot);
        root.setCenter(center);
        backBtn.setOnAction(e -> go(step - 1));
        nextBtn.setOnAction(e -> {
            if (step < 4) {
                go(step + 1);
            } else {
                finish();
            }
        });

        Scene scene = new Scene(root, 1180, 760);
        Fx.style(root);
        stage.setScene(scene);
        initFields();
        stage.addEventHandler(javafx.stage.WindowEvent.WINDOW_HIDDEN, e -> {
            if (!saved && reopened == null) {
                I18n.init(ctx.settings().language); // cancelado: vuelve el idioma guardado
            }
        });
        go(startStep);
    }

    private static Settings copyOf(Settings src) {
        ObjectMapper m = new ObjectMapper();
        Settings c = m.convertValue(src, Settings.class);
        src.connections.forEach((k, v) -> c.connections.put(k, m.convertValue(v, Settings.Connection.class)));
        return c;
    }

    boolean showAndWait() {
        stage.showAndWait();
        if (reopened != null) {
            return reopened.showAndWait();
        }
        return saved;
    }

    /** Cambia el idioma al instante: guarda lo escrito, aplica el idioma y reabre el asistente en el mismo paso. */
    private void switchLanguage(String value) {
        String v = value == null ? "" : value;
        if (v.equals(s.language)) {
            return;
        }
        collect();
        s.language = v;
        if (I18n.resolve(v).equals(I18n.lang())) {
            languageBox.setValue(v);
            sideLanguageBox.setValue(v);
            return;
        }
        I18n.init(v);
        reopened = new SetupWizard(ctx, owner, editMode, s, step);
        stage.close();
    }

    private void setupLanguageBox(ComboBox<String> box) {
        box.getItems().setAll("", I18n.ES, I18n.EN);
        box.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(String v) {
                if (v == null || v.isEmpty()) {
                    return I18n.t("Según el sistema operativo");
                }
                return I18n.EN.equals(v) ? I18n.t("English") : I18n.t("Español");
            }

            @Override
            public String fromString(String v) {
                return null;
            }
        });
        box.setValue(s.language == null ? "" : s.language);
        box.setOnAction(e -> switchLanguage(box.getValue()));
    }

    // ------------------------------------------------------------ estructura

    private Node sidebar() {
        VBox side = new VBox(28);
        side.getStyleClass().add("wizard-side");
        side.setPrefWidth(300);
        javafx.scene.image.ImageView title = Brand.logo(60);
        Label desc = Fx.label(I18n.t("Se guarda en ~/.oci-bucket-explorer/settings.json y puedes cambiarla después desde el engranaje."), "muted", "small");
        desc.setWrapText(true);
        setupLanguageBox(sideLanguageBox);
        sideLanguageBox.setMaxWidth(Double.MAX_VALUE);
        Label langLabel = Fx.label(I18n.t("Idioma / Language"), "muted", "small");
        side.getChildren().addAll(title, desc, new VBox(4, langLabel, sideLanguageBox), steps);
        return side;
    }

    private void renderSteps() {
        steps.getChildren().clear();
        for (int i = 1; i <= 4; i++) {
            int n = i;
            boolean done = n < step;
            boolean cur = n == step;
            Label dot = new Label(done ? "✓" : String.valueOf(n));
            dot.getStyleClass().add("step-dot");
            if (done || cur) {
                dot.getStyleClass().add("on");
            }
            VBox text = new VBox(1, Fx.label(I18n.t(TITLES[i - 1]), "bold"), Fx.label(I18n.t(SUBS[i - 1]), "muted", "small"));
            Button b = new Button();
            b.setGraphic(Fx.row(12, dot, text));
            b.getStyleClass().setAll("button", "step-item");
            if (cur) {
                b.getStyleClass().add("active");
            }
            b.setMaxWidth(Double.MAX_VALUE);
            b.setOnAction(e -> go(n));
            steps.getChildren().add(b);
        }
    }

    private void go(int n) {
        step = Math.max(1, Math.min(4, n));
        renderSteps();
        content.getChildren().setAll(switch (step) {
            case 1 -> step1();
            case 2 -> step2();
            case 3 -> step3();
            default -> step4();
        });
        stepLabel.setText(I18n.t("Paso ") + step + I18n.t(" de 4"));
        backBtn.setDisable(step == 1);
        nextBtn.setText(step < 4 ? I18n.t("Continuar") : editMode ? I18n.t("Guardar") : I18n.t("Empezar a explorar"));
    }

    private static Node heading(String title, String sub) {
        Label t = Fx.label(title, "h1");
        Label d = Fx.label(sub, "muted");
        d.setWrapText(true);
        return new VBox(6, t, d);
    }

    private static VBox field(String label, Node control) {
        return new VBox(6, Fx.label(label, "form-label"), control);
    }

    private static VBox card(Node... children) {
        VBox v = new VBox(10, children);
        v.getStyleClass().add("card");
        v.setPadding(new Insets(16));
        return v;
    }

    private void initFields() {
        configField.setText(s.configPath);
        configField.getStyleClass().add("mono");
        configField.textProperty().addListener((o, a, b) -> {
            s.configPath = b;
            reloadProfiles();
        });
        profileBox.setPrefWidth(320);
        profileBox.setOnAction(e -> {
            if (profileBox.getValue() != null) {
                s.profile = profileBox.getValue();
                testResult.setText("");
                showProfileInfo();
            }
        });
        tenancyField.getStyleClass().add("mono");
        tenancyField.setPromptText("ocid1.tenancy.oc1..aaaa…");
        tenancyField.textProperty().addListener((o, a, b) -> clearTest());
        connRegion.setEditable(true);
        connRegion.getItems().setAll(java.util.Arrays.stream(com.oracle.bmc.Region.values())
                .map(com.oracle.bmc.Region::getRegionId).filter(r -> r != null && !r.isBlank()).sorted().distinct().toList());
        connRegion.setPrefWidth(320);
        connRegion.valueProperty().addListener((o, a, b) -> clearTest());
        namespaceField.getStyleClass().add("mono");
        namespaceField.setPromptText(I18n.t("Se detecta al probar la conexión (opcional)"));
        tempField.setText(s.tempDir);
        tempField.getStyleClass().add("mono");
        tempField.textProperty().addListener((o, a, b) -> s.tempDir = b);
        maxPreview.getItems().addAll(50, 100, 250, 500);
        maxPreview.setValue(s.maxPreviewMb);
        maxPreview.setConverter(mbConverter(" MB", 100));
        treeBatch.getValueFactory().setValue(s.treeBatch);
        treeMaxReq.getValueFactory().setValue(s.treeMaxRequests);
        listBatch.getValueFactory().setValue(s.listBatch);
        listMaxReq.getValueFactory().setValue(s.listMaxRequests);
        for (javafx.scene.control.Spinner<Integer> sp : List.of(treeBatch, treeMaxReq, listBatch, listMaxReq)) {
            sp.setEditable(true);
            sp.setPrefWidth(110);
        }
        threads.getItems().addAll(4, 8, 16, 32);
        threads.setValue(s.threads);
        threads.setConverter(mbConverter(I18n.t(" hilos"), 16));
        setupLanguageBox(languageBox);
        themeBox.getItems().setAll(Theme.Mode.values());
        themeBox.setValue(Theme.Mode.parse(s.theme));
        themeBox.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(Theme.Mode m) {
                return m == null ? "" : m.label();
            }

            @Override
            public Theme.Mode fromString(String str) {
                return null;
            }
        });
        // vista previa inmediata al elegir
        themeBox.setOnAction(e -> Theme.setMode(themeBox.getValue()));
        stage.setOnHidden(e -> {
            if (!saved) {
                Theme.setMode(Theme.Mode.parse(ctx.settings().theme));
            }
        });
        // "_" es literal en estos textos (_delta_log, _SUCCESS), no un atajo de teclado
        detectDelta.setMnemonicParsing(false);
        showHidden.setMnemonicParsing(false);
        detectDelta.setSelected(s.detectDelta);
        countFirst.setSelected(s.countBeforeOps);
        showHidden.setSelected(s.showHidden);
        reloadProfiles();
    }

    private static javafx.util.StringConverter<Integer> mbConverter(String unit, int recommended) {
        return new javafx.util.StringConverter<>() {
            @Override
            public String toString(Integer v) {
                return v == null ? "" : Fx.num(v) + unit + (v == recommended ? I18n.t(" (recomendado)") : "");
            }

            @Override
            public Integer fromString(String str) {
                return null;
            }
        };
    }

    // ------------------------------------------------------------ paso 1

    private void reloadProfiles() {
        List<String> profiles = OciSession.listProfiles(s.configPath);
        profileBox.getItems().setAll(profiles);
        if (profiles.contains(s.profile)) {
            profileBox.setValue(s.profile);
        } else if (!profiles.isEmpty()) {
            profileBox.setValue(profiles.contains("DEFAULT") ? "DEFAULT" : profiles.get(0));
            s.profile = profileBox.getValue();
        }
        showProfileInfo();
    }

    private Node step1() {
        boolean exists = Files.isRegularFile(Path.of(OciSession.expand(s.configPath)));
        Node status = exists
                ? Fx.note(I18n.t("✓ Encontrado ") + s.configPath + I18n.t(" con ") + profileBox.getItems().size() + I18n.t(" perfiles"), "ok")
                : Fx.note(I18n.t("No se encontró el archivo de configuración. Configura el OCI SDK/CLI (oci setup config) o indica otra ruta."), "danger");
        Button browse = Fx.button(I18n.t("Cambiar…"));
        browse.setOnAction(e -> {
            FileChooser fc = new FileChooser();
            fc.setTitle(I18n.t("Archivo de configuración de OCI"));
            File f = fc.showOpenDialog(stage);
            if (f != null) {
                configField.setText(f.getAbsolutePath());
                go(1);
            }
        });
        HBox.setHgrow(configField, Priority.ALWAYS);

        Button resetTenancy = Fx.button(I18n.t("Usar el del perfil"), "small-btn");
        resetTenancy.setOnAction(e -> {
            OciSession.ProfileInfo p = profileInfoOrNull();
            if (p != null) {
                tenancyField.setText(p.tenancy());
                connRegion.setValue(p.region());
            }
        });
        HBox.setHgrow(tenancyField, Priority.ALWAYS);
        Label tenancyHint = Fx.label(I18n.t("Consola de OCI → menú de perfil → Tenancy → OCID. Se guarda solo en esta app; ~/.oci/config no se modifica."), "muted", "small");
        tenancyHint.setWrapText(true);
        Label nsHint = Fx.label(I18n.t("Consola → Tenancy → Object Storage namespace. Si lo dejas vacío se obtiene al probar la conexión."), "muted", "small");
        nsHint.setWrapText(true);
        VBox connCard = card(
                Fx.label(I18n.t("Datos de conexión"), "bold"),
                field("Tenancy (OCID)", Fx.row(8, tenancyField, resetTenancy)), tenancyHint,
                field(I18n.t("Región para conectar"), connRegion),
                field(I18n.t("Namespace de Object Storage"), namespaceField), nsHint);

        Button test = Fx.button(I18n.t("Probar conexión"), "btn-primary");
        test.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        test.setOnAction(e -> testConnection(test));
        testResult.setWrapText(true);
        return new VBox(24,
                heading(I18n.t("Conexión a OCI"), I18n.t("Usamos la clave y el usuario de tu perfil del SDK. Confirma o corrige el tenancy antes de probar.")),
                status,
                field(I18n.t("Archivo de configuración"), Fx.row(8, configField, browse)),
                field(I18n.t("Perfil"), profileBox),
                profileInfo,
                connCard,
                new VBox(10, test, testResult),
                diagBox);
    }

    private OciSession.ProfileInfo profileInfoOrNull() {
        try {
            return profileBox.getValue() == null ? null : OciSession.readProfile(s.configPath, profileBox.getValue());
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void clearTest() {
        testResult.setText("");
        testResult.getStyleClass().removeAll("ok-text", "danger-text");
        diagBox.getChildren().clear();
    }

    /** Vuelca los campos de conexión al perfil seleccionado (null = usar el valor del perfil). */
    private Settings.Connection applyConnection() {
        OciSession.ProfileInfo p = profileInfoOrNull();
        Settings.Connection c = s.connection(s.profile);
        String t = tenancyField.getText() == null ? "" : tenancyField.getText().trim();
        String r = connRegion.getEditor() != null && connRegion.isEditable() ? connRegion.getEditor().getText().trim() : connRegion.getValue();
        String ns = namespaceField.getText() == null ? "" : namespaceField.getText().trim();
        c.tenancyId = t.isEmpty() || (p != null && t.equals(p.tenancy())) ? null : t;
        c.region = r == null || r.isEmpty() || (p != null && r.equals(p.region())) ? null : r;
        c.namespace = ns.isEmpty() ? null : ns;
        return c;
    }

    private void showProfileInfo() {
        profileInfo.getChildren().clear();
        clearTest();
        if (profileBox.getValue() == null) {
            return;
        }
        try {
            OciSession.ProfileInfo p = OciSession.readProfile(s.configPath, profileBox.getValue());
            Settings.Connection c = s.connections.get(profileBox.getValue());
            tenancyField.setText(c != null && c.tenancyId != null ? c.tenancyId : p.tenancy());
            connRegion.setValue(c != null && c.region != null ? c.region : p.region());
            namespaceField.setText(c != null && c.namespace != null ? c.namespace : "");
            GridPane g = new GridPane();
            g.setHgap(12);
            g.setVgap(10);
            addRow(g, 0, I18n.t("Usuario"), abbreviate(p.user()));
            addRow(g, 1, "Fingerprint", p.fingerprint());
            addRow(g, 2, I18n.t("Tenancy del perfil"), abbreviate(p.tenancy()));
            profileInfo.getChildren().add(card(Fx.label(I18n.t("Leído del perfil (no se modifica)"), "muted", "small"), g));
        } catch (RuntimeException ex) {
            profileInfo.getChildren().add(Fx.note(I18n.t("No se pudo leer el perfil: ") + Fx.message(ex), "danger"));
        }
    }

    private static void addRow(GridPane g, int r, String k, String v) {
        Label key = Fx.label(k, "muted", "small");
        key.setMinWidth(140);
        g.addRow(r, key, Fx.label(v == null ? "—" : v, "mono"));
    }

    private static String abbreviate(String ocid) {
        if (ocid == null || ocid.length() < 30) {
            return ocid;
        }
        return ocid.substring(0, 24) + "…" + ocid.substring(ocid.length() - 4);
    }

    private void testConnection(Button btn) {
        btn.setDisable(true);
        clearTest();
        testResult.setText(I18n.t("Conectando…"));
        Settings.Connection c = applyConnection();
        String cfg = s.configPath;
        String profile = s.profile;
        long t0 = System.currentTimeMillis();
        Fx.run(() -> {
            // Sin namespace precargado: GetNamespace es justamente la prueba de autenticación.
            try (OciSession sess = new OciSession(cfg, profile, c.tenancyId, c.region, null)) {
                return sess.namespace();
            }
        }, ns -> {
            btn.setDisable(false);
            String typed = namespaceField.getText() == null ? "" : namespaceField.getText().trim();
            if (!typed.isEmpty() && !typed.equals(ns)) {
                diagBox.getChildren().setAll(Fx.note(I18n.t("El namespace que escribiste (") + typed + I18n.t(") no coincide con el de OCI (") + ns + I18n.t("). Se usará el de OCI."), "warn"));
            }
            namespaceField.setText(ns);
            applyConnection();
            testResult.setText(I18n.t("● Conectado · namespace ") + ns + " · " + (System.currentTimeMillis() - t0) + " ms");
            testResult.getStyleClass().add("ok-text");
        }, err -> {
            btn.setDisable(false);
            testResult.setText("● " + Fx.message(err));
            testResult.getStyleClass().add("danger-text");
            if (err instanceof com.oracle.bmc.model.BmcException be && be.getStatusCode() == 401) {
                showAuthDiagnostics(c);
            }
        });
    }

    private void showAuthDiagnostics(Settings.Connection c) {
        VBox list = new VBox(6);
        for (io.github.edronald7.ocibe.core.oci.AuthDiagnostics.Check ch : io.github.edronald7.ocibe.core.oci.AuthDiagnostics.run(s.configPath, s.profile, c.tenancyId)) {
            String mark = switch (ch.status()) {
                case OK -> "✓ ";
                case FAIL -> "✗ ";
                case UNKNOWN -> "? ";
            };
            Label l = Fx.label(mark + ch.text(), "small", switch (ch.status()) {
                case OK -> "ok-text";
                case FAIL -> "danger-text";
                case UNKNOWN -> "muted";
            });
            l.setWrapText(true);
            list.getChildren().add(l);
        }
        Label causes = Fx.label("""
                OCI rechazó la firma de la petición (401). Si arriba todo está en verde, las causas habituales son:
                • La clave pública no está cargada en tu usuario, o se eliminó (Consola → Mi perfil → API keys: el fingerprint debe aparecer en la lista).
                • El tenancy no es el del usuario: corrige el OCID del tenancy arriba y vuelve a probar.
                • El usuario está bloqueado o sin acceso a la API, o la clave se generó para otro usuario.
                Cambiar la región no lo soluciona: el 401 es de identidad, no de región.""", "small");
        causes.setWrapText(true);
        VBox box = new VBox(10, Fx.label(I18n.t("Diagnóstico de credenciales (local, no se envía nada)"), "bold"), list, causes);
        box.getStyleClass().addAll("card");
        diagBox.getChildren().add(box);
    }

    // ------------------------------------------------------------ paso 2

    /** Carga las listas editables desde la conexión del perfil (solo al entrar o si cambió el perfil). */
    private void initStep2() {
        Settings.Connection c = applyConnection();
        if (s.profile.equals(step2For)) {
            return;
        }
        step2For = s.profile;
        String connReg = connRegionValue();
        regionList.setAll(c.regions);
        if (connReg != null && !regionList.contains(connReg)) {
            regionList.add(0, connReg);
        }
        compList.setAll(c.compartments);
        defaultCompId = c.defaultCompartmentId;
        compStatus.clear();
        compMessages.getChildren().clear();
    }

    private String connRegionValue() {
        String r = connRegion.getEditor() != null ? connRegion.getEditor().getText() : connRegion.getValue();
        return r == null || r.isBlank() ? null : r.trim();
    }

    private Node step2() {
        initStep2();
        Path ini = ctx.store().iniFile();

        // ---- regiones
        ComboBox<String> addRegion = new ComboBox<>();
        addRegion.setEditable(true);
        addRegion.setPromptText(I18n.t("Región, ej. sa-santiago-1"));
        addRegion.getItems().setAll(connRegion.getItems());
        addRegion.setPrefWidth(260);
        Button addRegionBtn = Fx.button(I18n.t("Agregar"));
        addRegionBtn.setOnAction(e -> {
            String r = addRegion.getEditor().getText().trim();
            if (!r.isEmpty() && !regionList.contains(r)) {
                regionList.add(r);
                renderRegions();
            }
            addRegion.getEditor().clear();
        });
        Button detect = Fx.button(I18n.t("Detectar regiones suscritas"));
        Label detectMsg = Fx.label("", "small", "muted");
        detectMsg.setWrapText(true);
        detect.setOnAction(e -> detectRegions(detect, detectMsg));
        defaultRegion.setPrefWidth(260);
        defaultRegion.setOnAction(e -> {
            if (defaultRegion.getValue() != null) {
                connRegion.setValue(defaultRegion.getValue());
            }
        });
        renderRegions();

        // ---- compartments
        TextField alias = new TextField();
        alias.setPromptText(I18n.t("Alias, ej. datalake-prod"));
        alias.setPrefWidth(200);
        TextField ocid = new TextField();
        ocid.getStyleClass().add("mono");
        ocid.setPromptText("ocid1.compartment.oc1..aaaa…");
        HBox.setHgrow(ocid, Priority.ALWAYS);
        Button addComp = Fx.button(I18n.t("Agregar"), "btn-primary");
        Label addMsg = Fx.label("", "small", "danger-text");
        addMsg.setWrapText(true);
        Runnable doAdd = () -> {
            String id = ocid.getText() == null ? "" : ocid.getText().trim();
            String name = io.github.edronald7.ocibe.core.settings.IniConfig.sanitizeAlias(
                    alias.getText() == null || alias.getText().isBlank() ? id.substring(Math.max(0, id.length() - 8)) : alias.getText());
            if (!io.github.edronald7.ocibe.core.settings.IniConfig.COMPARTMENT_OCID.matcher(id).matches()) {
                addMsg.setText(I18n.t("El OCID debe tener la forma ocid1.compartment.oc1..xxxx (o el OCID del tenancy para la raíz)."));
                return;
            }
            if (compList.stream().anyMatch(c -> c.id.equals(id))) {
                addMsg.setText(I18n.t("Ese compartment ya está en la lista."));
                return;
            }
            if (compList.stream().anyMatch(c -> c.name.equals(name))) {
                addMsg.setText(I18n.t("Ya hay un compartment con el alias «") + name + "».");
                return;
            }
            addMsg.setText("");
            compList.add(new Settings.CompartmentRef(id, name));
            if (defaultCompId == null) {
                defaultCompId = id;
            }
            alias.clear();
            ocid.clear();
            renderCompartments();
        };
        addComp.setOnAction(e -> doAdd.run());
        ocid.setOnAction(e -> doAdd.run());
        Button verify = Fx.button(I18n.t("Verificar acceso"));
        verify.setOnAction(e -> verifyCompartments());
        Button search = Fx.button(I18n.t("Buscar en OCI…"));
        search.setOnAction(e -> searchCompartments(search));
        renderCompartments();

        Label compHint = Fx.label(I18n.t("OCI identifica cada compartment por su OCID (Consola → Identity → Compartments → OCID). ")
                + I18n.t("El alias es solo el nombre que verás en la app. No hace falta permiso para listar compartments: ")
                + I18n.t("basta con que puedas usar los buckets de los que agregues."), "muted", "small");
        compHint.setWrapText(true);
        TextField iniPath = new TextField(ini.toString());
        iniPath.setEditable(false);
        iniPath.getStyleClass().add("mono");
        HBox.setHgrow(iniPath, Priority.ALWAYS);
        Button copyPath = Fx.button(I18n.t("Copiar ruta"), "small-btn");
        copyPath.setOnAction(e -> Fx.copy(ini.toString()));
        Label iniHint = Fx.label(I18n.t("Todo esto se guarda en config.ini (una sección por perfil, como ~/.oci/config). ")
                + I18n.t("Puedes editarlo a mano cuando quieras; la app lo relee al volver a la ventana principal."), "muted", "small");
        iniHint.setWrapText(true);

        return new VBox(24,
                heading(I18n.t("Regiones y compartments"), I18n.t("Agrégalos a mano o búscalos en OCI si tu usuario tiene permiso. Aparecerán en los selectores de la barra superior.")),
                card(Fx.label(I18n.t("Regiones"), "bold"), regionRows, Fx.row(8, addRegion, addRegionBtn, Fx.spacer(), detect), detectMsg,
                        field(I18n.t("Región por defecto (la de conexión)"), defaultRegion)),
                card(Fx.label("Compartments", "bold"), compHint, compRows,
                        Fx.row(8, alias, ocid, addComp), addMsg, Fx.row(8, verify, search), compMessages),
                card(Fx.label(I18n.t("Archivo de configuración"), "bold"), Fx.row(8, iniPath, copyPath), iniHint));
    }

    private void renderRegions() {
        regionRows.getChildren().clear();
        if (regionList.isEmpty()) {
            regionRows.getChildren().add(Fx.label(I18n.t("Sin regiones: se usará la del perfil."), "muted", "small"));
        }
        for (String r : List.copyOf(regionList)) {
            Button remove = Fx.button(I18n.t("Quitar"), "small-btn");
            remove.setOnAction(e -> {
                regionList.remove(r);
                renderRegions();
            });
            HBox row = Fx.row(10, Fx.label(r, "mono"), Fx.spacer(), remove);
            row.getStyleClass().add("list-box-row");
            regionRows.getChildren().add(row);
        }
        String cur = connRegionValue();
        defaultRegion.getItems().setAll(regionList);
        defaultRegion.setValue(regionList.contains(cur) ? cur : regionList.isEmpty() ? null : regionList.get(0));
    }

    private void detectRegions(Button btn, Label msg) {
        btn.setDisable(true);
        msg.setText(I18n.t("Consultando…"));
        Settings.Connection c = applyConnection();
        String cfg = s.configPath;
        String profile = s.profile;
        Fx.run(() -> {
            try (OciSession sess = new OciSession(cfg, profile, c.tenancyId, c.region, c.namespace)) {
                return sess.subscribedRegions();
            }
        }, list -> {
            btn.setDisable(false);
            int added = 0;
            for (OciSession.RegionInfo r : list) {
                if (!regionList.contains(r.regionId())) {
                    regionList.add(r.regionId());
                    added++;
                }
            }
            msg.setText(added + I18n.t(" región(es) agregada(s). Quita las que no uses."));
            renderRegions();
        }, err -> {
            btn.setDisable(false);
            msg.setText(I18n.t("No se pudieron leer las regiones suscritas (") + Fx.message(err) + I18n.t("). Agrégalas a mano."));
        });
    }

    private void renderCompartments() {
        compRows.getChildren().clear();
        defaultCompGroup.getToggles().clear();
        if (compList.isEmpty()) {
            compRows.getChildren().add(Fx.note(I18n.t("Aún no hay compartments. Agrega al menos uno con su OCID; sin ninguno se usará la raíz del tenancy."), "info"));
            return;
        }
        for (Settings.CompartmentRef c : List.copyOf(compList)) {
            javafx.scene.control.RadioButton def = new javafx.scene.control.RadioButton(I18n.t("Por defecto"));
            def.setToggleGroup(defaultCompGroup);
            def.setSelected(c.id.equals(defaultCompId));
            def.setOnAction(e -> defaultCompId = c.id);
            Label status = compStatus.computeIfAbsent(c.id, k -> Fx.label("", "small"));
            Button remove = Fx.button(I18n.t("Quitar"), "small-btn");
            remove.setOnAction(e -> {
                compList.remove(c);
                if (c.id.equals(defaultCompId)) {
                    defaultCompId = compList.isEmpty() ? null : compList.get(0).id;
                }
                renderCompartments();
            });
            Label id = Fx.label(abbreviate(c.id), "mono", "muted");
            javafx.scene.control.Tooltip.install(id, new javafx.scene.control.Tooltip(c.id));
            VBox text = new VBox(2, Fx.label(c.name, "bold"), id, status);
            HBox.setHgrow(text, Priority.ALWAYS);
            HBox row = Fx.row(12, text, def, remove);
            row.getStyleClass().add("list-box-row");
            compRows.getChildren().add(row);
        }
    }

    /** Ruta legible "padre / hijo" para distinguir compartments con el mismo nombre (p. ej. B2B en PROD y NOPROD). */
    private static String compartmentPath(List<OciSession.CompartmentInfo> all, OciSession.CompartmentInfo ci) {
        java.util.Map<String, OciSession.CompartmentInfo> byId = new java.util.HashMap<>();
        all.forEach(x -> byId.put(x.id(), x));
        java.util.Deque<String> parts = new java.util.ArrayDeque<>();
        OciSession.CompartmentInfo cur = ci;
        while (cur != null && cur.depth() > 0) {
            parts.addFirst(cur.name());
            cur = cur.parentId() == null ? null : byId.get(cur.parentId());
        }
        return parts.isEmpty() ? ci.name() : String.join(" / ", parts);
    }

    /** Lista los buckets de cada compartment: es justo el permiso que la app necesita. */
    private void verifyCompartments() {
        Settings.Connection c = applyConnection();
        String cfg = s.configPath;
        String profile = s.profile;
        String region = connRegionValue();
        for (Settings.CompartmentRef ref : List.copyOf(compList)) {
            Label l = compStatus.computeIfAbsent(ref.id, k -> Fx.label("", "small"));
            l.getStyleClass().removeAll("ok-text", "danger-text");
            l.setText(I18n.t("Verificando en ") + region + "…");
            Fx.run(() -> {
                try (OciSession sess = new OciSession(cfg, profile, c.tenancyId, c.region, c.namespace)) {
                    return new io.github.edronald7.ocibe.core.oci.ObjectStorageService(sess).listBuckets(region, ref.id).size();
                }
            }, n -> {
                l.setText(I18n.t("✓ Acceso correcto · ") + n + (n == 1 ? " bucket" : " buckets") + I18n.t(" en ") + region);
                l.getStyleClass().add("ok-text");
            }, err -> {
                l.setText("✗ " + Fx.message(err));
                l.getStyleClass().add("danger-text");
            });
        }
        renderCompartments();
    }

    /** Opcional: si el usuario puede listar compartments, los ofrece para agregarlos con un clic. */
    private void searchCompartments(Button btn) {
        btn.setDisable(true);
        compMessages.getChildren().setAll(Fx.label(I18n.t("Buscando compartments…"), "muted", "small"));
        Settings.Connection c = applyConnection();
        String cfg = s.configPath;
        String profile = s.profile;
        Fx.run(() -> {
            try (OciSession sess = new OciSession(cfg, profile, c.tenancyId, c.region, c.namespace)) {
                return sess.compartments();
            }
        }, list -> {
            btn.setDisable(false);
            VBox box = new VBox(6);
            TextField filter = new TextField();
            filter.setPromptText(I18n.t("Filtrar ") + list.size() + I18n.t(" compartments por nombre…"));
            filter.textProperty().addListener((o, a, b) -> {
                String q = b == null ? "" : b.toLowerCase();
                for (javafx.scene.Node n : box.getChildren()) {
                    boolean v = q.isEmpty() || String.valueOf(n.getUserData()).toLowerCase().contains(q);
                    n.setVisible(v);
                    n.setManaged(v);
                }
            });
            for (OciSession.CompartmentInfo ci : list) {
                if (compList.stream().anyMatch(x -> x.id.equals(ci.id()))) {
                    continue;
                }
                Button add = Fx.button(I18n.t("Agregar"), "small-btn");
                String path = compartmentPath(list, ci);
                HBox row = Fx.row(10, Fx.label(path), Fx.spacer(), add);
                row.setUserData(path);
                add.setOnAction(e -> {
                    String aliasName = io.github.edronald7.ocibe.core.settings.IniConfig.sanitizeAlias(path.replace(" / ", "-"));
                    compList.add(new Settings.CompartmentRef(ci.id(), aliasName));
                    if (defaultCompId == null) {
                        defaultCompId = ci.id();
                    }
                    box.getChildren().remove(row);
                    renderCompartments();
                });
                box.getChildren().add(row);
            }
            javafx.scene.control.ScrollPane sp = new javafx.scene.control.ScrollPane(box);
            sp.setFitToWidth(true);
            sp.setPrefHeight(260);
            compMessages.getChildren().setAll(box.getChildren().isEmpty()
                    ? Fx.label(I18n.t("No hay compartments nuevos para agregar."), "muted", "small") : new VBox(8, filter, sp));
        }, err -> {
            btn.setDisable(false);
            compMessages.getChildren().setAll(Fx.note(I18n.t("Tu usuario no puede listar compartments (") + Fx.message(err)
                    + I18n.t("). No pasa nada: agrégalos a mano con su OCID."), "warn"));
        });
    }

    // ------------------------------------------------------------ paso 3

    private Node step3() {
        Button browse = Fx.button(I18n.t("Cambiar…"));
        browse.setOnAction(e -> {
            DirectoryChooser dc = new DirectoryChooser();
            dc.setTitle(I18n.t("Carpeta temporal"));
            File f = dc.showDialog(stage);
            if (f != null) {
                tempField.setText(new File(f, "temp").getAbsolutePath());
            }
        });
        HBox.setHgrow(tempField, Priority.ALWAYS);
        Label privacyTitle = Fx.label(I18n.t("Tus datos se quedan en tu equipo"), "bold");
        privacyTitle.setStyle("-fx-text-fill: -c-info-text;");
        Label privacy = Fx.label(I18n.t("Los archivos descargados para vista previa viven solo mientras la aplicación está abierta. ")
                + I18n.t("No se suben a ningún sitio, y al salir te pediremos confirmación para borrarlos."));
        privacy.setWrapText(true);
        privacy.setStyle("-fx-text-fill: -c-info-text;");
        HBox card = new HBox(14, Icons.stroke(Icons.SHIELD, 20, Color.web("#1B3A6B")), new VBox(6, privacyTitle, privacy));
        card.setPadding(new Insets(16, 18, 16, 18));
        card.setStyle("-fx-background-color: -c-info-soft; -fx-background-radius: 8;");
        card.setAlignment(Pos.TOP_LEFT);
        return new VBox(24,
                heading(I18n.t("Carpeta temporal"), I18n.t("Solo se usa cuando abres un archivo para previsualizarlo.")),
                field(I18n.t("Ubicación"), Fx.row(8, tempField, browse)),
                card,
                field(I18n.t("Tamaño máximo para vista previa"), maxPreview));
    }

    // ------------------------------------------------------------ paso 4

    private Node step4() {
        detectDelta.setText(I18n.t("Detectar tablas Delta (busca _delta_log/ en las carpetas del nivel actual)"));
        showHidden.setText(I18n.t("Mostrar objetos ocultos (_SUCCESS, .crc, _committed_*)"));
        return new VBox(24,
                heading(I18n.t("Preferencias de navegación"), I18n.t("Pensadas para buckets de datalake con cientos de miles de carpetas.")),
                loadingCard(),
                card(detectDelta, countFirst, showHidden),
                field(I18n.t("Operaciones en paralelo (cola de tareas)"), threads),
                field(I18n.t("Idioma"), languageBox),
                field(I18n.t("Tema"), themeBox));
    }

    /** Cuánto se carga de una vez: OCI cobra el escaneo por objetos, no por carpetas (ver README). */
    private Node loadingCard() {
        GridPane g = new GridPane();
        g.setHgap(14);
        g.setVgap(10);
        g.addRow(0, new Label(), Fx.label(I18n.t("Por carga"), "muted", "small"), Fx.label(I18n.t("Máx. peticiones por carga"), "muted", "small"));
        g.addRow(1, Fx.label(I18n.t("Árbol lateral (carpetas)"), "form-label"), treeBatch, treeMaxReq);
        g.addRow(2, Fx.label(I18n.t("Lista central (carpetas y objetos)"), "form-label"), listBatch, listMaxReq);
        Label hint = Fx.label(I18n.t("Los elementos aparecen mientras se cargan. Cada carga se detiene al llegar a la cantidad ")
                + I18n.t("indicada o al tope de peticiones, lo que ocurra primero; «Mostrar más…» y «Cargar más…» continúan donde ")
                + I18n.t("se quedó. Solo se lista el nivel actual: las subcarpetas no se recorren. Con carpetas muy grandes, ")
                + I18n.t("el filtro por prefijo del árbol es lo más eficiente."), "muted", "small");
        hint.setWrapText(true);
        return card(Fx.label(I18n.t("Carga de carpetas y objetos"), "bold"), g, hint);
    }

    // ------------------------------------------------------------ guardar

    private void finish() {
        if (profileBox.getValue() == null) {
            go(1);
            return;
        }
        collect();
        try {
            ctx.saveSettings(s);
        } catch (RuntimeException ex) {
            Fx.error(stage, I18n.t("No se pudo guardar la configuración"), ex);
            return;
        }
        saved = true;
        stage.close();
    }

    /** Vuelca a {@code s} lo escrito en todos los pasos (sin guardar). */
    private void collect() {
        if (profileBox.getValue() != null) {
            s.profile = profileBox.getValue();
        }
        Settings.Connection conn = applyConnection();
        if (s.profile.equals(step2For)) {
            conn.regions = new ArrayList<>(regionList);
            conn.compartments = new ArrayList<>(compList);
            conn.defaultCompartmentId = defaultCompId;
        }
        s.maxPreviewMb = maxPreview.getValue();
        s.treeBatch = treeBatch.getValue();
        s.treeMaxRequests = treeMaxReq.getValue();
        s.listBatch = listBatch.getValue();
        s.listMaxRequests = listMaxReq.getValue();
        s.threads = threads.getValue();
        s.detectDelta = detectDelta.isSelected();
        s.countBeforeOps = countFirst.isSelected();
        s.showHidden = showHidden.isSelected();
        s.theme = themeBox.getValue() == null ? "SYSTEM" : themeBox.getValue().name();
        if (s.tempDir == null || s.tempDir.isBlank()) {
            s.tempDir = Settings.defaultTempDir();
        }
        s.language = languageBox.getValue() == null ? s.language : languageBox.getValue();
    }
}
