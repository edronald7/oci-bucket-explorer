package io.github.edronald7.ocibe.core.oci;

import java.util.List;

/**
 * Una página del listado de un nivel. {@code nextStart} es null cuando el nivel quedó completo.
 */
public record LevelPage(List<Entry> entries, String nextStart, int hiddenCount) {

    public boolean hasMore() {
        return nextStart != null;
    }
}
