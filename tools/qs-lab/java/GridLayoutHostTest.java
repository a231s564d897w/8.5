package io.github.hyeokyoo.tabqp;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public final class GridLayoutHostTest {
    public static void main(String[] args) {
        preservesAllTilesAtEverySupportedWidth();
        keepsExpandedItemsBeforeLegacyItems();
        fillsQuickTileBoxOuterSpanWithoutTouchingItsPayload();
        expandsQuickTileBoxWhenCoordinateWidthAlreadyMatches();
        preservesSeparatelySavedDynamicTileWidth();
        resolvesCollisionsWithoutOverlappingOrDroppingItems();
        leavesLandscapeUnchanged();
        rejectsDuplicateIdentityAndInvalidWidth();
        rejectsUnsafeVerticalCoordinates();
        clampsExtremeHorizontalCoordinatesWithoutOverflow();
        System.out.println("GridLayoutHostTest: 10 test groups passed");
    }

    private static void preservesAllTilesAtEverySupportedWidth() {
        List<GridLayout.Tile> source = Arrays.asList(
                tile("wifi", 0, 0, 2, 1, false), tile("bluetooth", 2, 0, 2, 1, false),
                tile("airplane", 0, 1, 1, 1, false), tile("bar", 2, 1, 2, 1, false));
        for (int columns = 4; columns <= 8; columns++) {
            List<GridLayout.Tile> result = GridLayout.normalize(source, 4, columns, true);
            require(ids(result).equals(ids(source)), "normalization must preserve identity/order");
            GridLayout.validateNoOverlap(result, columns);
        }
    }

    private static void keepsExpandedItemsBeforeLegacyItems() {
        List<GridLayout.Tile> source = Arrays.asList(
                tile("legacy", 1, 0, 1, 1, false), tile("expanded", 6, 0, 2, 1, false));
        List<GridLayout.Tile> result = GridLayout.normalize(source, 4, 8, true);
        Map<Object, GridLayout.Tile> byId = map(result);
        require(byId.get("expanded").x == 6 && byId.get("expanded").width == 2,
                "already-expanded entry should retain coordinates");
        GridLayout.validateNoOverlap(result, 8);
    }

    private static void fillsQuickTileBoxOuterSpanWithoutTouchingItsPayload() {
        Object innerGrid = new Object();
        GridLayout.Tile box = new GridLayout.Tile(
                innerGrid, "tilebox", 0, 0, 4, 1, true, 0, true);
        GridLayout.Tile neighbour = new GridLayout.Tile(
                "neighbor", "neighbor", 4, 0, 1, 1, false);
        List<GridLayout.Tile> result = GridLayout.normalize(
                Arrays.asList(box, neighbour), 4, 8, true);
        Map<Object, GridLayout.Tile> byId = map(result);
        require(byId.get("tilebox").width == 8,
                "QuickTileBox outer wrapper must fill selected columns");
        require(byId.get("neighbor").y > 0,
                "neighbor in the expanded row must shift to a free row");
        require(byId.get("tilebox").payload == innerGrid,
                "inner grid payload must remain unchanged");
        GridLayout.validateNoOverlap(result, 8);
    }

    private static void expandsQuickTileBoxWhenCoordinateWidthAlreadyMatches() {
        GridLayout.Tile box = new GridLayout.Tile(
                new Object(), "tilebox", 0, 2, 4, 1, true, 0, true);
        GridLayout.Tile result = GridLayout.normalize(Arrays.asList(box), 8, 8, true).get(0);
        require(result.width == 8, "QuickTileBox should expand at fixed source width");
    }

    private static void preservesSeparatelySavedDynamicTileWidth() {
        GridLayout.Tile dynamic = new GridLayout.Tile(
                "multi-sim", "multi-sim", 0, 0, 4, 1, false, 3);
        GridLayout.Tile result = GridLayout.normalize(
                Arrays.asList(dynamic), 4, 6, true).get(0);
        require(result.width == 3,
                "dynamic Multi-SIM width must come from its independent span sidecar");

        GridLayout.Tile sameWidthSource = new GridLayout.Tile(
                "multi-sim", "multi-sim", 0, 0, 4, 1, false, 3);
        GridLayout.Tile sameWidthResult = GridLayout.normalize(
                Arrays.asList(sameWidthSource), 6, 6, true).get(0);
        require(sameWidthResult.width == 3,
                "dynamic width correction must also run when source and target grid widths match");
    }

    private static void resolvesCollisionsWithoutOverlappingOrDroppingItems() {
        List<GridLayout.Tile> source = Arrays.asList(
                tile("a", 0, 0, 2, 1, false), tile("b", 1, 0, 2, 1, false),
                tile("c", 3, 0, 1, 1, false), tile("d", 0, 1, 4, 1, false));
        List<GridLayout.Tile> result = GridLayout.normalize(source, 4, 5, true);
        require(ids(result).equals(ids(source)), "collision reflow must conserve identities");
        GridLayout.validateNoOverlap(result, 5);
    }

    private static void leavesLandscapeUnchanged() {
        List<GridLayout.Tile> source = Arrays.asList(tile("wide", 0, 0, 4, 1, false));
        List<GridLayout.Tile> result = GridLayout.normalize(source, 4, 8, false);
        require(result.get(0).x == 0 && result.get(0).width == 4,
                "landscape should remain unchanged");
    }

    private static void rejectsDuplicateIdentityAndInvalidWidth() {
        expectIllegalArgument(() -> GridLayout.normalize(Arrays.asList(
                tile("dup", 0, 0, 1, 1, false), tile("dup", 1, 0, 1, 1, false)), 4, 8, true));
        expectIllegalArgument(() -> GridLayout.normalize(
                Arrays.asList(tile("ok", 0, 0, 1, 1, false)), 4, 9, true));
    }

    private static void rejectsUnsafeVerticalCoordinates() {
        expectIllegalArgument(() -> GridLayout.normalize(Arrays.asList(
                tile("overflow-y", 0, Integer.MAX_VALUE - 1, 1, 4, false)), 4, 8, true));
    }

    private static void clampsExtremeHorizontalCoordinatesWithoutOverflow() {
        GridLayout.Tile source = tile("extreme-x", Integer.MAX_VALUE, 0, 1, 1, false);
        GridLayout.Tile result = GridLayout.normalize(Arrays.asList(source), 4, 8, true).get(0);
        require(result.x == 7, "extreme source coordinate should clamp to final column");
        GridLayout.validateNoOverlap(Arrays.asList(result), 8);
    }

    private static GridLayout.Tile tile(String id, int x, int y, int width, int height,
                                        boolean fullWidth) {
        return new GridLayout.Tile(id, id, x, y, width, height, fullWidth);
    }

    private static List<String> ids(List<GridLayout.Tile> tiles) {
        return tiles.stream().map(tile -> String.valueOf(tile.identity)).collect(Collectors.toList());
    }

    private static Map<Object, GridLayout.Tile> map(List<GridLayout.Tile> tiles) {
        return tiles.stream().collect(Collectors.toMap(tile -> tile.identity, Function.identity()));
    }

    private static void expectIllegalArgument(Runnable operation) {
        try {
            operation.run();
            throw new AssertionError("expected invalid input to be rejected");
        } catch (IllegalArgumentException expected) { }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
