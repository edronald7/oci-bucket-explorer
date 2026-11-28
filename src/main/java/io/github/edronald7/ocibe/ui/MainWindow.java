package io.github.edronald7.ocibe.ui;

import io.github.edronald7.ocibe.core.i18n.I18n;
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
    /** Filtro temporal por prefijo (debajo de ÁRBOL): acota el escaneo de la carpeta actual en el árbol y en la lista. */
    // Filtro del ÁRBOL: fijo sobre el primer nivel (carpetas de la raíz del bucket); se conserva al navegar y se
    // quita con la ✕ o al cambiar de bucket. Se aplica con «Aplicar».
    private final TextField treeFilterField = new TextField();
    private final HBox treeFilterBox = new HBox(4);
    private String treeFilter = "";
    private int treeMoreClicks;
    private final Button treeFilterClear = new Button();
    private String treeBucket;
    // Filtro de la LISTA: oculto hasta pulsar «Cargar más» más de 3 veces; solo filtra la lista central.
    private final TextField listFilterField = new TextField();
    private final Label listFilterMsg = Fx.label("", "filter-row-msg");
    private final HBox listFilterBar = new HBox(6);

    private final Map<String, FolderItem> treeNodes = new HashMap<>();
    private final Button backBtn = iconButton(Icons.BACK, I18n.t("Atrás"));
    private final Button fwdBtn = iconButton(Icons.FORWARD, I18n.t("Adelante"));
    private final Button upBtn = iconButton(Icons.UP, I18n.t("Subir un nivel"));
    private final Button newFolderBtn = toolButton(I18n.t("Nueva carpeta"), Icons.NEW_FOLDER, false);
    private final Button uploadBtn = toolButton(I18n.t("Subir"), Icons.UPLOAD, false);
    private final VBox favBox = new VBox(2);
    private final VBox bucketBox = new VBox(2);
    private final TreeView<FolderNode> tree = new TreeView<>();
    private final Label treeTitle = Fx.label(I18n.t("ÁRBOL"), "section-title");
    private final HBox crumbs = new HBox(2);
    private final Label countLabel = Fx.label("", "muted", "small");
    private final TableView<Entry> table = new TableView<>(items);
    private final Label footerLabel = Fx.label("", "muted", "small");
    private final Button loadMoreBtn = Fx.button(I18n.t("Cargar más…"), "btn-outline-accent");
    private final Label loadMoreHint = Fx.label(I18n.t("o filtra por prefijo (arriba) para ir directo"), "muted", "small");
    private final Label dropzone = Fx.label(I18n.t("Arrastra archivos aquí para subirlos a esta carpeta"), "dropzone");
    private final Label tableEmpty = Fx.label(I18n.t("Selecciona un bucket a la izquierda"), "muted");
    private final Circle connDot = new Circle(4, Color.web("#8A939C"));
    private final Label statusConn = new Label(I18n.t("Sin conexión"));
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
                    body.setDividerPositions(280 / w.doubleValue(), 1 - 300 / w.doubleValue());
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
        Button addComp = iconButton(Icons.PLUS, I18n.t("Agregar compartment (alias + OCID)"));
        addComp.setOnAction(e -> addCompartment());

        tasksBtn.getStyleClass().addAll("pill", "pill-idle");
        tasksBtn.setGraphic(Icons.stroke(Icons.SPINNER, 14, Color.web("#174AA6"), 2.5));
        tasksBtn.setText(I18n.t("Tareas"));
        tasksBtn.setOnAction(e -> openTasks());

        Button themeBtn = iconButton(Icons.AUTO_THEME, I18n.t("Tema"));
        themeLook = () -> {
            Theme.Mode m = Theme.mode();
            String icon = m == Theme.Mode.SYSTEM ? Icons.AUTO_THEME : m == Theme.Mode.DARK ? Icons.MOON : Icons.SUN;
            themeBtn.setGraphic(Icons.stroke(icon, 16, Color.web("#59636E")));
            String detail = m == Theme.Mode.SYSTEM ? I18n.t(" (ahora ") + (Theme.isDark() ? "oscuro" : "claro") + ")" : "";
            themeBtn.getTooltip().setText(I18n.t("Tema: ") + m.label() + detail + I18n.t(" · clic para cambiar"));
            themeBtn.setAccessibleText(I18n.t("Tema: ") + m.label());
        };
        themeBtn.setOnAction(e -> {
            Theme.setMode(Theme.mode().next());
            ctx.settings().theme = Theme.mode().name();
            ctx.saveSettings();
            themeLook.run();
        });
        Theme.darkProperty().addListener((o, a, b) -> themeLook.run());
        themeLook.run();
        Button aboutBtn = iconButton(Icons.INFO, I18n.t("Acerca de · soporte y código fuente"));
        aboutBtn.setOnAction(e -> new AboutDialog(ctx, stage).showAndWait());
        Button settingsBtn = iconButton(Icons.GEAR, I18n.t("Configuración"));
        settingsBtn.setOnAction(e -> openSettings());
        Button exitBtn = iconButton(Icons.POWER, I18n.t("Salir"));
        exitBtn.setOnAction(e -> requestExit());

        h.getChildren().addAll(title, sep,
                labeled(I18n.t("Perfil"), profileBox), labeled(I18n.t("Región"), regionBox), labeled("Compartment", compBox), addComp,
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
        Button refresh = iconButton(Icons.REFRESH, I18n.t("Actualizar nivel (F5)"));
        refresh.setOnAction(e -> loadLevel(false));

        Label ruta = Fx.label(I18n.t("RUTA"), "section-title");
        uriField.getStyleClass().add("mono");
        uriField.setPromptText("oci://bucket@namespace/prefijo/");
        uriField.setOnAction(e -> goToUri(uriField.getText()));
        HBox.setHgrow(uriField, Priority.ALWAYS);
        Button copy = Fx.button(I18n.t("Copiar"), "small-btn");
        copy.setTooltip(new Tooltip(I18n.t("Copiar URI")));
        copy.setOnAction(e -> Fx.copy(uriField.getText()));
        HBox path = Fx.row(8, ruta, uriField, copy);
        path.getStyleClass().add("path-box");
        HBox.setHgrow(path, Priority.ALWAYS);
        HBox.setMargin(path, new Insets(0, 0, 0, 4));

        h.getChildren().addAll(backBtn, fwdBtn, upBtn, refresh, path);
        updateNavButtons();
        return h;
    }

    private Node buildSidebar() {
        VBox side = new VBox(18);
        side.getStyleClass().add("sidebar");
        side.setPadding(new Insets(14, 10, 14, 10));
        side.setPrefWidth(280);
        side.setMinWidth(220);

        Button addFav = iconButton(Icons.PLUS, I18n.t("Añadir ruta actual a favoritos (Ctrl+D)"));
        addFav.setOnAction(e -> addFavorite());
        HBox favHead = Fx.row(0, Fx.label(I18n.t("FAVORITOS"), "section-title"), Fx.spacer(), addFav);
        favHead.setPadding(new Insets(0, 0, 0, 8));
        VBox favSection = new VBox(2, favHead, favBox);

        ScrollPane bucketScroll = new ScrollPane(bucketBox);
        bucketScroll.setFitToWidth(true);
        bucketScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        bucketScroll.setMaxHeight(240);
        // ancho fijo al del panel: así los avisos largos calculan bien su alto en vez de quedar cortados
        bucketBox.prefWidthProperty().bind(bucketScroll.widthProperty().subtract(4));
        Label bucketsTitle = Fx.label(I18n.t("BUCKETS"), "section-title");
        compBox.valueProperty().addListener((o, a, b) -> bucketsTitle.setText(I18n.t("BUCKETS") + (b == null ? "" : " · " + b.name)));
        VBox bucketSection = new VBox(4, padded(bucketsTitle), bucketScroll);

        tree.setShowRoot(true);
        tree.setCellFactory(tv -> new FolderCell());
        tree.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> {
            if (b == null || b.getValue() == null || b.getValue().loading()) {
                return;
            }
            if (b.getValue().more()) {
                if (b.getParent() instanceof FolderItem parent) {
                    FolderNode n = b.getValue();
                    Platform.runLater(() -> tree.getSelectionModel().clearSelection());
                    if (n.prefix().isEmpty()) {
                        treeMoreClicks++;
                        updateTreeFilterBox();
                    }
                    parent.loadPage(n.nextStart(), false);
                }
                return;
            }
            navigate(new Loc(region, compartmentId, bucket, b.getValue().prefix()), true, false);
        });
        VBox.setVgrow(tree, Priority.ALWAYS);
        buildTreeFilter();
        buildListFilter();
        VBox treeSection = new VBox(4, padded(treeTitle), treeFilterBox, tree);
        VBox.setVgrow(treeSection, Priority.ALWAYS);

        side.getChildren().addAll(favSection, bucketSection, treeSection);
        renderFavorites();
        return side;
    }

    /** [Filtro por prefijo: (12 caracteres) (Aplicar) (✕)] en una fila estrecha; no busca mientras se escribe. */
    private void buildTreeFilter() {
        Label lbl = Fx.label(I18n.t("Filtro por prefijo:"), "filter-row-label");
        treeFilterField.getStyleClass().addAll("mono", "filter-row-field");
        treeFilterField.setPrefColumnCount(12);
        treeFilterField.setPromptText("FCT_");
        treeFilterField.setAccessibleText(I18n.t("Filtrar por prefijo"));
        Tooltip tip = new Tooltip(I18n.t("Muestra en el árbol solo las carpetas de la raíz del bucket que empiezan por este "
                + "texto (p. ej. «FCT_»). OCI solo recorre lo que empieza así, lo que acota el escaneo del bucket. El filtro se "
                + "mantiene al navegar; quítalo con la ✕."));
        tip.setWrapText(true);
        tip.setMaxWidth(340);
        treeFilterField.setTooltip(tip);
        Button apply = Fx.button(I18n.t("Aplicar"), "filter-row-button");
        apply.setOnAction(e -> applyTreeFilter());
        treeFilterField.setOnAction(e -> applyTreeFilter());
        treeFilterClear.getStyleClass().setAll("button", "filter-row-clear");
        treeFilterClear.setGraphic(Icons.stroke(Icons.CLOSE, 11, Color.web("#59636E"), 2.4));
        treeFilterClear.setTooltip(new Tooltip(I18n.t("Quitar el filtro")));
        treeFilterClear.setAccessibleText(I18n.t("Quitar el filtro"));
        treeFilterClear.setOnAction(e -> clearTreeFilter());
        for (Region r : List.of(lbl, treeFilterField, apply, treeFilterClear)) {
            r.setMinWidth(Region.USE_PREF_SIZE);
        }
        treeFilterBox.setAlignment(Pos.CENTER_LEFT);
        treeFilterBox.getChildren().addAll(lbl, treeFilterField, apply, treeFilterClear);
        treeFilterBox.setSpacing(3);
        treeFilterBox.setPadding(new Insets(0, 2, 2, 6));
        updateTreeFilterBox();
    }

    /** Siempre visible con un bucket abierto; la ✕ solo con un filtro aplicado; borde rojo tras 3 «Mostrar más» en la raíz. */
    private void updateTreeFilterBox() {
        boolean show = bucket != null;
        treeFilterBox.setVisible(show);
        treeFilterBox.setManaged(show);
        boolean active = !treeFilter.isEmpty();
        treeFilterClear.setVisible(active);
        treeFilterClear.setManaged(active);
        treeFilterField.getStyleClass().removeAll("filter-warn", "filter-active");
        if (active) {
            treeFilterField.getStyleClass().add("filter-active");
        } else if (treeMoreClicks > 3) {
            treeFilterField.getStyleClass().add("filter-warn");
        }
    }

    /** [Etiqueta + campo (24 caracteres) + Aplicar + mensaje] en una sola fila baja, debajo de la barra de acciones. */
    private void buildListFilter() {
        Label lbl = Fx.label(I18n.t("Filtro por prefijo:"), "filter-row-label");
        lbl.setMinWidth(Region.USE_PREF_SIZE);
        listFilterField.getStyleClass().addAll("mono", "filter-row-field");
        listFilterField.setMinWidth(Region.USE_PREF_SIZE);
        listFilterField.setPrefColumnCount(24);
        listFilterField.setPromptText(I18n.t("p. ej. FCT_"));
        listFilterField.setAccessibleText(I18n.t("Filtrar por prefijo"));
        Button apply = Fx.button(I18n.t("Aplicar"), "filter-row-button");
        apply.setMinWidth(Region.USE_PREF_SIZE);
        apply.setOnAction(e -> applyListFilter());
        listFilterField.setOnAction(e -> applyListFilter());
        listFilterMsg.setMinWidth(0); // solo el mensaje se acorta si falta espacio; el texto completo va en el tooltip
        listFilterMsg.setTooltip(new Tooltip());
        listFilterMsg.textProperty().addListener((o, a, b) -> listFilterMsg.getTooltip().setText(b));
        listFilterBar.getStyleClass().add("filter-row-bar");
        listFilterBar.setAlignment(Pos.CENTER_LEFT);
        listFilterBar.getChildren().addAll(lbl, listFilterField, apply, listFilterMsg);
        updateListFilterBar();
    }

    /** Visible cuando la carpeta tiene más elementos por cargar (o hay un filtro aplicado). */
    private void updateListFilterBar() {
        boolean show = bucket != null && (nextStart != null || !filter.isEmpty());
        listFilterBar.setVisible(show);
        listFilterBar.setManaged(show);
        listFilterMsg.getStyleClass().remove("filter-warn-text");
        if (!filter.isEmpty()) {
            listFilterMsg.setText(I18n.t("Mostrando solo lo que empieza por «") + filter + I18n.t("». Deja la caja vacía y pulsa Aplicar para ver todo."));
        } else {
            listFilterMsg.setText(I18n.t("Hay más elementos por cargar: filtra por prefijo para acotar el escaneo de esta carpeta."));
        }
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
        Button copy = toolButton(I18n.t("Copiar"), Icons.COPY, true);
        copy.setOnAction(e -> copyMove(false));
        Button move = toolButton(I18n.t("Mover"), Icons.MOVE, true);
        move.setOnAction(e -> copyMove(true));
        Button rename = toolButton(I18n.t("Renombrar"), Icons.RENAME, true);
        rename.setOnAction(e -> rename());
        Button delete = toolButton(I18n.t("Eliminar"), Icons.TRASH, true);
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

        main.getChildren().addAll(crumbs, toolbar, listFilterBar, table, dropzone, footer);
        renderCrumbs();
        return main;
    }

    private void buildTable() {
        table.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        table.setPlaceholder(tableEmpty);

        TableColumn<Entry, Entry> name = new TableColumn<>();
        Label nameHead = new Label(I18n.t("Nombre"));
        Tooltip.install(nameHead, new Tooltip(I18n.t("El orden se aplica solo a los elementos ya cargados")));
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

        TableColumn<Entry, String> type = new TableColumn<>(I18n.t("Tipo"));
        type.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().typeLabel()));
        type.setCellFactory(col -> styledCell("muted-cell"));
        type.setPrefWidth(120);

        TableColumn<Entry, Entry> size = new TableColumn<>(I18n.t("Tamaño"));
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

        TableColumn<Entry, Instant> mod = new TableColumn<>(I18n.t("Modificado"));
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

        TableColumn<Entry, String> tier = new TableColumn<>(I18n.t("Clase"));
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
        MenuItem open = new MenuItem(I18n.t("Abrir / vista previa"));
        open.setOnAction(e -> selected().stream().findFirst().ifPresent(this::open));
        MenuItem copy = new MenuItem(I18n.t("Copiar a…"));
        copy.setOnAction(e -> copyMove(false));
        MenuItem move = new MenuItem(I18n.t("Mover a…"));
        move.setOnAction(e -> copyMove(true));
        MenuItem rename = new MenuItem(I18n.t("Renombrar (F2)"));
        rename.setOnAction(e -> rename());
        MenuItem del = new MenuItem(I18n.t("Eliminar…"));
        del.setOnAction(e -> delete());
        MenuItem uri = new MenuItem(I18n.t("Copiar URI oci://"));
        uri.setOnAction(e -> copyUris());
        MenuItem par = new MenuItem(I18n.t("Crear enlace pre-autenticado (PAR)…"));
        par.setOnAction(e -> selected().stream().filter(x -> !x.isFolder()).findFirst().ifPresent(this::createPar));
        MenuItem dl = new MenuItem(I18n.t("Descargar a…"));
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
            setConn(false, I18n.t("Sin conexión · ") + profile);
            Fx.error(stage, I18n.t("No se pudo leer el perfil ") + profile, ex);
            return;
        }
        applyProfileConfig(null, null);
        setConn(null, I18n.t("Conectando · ") + profile + "…");
        resetLocation();
        Fx.run(() -> ctx.os().namespace(), ns -> {
            setConn(true, I18n.t("Conectado · ") + profile + " · namespace " + ns);
            refreshUri();
            loadBuckets();
        }, err -> {
            setConn(false, I18n.t("Sin conexión · ") + profile);
            Button fix = Fx.button(I18n.t("Revisar conexión…"), "btn-outline-accent");
            fix.setMaxWidth(Double.MAX_VALUE);
            fix.setOnAction(e -> openSettings());
            bucketBox.getChildren().setAll(new VBox(8, Fx.note(I18n.t("Sin conexión con OCI. Revisa el tenancy, la región y la clave del perfil."), "warn"), fix));
            Fx.error(stage, I18n.t("No se pudo conectar con OCI"), err);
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
                comps.add(new Settings.CompartmentRef(ctx.session().tenancyId(), I18n.t("(raíz)")));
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
            Fx.error(stage, I18n.t("config.ini tiene un error"), ex);
            return;
        }
        Settings.Connection after = ctx.settings().connections.get(ctx.settings().profile);
        boolean reconnect = before == null || after == null
                || !Objects.equals(before.tenancyId, after.tenancyId)
                || !Objects.equals(before.region, after.region)
                || !Objects.equals(before.namespace, after.namespace);
        if (reconnect) {
            statusList.setText(I18n.t("config.ini cambió · reconectando"));
            connect(ctx.settings().profile);
        } else {
            String keepR = region;
            String keepC = compartmentId;
            applyProfileConfig(keepR, keepC);
            if (!Objects.equals(keepC, compartmentId) || !Objects.equals(keepR, region)) {
                resetLocation();
                loadBuckets();
            }
            statusList.setText(I18n.t("config.ini releído"));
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
        treeNodes.clear();
        clearFilters();
        treeTitle.setText(I18n.t("ÁRBOL"));
        tableEmpty.setText(I18n.t("Selecciona un bucket a la izquierda"));
        refreshUri();
        renderCrumbs();
        updateFooter();
        updateNavButtons();
    }

    private void loadBuckets() {
        bucketBox.getChildren().setAll(Fx.label(I18n.t("Cargando buckets…"), "muted", "small"));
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
            bucketBox.getChildren().setAll(Fx.note(I18n.t("No se pudieron listar los buckets: ") + Fx.message(err), "danger"));
        });
    }

    private void renderBuckets() {
        bucketBox.getChildren().clear();
        if (buckets.isEmpty()) {
            bucketBox.getChildren().add(Fx.label(I18n.t("No hay buckets en este compartment"), "muted", "small"));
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
            MenuItem open = new MenuItem(I18n.t("Abrir"));
            open.setOnAction(e -> navigate(new Loc(region, compartmentId, b, ""), true, true));
            MenuItem replicate = new MenuItem(I18n.t("Replicar o mover bucket…"));
            replicate.setOnAction(e -> replicateBucket(b));
            MenuItem copyUri = new MenuItem(I18n.t("Copiar URI oci://"));
            copyUri.setOnAction(e -> Fx.copy(OciPath.format(b, safeNamespace(), "")));
            btn.setContextMenu(new ContextMenu(open, replicate, new SeparatorMenuItem(), copyUri));
            bucketBox.getChildren().add(btn);
        }
    }

    private void renderFavorites() {
        favBox.getChildren().clear();
        List<Settings.Favorite> favs = ctx.settings().favorites;
        if (favs.isEmpty()) {
            Label hint = Fx.label(I18n.t("Guarda rutas frecuentes con + o Ctrl+D"), "muted", "small");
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
            MenuItem remove = new MenuItem(I18n.t("Quitar de favoritos"));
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
        d.setTitle(I18n.t("Añadir a favoritos"));
        d.setHeaderText(OciPath.format(bucket, null, prefix));
        d.setContentText(I18n.t("Nombre:"));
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
        clearListFilter(); // el filtro del árbol se conserva al navegar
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
            Fx.error(stage, I18n.t("Ruta no válida"), ex);
            refreshUri();
        }
    }

    /** Filtro del árbol: recarga el primer nivel (carpetas de la raíz del bucket) con el prefijo indicado. */
    private void applyTreeFilter() {
        String f = treeFilterField.getText() == null ? "" : treeFilterField.getText().trim();
        FolderItem root = treeNodes.get("");
        if (bucket == null || root == null || f.equals(treeFilter)) {
            return;
        }
        treeFilter = f;
        treeMoreClicks = 0;
        root.setExpanded(true);
        root.reload();
        updateTreeFilterBox();
    }

    private void clearTreeFilter() {
        treeFilterField.setText("");
        applyTreeFilter();
    }

    /** Filtro de la lista: recarga solo la lista central de la carpeta actual. */
    private void applyListFilter() {
        String f = listFilterField.getText() == null ? "" : listFilterField.getText().trim();
        if (bucket == null || f.equals(filter)) {
            return;
        }
        filter = f;
        loadLevel(false);
        updateListFilterBar();
    }

    /** Al cambiar de carpeta se quita el filtro temporal de la lista. */
    private void clearListFilter() {
        filter = "";
        listFilterField.setText("");
        updateListFilterBar();
    }

    /** Al cambiar de bucket, región o compartment se quitan los dos filtros (los prefijos son de cada bucket). */
    private void clearFilters() {
        treeBucket = null;
        treeFilter = "";
        treeFilterField.setText("");
        treeMoreClicks = 0;
        clearListFilter();
        updateTreeFilterBox();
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
            crumbs.getChildren().add(Fx.label(I18n.t("Sin bucket seleccionado"), "muted"));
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

    /** {@code nextStart}: en el nodo "+ más carpetas", dónde sigue el listado de su carpeta padre. */
    record FolderNode(String prefix, String label, boolean more, boolean loading, String nextStart) {
        FolderNode(String prefix, String label, boolean more, boolean loading) {
            this(prefix, label, more, loading, null);
        }
    }

    private void rebuildTree() {
        treeTitle.setText(I18n.t("ÁRBOL · ") + bucket);
        treeNodes.clear();
        if (!Objects.equals(treeBucket, region + "/" + bucket)) { // otro bucket: su filtro no aplica
            treeBucket = region + "/" + bucket;
            treeFilter = "";
            treeFilterField.setText("");
            treeMoreClicks = 0;
        }
        updateTreeFilterBox();
        FolderItem root = new FolderItem(new FolderNode("", bucket, false, false));
        tree.setRoot(root);
        root.setExpanded(true);
    }

    private final class FolderItem extends TreeItem<FolderNode> {
        private boolean loaded;
        private int gen;

        FolderItem(FolderNode n) {
            super(n);
            if (!n.more() && !n.loading()) {
                treeNodes.put(n.prefix(), this);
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
            loadPage(null, true);
        }

        /** Vuelve a cargar desde el principio (p. ej. al aplicar o quitar el filtro temporal). */
        void reload() {
            if (loaded) {
                loadPage(null, true);
            }
        }

        /**
         * Carga subcarpetas de forma progresiva (se ven mientras llegan) hasta juntar las de una carga
         * (10 por defecto) o gastar el tope de peticiones (15). Si quedan más, deja al final "Mostrar más…",
         * que continúa donde se quedó.
         */
        void loadPage(String start, boolean replace) {
            int g = ++gen;
            String r = region;
            String b = bucket;
            String p = getValue().prefix();
            String f = p.isEmpty() ? treeFilter : ""; // el filtro del árbol solo actúa sobre la raíz del bucket
            Settings st = ctx.settings();
            FolderItem loading = new FolderItem(new FolderNode(p, I18n.t("Cargando…"), false, true));
            if (replace) {
                getChildren().setAll(loading);
            } else {
                getChildren().removeIf(c -> c.getValue().more() || c.getValue().loading());
                getChildren().add(loading);
            }
            Fx.run(() -> ctx.os().listLevel(r, b, p, f, start, st.treeBatch, st.treeMaxRequests, true, true,
                    batch -> Platform.runLater(() -> {
                        if (g != gen) {
                            return;
                        }
                        List<TreeItem<FolderNode>> add = new ArrayList<>();
                        for (Entry e : batch) {
                            add.add(new FolderItem(new FolderNode(e.key(), stripSlash(e.name()), false, false)));
                        }
                        getChildren().addAll(getChildren().indexOf(loading), add);
                    }), () -> g != gen), page -> {
                if (g != gen) {
                    return;
                }
                getChildren().remove(loading);
                if (page.hasMore()) {
                    getChildren().add(new FolderItem(new FolderNode(p, I18n.t("Mostrar más…"), true, false, page.nextStart())));
                }
                updateTreeFilterBox();
            }, err -> {
                if (g != gen) {
                    return;
                }
                getChildren().remove(loading);
                Fx.error(stage, I18n.t("No se pudieron listar las carpetas"), err);
            });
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

    /**
     * Lista la carpeta actual de forma progresiva: los elementos se ven mientras llegan, hasta juntar los de una
     * carga (25 por defecto) o gastar el tope de peticiones (30). "Cargar más…" continúa donde se quedó.
     */
    void loadLevel(boolean append) {
        if (bucket == null || ctx.os() == null || (append && nextStart == null)) {
            return; // "Cargar más" sin nada pendiente no recarga desde el principio
        }
        int g = ++generation;
        String start = append ? nextStart : null;
        if (!append) {
            pages = 0;
            hiddenCount = 0;
            nextStart = null;
            items.clear();
            table.getSelectionModel().clearSelection();
        }
        footerLabel.setText(I18n.t("Cargando…"));
        tableEmpty.setText(I18n.t("Cargando…"));
        loadMoreBtn.setDisable(true);
        String r = region;
        String b = bucket;
        String p = prefix;
        String f = filter;
        Settings s = ctx.settings();
        Fx.run(() -> ctx.os().listLevel(r, b, p, f, start, s.listBatch, s.listMaxRequests, s.showHidden, false,
                batch -> Platform.runLater(() -> {
                    if (g == generation) {
                        items.addAll(batch);
                        footerLabel.setText(I18n.t("Cargando… ") + Fx.num(items.size()) + I18n.t(" elementos"));
                    }
                }), () -> g != generation), page -> {
            if (g != generation) {
                return;
            }
            nextStart = page.nextStart();
            pages += page.requests();
            hiddenCount += page.hiddenCount();
            tableEmpty.setText(f.isEmpty() ? I18n.t("Carpeta vacía") : I18n.t("Nada empieza por «") + f + I18n.t("» en este nivel"));
            loadMoreBtn.setDisable(false);
            updateFooter();
            updateTreeFilterBox();
            updateListFilterBar();
            onSelection();
            if (s.detectDelta) {
                detectDelta(page, g, r, b);
            }
        }, err -> {
            if (g != generation) {
                return;
            }
            loadMoreBtn.setDisable(false);
            footerLabel.setText(I18n.t("Error al listar"));
            tableEmpty.setText(I18n.t("No se pudo listar este nivel"));
            Fx.error(stage, I18n.t("No se pudo listar ") + OciPath.format(b, null, p), err);
        });
    }

    private void updateFooter() {
        int n = items.size();
        boolean more = nextStart != null;
        String text;
        if (bucket == null) {
            text = "";
        } else if (more) {
            text = Fx.num(n) + I18n.t(" elementos cargados · el servidor tiene más");
        } else {
            text = Fx.num(n) + I18n.t(" elementos · nivel completo (") + pages + (pages == 1 ? I18n.t(" petición)") : I18n.t(" peticiones)"));
        }
        if (hiddenCount > 0) {
            text += " · " + hiddenCount + I18n.t(" ocultos");
        }
        if (!filter.isEmpty()) {
            text = I18n.t("Filtro «") + filter + "» · " + text;
        }
        footerLabel.setText(text);
        loadMoreBtn.setText(I18n.t("Cargar más… (+") + ctx.settings().listBatch + ")");
        setLoadMoreVisible(more);
        statusList.setText(bucket == null ? "" : I18n.t("Listado de un nivel (delimiter \"/\") · ") + pages
                + (pages == 1 ? I18n.t(" petición") : I18n.t(" peticiones")) + I18n.t(" · no se recorren subcarpetas"));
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
        countLabel.setText(bucket == null ? "" : Fx.num(items.size()) + (nextStart != null ? "+" : "") + I18n.t(" elementos · ")
                + sel + (sel == 1 ? I18n.t(" seleccionado") : I18n.t(" seleccionados")));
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
            listFilterBar.setVisible(true);
            listFilterBar.setManaged(true);
            listFilterField.requestFocus();
            listFilterField.selectAll();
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
            statusList.setText(s.size() + I18n.t(" elemento(s) ") + (move ? "cortados" : "copiados") + I18n.t(" · Ctrl+V para pegar en otra carpeta"));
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
        d.setTitle(I18n.t("Renombrar"));
        d.setHeaderText(e.isFolder()
                ? I18n.t("Renombrar la carpeta ") + e.name() + I18n.t("\nOCI no tiene carpetas reales: se renombra cada objeto que contiene, en la cola de tareas.")
                : I18n.t("Renombrar ") + e.name());
        d.setContentText(I18n.t("Nuevo nombre:"));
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
            Fx.info(stage, I18n.t("Nombre no válido"), I18n.t("El nombre no puede contener «/». Para cambiar de carpeta usa Mover."));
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
                    Fx.info(stage, I18n.t("Ya existe"), I18n.t("Ya hay un objeto llamado «") + newName + I18n.t("» en esta carpeta."));
                } else {
                    Fx.error(stage, I18n.t("No se pudo renombrar"), err);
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
        d.setTitle(I18n.t("Nueva carpeta"));
        d.setHeaderText(I18n.t("Nueva carpeta en ") + OciPath.format(bucket, null, prefix));
        d.setContentText(I18n.t("Nombre:"));
        Fx.style(d.getDialogPane());
        d.showAndWait().map(String::trim).filter(s -> !s.isEmpty()).ifPresent(name -> {
            if (name.contains("/")) {
                Fx.info(stage, I18n.t("Nombre no válido"), I18n.t("El nombre no puede contener «/»."));
                return;
            }
            String r = region;
            String b = bucket;
            String key = prefix + name + "/";
            Fx.run(() -> {
                ctx.os().createFolder(r, b, key);
                return null;
            }, ok -> loadLevel(false), err -> Fx.error(stage, I18n.t("No se pudo crear la carpeta"), err));
        });
    }

    private void uploadChooser() {
        if (bucket == null) {
            return;
        }
        FileChooser fc = new FileChooser();
        fc.setTitle(I18n.t("Subir archivos a ") + bucket + "/" + prefix);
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
        dc.setTitle(I18n.t("Descargar en…"));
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
            Fx.info(stage, I18n.t("Bucket movido"), "«" + name + I18n.t("» ahora está en otro compartment. Cambia el compartment arriba para verlo allí."));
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
        statusList.setText(I18n.t("URI copiada al portapapeles"));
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
            String pct = p < 0 ? (cur.state() == BulkTask.State.COUNTING ? I18n.t("contando…") : "…") : Math.round(p * 100) + "%";
            tasksBtn.setText(active + (active == 1 ? I18n.t(" tarea en curso · ") : I18n.t(" tareas · ")) + pct);
        } else if (active > 0) {
            tasksBtn.setText(active + I18n.t(" en cola"));
        } else {
            tasksBtn.setText(I18n.t("Tareas"));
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
            statusTemp.setText("temp/: " + files.size() + (files.size() == 1 ? I18n.t(" archivo · ") : I18n.t(" archivos · ")) + Fx.bytes(total));
        }
    }

    private void openSettings() {
        String langBefore = I18n.lang();
        SetupWizard w = new SetupWizard(ctx, stage, true);
        if (w.showAndWait()) {
            if (!I18n.lang().equals(langBefore)) {
                Fx.info(stage, I18n.t("Idioma cambiado"), I18n.t("El cambio de idioma se aplica al reiniciar la app."));
            }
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
