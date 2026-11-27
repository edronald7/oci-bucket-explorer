package io.github.edronald7.ocibe.core.tasks;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CopyMoveTaskTest {

    private static CopyMoveTask task(String base, String dst) {
        return new CopyMoveTask(null, "COPIAR", "t", "s", "r", "b",
                List.of(new BulkTask.Item(base, true, -1)), base, "r", "b2", dst, false, CopyMoveTask.Conflict.SKIP);
    }

    @Test
    void copyKeepsRelativePathUnderDestination() {
        CopyMoveTask t = new CopyMoveTask(null, "COPIAR", "t", "s", "r", "b",
                List.of(new BulkTask.Item("ventas/pos/dt=1/", true, -1)), "ventas/pos/", "r", "b2", "x/", false, CopyMoveTask.Conflict.SKIP);
        assertEquals("x/dt=1/part-0.parquet", t.destinationKey("ventas/pos/dt=1/part-0.parquet"));
    }

    @Test
    void renameFolderReplacesPrefix() {
        CopyMoveTask t = task("curated/staging/", "curated/staging_old/");
        assertEquals("curated/staging_old/a/b.json", t.destinationKey("curated/staging/a/b.json"));
        assertEquals("curated/staging_old/", t.destinationKey("curated/staging/"));
    }

    @Test
    void progressCountsSkippedAndErrors() {
        CopyMoveTask t = task("a/", "b/");
        t.presetTotals(4, 400);
        t.doneObjects.set(2);
        t.skipped.set(1);
        t.errors.set(1);
        assertEquals(1.0, t.progress());
    }
}
