package io.github.edronald7.ocibe.ui;

import com.oracle.bmc.model.BmcException;
import io.github.edronald7.ocibe.core.oci.Entry;
import io.github.edronald7.ocibe.core.oci.LevelPage;
import io.github.edronald7.ocibe.core.oci.OciPath;
import io.github.edronald7.ocibe.core.settings.Settings;
import io.github.edronald7.ocibe.core.tasks.BulkTask;
import io.github.edronald7.ocibe.core.tasks.CopyMoveTask;
import io.github.edronald7.ocibe.core.tasks.DownloadTask;
import io.github.edronald7.ocibe.core.tasks.UploadTask;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.input.Dragboard;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.File;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Explorador principal.
 * Regla de oro: cada navegación lista UN nivel (delimiter "/") y por páginas; nunca se recorren subcarpetas.
 */
public final class MainWindow {

    record Loc(String region, String compartmentId, String bucket, String prefix) {
    }

    record Clip(List<BulkTask.Item> items, boolean move, String region, String bucket, String basePrefix) {
    }

    private final AppContext ctx;
    private final Stage stage;

    // estado de navegación
    String region;
    String compartmentId;
    String bucket;
    String prefix = "";
    private String filter = "";
    private String nextStart;
    private int pages;
    private int hiddenCount;
    private int generation;
    private final Deque<Loc> back = new ArrayDeque<>();
    private final Deque<Loc> forward = new ArrayDeque<>();
    private final ObservableList<Entry> items = FXCollections.observableArrayList();
    private final Map<String, String> bucketTiers = new HashMap<>();
    private List<String> buckets = List.of();
    private Clip clip;
    private boolean silentCombos;
    private final Set<BulkTask> seenFinished = new HashSet<>();
    private final ExecutorService deltaPool = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "ocibe-delta");
        t.setDaemon(true);
        return t;
    });

    // widgets
    private final ComboBox<String> profileBox = new ComboBox<>();
    private final ComboBox<String> regionBox = new ComboBox<>();
    private final ComboBox<Settings.CompartmentRef> compBox = new ComboBox<>();
    private final Button tasksBtn = new Button();
    private final TextField uriField = new TextField();
    private final TextField filterField = new TextField();
    private final Button backBtn = iconButton(Icons.BACK, "Atrás");
    private final Button fwdBtn = iconButton(Icons.FORWARD, "Adelante");
    private final Button upBtn = iconButton(Icons.UP, "Subir un nivel");
    private final Button newFolderBtn = toolButton("Nueva carpeta", Icons.NEW_FOLDER, false);
    private final Button uploadBtn = toolButton("Subir", Icons.UPLOAD, false);
    private final VBox favBox = new VBox(2);
    private final VBox bucketBox = new VBox(2);
    private final TreeView<FolderNode> tree = new TreeView<>();
    private final Label treeTitle = Fx.label("ÁRBOL", "section-title");
    private final HBox crumbs = new HBox(2);
    private final Label countLabel = Fx.label("", "muted", "small");
    private final TableView<Entry> table = new TableView<>(items);
    private final Label footerLabel = Fx.label("", "muted", "small");
    private final Button loadMoreBtn = Fx.button("Cargar más", "btn-outline-accent");
    private final Label loadMoreHint = Fx.label("o usa el filtro por prefijo para ir directo", "muted", "small");
    private final Label dropzone = Fx.label("Arrastra archivos aquí para subirlos a esta carpeta", "dropzone");
    private final Label tableEmpty = Fx.label("Selecciona un bucket a la izquierda", "muted");
    private final Circle connDot = new Circle(4, Color.web("#8A939C"));
    private final Label statusConn = new Label("Sin conexión");
    private final Label statusList = new Label("");
    private final Label statusTemp = new Label("");
    private DetailsPane details;
    private TasksWindow tasksWindow;
    private Runnable themeLook = () -> { };
    private int tick;

    public MainWindow(AppContext ctx, Stage stage) {
        this.ctx = ctx;
        this.stage = stage;
    }

    AppContext ctx() {
        return ctx;
    }

    Stage stage() {
        return stage;
    }

    public void show() {
        details = new DetailsPane(this);
        BorderPane root = new BorderPane();
        VBox top = new VBox(buildHeader(), buildNavbar());
        root.setTop(top);

        // Paneles redimensionables: los nombres de bucket y las rutas de un datalake suelen ser largos.
        Node side = buildSidebar();
        Node detailsNode = details.node();
        javafx.scene.control.SplitPane body = new javafx.scene.control.SplitPane(side, buildContent(), detailsNode);
        javafx.scene.control.SplitPane.setResizableWithParent(side, false);
        javafx.scene.control.SplitPane.setResizableWithParent(detailsNode, false);
        body.setStyle("-fx-padding: 0; -fx-background-color: transparent;");
        body.widthProperty().addListener(new javafx.beans.value.ChangeListener<>() {
            @Override
            public void changed(javafx.beans.value.ObservableValue<? extends Number> o, Number a, Number w) {
                if (w.doubleValue() > 0) {
                    body.setDividerPositions(260 / w.doubleValue(), 1 - 300 / w.doubleValue());
                    body.widthProperty().removeListener(this);
                }
            }
        });
        root.setCenter(body);
        root.setBottom(buildStatusbar());

        Scene scene = new Scene(root, 1280, 800);
        Fx.style(root);
        installShortcuts(scene);
        stage.setScene(scene);
        stage.setTitle("OCI Bucket Explorer");
        stage.setMinWidth(980);
        stage.setMinHeight(600);
        stage.setOnCloseRequest(e -> {
            e.consume();
            requestExit();
        });
        stage.focusedProperty().addListener((o, a, focused) -> {
            if (focused) {
                reloadIniIfChanged();
            }
        });
        iniStamp = ctx.store().iniLastModified();
        stage.show();

        Timeline timeline = new Timeline(new KeyFrame(Duration.millis(500), e -> onTick()));
        timeline.setCycleCount(Timeline.INDEFINITE);
        timeline.play();

        reloadProfiles();
        connect(ctx.settings().profile);
    }

    // =================================================================== construcción

    private Node buildHeader() {
        HBox h = new HBox(14);
        h.getStyleClass().add("header");
        h.setAlignment(Pos.CENTER_LEFT);
        Label oci = Fx.label("OCI", "app-title", "brand-oci");
        Label rest = Fx.label("Bucket Explorer", "app-title");
        HBox title = Fx.row(8, Brand.mark(24), Fx.row(4, oci, rest));
        Region sep = new Region();
        sep.getStyleClass().add("vsep");

        profileBox.setOnAction(e -> {
            if (!silentCombos && profileBox.getValue() != null && !profileBox.getValue().equals(ctx.settings().profile)) {
                ctx.settings().profile = profileBox.getValue();
                ctx.saveSettings();
                connect(profileBox.getValue());
            }
        });
        regionBox.setOnAction(e -> {
            if (!silentCombos && regionBox.getValue() != null && !regionBox.getValue().equals(region)) {
                region = regionBox.getValue();
                resetLocation();
                loadBuckets();
            }
        });
        compBox.setOnAction(e -> {
            if (!silentCombos && compBox.getValue() != null && !compBox.getValue().id.equals(compartmentId)) {
                compartmentId = compBox.getValue().id;
                resetLocation();
                loadBuckets();
            }
        });
        compBox.setPrefWidth(200);
        Button addComp = iconButton(Icons.PLUS, "Agregar compartment (alias + OCID)");
        addComp.setOnAction(e -> addCompartment());

        tasksBtn.getStyleClass().addAll("pill", "pill-idle");
        tasksBtn.setGraphic(Icons.stroke(Icons.SPINNER, 14, Color.web("#174AA6"), 2.5));
        tasksBtn.setText("Tareas");
        tasksBtn.setOnAction(e -> openTasks());

        Button themeBtn = iconButton(Icons.AUTO_THEME, "Tema");
        themeLook = () -> {
            Theme.Mode m = Theme.mode();
            String icon = m == Theme.Mode.SYSTEM ? Icons.AUTO_THEME : m == Theme.Mode.DARK ? Icons.MOON : Icons.SUN;
            themeBtn.setGraphic(Icons.stroke(icon, 16, Color.web("#59636E")));
            String detail = m == Theme.Mode.SYSTEM ? " (ahora " + (Theme.isDark() ? "oscuro" : "claro") + ")" : "";
            themeBtn.getTooltip().setText("Tema: " + m.label() + detail + " · clic para cambiar");
            themeBtn.setAccessibleText("Tema: " + m.label());
        };
        themeBtn.setOnAction(e -> {
            Theme.setMode(Theme.mode().next());
            ctx.settings().theme = Theme.mode().name();
            ctx.saveSettings();
            themeLook.run();
        });
        Theme.darkProperty().addListener((o, a, b) -> themeLook.run());
        themeLook.run();
        Button aboutBtn = iconButton(Icons.INFO, "Acerca de · soporte y código fuente");
        aboutBtn.setOnAction(e -> new AboutDialog(ctx, stage).showAndWait());
        Button settingsBtn = iconButton(Icons.GEAR, "Configuración");
        settingsBtn.setOnAction(e -> openSettings());
        Button exitBtn = iconButton(Icons.POWER, "Salir");
        exitBtn.setOnAction(e -> requestExit());

        h.getChildren().addAll(title, sep,
                labeled("Perfil", profileBox), labeled("Región", regionBox), labeled("Compartment", compBox), addComp,
                Fx.spacer(), tasksBtn, themeBtn, aboutBtn, settingsBtn, exitBtn);
        return h;
    }

    private static Node labeled(String text, Node control) {
        HBox b = Fx.row(6, Fx.label(text, "field-label"), control);
        return b;
    }

    private Node buildNavbar() {
        HBox h = new HBox(6);
        h.getStyleClass().add("navbar");
        h.setAlignment(Pos.CENTER_LEFT);
        backBtn.setOnAction(e -> goBack());
        fwdBtn.setOnAction(e -> goForward());
        upBtn.setOnAction(e -> goUp());
        Button refresh = iconButton(Icons.REFRESH, "Actualizar nivel (F5)");
        refresh.setOnAction(e -> loadLevel(false));

        Label ruta = Fx.label("RUTA", "section-title");
        uriField.getStyleClass().add("mono");
        uriField.setPromptText("oci://bucket@namespace/prefijo/");
        uriField.setOnAction(e -> goToUri(uriField.getText()));
        HBox.setHgrow(uriField, Priority.ALWAYS);
        Button copy = Fx.button("Copiar", "small-btn");
        copy.setTooltip(new Tooltip("Copiar URI"));
        copy.setOnAction(e -> Fx.copy(uriField.getText()));
        HBox path = Fx.row(8, ruta, uriField, copy);
        path.getStyleClass().add("path-box");
        HBox.setHgrow(path, Priority.ALWAYS);
        HBox.setMargin(path, new Insets(0, 0, 0, 4));

        filterField.setPromptText("Filtrar por prefijo, ej. dt=2025-11");
        filterField.setAccessibleText("Filtrar por prefijo");
        HBox.setHgrow(filterField, Priority.ALWAYS);
        PauseTransition debounce = new PauseTransition(Duration.millis(450));
        debounce.setOnFinished(e -> applyFilter());
        filterField.textProperty().addListener((o, a, b) -> debounce.playFromStart());
        filterField.setOnAction(e -> {
            debounce.stop();
            applyFilter();
        });
        Label server = Fx.badge("SERVIDOR", "badge-server");
        Tooltip.install(server, new Tooltip("El filtro se resuelve en OCI: solo se listan los nombres que empiezan así"));
        HBox search = Fx.row(8, Icons.stroke(Icons.SEARCH, 14, Color.web("#59636E")), filterField, server);
        search.getStyleClass().add("search-box");
        search.setPrefWidth(300);
        search.setMinWidth(220);

        h.getChildren().addAll(backBtn, fwdBtn, upBtn, refresh, path, search);
        updateNavButtons();
        return h;
    }

    private Node buildSidebar() {
        VBox side = new VBox(18);
        side.getStyleClass().add("sidebar");
        side.setPadding(new Insets(14, 10, 14, 10));
        side.setPrefWidth(252);
        side.setMinWidth(220);

        Button addFav = iconButton(Icons.PLUS, "Añadir ruta actual a favoritos (Ctrl+D)");
        addFav.setOnAction(e -> addFavorite());
        HBox favHead = Fx.row(0, Fx.label("FAVORITOS", "section-title"), Fx.spacer(), addFav);
        favHead.setPadding(new Insets(0, 0, 0, 8));
        VBox favSection = new VBox(2, favHead, favBox);

        ScrollPane bucketScroll = new ScrollPane(bucketBox);
        bucketScroll.setFitToWidth(true);
        bucketScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        bucketScroll.setMaxHeight(240);
        // ancho fijo al del panel: así los avisos largos calculan bien su alto en vez de quedar cortados
        bucketBox.prefWidthProperty().bind(bucketScroll.widthProperty().subtract(4));
        Label bucketsTitle = Fx.label("BUCKETS", "section-title");
        compBox.valueProperty().addListener((o, a, b) -> bucketsTitle.setText("BUCKETS" + (b == null ? "" : " · " + b.name)));
        VBox bucketSection = new VBox(4, padded(bucketsTitle), bucketScroll);

        tree.setShowRoot(true);
        tree.setCellFactory(tv -> new FolderCell());
        tree.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> {
            if (b != null && b.getValue() != null && !b.getValue().loading()) {
                navigate(new Loc(region, compartmentId, bucket, b.getValue().prefix()), true, false);
            }
        });
        VBox.setVgrow(tree, Priority.ALWAYS);
        VBox treeSection = new VBox(4, padded(treeTitle), tree);
        VBox.setVgrow(treeSection, Priority.ALWAYS);

        side.getChildren().addAll(favSection, bucketSection, treeSection);
        renderFavorites();
        return side;
    }

    private static Node padded(Node n) {
        HBox b = new HBox(n);
        b.setPadding(new Insets(0, 8, 2, 8));
        return b;
    }

    private Node buildContent() {
        VBox main = new VBox();
        main.getStyleClass().add("content");

        crumbs.getStyleClass().add("crumbs-bar");
        crumbs.setAlignment(Pos.CENTER_LEFT);

        Button newFolder = newFolderBtn;
        newFolder.setOnAction(e -> newFolder());
        Button upload = uploadBtn;
        upload.setOnAction(e -> uploadChooser());
        Region sep = new Region();
        sep.getStyleClass().add("vsep");
        Button copy = toolButton("Copiar", Icons.COPY, true);
        copy.setOnAction(e -> copyMove(false));
        Button move = toolButton("Mover", Icons.MOVE, true);
        move.setOnAction(e -> copyMove(true));
        Button rename = toolButton("Renombrar", Icons.RENAME, true);
        rename.setOnAction(e -> rename());
        Button delete = toolButton("Eliminar", Icons.TRASH, true);
        delete.getStyleClass().setAll("button", "btn-ghost-danger");
        delete.setGraphic(Icons.stroke(Icons.TRASH, 14, Color.web("#B42318")));
        delete.setOnAction(e -> delete());
        for (Button b : List.of(newFolder, upload, copy, move, rename, delete)) {
            b.setMinWidth(Region.USE_PREF_SIZE);
        }
        countLabel.setMinWidth(0);
        HBox toolbar = Fx.row(6, newFolder, upload, sep, copy, move, rename, delete, Fx.spacer(), countLabel);
        toolbar.getStyleClass().add("toolbar-bar");

        var noSel = table.getSelectionModel().selectedItemProperty().isNull();
        copy.disableProperty().bind(noSel);
        move.disableProperty().bind(noSel);
        delete.disableProperty().bind(noSel);
        rename.disableProperty().bind(javafx.beans.binding.Bindings.size(table.getSelectionModel().getSelectedItems()).isNotEqualTo(1));

        buildTable();
        VBox.setVgrow(table, Priority.ALWAYS);

        VBox.setMargin(dropzone, new Insets(10, 16, 10, 16));
        dropzone.setMaxWidth(Double.MAX_VALUE);
        dropzone.setGraphic(Icons.stroke(Icons.UPLOAD, 14, Color.web("#59636E")));
        installDrop(dropzone);

        loadMoreBtn.setOnAction(e -> loadLevel(true));
        HBox footer = Fx.row(12, footerLabel, loadMoreBtn, loadMoreHint);
        footer.getStyleClass().add("footerbar");
        setLoadMoreVisible(false);

        main.getChildren().addAll(crumbs, toolbar, table, dropzone, footer);
        renderCrumbs();
        return main;
    }

    private void buildTable() {
        table.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        table.setPlaceholder(tableEmpty);

        TableColumn<Entry, Entry> name = new TableColumn<>();
        Label nameHead = new Label("Nombre");
        Tooltip.install(nameHead, new Tooltip("El orden se aplica solo a los elementos ya cargados"));
        name.setGraphic(nameHead);
        name.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue()));
        name.setComparator(Comparator.comparing((Entry e) -> !e.isFolder()).thenComparing(Entry::name, String.CASE_INSENSITIVE_ORDER));
        name.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Entry e, boolean empty) {
                super.updateItem(e, empty);
                if (empty || e == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                Label n = Fx.label(e.name(), "mono");
                n.setMinWidth(0);
                HBox box = Fx.row(8, e.isFolder() ? Icons.folder(16) : Icons.file(16), n);
                if (Boolean.TRUE.equals(e.delta())) {
                    box.getChildren().add(Fx.badge("DELTA", "badge-delta"));
                }
                setGraphic(box);
                setText(null);
            }
        });

        TableColumn<Entry, String> type = new TableColumn<>("Tipo");
        type.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().typeLabel()));
        type.setCellFactory(col -> styledCell("muted-cell"));
        type.setPrefWidth(120);

        TableColumn<Entry, Entry> size = new TableColumn<>("Tamaño");
        size.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue()));
        size.setComparator(Comparator.comparingLong(Entry::size));
        size.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Entry e, boolean empty) {
                super.updateItem(e, empty);
                getStyleClass().removeAll("big-cell");
                if (!getStyleClass().contains("num-cell")) {
                    getStyleClass().add("num-cell");
                }
                if (empty || e == null) {
                    setText(null);
                    return;
                }
                setText(e.isFolder() ? "—" : Fx.bytes(e.size()));
                if (!e.isFolder() && e.kind() != Entry.Kind.OTHER && e.size() > ctx.settings().maxPreviewBytes()) {
                    getStyleClass().add("big-cell");
                }
            }
        });
        size.setPrefWidth(90);

        TableColumn<Entry, Instant> mod = new TableColumn<>("Modificado");
        mod.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().modified()));
        mod.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Instant i, boolean empty) {
                super.updateItem(i, empty);
                if (!getStyleClass().contains("muted-cell")) {
                    getStyleClass().add("muted-cell");
                }
                setText(empty ? null : Fx.date(i));
            }
        });
        mod.setPrefWidth(130);

        TableColumn<Entry, String> tier = new TableColumn<>("Clase");
        tier.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().storageTier() == null ? "—" : c.getValue().storageTier()));
        tier.setCellFactory(col -> styledCell("muted-cell"));
        tier.setPrefWidth(100);

        name.prefWidthProperty().bind(table.widthProperty().subtract(type.widthProperty()).subtract(size.widthProperty())
                .subtract(mod.widthProperty()).subtract(tier.widthProperty()).subtract(18));
        table.getColumns().setAll(List.of(name, type, size, mod, tier));

        table.setRowFactory(tv -> {
            TableRow<Entry> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2 && !row.isEmpty()) {
                    open(row.getItem());
                }
            });
            return row;
        });
        table.setContextMenu(buildContextMenu());
        table.getSelectionModel().getSelectedItems().addListener((ListChangeListener<Entry>) c -> onSelection());
        table.setOnKeyPressed(this::onTableKey);
        installDrop(table);
    }

    private <T> TableCell<Entry, T> styledCell(String cls) {
        TableCell<Entry, T> cell = new TableCell<>() {
            @Override
            protected void updateItem(T v, boolean empty) {
                super.updateItem(v, empty);
                setText(empty || v == null ? null : v.toString());
            }
        };
        cell.getStyleClass().add(cls);
        return cell;
    }

    private ContextMenu buildContextMenu() {
        MenuItem open = new MenuItem("Abrir / vista previa");
        open.setOnAction(e -> selected().stream().findFirst().ifPresent(this::open));
        MenuItem copy = new MenuItem("Copiar a…");
        copy.setOnAction(e -> copyMove(false));
        MenuItem move = new MenuItem("Mover a…");
        move.setOnAction(e -> copyMove(true));
        MenuItem rename = new MenuItem("Renombrar (F2)");
        rename.setOnAction(e -> rename());
        MenuItem del = new MenuItem("Eliminar…");
        del.setOnAction(e -> delete());
        MenuItem uri = new MenuItem("Copiar URI oci://");
        uri.setOnAction(e -> copyUris());
        MenuItem par = new MenuItem("Crear enlace pre-autenticado (PAR)…");
        par.setOnAction(e -> selected().stream().filter(x -> !x.isFolder()).findFirst().ifPresent(this::createPar));
        MenuItem dl = new MenuItem("Descargar a…");
        dl.setOnAction(e -> download(selected()));
        ContextMenu m = new ContextMenu(open, new SeparatorMenuItem(), copy, move, rename, del, new SeparatorMenuItem(), uri, par, dl);
        m.setOnShowing(e -> {
            List<Entry> s = selected();
            boolean none = s.isEmpty();
            open.setDisable(s.size() != 1);
            copy.setDisable(none);
            move.setDisable(none);
            del.setDisable(none);
            rename.setDisable(s.size() != 1);
            uri.setDisable(none);
            par.setDisable(s.size() != 1 || s.get(0).isFolder());
            dl.setDisable(none);
        });
        return m;
    }

    private Node buildStatusbar() {
        HBox s = new HBox(16);
        s.getStyleClass().add("statusbar");
        s.setAlignment(Pos.CENTER_LEFT);
        statusConn.setGraphic(connDot);
        statusConn.setGraphicTextGap(6);
        s.getChildren().addAll(statusConn, statusList, Fx.spacer(), statusTemp);
        return s;
    }

    private static Button iconButton(String path, String tooltip) {
        Button b = new Button();
        b.getStyleClass().setAll("button", "icon-btn");
        b.setGraphic(Icons.stroke(path, 16, Color.web("#59636E")));
        b.setTooltip(new Tooltip(tooltip));
        b.setAccessibleText(tooltip);
        return b;
    }

    private static Button toolButton(String text, String icon, boolean ghost) {
        Button b = new Button(text);
        b.setMnemonicParsing(false);
        if (ghost) {
            b.getStyleClass().setAll("button", "btn-ghost");
        }
        b.setGraphic(Icons.stroke(icon, 14, Color.web("#1B1F24")));
        return b;
    }

    // =================================================================== conexión y contexto

    private void reloadProfiles() {
        silentCombos = true;
        try {
            List<String> profiles = io.github.edronald7.ocibe.core.oci.OciSession.listProfiles(ctx.settings().configPath);
            profileBox.getItems().setAll(profiles);
            profileBox.setValue(ctx.settings().profile);
        } finally {
            silentCombos = false;
        }
    }

    void connect(String profile) {
        try {
            ctx.connect(profile);
        } catch (RuntimeException ex) {
            setConn(false, "Sin conexión · " + profile);
            Fx.error(stage, "No se pudo leer el perfil " + profile, ex);
            return;
        }
        applyProfileConfig(null, null);
        setConn(null, "Conectando · " + profile + "…");
        resetLocation();
        Fx.run(() -> ctx.os().namespace(), ns -> {
            setConn(true, "Conectado · " + profile + " · namespace " + ns);
            refreshUri();
            loadBuckets();
        }, err -> {
            setConn(false, "Sin conexión · " + profile);
            Button fix = Fx.button("Revisar conexión…", "btn-outline-accent");
            fix.setMaxWidth(Double.MAX_VALUE);
            fix.setOnAction(e -> openSettings());
            bucketBox.getChildren().setAll(new VBox(8, Fx.note("Sin conexión con OCI. Revisa el tenancy, la región y la clave del perfil.", "warn"), fix));
            Fx.error(stage, "No se pudo conectar con OCI", err);
        });
    }

    /**
     * Rellena los selectores de región y compartment con la conexión del perfil (config.ini).
     * Si se indican, intenta conservar la región y el compartment actuales.
     */
    private void applyProfileConfig(String keepRegion, String keepCompartment) {
        Settings.Connection pc = ctx.settings().connections.getOrDefault(ctx.settings().profile, new Settings.Connection());
        silentCombos = true;
        try {
            String profileRegion = ctx.session().profileRegion();
            List<String> regions = new ArrayList<>(pc.regions);
            if (!regions.contains(profileRegion)) {
                regions.add(0, profileRegion);
            }
            regionBox.getItems().setAll(regions);
            region = keepRegion != null && regions.contains(keepRegion) ? keepRegion : profileRegion;
            regionBox.setValue(region);

            List<Settings.CompartmentRef> comps = new ArrayList<>(pc.compartments);
            if (comps.isEmpty()) {
                comps.add(new Settings.CompartmentRef(ctx.session().tenancyId(), "(raíz)"));
            }
            compBox.getItems().setAll(comps);
            String want = keepCompartment != null ? keepCompartment : pc.defaultCompartmentId;
            Settings.CompartmentRef def = comps.stream().filter(c -> c.id.equals(want)).findFirst().orElse(comps.get(0));
            compBox.setValue(def);
            compartmentId = def.id;
        } finally {
            silentCombos = false;
        }
    }

    /** Si config.ini cambió en disco (edición a mano), se relee y se reconecta solo si cambió lo esencial. */
    private long iniStamp;

    private void reloadIniIfChanged() {
        long stamp = ctx.store().iniLastModified();
        if (stamp == 0 || stamp == iniStamp) {
            return;
        }
        iniStamp = stamp;
        Settings.Connection before = copyOf(ctx.settings().connections.get(ctx.settings().profile));
        try {
            ctx.store().reloadIni(ctx.settings());
        } catch (RuntimeException ex) {
            Fx.error(stage, "config.ini tiene un error", ex);
            return;
        }
        Settings.Connection after = ctx.settings().connections.get(ctx.settings().profile);
        boolean reconnect = before == null || after == null
                || !Objects.equals(before.tenancyId, after.tenancyId)
                || !Objects.equals(before.region, after.region)
                || !Objects.equals(before.namespace, after.namespace);
        if (reconnect) {
            statusList.setText("config.ini cambió · reconectando");
            connect(ctx.settings().profile);
        } else {
            String keepR = region;
            String keepC = compartmentId;
            applyProfileConfig(keepR, keepC);
            if (!Objects.equals(keepC, compartmentId) || !Objects.equals(keepR, region)) {
                resetLocation();
                loadBuckets();
            }
            statusList.setText("config.ini releído");
        }
    }

    private static Settings.Connection copyOf(Settings.Connection c) {
        return c == null ? null : new com.fasterxml.jackson.databind.ObjectMapper().convertValue(c, Settings.Connection.class);
    }

    /** "+" junto al selector: agrega un compartment (alias + OCID) y lo guarda en config.ini. */
    private void addCompartment() {
        AddCompartmentDialog d = new AddCompartmentDialog(ctx, stage, region);
        Settings.CompartmentRef ref = d.showAndGet();
        if (ref == null) {
            return;
        }
        Settings.Connection pc = ctx.settings().current();
        // la raíz implícita deja de mostrarse en cuanto hay compartments reales
        pc.compartments.removeIf(c -> c.id.equals(ref.id));
        pc.compartments.add(ref);
        if (pc.defaultCompartmentId == null || d.makeDefault()) {
            pc.defaultCompartmentId = ref.id;
        }
        ctx.store().saveIni(ctx.settings().connections);
        iniStamp = ctx.store().iniLastModified();
        applyProfileConfig(region, ref.id);
        resetLocation();
        loadBuckets();
    }

    private void setConn(Boolean ok, String text) {
        connDot.setFill(Color.web(ok == null ? "#8A939C" : ok ? "#1A7F37" : "#B42318"));
        statusConn.setText(text);
    }

    private void resetLocation() {
        generation++;
        bucket = null;
        prefix = "";
        filter = "";
        nextStart = null;
        items.clear();
        back.clear();
        forward.clear();
        tree.setRoot(null);
        treeTitle.setText("ÁRBOL");
        tableEmpty.setText("Selecciona un bucket a la izquierda");
        refreshUri();
        renderCrumbs();
        updateFooter();
        updateNavButtons();
    }

    private void loadBuckets() {
        bucketBox.getChildren().setAll(Fx.label("Cargando buckets…", "muted", "small"));
        String r = region;
        String c = compartmentId;
        Fx.run(() -> ctx.os().listBuckets(r, c), list -> {
            if (!Objects.equals(r, region) || !Objects.equals(c, compartmentId)) {
                return;
            }
            buckets = list;
            renderBuckets();
            if (list.size() <= 50) {
                for (String b : list) {
                    Fx.run(() -> ctx.os().bucketStorageTier(r, b), tier -> {
                        bucketTiers.put(r + "/" + b, tier);
                        renderBuckets();
                    }, err -> { });
                }
            }
        }, err -> {
            bucketBox.getChildren().setAll(Fx.note("No se pudieron listar los buckets: " + Fx.message(err), "danger"));
        });
    }

    private void renderBuckets() {
        bucketBox.getChildren().clear();
        if (buckets.isEmpty()) {
            bucketBox.getChildren().add(Fx.label("No hay buckets en este compartment", "muted", "small"));
            return;
        }
        for (String b : buckets) {
            Label name = new Label(b);
            HBox content = Fx.row(8, Icons.stroke(Icons.DRIVE, 16, Color.web("#59636E")), name);
            String tier = bucketTiers.get(region + "/" + b);
            if (tier != null && !"Standard".equalsIgnoreCase(tier)) {
                content.getChildren().addAll(Fx.spacer(), Fx.badge(tier, "badge-archive"));
            }
            Button btn = new Button();
            btn.setGraphic(content);
            content.prefWidthProperty().bind(btn.widthProperty().subtract(20));
            btn.getStyleClass().setAll("button", "side-item");
            btn.setTooltip(new Tooltip(b + (tier != null ? " · " + tier : "")));
            if (b.equals(bucket)) {
                btn.getStyleClass().add("active");
            }
            btn.setMaxWidth(Double.MAX_VALUE);
            btn.setOnAction(e -> navigate(new Loc(region, compartmentId, b, ""), true, true));
            MenuItem open = new MenuItem("Abrir");
            open.setOnAction(e -> navigate(new Loc(region, compartmentId, b, ""), true, true));
            MenuItem replicate = new MenuItem("Replicar o mover bucket…");
            replicate.setOnAction(e -> replicateBucket(b));
            MenuItem copyUri = new MenuItem("Copiar URI oci://");
            copyUri.setOnAction(e -> Fx.copy(OciPath.format(b, safeNamespace(), "")));
            btn.setContextMenu(new ContextMenu(open, replicate, new SeparatorMenuItem(), copyUri));
            bucketBox.getChildren().add(btn);
        }
    }

    private void renderFavorites() {
        favBox.getChildren().clear();
        List<Settings.Favorite> favs = ctx.settings().favorites;
        if (favs.isEmpty()) {
            Label hint = Fx.label("Guarda rutas frecuentes con + o Ctrl+D", "muted", "small");
            hint.setPadding(new Insets(0, 8, 0, 8));
            hint.setWrapText(true);
            favBox.getChildren().add(hint);
            return;
        }
        for (Settings.Favorite f : favs) {
            Label l = Fx.label(f.label, "bold");
            l.setGraphic(Icons.filled(Icons.STAR, 13, Color.web("#E8A317"), Color.web("#B07A0C")));
            Label sub = Fx.label(f.bucket + "/" + f.prefix, "side-sub", "mono");
            sub.setPadding(new Insets(0, 0, 0, 19));
            VBox v = new VBox(1, l, sub);
            Button btn = new Button();
            btn.setGraphic(v);
            btn.getStyleClass().setAll("button", "side-item");
            if (Objects.equals(f.bucket, bucket) && Objects.equals(f.prefix, prefix)) {
                btn.getStyleClass().add("active");
            }
            btn.setMaxWidth(Double.MAX_VALUE);
            btn.setTooltip(new Tooltip(OciPath.format(f.bucket, null, f.prefix) + "\n" + f.region));
            btn.setOnAction(e -> openFavorite(f));
            MenuItem remove = new MenuItem("Quitar de favoritos");
            remove.setOnAction(e -> {
                ctx.settings().favorites.remove(f);
                ctx.saveSettings();
                renderFavorites();
            });
            btn.setContextMenu(new ContextMenu(remove));
            favBox.getChildren().add(btn);
        }
    }

    private void openFavorite(Settings.Favorite f) {
        boolean ctxChange = !Objects.equals(f.region, region) || !Objects.equals(f.compartmentId, compartmentId);
        if (ctxChange) {
            silentCombos = true;
            try {
                if (!regionBox.getItems().contains(f.region)) {
                    regionBox.getItems().add(f.region);
                }
                regionBox.setValue(f.region);
                region = f.region;
                compBox.getItems().stream().filter(c -> c.id.equals(f.compartmentId)).findFirst().ifPresent(compBox::setValue);
                compartmentId = f.compartmentId;
            } finally {
                silentCombos = false;
            }
            loadBuckets();
        }
        navigate(new Loc(f.region, f.compartmentId, f.bucket, f.prefix), true, true);
    }

    private void addFavorite() {
        if (bucket == null) {
            return;
        }
        String suggestion = prefix.isEmpty() ? bucket : stripSlash(new Entry(prefix, true, 0, null, null, null).name());
        TextInputDialog d = new TextInputDialog(suggestion);
        d.initOwner(stage);
        d.setTitle("Añadir a favoritos");
        d.setHeaderText(OciPath.format(bucket, null, prefix));
        d.setContentText("Nombre:");
        Fx.style(d.getDialogPane());
        d.showAndWait().filter(s -> !s.isBlank()).ifPresent(label -> {
            ctx.settings().favorites.add(new Settings.Favorite(label.trim(), region, compartmentId, bucket, prefix));
            ctx.saveSettings();
            renderFavorites();
        });
    }

    private static String stripSlash(String s) {
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    // =================================================================== navegación

    Loc current() {
        return new Loc(region, compartmentId, bucket, prefix);
    }

    void navigate(Loc to, boolean push, boolean resetTree) {
        if (to.bucket() == null) {
            return;
        }
        if (Objects.equals(to.bucket(), bucket) && Objects.equals(to.prefix(), prefix) && Objects.equals(to.region(), region)) {
            return;
        }
        if (push && bucket != null) {
            back.push(current());
            forward.clear();
        }
        boolean bucketChanged = !Objects.equals(to.bucket(), bucket) || !Objects.equals(to.region(), region);
        region = to.region();
        compartmentId = to.compartmentId();
        bucket = to.bucket();
        prefix = to.prefix() == null ? "" : to.prefix();
        filter = "";
        if (!filterField.getText().isEmpty()) {
            filterField.setText("");
        }
        if (bucketChanged || resetTree) {
            rebuildTree();
            renderBuckets();
        }
        renderFavorites();
        refreshUri();
        renderCrumbs();
        updateNavButtons();
        loadLevel(false);
    }

    void openFolder(String folderPrefix) {
        navigate(new Loc(region, compartmentId, bucket, folderPrefix), true, false);
    }

    private void goBack() {
        if (!back.isEmpty()) {
            forward.push(current());
            navigate(back.pop(), false, false);
        }
    }

    private void goForward() {
        if (!forward.isEmpty()) {
            back.push(current());
            navigate(forward.pop(), false, false);
        }
    }

    private void goUp() {
        if (bucket != null && !prefix.isEmpty()) {
            openFolder(OciPath.parentOf(prefix));
        }
    }

    private void goToUri(String text) {
        try {
            OciPath p = OciPath.parse(text);
            navigate(new Loc(region, compartmentId, p.bucket(), p.prefix()), true, false);
        } catch (IllegalArgumentException ex) {
            Fx.error(stage, "Ruta no válida", ex);
            refreshUri();
        }
    }

    private void applyFilter() {
        String f = filterField.getText() == null ? "" : filterField.getText();
        if (!f.equals(filter) && bucket != null) {
            filter = f;
            loadLevel(false);
        }
    }

    private void updateNavButtons() {
        backBtn.setDisable(back.isEmpty());
        fwdBtn.setDisable(forward.isEmpty());
        upBtn.setDisable(bucket == null || prefix.isEmpty());
        newFolderBtn.setDisable(bucket == null);
        uploadBtn.setDisable(bucket == null);
    }

    private void refreshUri() {
        if (bucket == null) {
            uriField.setText("");
            return;
        }
        String ns = null;
        try {
            ns = ctx.session() == null ? null : ctx.os().namespace();
        } catch (RuntimeException ignored) {
            // aún sin conexión
        }
        uriField.setText(OciPath.format(bucket, ns, prefix));
    }

    private void renderCrumbs() {
        crumbs.getChildren().clear();
        if (bucket == null) {
            crumbs.getChildren().add(Fx.label("Sin bucket seleccionado", "muted"));
            return;
        }
        Button b = new Button(bucket);
        b.setMnemonicParsing(false);
        b.getStyleClass().setAll("button", "crumb", "crumb-bucket");
        b.setGraphic(Icons.stroke(Icons.DRIVE, 14, Color.web("#59636E")));
        b.setOnAction(e -> openFolder(""));
        crumbs.getChildren().add(b);
        String[] parts = prefix.isEmpty() ? new String[0] : prefix.substring(0, prefix.length() - 1).split("/");
        StringBuilder acc = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            acc.append(parts[i]).append('/');
            String target = acc.toString();
            crumbs.getChildren().add(Fx.label("/", "crumb-sep"));
            Button c = new Button(parts[i]);
            c.setMnemonicParsing(false); // "_" es habitual en nombres de datalake (raw_zone, dt_2025…)
            c.getStyleClass().setAll("button", "crumb");
            if (i == parts.length - 1) {
                c.getStyleClass().add("crumb-current");
            }
            c.setOnAction(e -> openFolder(target));
            crumbs.getChildren().add(c);
        }
    }

    // =================================================================== árbol lateral (carga por partes)

    record FolderNode(String prefix, String label, boolean more, boolean loading) {
    }

    private void rebuildTree() {
        treeTitle.setText("ÁRBOL · " + bucket);
        FolderItem root = new FolderItem(new FolderNode("", bucket, false, false));
        tree.setRoot(root);
        root.setExpanded(true);
    }

    private final class FolderItem extends TreeItem<FolderNode> {
        private boolean loaded;

        FolderItem(FolderNode n) {
            super(n);
            if (!n.more() && !n.loading()) {
                expandedProperty().addListener((o, a, b) -> {
                    if (b && !loaded) {
                        load();
                    }
                });
            }
        }

        @Override
        public boolean isLeaf() {
            FolderNode n = getValue();
            return n.more() || n.loading() || (loaded && getChildren().isEmpty());
        }

        private void load() {
            loaded = true;
            getChildren().setAll(new FolderItem(new FolderNode(getValue().prefix(), "Cargando…", false, true)));
            String r = region;
            String b = bucket;
            String p = getValue().prefix();
            Fx.run(() -> ctx.os().listFolders(r, b, p, 200), page -> {
                List<TreeItem<FolderNode>> children = new ArrayList<>();
                for (Entry e : page.entries()) {
                    children.add(new FolderItem(new FolderNode(e.key(), stripSlash(e.name()), false, false)));
                }
                if (page.hasMore()) {
                    children.add(new FolderItem(new FolderNode(p, "+ más carpetas · ver en la lista", true, false)));
                }
                getChildren().setAll(children);
            }, err -> getChildren().clear());
        }
    }

    private static final class FolderCell extends TreeCell<FolderNode> {
        @Override
        protected void updateItem(FolderNode n, boolean empty) {
            super.updateItem(n, empty);
            getStyleClass().remove("tree-more");
            if (empty || n == null) {
                setText(null);
                setGraphic(null);
                return;
            }
            setText(n.label());
            if (n.more()) {
                getStyleClass().add("tree-more");
                setGraphic(null);
            } else if (n.loading()) {
                setGraphic(null);
            } else {
                setGraphic(n.prefix().isEmpty() ? Icons.stroke(Icons.DRIVE, 14, Color.web("#59636E")) : Icons.folder(14));
            }
        }
    }

    // =================================================================== listado

    void loadLevel(boolean append) {
        if (bucket == null || ctx.os() == null) {
            return;
        }
        int g = ++generation;
        String start = append ? nextStart : null;
        if (!append) {
            pages = 0;
            hiddenCount = 0;
            nextStart = null;
        }
        footerLabel.setText("Cargando…");
        tableEmpty.setText("Cargando…");
        loadMoreBtn.setDisable(true);
        String r = region;
        String b = bucket;
        String p = prefix;
        String f = filter;
        Settings s = ctx.settings();
        Fx.run(() -> ctx.os().listLevel(r, b, p, f, start, s.pageSize, s.showHidden), page -> {
            if (g != generation) {
                return;
            }
            if (append) {
                items.addAll(page.entries());
            } else {
                items.setAll(page.entries());
                table.getSelectionModel().clearSelection();
                if (!items.isEmpty()) {
                    table.scrollTo(0);
                }
            }
            nextStart = page.nextStart();
            pages++;
            hiddenCount += page.hiddenCount();
            tableEmpty.setText(f.isEmpty() ? "Carpeta vacía" : "Nada empieza por «" + f + "» en este nivel");
            loadMoreBtn.setDisable(false);
            updateFooter();
            onSelection();
            if (s.detectDelta) {
                detectDelta(page, g, r, b);
            }
        }, err -> {
            if (g != generation) {
                return;
            }
            loadMoreBtn.setDisable(false);
            footerLabel.setText("Error al listar");
            tableEmpty.setText("No se pudo listar este nivel");
            Fx.error(stage, "No se pudo listar " + OciPath.format(b, null, p), err);
        });
    }

    private void updateFooter() {
        int n = items.size();
        boolean more = nextStart != null;
        String text;
        if (bucket == null) {
            text = "";
        } else if (more) {
            text = Fx.num(n) + " elementos cargados · el servidor tiene más";
        } else {
            text = Fx.num(n) + " elementos · nivel completo (" + pages + (pages == 1 ? " petición)" : " peticiones)");
        }
        if (hiddenCount > 0) {
            text += " · " + hiddenCount + " ocultos";
        }
        if (!filter.isEmpty()) {
            text = "Filtro «" + filter + "» · " + text;
        }
        footerLabel.setText(text);
        loadMoreBtn.setText("Cargar " + Fx.num(ctx.settings().pageSize) + " más");
        setLoadMoreVisible(more);
        statusList.setText(bucket == null ? "" : "Listado de un nivel (delimiter \"/\") · " + pages
                + (pages == 1 ? " página" : " páginas") + " · no se recorren subcarpetas");
        updateCount();
    }

    private void setLoadMoreVisible(boolean v) {
        loadMoreBtn.setVisible(v);
        loadMoreBtn.setManaged(v);
        loadMoreHint.setVisible(v);
        loadMoreHint.setManaged(v);
    }

    private void updateCount() {
        int sel = table.getSelectionModel().getSelectedItems().size();
        countLabel.setText(bucket == null ? "" : Fx.num(items.size()) + (nextStart != null ? "+" : "") + " elementos · "
                + sel + (sel == 1 ? " seleccionado" : " seleccionados"));
    }

    /** Una petición (limit=1) por carpeta, con tope, para marcar tablas Delta en la lista. */
    private void detectDelta(LevelPage page, int g, String r, String b) {
        List<Entry> folders = page.entries().stream()
                .filter(Entry::isFolder)
                .filter(e -> e.delta() == null && !e.name().equals("_delta_log/"))
                .limit(200)
                .toList();
        for (Entry e : folders) {
            deltaPool.execute(() -> {
                if (g != generation) {
                    return;
                }
                try {
                    boolean d = ctx.delta().isDeltaTable(r, b, e.key());
                    e.setDelta(d);
                    if (d) {
                        Platform.runLater(() -> {
                            if (g == generation) {
                                table.refresh();
                                details.refreshIfShowing(e);
                            }
                        });
                    }
                } catch (RuntimeException ex) {
                    e.setDelta(false);
                }
            });
        }
    }

    // =================================================================== selección y acciones

    List<Entry> selected() {
        return new ArrayList<>(table.getSelectionModel().getSelectedItems());
    }

    private void onSelection() {
        updateCount();
        details.update(selected());
    }

    void open(Entry e) {
        if (e.isFolder()) {
            openFolder(e.key());
        } else {
            preview(e);
        }
    }

    void preview(Entry e) {
        new Previewer(ctx, stage, region, bucket, e).start();
    }

    private void onTableKey(KeyEvent e) {
        KeyCombination copyK = new KeyCodeCombination(KeyCode.C, KeyCombination.SHORTCUT_DOWN);
        KeyCombination cutK = new KeyCodeCombination(KeyCode.X, KeyCombination.SHORTCUT_DOWN);
        KeyCombination pasteK = new KeyCodeCombination(KeyCode.V, KeyCombination.SHORTCUT_DOWN);
        KeyCombination delMac = new KeyCodeCombination(KeyCode.BACK_SPACE, KeyCombination.SHORTCUT_DOWN);
        KeyCombination upK = new KeyCodeCombination(KeyCode.UP, KeyCombination.SHORTCUT_DOWN);
        List<Entry> s = selected();
        if (copyK.match(e)) {
            setClip(false);
        } else if (cutK.match(e)) {
            setClip(true);
        } else if (pasteK.match(e)) {
            paste();
        } else if (delMac.match(e) || e.getCode() == KeyCode.DELETE) {
            delete();
        } else if (upK.match(e) || (e.getCode() == KeyCode.BACK_SPACE && !e.isShortcutDown())) {
            goUp();
        } else if (e.getCode() == KeyCode.ENTER && s.size() == 1) {
            open(s.get(0));
        } else if (e.getCode() == KeyCode.SPACE && s.size() == 1 && !s.get(0).isFolder()) {
            preview(s.get(0));
        } else if (e.getCode() == KeyCode.F2) {
            rename();
        } else {
            return;
        }
        e.consume();
    }

    private void installShortcuts(Scene scene) {
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.L, KeyCombination.SHORTCUT_DOWN), () -> {
            uriField.requestFocus();
            uriField.selectAll();
        });
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F, KeyCombination.SHORTCUT_DOWN), () -> {
            filterField.requestFocus();
            filterField.selectAll();
        });
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.D, KeyCombination.SHORTCUT_DOWN), this::addFavorite);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F5), () -> loadLevel(false));
    }

    private List<BulkTask.Item> toItems(List<Entry> entries) {
        return entries.stream().map(e -> new BulkTask.Item(e.key(), e.isFolder(), e.size())).toList();
    }

    private void setClip(boolean move) {
        List<Entry> s = selected();
        if (!s.isEmpty()) {
            clip = new Clip(toItems(s), move, region, bucket, prefix);
            statusList.setText(s.size() + " elemento(s) " + (move ? "cortados" : "copiados") + " · Ctrl+V para pegar en otra carpeta");
        }
    }

    private void paste() {
        if (clip == null || bucket == null) {
            return;
        }
        CopyMoveDialog d = new CopyMoveDialog(ctx, stage, clip.region(), clip.bucket(), clip.basePrefix(), clip.items(), clip.move(),
                new CopyMoveDialog.Destination(region, compartmentId, bucket, prefix), compBox.getItems());
        if (d.showAndSubmit()) {
            if (clip.move()) {
                clip = null;
            }
            openTasks();
        }
    }

    void copyMove(boolean move) {
        List<Entry> s = selected();
        if (s.isEmpty()) {
            return;
        }
        CopyMoveDialog d = new CopyMoveDialog(ctx, stage, region, bucket, prefix, toItems(s), move,
                new CopyMoveDialog.Destination(region, compartmentId, bucket, prefix), compBox.getItems());
        if (d.showAndSubmit()) {
            openTasks();
        }
    }

    void delete() {
        List<Entry> s = selected();
        if (s.isEmpty()) {
            return;
        }
        DeleteDialog d = new DeleteDialog(ctx, stage, region, bucket, prefix, s);
        if (d.showAndConfirm()) {
            if (d.submittedAsTask()) {
                openTasks();
            } else {
                loadLevel(false);
            }
        }
    }

    void rename() {
        List<Entry> s = selected();
        if (s.size() != 1) {
            return;
        }
        Entry e = s.get(0);
        String current = stripSlash(e.name());
        TextInputDialog d = new TextInputDialog(current);
        d.initOwner(stage);
        d.setTitle("Renombrar");
        d.setHeaderText(e.isFolder()
                ? "Renombrar la carpeta " + e.name() + "\nOCI no tiene carpetas reales: se renombra cada objeto que contiene, en la cola de tareas."
                : "Renombrar " + e.name());
        d.setContentText("Nuevo nombre:");
        Fx.style(d.getDialogPane());
        Optional<String> res = d.showAndWait();
        if (res.isEmpty()) {
            return;
        }
        String newName = res.get().trim();
        if (newName.isEmpty() || newName.equals(current)) {
            return;
        }
        if (newName.contains("/")) {
            Fx.info(stage, "Nombre no válido", "El nombre no puede contener «/». Para cambiar de carpeta usa Mover.");
            return;
        }
        if (e.isFolder()) {
            String newPrefix = prefix + newName + "/";
            CopyMoveTask t = new CopyMoveTask(ctx.os(), "RENOMBRAR", bucket + "/" + e.key() + " → " + newName + "/", region,
                    region, bucket, List.of(new BulkTask.Item(e.key(), true, -1)), e.key(),
                    region, bucket, newPrefix, true, CopyMoveTask.Conflict.SKIP);
            ctx.tasks().submit(t);
            openTasks();
        } else {
            String r = region;
            String b = bucket;
            Fx.run(() -> {
                ctx.os().rename(r, b, e.key(), prefix + newName, false);
                return null;
            }, ok -> loadLevel(false), err -> {
                if (err instanceof BmcException be && be.getStatusCode() == 412) {
                    Fx.info(stage, "Ya existe", "Ya hay un objeto llamado «" + newName + "» en esta carpeta.");
                } else {
                    Fx.error(stage, "No se pudo renombrar", err);
                }
            });
        }
    }

    private void newFolder() {
        if (bucket == null) {
            return;
        }
        TextInputDialog d = new TextInputDialog();
        d.initOwner(stage);
        d.setTitle("Nueva carpeta");
        d.setHeaderText("Nueva carpeta en " + OciPath.format(bucket, null, prefix));
        d.setContentText("Nombre:");
        Fx.style(d.getDialogPane());
        d.showAndWait().map(String::trim).filter(s -> !s.isEmpty()).ifPresent(name -> {
            if (name.contains("/")) {
                Fx.info(stage, "Nombre no válido", "El nombre no puede contener «/».");
                return;
            }
            String r = region;
            String b = bucket;
            String key = prefix + name + "/";
            Fx.run(() -> {
                ctx.os().createFolder(r, b, key);
                return null;
            }, ok -> loadLevel(false), err -> Fx.error(stage, "No se pudo crear la carpeta", err));
        });
    }

    private void uploadChooser() {
        if (bucket == null) {
            return;
        }
        FileChooser fc = new FileChooser();
        fc.setTitle("Subir archivos a " + bucket + "/" + prefix);
        List<File> files = fc.showOpenMultipleDialog(stage);
        if (files != null && !files.isEmpty()) {
            upload(files.stream().map(File::toPath).toList());
        }
    }

    private void upload(List<Path> paths) {
        ctx.tasks().submit(new UploadTask(ctx.os(), region, bucket, prefix, paths));
        openTasks();
    }

    private void installDrop(Node target) {
        target.setOnDragOver(e -> {
            if (bucket != null && e.getDragboard().hasFiles()) {
                e.acceptTransferModes(TransferMode.COPY);
                dropzone.getStyleClass().add("dropzone-active");
            }
            e.consume();
        });
        target.setOnDragExited(e -> dropzone.getStyleClass().remove("dropzone-active"));
        target.setOnDragDropped(e -> {
            Dragboard db = e.getDragboard();
            boolean ok = false;
            if (bucket != null && db.hasFiles()) {
                upload(db.getFiles().stream().map(File::toPath).toList());
                ok = true;
            }
            dropzone.getStyleClass().remove("dropzone-active");
            e.setDropCompleted(ok);
            e.consume();
        });
    }

    void download(List<Entry> entries) {
        if (entries.isEmpty()) {
            return;
        }
        DirectoryChooser dc = new DirectoryChooser();
        dc.setTitle("Descargar en…");
        File dir = dc.showDialog(stage);
        if (dir != null) {
            ctx.tasks().submit(new DownloadTask(ctx.os(), region, bucket, toItems(entries), prefix, dir.toPath()));
            openTasks();
        }
    }

    private String safeNamespace() {
        try {
            return ctx.os().namespace();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Replicar o mover un bucket completo (nota.txt): en primer plano con progreso, o en la cola de tareas. */
    void replicateBucket(String name) {
        ReplicateBucketDialog d = new ReplicateBucketDialog(ctx, stage, region, compartmentId, name, compBox.getItems());
        ReplicateBucketDialog.Result r = d.showAndGet();
        if (r == null) {
            return;
        }
        if (r.instantMove()) {
            Fx.info(stage, "Bucket movido", "«" + name + "» ahora está en otro compartment. Cambia el compartment arriba para verlo allí.");
            loadBuckets();
        } else if (r.foreground()) {
            new ReplicationProgressWindow(stage, r.task()).showAndWait();
        } else {
            openTasks();
        }
    }

    String uriOf(String key) {
        String ns;
        try {
            ns = ctx.os().namespace();
        } catch (RuntimeException e) {
            ns = null;
        }
        return OciPath.format(bucket, ns, key);
    }

    void copyUris() {
        List<Entry> s = selected();
        Fx.copy(s.isEmpty() ? uriOf(prefix) : String.join("\n", s.stream().map(e -> uriOf(e.key())).toList()));
        statusList.setText("URI copiada al portapapeles");
    }

    void createPar(Entry e) {
        new Dialogs.ParDialog(ctx, stage, region, bucket, e.key()).showAndWait();
    }

    // =================================================================== tareas, ajustes y salida

    void openTasks() {
        if (tasksWindow == null) {
            tasksWindow = new TasksWindow(ctx, stage, this::loadLevelIfIdle);
        }
        tasksWindow.show();
    }

    private void loadLevelIfIdle() {
        loadLevel(false);
    }

    private void onTick() {
        BulkTask cur = ctx.tasks().current();
        long active = ctx.tasks().activeCount();
        tasksBtn.getStyleClass().remove("pill-idle");
        if (cur != null) {
            double p = cur.progress();
            String pct = p < 0 ? (cur.state() == BulkTask.State.COUNTING ? "contando…" : "…") : Math.round(p * 100) + "%";
            tasksBtn.setText(active + (active == 1 ? " tarea en curso · " : " tareas · ") + pct);
        } else if (active > 0) {
            tasksBtn.setText(active + " en cola");
        } else {
            tasksBtn.setText("Tareas");
            tasksBtn.getStyleClass().add("pill-idle");
        }
        // Al terminar una tarea, se refresca el nivel actual (1 petición) por si cambió.
        for (BulkTask t : ctx.tasks().tasks()) {
            if (!t.isActive() && seenFinished.add(t) && !"DESCARGAR".equals(t.kind())) {
                loadLevel(false);
            }
        }
        if (tick++ % 6 == 0) {
            var files = ctx.temp().files();
            long total = files.stream().mapToLong(f -> f.size()).sum();
            statusTemp.setText("temp/: " + files.size() + (files.size() == 1 ? " archivo · " : " archivos · ") + Fx.bytes(total));
        }
    }

    private void openSettings() {
        SetupWizard w = new SetupWizard(ctx, stage, true);
        if (w.showAndWait()) {
            themeLook.run();
            iniStamp = ctx.store().iniLastModified();
            reloadProfiles();
            connect(ctx.settings().profile);
        }
    }

    void requestExit() {
        boolean tasksActive = ctx.tasks().activeCount() > 0;
        boolean tempFiles = !ctx.temp().files().isEmpty();
        if (tasksActive || tempFiles) {
            ExitDialog d = new ExitDialog(ctx, stage);
            if (!d.showAndConfirm()) {
                return;
            }
        }
        deltaPool.shutdownNow();
        ctx.shutdown();
        Platform.exit();
        System.exit(0);
    }
}
