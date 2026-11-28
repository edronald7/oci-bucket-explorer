package io.github.edronald7.ocibe.core.preview;

import io.github.edronald7.ocibe.core.i18n.I18n;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Motor de vista previa sobre DuckDB embebido (en memoria). El archivo local se expone como la vista {@code archivo}.
 * Todo es de solo lectura: nada se escribe de vuelta al bucket.
 */
public final class PreviewEngine implements AutoCloseable {

    public record Column(String name, String type) {
    }

    public record ResultPage(List<Column> columns, List<List<String>> rows, long elapsedMs) {
    }

    public record SchemaRow(String name, String physical, String logical, String nullable) {
    }

    public record FileMeta(long rows, long rowGroups, String compression, String formatVersion, String createdBy) {
    }

    public record ColumnStats(String name, String min, String max, String nulls, String encodings) {
    }

    private final Connection conn;
    private final Path file;
    private final boolean parquet;

    private PreviewEngine(Path file, boolean parquet, String source) throws SQLException {
        this.file = file;
        this.parquet = parquet;
        try {
            Class.forName("org.duckdb.DuckDBDriver");
        } catch (ClassNotFoundException e) {
            throw new SQLException(I18n.t("Driver DuckDB no disponible"), e);
        }
        this.conn = DriverManager.getConnection("jdbc:duckdb:");
        try (Statement st = conn.createStatement()) {
            st.execute("CREATE VIEW archivo AS SELECT * FROM " + source);
            st.execute("CREATE VIEW file AS SELECT * FROM archivo"); // alias en inglés para la pestaña SQL
        }
    }

    public static PreviewEngine parquet(Path file) throws SQLException {
        return new PreviewEngine(file, true, "read_parquet(" + lit(file.toString()) + ")");
    }

    /** Solo metadata/esquema (archivo disperso con únicamente el footer). No consultar datos. */
    public static PreviewEngine parquetFooterOnly(Path sparseFile) throws SQLException {
        return parquet(sparseFile);
    }

    public static PreviewEngine csv(Path file, CsvSniffer.CsvOptions o) throws SQLException {
        String enc = "UTF-8".equalsIgnoreCase(o.encoding()) ? "utf-8"
                : o.encoding().toUpperCase(Locale.ROOT).startsWith("UTF-16") ? "utf-16" : "latin-1";
        StringBuilder src = new StringBuilder("read_csv(").append(lit(file.toString()))
                .append(", delim=").append(lit(String.valueOf(o.delimiter())))
                .append(", header=").append(o.header())
                .append(", encoding=").append(lit(enc))
                .append(", sample_size=20480");
        if (o.quote() != 0) {
            src.append(", quote=").append(lit(String.valueOf(o.quote())));
        } else {
            src.append(", quote=''");
        }
        if (o.decimal() == ',') {
            src.append(", decimal_separator=','");
        }
        src.append(")");
        return new PreviewEngine(file, false, src.toString());
    }

    public boolean isParquet() {
        return parquet;
    }

    public Path file() {
        return file;
    }

    // ------------------------------------------------------------ datos

