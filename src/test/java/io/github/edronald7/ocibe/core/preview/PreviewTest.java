package io.github.edronald7.ocibe.core.preview;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PreviewTest {

    @TempDir
    Path dir;

    private Path writeParquet() throws Exception {
        Path p = dir.resolve("ventas.parquet");
        try (Connection c = DriverManager.getConnection("jdbc:duckdb:"); Statement st = c.createStatement()) {
            st.execute("COPY (SELECT i AS id_venta, 'T-' || lpad(CAST(i % 7 AS VARCHAR), 3, '0') AS tienda, "
                    + "CAST(i * 1.25 AS DECIMAL(12,2)) AS monto, DATE '2025-11-27' AS fecha, "
                    + "CASE WHEN i % 10 = 0 THEN NULL ELSE 'POS' END AS canal "
                    + "FROM range(1, 5001) t(i)) TO '" + p + "' (FORMAT PARQUET, ROW_GROUP_SIZE 1000)");
        }
        return p;
    }

    @Test
    void parquetDataSchemaAndMetadata() throws Exception {
        Path p = writeParquet();
        try (PreviewEngine e = PreviewEngine.parquet(p)) {
            assertEquals(5000, e.count(null));
            assertEquals(715, e.count("tienda = 'T-001'"));
            PreviewEngine.ResultPage page = e.page("tienda = 'T-001'", "monto", true, 10, 0);
            assertEquals(10, page.rows().size());
            assertEquals("6248.75", page.rows().get(0).get(2));
            assertEquals("decimal(12,2)", page.columns().get(2).type());

            List<PreviewEngine.SchemaRow> schema = e.parquetSchema();
            assertEquals(5, schema.size());
            assertEquals("DECIMAL(12,2)", schema.get(2).logical());

            PreviewEngine.FileMeta m = e.fileMeta();
            assertEquals(5000, m.rows());
            assertTrue(m.rowGroups() >= 1);

            List<PreviewEngine.ColumnStats> stats = e.stats();
            assertEquals("id_venta", stats.get(0).name());
            assertEquals("1", stats.get(0).min());
            assertEquals("5000", stats.get(0).max());
            assertEquals("500", stats.get(4).nulls());
            assertEquals("6250.0", stats.get(2).max());

            PreviewEngine.ResultPage sql = e.sql("SELECT tienda, count(*) n FROM archivo GROUP BY 1 ORDER BY 1;", 100);
            assertEquals(7, sql.rows().size());

            Path out = dir.resolve("export.csv");
            e.exportView("tienda = 'T-002'", null, false, out);
            assertEquals(715 + 1, Files.readAllLines(out).size());
        }
    }

    @Test
    void sparseFooterOnlyFileExposesMetadata() throws Exception {
        Path p = writeParquet();
        long size = Files.size(p);
        byte[] last8 = new byte[8];
        try (RandomAccessFile f = new RandomAccessFile(p.toFile(), "r")) {
            f.seek(size - 8);
            f.readFully(last8);
            long start = ParquetFooter.footerStart(last8, size);
            byte[] footer = new byte[(int) (size - start)];
            f.seek(start);
            f.readFully(footer);
            Path sparse = dir.resolve("sparse.parquet");
            ParquetFooter.writeSparse(sparse, size, start, footer);
            assertEquals(size, Files.size(sparse));
            try (PreviewEngine e = PreviewEngine.parquetFooterOnly(sparse)) {
                assertEquals(5000, e.fileMeta().rows());
                assertEquals(5, e.parquetSchema().size());
                assertEquals("5000", e.stats().get(0).max());
            }
        }
    }

    @Test
    void sniffsSemicolonCsvWithCommaDecimalsInGzip() throws Exception {
        Path p = dir.resolve("ventas.csv.gz");
        String csv = "id_venta;fecha;tienda;monto;canal\n"
                + "88123011;2025-11-27;T-014;1842,50;POS\n"
                + "88120456;2025-11-27;T-014;1210,00;POS\n"
                + "88119987;2025-11-27;T-022;989,90;\"KIOSKO; norte\"\n";
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(p))) {
            out.write(csv.getBytes(StandardCharsets.UTF_8));
        }
        CsvSniffer.Sample s = CsvSniffer.sniff(p, 6);
        assertEquals(';', s.detected().delimiter());
        assertEquals(',', s.detected().decimal());
        assertEquals("UTF-8", s.detected().encoding());
        assertTrue(s.detected().header());
        assertEquals(5, CsvSniffer.split(s.lines().get(3), ';', '"').size());

        try (PreviewEngine e = PreviewEngine.csv(p, s.detected())) {
            assertEquals(3, e.count(null));
            PreviewEngine.ResultPage page = e.page(null, "monto", true, 10, 0);
            assertEquals("1842.5", page.rows().get(0).get(3).replaceAll("0+$", ""));
            assertEquals("KIOSKO; norte", page.rows().get(2).get(4));
        }
    }

    @Test
    void detectsLatin1AndPlainText() throws Exception {
        Path latin = dir.resolve("clientes.txt");
        Files.write(latin, "nombre|ciudad\nJosé|Cádiz\nMaría|Logroño\n".getBytes(StandardCharsets.ISO_8859_1));
        CsvSniffer.Sample s = CsvSniffer.sniff(latin, 6);
        assertEquals("ISO-8859-1", s.detected().encoding());
        assertEquals('|', s.detected().delimiter());

        Path log = dir.resolve("load.txt");
        Files.writeString(log, "2025-11-27 06:16 INFO carga terminada\n2025-11-27 06:17 INFO ok\n");
        assertFalse(CsvSniffer.sniff(log, 6).detected().delimiter() == ';');
    }

    @Test
    void tempManagerClear() throws Exception {
        TempManager t = new TempManager(dir.resolve("temp").toString());
        Path f = t.pathFor("datalake-raw", "ventas/pos/part-0.parquet");
        Files.writeString(f, "x");
        assertEquals("part-0.parquet", TempManager.displayName(f));
        assertEquals(1, t.files().size());
        t.clear();
        assertEquals(0, t.files().size());
    }
}
