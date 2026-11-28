package io.github.edronald7.ocibe.ui;

import io.github.edronald7.ocibe.core.i18n.I18n;
import io.github.edronald7.ocibe.core.oci.Entry;
import io.github.edronald7.ocibe.core.preview.CsvSniffer;
import io.github.edronald7.ocibe.core.preview.ParquetFooter;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.stage.Stage;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Flujo de "Abrir vista previa": descarga a temp/ (con progreso y cancelación), opciones de lectura si es texto,
 * y abre el visor. Para parquets por encima del límite descarga solo el footer.
 */
final class Previewer {

    private final AppContext ctx;
    private final Stage owner;
    private final String region;
    private final String bucket;
    private final Entry entry;

    Previewer(AppContext ctx, Stage owner, String region, String bucket, Entry entry) {
        this.ctx = ctx;
        this.owner = owner;
        this.region = region;
        this.bucket = bucket;
        this.entry = entry;
    }

    void start() {
        long max = ctx.settings().maxPreviewBytes();
        Entry.Kind kind = entry.kind();
        if (kind == Entry.Kind.OTHER || kind == Entry.Kind.FOLDER) {
            Fx.info(owner, I18n.t("Sin vista previa"), I18n.t("Formatos soportados: parquet, csv, csv.gz, txt, txt.gz, log, json."));
            return;
        }
        if ("Archive".equalsIgnoreCase(entry.storageTier())) {
            Fx.info(owner, I18n.t("Objeto archivado"), I18n.t("Este objeto está en Archive: hay que restaurarlo en OCI antes de poder leerlo."));
            return;
        }
        if (entry.size() > max) {
            if (kind == Entry.Kind.PARQUET) {
                footerOnly();
            } else {
                Fx.info(owner, I18n.t("Archivo demasiado grande"), I18n.t("Supera el límite de ") + ctx.settings().maxPreviewMb
                        + I18n.t(" MB para vista previa. Puedes cambiarlo en Configuración o descargarlo."));
            }
            return;
        }
        download();
    }

    private void footerOnly() {
        Progress p = new Progress(I18n.t("Leyendo el footer del parquet…"));
        p.show();
        Fx.run(() -> {
            Path target = ctx.temp().pathFor(bucket, entry.key() + ".footer");
            return ParquetFooter.fetch(ctx.os(), region, bucket, entry.key(), entry.size(), target);
        }, path -> {
            p.close();
            ViewerWindow.footerOnly(ctx, owner, bucket, entry, path).show();
        }, err -> {
            p.close();
            Fx.error(owner, I18n.t("No se pudo leer el footer"), err);
        });
    }

    private void download() {
        Path target;
        try {
            target = ctx.temp().pathFor(bucket, entry.key());
        } catch (IOException e) {
            Fx.error(owner, I18n.t("No se pudo preparar temp/"), e);
            return;
        }
        // Reutiliza la copia de esta sesión si sigue intacta
        try {
            if (Files.isRegularFile(target) && Files.size(target) == entry.size()) {
                openLocal(target, 0);
                return;
            }
        } catch (IOException ignored) {
            // se vuelve a descargar
        }
        Progress p = new Progress(I18n.t("Descargando a temp/ · ") + Fx.bytes(entry.size()));
        p.show();
        long t0 = System.currentTimeMillis();
        Fx.run(() -> {
            Path part = target.resolveSibling(target.getFileName() + ".part");
            try (InputStream in = ctx.os().open(region, bucket, entry.key(), null);
                 OutputStream out = Files.newOutputStream(part)) {
                byte[] buf = new byte[256 * 1024];
                long done = 0;
                long last = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    if (p.cancelled.get()) {
                        break;
                    }
                    out.write(buf, 0, n);
                    done += n;
                    long now = System.currentTimeMillis();
                    if (now - last > 100) {
                        last = now;
                        long d = done;
                        Platform.runLater(() -> p.update(d, entry.size()));
                    }
                }
            }
            if (p.cancelled.get()) {
                Files.deleteIfExists(part);
                return null;
            }
            Files.move(part, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return target;
        }, path -> {
            p.close();
            if (path != null) {
                openLocal(path, System.currentTimeMillis() - t0);
            }
        }, err -> {
            p.close();
            Fx.error(owner, I18n.t("No se pudo descargar ") + entry.name(), err);
        });
    }

    private void openLocal(Path file, long downloadMs) {
        String n = entry.key().toLowerCase(Locale.ROOT);
        switch (entry.kind()) {
            case PARQUET -> ViewerWindow.parquet(ctx, owner, bucket, entry, file, downloadMs).show();
            case CSV -> askCsv(file, downloadMs);
            case TEXT -> {
                if (n.endsWith(".txt") || n.endsWith(".txt.gz")) {
                    askCsv(file, downloadMs);
                } else {
                    ViewerWindow.text(ctx, owner, bucket, entry, file, downloadMs).show();
                }
            }
            default -> { }
        }
    }

    private void askCsv(Path file, long downloadMs) {
        Fx.run(() -> CsvSniffer.sniff(file, 6), sample -> {
            CsvSniffer.CsvOptions opts = new CsvOptionsDialog(owner, entry, sample).pick();
            if (opts == null) {
                return;
            }
            if (opts.plainText()) {
                ViewerWindow.text(ctx, owner, bucket, entry, file, downloadMs).show();
            } else {
                ViewerWindow.csv(ctx, owner, bucket, entry, file, opts, downloadMs).show();
            }
        }, err -> Fx.error(owner, I18n.t("No se pudo leer el archivo"), err));
    }

    /** Diálogo de progreso con cancelación. */
    private final class Progress extends Modal {
        final AtomicBoolean cancelled = new AtomicBoolean();
        final ProgressBar bar = new ProgressBar(ProgressBar.INDETERMINATE_PROGRESS);
        final Label detail = Fx.label("", "muted", "small");

        Progress(String text) {
            super(owner, I18n.t("Vista previa"), 460, 220);
            head(entry.name(), null);
            bar.setMaxWidth(Double.MAX_VALUE);
            body.getChildren().addAll(Fx.label(text), bar, detail);
            Button cancel = Fx.button(I18n.t("Cancelar"));
            cancel.setOnAction(e -> {
                cancelled.set(true);
                close();
            });
            footer.getChildren().addAll(Fx.label(I18n.t("Copia local de solo lectura · se borra al cerrar la app"), "muted", "small"), Fx.spacer(), cancel);
            stage.setOnCloseRequest(e -> cancelled.set(true));
        }

        void update(long done, long total) {
            bar.setProgress(total > 0 ? done / (double) total : ProgressBar.INDETERMINATE_PROGRESS);
            detail.setText(Fx.bytes(done) + I18n.t(" de ") + Fx.bytes(total));
        }
    }
}