    public synchronized List<Column> columns() throws SQLException {
        List<Column> out = new ArrayList<>();
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery("DESCRIBE archivo")) {
            while (rs.next()) {
                out.add(new Column(rs.getString("column_name"), rs.getString("column_type").toLowerCase(Locale.ROOT)));
            }
        }
        return out;
    }

    public synchronized long count(String filter) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT count(*) FROM archivo" + where(filter))) {
            rs.next();
            return rs.getLong(1);
        }
    }

    public synchronized ResultPage page(String filter, String orderColumn, boolean desc, int limit, long offset) throws SQLException {
        return query(selectSql(filter, orderColumn, desc) + " LIMIT " + limit + " OFFSET " + offset, Integer.MAX_VALUE);
    }

    /** Consulta libre del usuario (pestaña SQL), truncada a {@code maxRows}. */
    public synchronized ResultPage sql(String sql, int maxRows) throws SQLException {
        return query(stripSemicolon(sql), maxRows);
    }

    public synchronized void exportView(String filter, String orderColumn, boolean desc, Path target) throws SQLException {
        copyTo(selectSql(filter, orderColumn, desc), target);
    }

    public synchronized void exportSql(String sql, Path target) throws SQLException {
        copyTo(stripSemicolon(sql), target);
    }

    private void copyTo(String select, Path target) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.execute("COPY (" + select + ") TO " + lit(target.toString()) + " (HEADER, DELIMITER ',')");
        }
    }

    private String selectSql(String filter, String orderColumn, boolean desc) {
        String sql = "SELECT * FROM archivo" + where(filter);
        if (orderColumn != null && !orderColumn.isBlank()) {
            sql += " ORDER BY " + ident(orderColumn) + (desc ? " DESC" : " ASC") + " NULLS LAST";
        }
        return sql;
    }

    private ResultPage query(String sql, int maxRows) throws SQLException {
        long t0 = System.nanoTime();
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            ResultSetMetaData md = rs.getMetaData();
            int n = md.getColumnCount();
            List<Column> cols = new ArrayList<>(n);
            for (int i = 1; i <= n; i++) {
                cols.add(new Column(md.getColumnLabel(i), md.getColumnTypeName(i).toLowerCase(Locale.ROOT)));
            }
            List<List<String>> rows = new ArrayList<>();
            while (rs.next() && rows.size() < maxRows) {
                List<String> row = new ArrayList<>(n);
                for (int i = 1; i <= n; i++) {
                    row.add(rs.getString(i));
                }
                rows.add(row);
            }
            return new ResultPage(cols, rows, (System.nanoTime() - t0) / 1_000_000);
        }
    }

    // ------------------------------------------------------------ parquet

    public synchronized List<SchemaRow> parquetSchema() throws SQLException {
        List<SchemaRow> out = new ArrayList<>();
        String sql = "SELECT name, type, converted_type, logical_type, repetition_type, num_children, scale, precision "
                + "FROM parquet_schema(" + lit(file.toString()) + ")";
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            boolean first = true;
            while (rs.next()) {
                if (first) { // nodo raíz del esquema
                    first = false;
                    continue;
                }
                String physical = rs.getString("type");
                String converted = rs.getString("converted_type");
                String logical = rs.getString("logical_type");
                String log = logical != null ? logical : converted;
                if ("DECIMAL".equalsIgnoreCase(converted)) {
                    log = "DECIMAL(" + rs.getInt("precision") + "," + rs.getInt("scale") + ")";
                }
                if (physical == null) {
                    physical = "GROUP (" + rs.getInt("num_children") + ")";
                }
                String rep = rs.getString("repetition_type");
                out.add(new SchemaRow(rs.getString("name"), physical, log == null ? "—" : log,
                        "REQUIRED".equalsIgnoreCase(rep) ? "No" : "REPEATED".equalsIgnoreCase(rep) ? I18n.t("Repetido") : I18n.t("Sí")));
            }
        }
        return out;
    }

    public synchronized FileMeta fileMeta() throws SQLException {
        String path = lit(file.toString());
        long rows;
        long groups;
        String version;
        String createdBy;
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT num_rows, num_row_groups, format_version, created_by FROM parquet_file_metadata(" + path + ")")) {
            rs.next();
            rows = rs.getLong(1);
            groups = rs.getLong(2);
            version = rs.getString(3);
            createdBy = rs.getString(4);
        }
        String compression;
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT string_agg(DISTINCT compression, ', ') FROM parquet_metadata(" + path + ")")) {
            rs.next();
            compression = rs.getString(1);
        }
        return new FileMeta(rows, groups, compression, version, createdBy);
    }

    public synchronized List<ColumnStats> stats() throws SQLException {
        // Enteros: comparar como BIGINT; decimales/double: como DOUBLE; el resto (texto, fechas ISO) lexicográfico.
        String sql = """
                SELECT path_in_schema,
                  CASE WHEN bool_and(regexp_full_match(stats_min_value, '-?[0-9]+')) THEN CAST(min(TRY_CAST(stats_min_value AS BIGINT)) AS VARCHAR)
                       WHEN count(stats_min_value) = count(TRY_CAST(stats_min_value AS DOUBLE)) THEN CAST(min(TRY_CAST(stats_min_value AS DOUBLE)) AS VARCHAR)
                       ELSE min(stats_min_value) END AS mn,
                  CASE WHEN bool_and(regexp_full_match(stats_max_value, '-?[0-9]+')) THEN CAST(max(TRY_CAST(stats_max_value AS BIGINT)) AS VARCHAR)
                       WHEN count(stats_max_value) = count(TRY_CAST(stats_max_value AS DOUBLE)) THEN CAST(max(TRY_CAST(stats_max_value AS DOUBLE)) AS VARCHAR)
                       ELSE max(stats_max_value) END AS mx,
                  sum(stats_null_count) AS nulls,
                  any_value(encodings) AS enc
                FROM parquet_metadata(%s)
                GROUP BY path_in_schema
                ORDER BY min(column_id)
                """.formatted(lit(file.toString()));
        List<ColumnStats> out = new ArrayList<>();
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                String nulls = rs.getString("nulls");
                out.add(new ColumnStats(rs.getString(1), nz(rs.getString("mn")), nz(rs.getString("mx")),
                        nulls == null ? "—" : nulls, nz(rs.getString("enc"))));
            }
        }
        return out;
    }

    // ------------------------------------------------------------ util

    private static String nz(String s) {
        return s == null ? "—" : s;
    }

    private static String where(String filter) {
        return filter == null || filter.isBlank() ? "" : " WHERE " + filter;
    }

    private static String stripSemicolon(String sql) {
        String s = sql.trim();
        while (s.endsWith(";")) {
            s = s.substring(0, s.length() - 1).trim();
        }
        return s;
    }

    static String lit(String s) {
        return "'" + s.replace("'", "''") + "'";
    }

    static String ident(String s) {
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    @Override
    public synchronized void close() {
        try {
            conn.close();
        } catch (SQLException ignored) {
            // nada que hacer
        }
    }
}
