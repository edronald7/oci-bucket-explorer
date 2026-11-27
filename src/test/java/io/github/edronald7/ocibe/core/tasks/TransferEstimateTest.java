package io.github.edronald7.ocibe.core.tasks;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransferEstimateTest {

    @Test
    void manySmallObjectsAreBoundByPerObjectCost() {
        // 1M objetos pequeños, misma región, 32 hilos: 1e6 * 0,6 / 32 ≈ 18.750 s (+ listado 300 s)
        TransferEstimate.Result r = TransferEstimate.estimate(1_000_000, 10L * 1024 * 1024 * 1024, false, 32);
        assertEquals(19_050, r.typicalSeconds());
        assertEquals(r.typicalSeconds() * 2, r.highSeconds());
    }

    @Test
    void fewLargeObjectsAreBoundByBandwidth() {
        // 100 objetos de 10 GB entre regiones: 1000 GB / 80 MB/s = 12.800 s
        TransferEstimate.Result r = TransferEstimate.estimate(100, 1000L * 1024 * 1024 * 1024, true, 16);
        assertEquals(12_800, r.typicalSeconds());
        assertTrue(r.assumptions().contains("entre regiones"));
    }

    @Test
    void formatsDurations() {
        assertEquals("45 s", TransferEstimate.format(45));
        assertEquals("12 min", TransferEstimate.format(12 * 60 + 5));
        assertEquals("5 h 18 min", TransferEstimate.format(19_080));
        assertEquals("3 días 2 h", TransferEstimate.format(74 * 3600));
    }

    @Test
    void replicationKeepsKeysUnchanged() {
        ReplicateBucketTask t = new ReplicateBucketTask(null, "sa-santiago-1", "raw", "us-ashburn-1", "ocid1.compartment.x",
                "raw", true, "Standard", false, CopyMoveTask.Conflict.SKIP_IDENTICAL, false);
        assertEquals("ventas/pos/dt=1/part-0.parquet", t.destinationKey("ventas/pos/dt=1/part-0.parquet"));
        assertEquals("REPLICAR", t.kind());
    }
}
