package io.github.edronald7.ocibe.core.oci;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PagingTest {

    @Test
    void skipsTheContentOfTheLastListedFolder() {
        // OCI devolvió nextStartWith DENTRO de la carpeta: hay que saltar sus miles de objetos
        String next = ObjectStorageService.nextStart("ext_ref_bundle_hogar/part-00000-6fb6.parquet",
                List.of("ext_onetrust/", "ext_ref_bundle_hogar/"));
        assertEquals("ext_ref_bundle_hogar0", next);
        assertTrue(next.compareTo("ext_ref_bundle_hogar/zzzz") > 0, "queda después de todo su contenido");
        assertTrue(next.compareTo("ext_ref_bundle_hogar_v2/") < 0, "no salta carpetas hermanas que empiezan igual");
        assertTrue(next.compareTo("ext_ref_bundle_hogar0x/") <= 0, "ni las que empiezan por 0");
    }

    @Test
    void keepsNextStartWhenItIsNotInsideAFolder() {
        assertEquals("dt=2025-11-27.parquet", ObjectStorageService.nextStart("dt=2025-11-27.parquet", List.of("dt=2025-11-26/")));
        assertEquals("b", ObjectStorageService.nextStart("b", List.of()));
        assertNull(ObjectStorageService.nextStart(null, List.of("a/")));
    }

    @Test
    void worksWithNestedPrefixes() {
        assertEquals("ventas/pos/dt=202607210", ObjectStorageService.nextStart(
                "ventas/pos/dt=20260721/part-1.parquet", List.of("ventas/pos/dt=20260720/", "ventas/pos/dt=20260721/")));
        assertEquals("ventas/pos/dt=202607210", ObjectStorageService.skipPast("ventas/pos/dt=20260721/"));
    }
}
