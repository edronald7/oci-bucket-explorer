package io.github.edronald7.ocibe.core.oci;

import java.util.List;

/**
 * Una página del listado de un nivel. {@code nextStart} es null cuando el nivel quedó completo.
 * {@code requests} = peticiones a OCI que costó la página (puede ser más de una: ver ObjectStorageService.listLevel).
 */
public record LevelPage(List<Entry> entries, String nextStart, int hiddenCount, int requests) {

    public LevelPage(List<Entry> entries, String nextStart, int hiddenCount) {
        this(entries, nextStart, hiddenCount, 1);
    }

    public boolean hasMore() {
        return nextStart != null;
    }
}
