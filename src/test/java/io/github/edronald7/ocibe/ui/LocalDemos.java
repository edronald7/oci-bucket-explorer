package io.github.edronald7.ocibe.ui;

import io.github.edronald7.ocibe.core.oci.Entry;
import io.github.edronald7.ocibe.core.preview.CsvSniffer;
import io.github.edronald7.ocibe.core.tasks.BulkTask;
import javafx.stage.Stage;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Instant;

/** Pantallas con datos locales para revisar la UI sin conexión a OCI (solo para SnapshotRunner). */
final class LocalDemos {

    private LocalDemos() {
    }

    static void open(String mode, AppContext ctx, Path work) throws Exception {
        Stage owner = new Stage();
        switch (mode) {
            case "viewer" -> {
                Path p = ctx.temp().pathFor("datalake-raw", "ventas/pos/dt=2025-11-27/part-00000-a41c.snappy.parquet");
                try (Connection c = DriverManager.getConnection("jdbc:duckdb:"); Statement st = c.createStatement()) {
                    st.execute("COPY (SELECT 88000000 + i AS id_venta, DATE '2025-11-27' AS fecha, "
                            + "'T-' || lpad(CAST(i % 187 AS VARCHAR), 3, '0') AS tienda, 'SKU-' || CAST(10000 + (i * 37) % 90000 AS VARCHAR) AS sku, "
                            + "CAST(1 + i % 12 AS INTEGER) AS cantidad, CAST((i * 7919) % 1842050 / 100.0 AS DECIMAL(12,2)) AS monto, "
                            + "CASE WHEN i % 50 = 0 THEN NULL WHEN i % 3 = 0 THEN 'KIOSKO' ELSE 'POS' END AS canal, "
                            + "TIMESTAMP '2025-11-27 08:00:00' + INTERVAL (i % 36000) SECOND AS ts "
                            + "FROM range(1, 120001) t(i)) TO '" + p + "' (FORMAT PARQUET)");
                }
                Entry e = new Entry("ventas/pos/dt=2025-11-27/part-00000-a41c.snappy.parquet", false, Files.size(p), Instant.now(), "Standard", null);
                ViewerWindow.parquet(ctx, owner, "datalake-raw", e, p, 3100).show();
            }
            case "csv" -> {
                Path p = work.resolve("ventas_pos_20251127.csv");
                Files.writeString(p, "id_venta;fecha;tienda;monto;canal\n88123011;2025-11-27;T-014;1842,50;POS\n"
                        + "88120456;2025-11-27;T-014;1210,00;POS\n88119987;2025-11-27;T-022;989,90;KIOSKO\n88131270;2025-11-27;T-101;921,25;APP\n",
                        StandardCharsets.UTF_8);
                Entry e = new Entry("ventas/pos/ventas_pos_20251127.csv.gz", false, 8_600_000, Instant.now(), "Standard", null);
                new CsvOptionsDialog(owner, e, CsvSniffer.sniff(p, 6)).show();
            }
            case "tasks" -> {
                ctx.tasks().submit(new FakeTask("COPIAR", "datalake-raw/ventas/pos/dt=2025-11-2*/ → sandbox-ashburn/ventas/pos/", "sa-santiago-1 → us-ashburn-1", 48210, 13_200_000_000L, 0));
                ctx.tasks().submit(new FakeTask("RENOMBRAR", "datalake-curated/staging/ → staging_old/", "sa-santiago-1", 2304, 900_000_000L, 0));
                new TasksWindow(ctx, owner, () -> { }).show();
            }
            case "exit" -> {
                Files.writeString(ctx.temp().pathFor("datalake-raw", "ventas/pos/part-00000-a41c.snappy.parquet"), "x".repeat(4096));
                Files.writeString(ctx.temp().pathFor("datalake-raw", "ventas/pos/ventas_pos_20251127.csv.gz"), "y".repeat(2048));
                owner.show();
                new ExitDialog(ctx, owner).show();
            }
            case "progress" -> {
                FakeTask t = new FakeTask("REPLICAR", "datalake-raw (sa-santiago-1) → datalake-raw (us-ashburn-1)", "Replicar bucket completo",
                        1_284_000, 2_300_000_000_000L, 0);
                t.presetApproximateTotals(1_284_000, 2_300_000_000_000L);
                ctx.tasks().submit(t);
                owner.show();
                new ReplicationProgressWindow(owner, t).show();
            }
            case "replicate" -> {
                ctx.connect(ctx.settings().profile);
                owner.show();
                new ReplicateBucketDialog(ctx, owner, "us-ashburn-1", "ocid1.tenancy.oc1..demo", "datalake-raw",
                        java.util.List.of(new io.github.edronald7.ocibe.core.settings.Settings.CompartmentRef("ocid1.tenancy.oc1..demo", "(raíz)"),
                                new io.github.edronald7.ocibe.core.settings.Settings.CompartmentRef("ocid1.compartment.oc1..b", "analytics-sandbox"))).show();
            }
            case "addcomp" -> {
                ctx.connect(ctx.settings().profile);
                owner.show();
                new AddCompartmentDialog(ctx, owner, "us-ashburn-1").show();
            }
            case "about" -> {
                owner.show();
                new AboutDialog(ctx, owner).show();
            }
            default -> throw new IllegalArgumentException(mode);
        }
    }

    /** Tarea simulada: avanza sola para mostrar el progreso. */
    static final class FakeTask extends BulkTask {
        private final long objects;
        private final long bytes;

        FakeTask(String kind, String title, String subtitle, long objects, long bytes, int errors) {
            super(kind, title, subtitle);
            this.objects = objects;
            this.bytes = bytes;
        }

        @Override
        protected void count() {
            totalObjects.set(objects);
            totalBytes.set(bytes);
        }

        @Override
        protected void run(int threads) throws Exception {
            setPhase("Copiando objetos del lado del servidor");
            while (doneObjects.get() < objects && !isCancelled()) {
                waitIfPaused();
                doneObjects.addAndGet(objects / 40);
                doneBytes.addAndGet(bytes / 40);
                Thread.sleep(150);
            }
        }
    }
}
