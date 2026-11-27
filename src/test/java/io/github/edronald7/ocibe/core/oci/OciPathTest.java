package io.github.edronald7.ocibe.core.oci;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OciPathTest {

    @Test
    void parsesFullUri() {
        OciPath p = OciPath.parse("oci://datalake-raw@minamespace/ventas/pos/dt=2025-11-27/");
        assertEquals("datalake-raw", p.bucket());
        assertEquals("minamespace", p.namespace());
        assertEquals("ventas/pos/dt=2025-11-27/", p.prefix());
    }

    @Test
    void normalizesMissingTrailingSlashAndNamespace() {
        OciPath p = OciPath.parse("oci://raw/ventas/pos");
        assertEquals("raw", p.bucket());
        assertNull(p.namespace());
        assertEquals("ventas/pos/", p.prefix());
        assertEquals("", OciPath.parse("oci://raw").prefix());
    }

    @Test
    void acceptsBucketSlashPrefix() {
        OciPath p = OciPath.parse("raw/a/b");
        assertEquals("raw", p.bucket());
        assertEquals("a/b/", p.prefix());
    }

    @Test
    void rejectsOtherSchemes() {
        assertThrows(IllegalArgumentException.class, () -> OciPath.parse("s3://bucket/x"));
    }

    @Test
    void parentOf() {
        assertEquals("ventas/", OciPath.parentOf("ventas/pos/"));
        assertEquals("", OciPath.parentOf("ventas/"));
        assertEquals("", OciPath.parentOf(""));
    }

    @Test
    void entryNamesAndKinds() {
        Entry folder = Entry.folder("ventas/pos/dt=2025-11-27/");
        assertEquals("dt=2025-11-27/", folder.name());
        assertEquals(Entry.Kind.FOLDER, folder.kind());

        Entry gz = new Entry("a/b/file.CSV.gz", false, 10, null, null, null);
        assertEquals("file.CSV.gz", gz.name());
        assertEquals(Entry.Kind.CSV, gz.kind());
        assertEquals("CSV (gzip)", gz.typeLabel());

        assertEquals(Entry.Kind.PARQUET, Entry.kindOf("x/part-0.snappy.parquet", false));
        assertEquals(Entry.Kind.TEXT, Entry.kindOf("x/load.log", false));
        assertEquals(Entry.Kind.OTHER, Entry.kindOf("x/blob.bin", false));
    }

    @Test
    void hiddenControlFiles() {
        assertTrue(new Entry("p/_SUCCESS", false, 0, null, null, null).isHidden());
        assertTrue(new Entry("p/.part-0.parquet.crc", false, 0, null, null, null).isHidden());
        assertFalse(new Entry("p/part-0.parquet", false, 0, null, null, null).isHidden());
        assertFalse(Entry.folder("p/_delta_log/").isHidden());
    }
}
