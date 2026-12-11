package org.sosly.rivertale.cell;

import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

public enum CellTag {
    SWALLET,
    SUBTERRANEAN,
    RESURGENCE;

    public static Optional<CellTag> dominantUnderground(Set<CellTag> tags) {
        if (tags.contains(RESURGENCE)) {
            return Optional.of(RESURGENCE);
        }
        if (tags.contains(SWALLET)) {
            return Optional.of(SWALLET);
        }
        if (tags.contains(SUBTERRANEAN)) {
            return Optional.of(SUBTERRANEAN);
        }
        return Optional.empty();
    }

    public static String format(Set<CellTag> tags) {
        if (tags.isEmpty()) {
            return "(none)";
        }
        return tags.stream().sorted().map(CellTag::name).collect(Collectors.joining(", "));
    }
}
