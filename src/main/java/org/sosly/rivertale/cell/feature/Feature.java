package org.sosly.rivertale.cell.feature;

import java.util.Arrays;
import java.util.function.Predicate;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellClassifier;
import org.sosly.rivertale.cell.CellType;
import org.sosly.rivertale.metric.Store;
import org.sosly.rivertale.metric.Timer;
import org.sosly.rivertale.river.Watershed;

public enum Feature {
    // Sources (ordered by specificity: most specific first)
    SNOWMELT(CellType.SOURCE, new Snowmelt()),
    SEEP(CellType.SOURCE, new Seep()),
    CRATER(CellType.SOURCE, new Crater()),
    SPRING(CellType.SOURCE, new Spring()),

    // Termini
    DELTA(CellType.TERMINUS, new Delta()),
    ESTUARY(CellType.TERMINUS, new Estuary()),
    WETLAND(CellType.TERMINUS, new Wetland()),
    MOUTH(CellType.TERMINUS, new Mouth()),

    // Junctions
    CONFLUENCE(CellType.JUNCTION, new Confluence()),
    BIFURCATION(CellType.JUNCTION, new Bifurcation()),

    // Lakes
    ENDORHEIC(CellType.LAKE, new Endorheic()),
    KETTLE(CellType.LAKE, new Kettle()),
    SINKHOLE(CellType.LAKE, new Sinkhole()),
    LAGOON(CellType.LAKE, new Lagoon()),
    TECTONIC(CellType.LAKE, new Tectonic()),

    // Courses (drop-based features first, then braid, then fallback)
    WATERFALL(CellType.COURSE, new Waterfall()),
    CASCADE(CellType.COURSE, new Cascade()),
    RAPIDS(CellType.COURSE, new Rapids()),
    BRAID(CellType.COURSE, new Braid()),
    RUN(CellType.COURSE, new Run()),

    // Fallback
    DIVIDE(CellType.NONE, new Divide()),
    NONE(CellType.NONE, new None());

    public final CellType type;
    public final FeatureHandler handler;
    private static final Feature[] VALUES = values();
    private static final Feature[] WATERSHED_FEATURES = Arrays.stream(VALUES)
        .filter(feature -> feature.type == CellType.JUNCTION || feature.type == CellType.COURSE)
        .toArray(Feature[]::new);

    Feature(CellType type, FeatureHandler handler) {
        this.handler = handler;
        this.type = type;
    }

    public static Cell classifyTerrain(Cell cell, CellClassifier classifier) {
        if (cell.isOcean()) {
            return cell.withFeature(NONE);
        }
        return classify(cell, VALUES, feature -> feature.handler.classifyTerrain(cell, classifier));
    }

    public static Cell classifyWatershed(Cell cell, Watershed watershed) {
        if (cell.feature() == SNOWMELT && watershed.upstream(cell.pos()).isEmpty()) {
            return cell;
        }
        return classify(cell, WATERSHED_FEATURES, feature -> feature.handler.classify(cell, watershed));
    }

    private static Cell classify(Cell cell, Feature[] candidates, Predicate<Feature> matches) {
        Timer.Record record = Store.getTimer(Feature.class, "classify").start();
        for (Feature feature : candidates) {
            if (matches.test(feature)) {
                record.stop();
                return cell.withFeature(feature);
            }
        }

        record.stop();
        return cell.withFeature(NONE);
    }
}
