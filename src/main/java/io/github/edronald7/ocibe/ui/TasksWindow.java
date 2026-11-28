package io.github.edronald7.ocibe.ui;

import io.github.edronald7.ocibe.core.i18n.I18n;
import io.github.edronald7.ocibe.core.tasks.BulkTask;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.Duration;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Cola de tareas (no modal, se puede seguir navegando). */
final class TasksWindow {

    private final AppContext ctx;
    private final Stage stage = new Stage();
    private final VBox list = new VBox();
    private final Label summary = Fx.label("", "muted", "small");
    private final Map<BulkTask, Card> cards = new HashMap<>();
    private final Label empty = Fx.label(I18n.t("No hay tareas. Las operaciones de copiar, mover, renombrar carpetas, eliminar, subir y descargar aparecerán aquí."), "muted");

    TasksWindow(AppContext ctx, Window owner, Runnable onChange) {
        this.ctx = ctx;
        stage.initOwner(owner);
        stage.setTitle(I18n.t("Tareas"));
        BorderPane root = new BorderPane();
        root.setStyle("-fx-background-color: -c-surface;");

        Button clear = Fx.button(I18n.t("Limpiar terminadas"), "small-btn");
        clear.setOnAction(e -> {
            ctx.tasks().clearFinished();
            sync();
        });
        HBox head = Fx.row(12, Fx.label(I18n.t("Tareas"), "h3"), summary, Fx.spacer(), clear);
        head.setPadding(new Insets(16, 20, 16, 20));
        head.setStyle("-fx-border-color: transparent transparent -c-border transparent;");
        root.setTop(head);

        empty.setWrapText(true);
        empty.setPadding(new Insets(24));
        ScrollPane sp = new ScrollPane(list);
        sp.setFitToWidth(true);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        root.setCenter(sp);

        Label foot = Fx.label(I18n.t("Las tareas siguen mientras navegas. Si cierras la app con tareas activas, te avisaremos antes de salir."), "muted", "small");
        foot.setWrapText(true);
        HBox f = new HBox(foot);
        f.getStyleClass().add("dialog-footer");
        f.setPadding(new Insets(12, 20, 12, 20));
        root.setBottom(f);

        Scene scene = new Scene(root, 780, 600);
        Fx.style(root);
        stage.setScene(scene);

        Timeline t = new Timeline(new KeyFrame(Duration.millis(500), e -> {
            if (stage.isShowing()) {
                sync();
            }
        }));
        t.setCycleCount(Timeline.INDEFINITE);
        t.play();
        sync();
    }

    void show() {
        sync();
        stage.show();
        stage.toFront();
    }

    private void sync() {
        List<BulkTask> tasks = ctx.tasks().tasks();
        cards.keySet().removeIf(t -> !tasks.contains(t));
        list.getChildren().clear();
        if (tasks.isEmpty()) {
            list.getChildren().add(empty);
        }
        // las más recientes arriba
        for (int i = tasks.size() - 1; i >= 0; i--) {
            BulkTask t = tasks.get(i);
            Card c = cards.computeIfAbsent(t, Card::new);
            c.update();
            list.getChildren().add(c.root);
        }
        long running = tasks.stream().filter(BulkTask::isRunning).count();
        long queued = tasks.stream().filter(t -> t.state() == BulkTask.State.QUEUED).count();
        long done = tasks.stream().filter(t -> !t.isActive()).count();
        summary.setText(running + I18n.t(" en curso · ") + queued + I18n.t(" en cola · ") + done + I18n.t(" terminadas"));
    }

    private final class Card {
        final BulkTask task;
        final VBox root = new VBox(10);
        final Label status = Fx.label("", "small", "muted");
        final ProgressBar bar = new ProgressBar(0);
        final Label stats = Fx.label("", "small");
        final Button pause = Fx.button(I18n.t("Pausar"), "small-btn");
        final Button cancel = Fx.button(I18n.t("Cancelar"), "small-btn");
        final Button log = Fx.button(I18n.t("Ver log"), "small-btn");
        final Button retry = Fx.button("", "small-btn");
        final Button remove = Fx.button(I18n.t("Quitar"), "small-btn");

        Card(BulkTask task) {
            this.task = task;
            root.getStyleClass().add("task-card");
            Label kind = Fx.badge(I18n.t(task.kind()), "kind-" + task.kind().replace(' ', '_'));
            Label title = Fx.label(task.title(), "mono");
            title.setWrapText(true);
            VBox text = new VBox(3, title, status);
            HBox.setHgrow(text, javafx.scene.layout.Priority.ALWAYS);
            cancel.setStyle("-fx-text-fill: -c-danger;");
            pause.setOnAction(e -> {
                if (task.state() == BulkTask.State.PAUSED) {
                    task.resume();
                } else {
                    task.pause();
                }
                update();
            });
            cancel.setOnAction(e -> {
                task.cancel();
                update();
            });
            remove.setOnAction(e -> {
                ctx.tasks().remove(task);
                sync();
            });
            log.setOnAction(e -> Dialogs.showLog(stage, task.title(), task.logSnapshot()));
            retry.setOnAction(e -> Dialogs.showLog(stage, I18n.t("Objetos con error (") + task.failedKeys().size() + ")", task.failedKeys()));
            HBox top = new HBox(12, kind, text, pause, cancel, remove, log, retry);
            top.setAlignment(Pos.TOP_LEFT);
            bar.setMaxWidth(Double.MAX_VALUE);
            root.getChildren().addAll(top, bar, stats);
        }

