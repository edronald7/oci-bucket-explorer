package io.github.edronald7.ocibe.ui;

import io.github.edronald7.ocibe.core.i18n.I18n;
import io.github.edronald7.ocibe.core.tasks.BulkTask;
import io.github.edronald7.ocibe.core.tasks.TransferEstimate;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;
import javafx.util.Duration;

/**
 * Progreso de una replicación "en primer plano": ventana modal sobre la principal. Cerrarla (o "Seguir en segundo
 * plano") no detiene la tarea, que continúa en la cola; solo Cancelar la detiene.
 */
final class ReplicationProgressWindow extends Modal {

    private final BulkTask task;
    private final Label phase = Fx.label("", "bold");
    private final ProgressBar bar = new ProgressBar(ProgressBar.INDETERMINATE_PROGRESS);
    private final Label pct = Fx.label("", "h1");
    private final Label objects = Fx.label("", "small");
    private final Label bytes = Fx.label("", "small");
    private final Label rate = Fx.label("", "small");
    private final Label eta = Fx.label("", "small");
    private final Label elapsed = Fx.label("", "small");
    private final Label errors = Fx.label("", "small");
    private final Button pause = Fx.button(I18n.t("Pausar"));
    private final Button cancel = Fx.button(I18n.t("Cancelar"));
    private final Button log = Fx.button(I18n.t("Ver log"));
    private final Button bg = Fx.button(I18n.t("Seguir en segundo plano"), "btn-primary");
    private final Timeline timeline;

    ReplicationProgressWindow(Window owner, BulkTask task) {
        super(owner, I18n.t("Progreso"), 680, 520);
        this.task = task;
        head(task.kind().equals("REPLICAR") ? I18n.t("Replicando bucket") : I18n.t("Moviendo bucket"), task.title());
        bar.setMaxWidth(Double.MAX_VALUE);
        bar.setPrefHeight(14);
        phase.setWrapText(true);
        GridPane g = new GridPane();
        g.setHgap(24);
        g.setVgap(8);
        g.addRow(0, Fx.label(I18n.t("Objetos"), "muted", "small"), objects, Fx.label(I18n.t("Velocidad"), "muted", "small"), rate);
        g.addRow(1, Fx.label(I18n.t("Datos"), "muted", "small"), bytes, Fx.label(I18n.t("Tiempo restante"), "muted", "small"), eta);
        g.addRow(2, Fx.label(I18n.t("Errores"), "muted", "small"), errors, Fx.label(I18n.t("Transcurrido"), "muted", "small"), elapsed);
        Label note = Fx.label(I18n.t("Puedes pasar esta ventana a segundo plano: la tarea sigue en la cola (botón Tareas). ")
                + I18n.t("Si se interrumpe, vuelve a lanzarla con «Omitir si es idéntico» para continuar donde quedó."), "muted", "small");
        note.setWrapText(true);
        body.getChildren().addAll(pct, phase, bar, g, note);

        pause.setOnAction(e -> {
            if (task.state() == BulkTask.State.PAUSED) {
                task.resume();
            } else {
                task.pause();
            }
            update();
        });
        cancel.setStyle("-fx-text-fill: -c-danger;");
        cancel.setOnAction(e -> {
            task.cancel();
            update();
        });
        log.setOnAction(e -> Dialogs.showLog(stage, task.title(), task.logSnapshot()));
        bg.setOnAction(e -> close());
        footer.getChildren().addAll(log, Fx.spacer(), pause, cancel, bg);

        timeline = new Timeline(new KeyFrame(Duration.millis(500), e -> update()));
        timeline.setCycleCount(Timeline.INDEFINITE);
        stage.setOnShown(e -> timeline.play());
        stage.setOnHidden(e -> timeline.stop());
        update();
    }

    private void update() {
        BulkTask.State s = task.state();
        String approx = task.approximateTotals() ? "≈ " : "";
        double p = task.progress();
        boolean active = task.isActive();
        bar.setProgress(s == BulkTask.State.QUEUED || s == BulkTask.State.COUNTING || p < 0 ? ProgressBar.INDETERMINATE_PROGRESS : p);
        pct.setText(p < 0 || s == BulkTask.State.QUEUED ? "—" : Math.round(p * 100) + "%");
        String ph = task.phase() == null ? "" : task.phase();
        phase.setText(switch (s) {
            case QUEUED -> I18n.t("En cola: empieza cuando termine la tarea anterior");
            case PAUSED -> I18n.t("En pausa · ") + ph;
            case DONE -> I18n.t("Completada · ") + ph;
            case DONE_WITH_ERRORS -> I18n.t("Terminada con ") + task.errors() + I18n.t(" errores · revisa el log");
            case FAILED -> I18n.t("Falló: ") + task.failure();
            case CANCELLED -> I18n.t("Cancelada · lo ya copiado queda en el destino");
            default -> ph;
        });
        long total = task.totalObjects();
        objects.setText(Fx.num(task.doneObjects()) + " / " + (total < 0 ? "?" : approx + Fx.num(total))
                + (task.skipped() > 0 ? " · " + Fx.num(task.skipped()) + I18n.t(" omitidos") : ""));
        bytes.setText(Fx.bytes(task.doneBytes()) + " / " + (task.totalBytes() < 0 ? "?" : approx + Fx.bytes(task.totalBytes())));
        double r = task.rate();
        rate.setText(s == BulkTask.State.RUNNING && r > 0 ? Fx.bytes((long) r) + "/s" : "—");
        long el = task.elapsedSeconds();
        elapsed.setText(el > 0 ? TransferEstimate.format(el) : "—");
        if (s == BulkTask.State.RUNNING && el > 5 && p > 0 && p < 1) {
            long remaining = Math.round(el * (1 - p) / p);
            eta.setText("≈ " + TransferEstimate.format(remaining));
        } else {
            eta.setText(active ? I18n.t("calculando…") : "—");
        }
        errors.setText(String.valueOf(task.errors()));
        pause.setVisible(s == BulkTask.State.RUNNING || s == BulkTask.State.PAUSED);
        pause.setText(s == BulkTask.State.PAUSED ? I18n.t("Reanudar") : I18n.t("Pausar"));
        cancel.setVisible(active);
        bg.setText(active ? I18n.t("Seguir en segundo plano") : I18n.t("Cerrar"));
    }
}