        void update() {
            BulkTask.State s = task.state();
            long total = task.totalObjects();
            long done = task.doneObjects();
            String head = task.subtitle() == null ? "" : task.subtitle() + " · ";
            String st = switch (s) {
                case QUEUED -> I18n.t("En cola · empieza cuando termine la anterior");
                case COUNTING -> I18n.t("Contando objetos…");
                case RUNNING -> (task.phase() != null ? task.phase() : I18n.t("En curso")) + " · " + task.threads(ctx.settings().threads) + I18n.t(" hilos");
                case PAUSED -> I18n.t("En pausa");
                case DONE -> I18n.t("Completada · ") + task.finishedAt();
                case DONE_WITH_ERRORS -> I18n.t("Terminada con ") + task.errors() + I18n.t(" errores · ") + task.finishedAt();
                case FAILED -> I18n.t("Falló: ") + task.failure();
                case CANCELLED -> I18n.t("Cancelada · lo ya procesado queda hecho");
            };
            status.setText(head + st);
            status.getStyleClass().removeAll("warn-text", "ok-text", "danger-text");
            if (s == BulkTask.State.DONE) {
                status.getStyleClass().add("ok-text");
            } else if (s == BulkTask.State.DONE_WITH_ERRORS) {
                status.getStyleClass().add("warn-text");
            } else if (s == BulkTask.State.FAILED) {
                status.getStyleClass().add("danger-text");
            }

            double p = task.progress();
            bar.setProgress(s == BulkTask.State.COUNTING || (p < 0 && task.isRunning()) ? ProgressBar.INDETERMINATE_PROGRESS : Math.max(0, p));
            bar.getStyleClass().remove("progress-paused");
            if (s == BulkTask.State.PAUSED) {
                bar.getStyleClass().add("progress-paused");
            }
            boolean showBar = task.isRunning();
            bar.setVisible(showBar);
            bar.setManaged(showBar);

            StringBuilder sb = new StringBuilder();
            String approx = task.approximateTotals() ? "≈ " : "";
            sb.append(Fx.num(done)).append(" / ").append(total < 0 ? "?" : approx + Fx.num(total)).append(I18n.t(" objetos"));
            if (task.totalBytes() >= 0) {
                sb.append("   ·   ").append(Fx.bytes(task.doneBytes())).append(" / ").append(approx).append(Fx.bytes(task.totalBytes()));
            }
            if (s == BulkTask.State.RUNNING) {
                double rate = task.rate();
                sb.append("   ·   ").append(Fx.bytes((long) rate)).append("/s");
                if (rate > 0 && task.totalBytes() > 0) {
                    long remaining = (long) (Math.max(0, task.totalBytes() - task.doneBytes()) / rate);
                    sb.append(I18n.t(" · quedan ~")).append(eta(remaining));
                }
            }
            if (task.skipped() > 0) {
                sb.append("   ·   ").append(Fx.num(task.skipped())).append(I18n.t(" omitidos"));
            }
            sb.append("   ·   ").append(task.errors()).append(I18n.t(" errores"));
            stats.setText(sb.toString());
            stats.setVisible(s != BulkTask.State.QUEUED);
            stats.setManaged(s != BulkTask.State.QUEUED);

            boolean active = task.isActive();
            vis(pause, s == BulkTask.State.RUNNING || s == BulkTask.State.PAUSED);
            pause.setText(s == BulkTask.State.PAUSED ? I18n.t("Reanudar") : I18n.t("Pausar"));
            vis(cancel, active && s != BulkTask.State.QUEUED);
            vis(remove, s == BulkTask.State.QUEUED || !active);
            remove.setText(active ? I18n.t("Quitar") : I18n.t("Ocultar"));
            vis(log, !active || task.errors() > 0);
            vis(retry, task.errors() > 0);
            retry.setText(I18n.t("Ver ") + task.errors() + I18n.t(" fallidos"));
        }

        private static void vis(Button b, boolean v) {
            b.setVisible(v);
            b.setManaged(v);
        }

        private static String eta(long s) {
            if (s < 60) {
                return s + " s";
            }
            if (s < 3600) {
                return (s / 60) + " min";
            }
            return (s / 3600) + " h " + ((s % 3600) / 60) + " min";
        }
    }
}
