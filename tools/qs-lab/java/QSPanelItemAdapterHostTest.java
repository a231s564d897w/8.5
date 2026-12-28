package io.github.hyeokyoo.tabqp;

import com.android.systemui.samsung.quicksetting.domain.model.items.MultiSimPreferredBar;
import com.android.systemui.samsung.quicksetting.domain.model.items.QuickTileBox;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class QSPanelItemAdapterHostTest {
    public static void main(String[] args) throws Exception {
        adaptsSelectedPanelItemSpansUsingCopyDefault();
        preservesTheOriginalListWhenNoGeometryChanges();
        widensPopulatedQuickTileBoxAndShiftsNeighbor();
        preservesEmptyQuickTileBoxNativeSpan();
        restoresDynamicMultiSimWidthFromItsSidecar();
        keepsEveryItemAndResolvesCollisions();
        rejectsUnexpectedPanelItemTypes();
        recognizesKotlinMangledCopyDefaultNames();
        System.out.println("QSPanelItemAdapterHostTest: 8 test groups passed");
    }

    private static void adaptsSelectedPanelItemSpansUsingCopyDefault() throws Exception {
        FakeQSPanelItem wifi = item("Wi-Fi", 2, 1, 0, new Object());
        FakeQSPanelItem bluetooth = item("Bluetooth", 2, 1, pack(2, 0), new Object());
        List<?> result = adapter().normalize(Arrays.asList(wifi, bluetooth), 4, 8, true);
        require(result.size() == 2, "all QSPanelItems should remain present");
        FakeQSPanelItem nextWifi = (FakeQSPanelItem) result.get(0);
        FakeQSPanelItem nextBluetooth = (FakeQSPanelItem) result.get(1);
        require(nextWifi != wifi && nextBluetooth != bluetooth, "changed wrappers should be rebuilt");
        require(nextWifi.spanWidth == 4 && nextBluetooth.spanWidth == 4,
                "normal tile spans should scale from four to eight columns");
        require("Wi-Fi".equals(nextWifi.label) && "Bluetooth".equals(nextBluetooth.label),
                "copy default should retain non-geometry values");
        require(nextWifi.gridTileItem == wifi.gridTileItem,
                "copy default should retain wrapped tile model");
    }

    private static void preservesTheOriginalListWhenNoGeometryChanges() throws Exception {
        List<FakeQSPanelItem> source = new ArrayList<>();
        source.add(item("Wi-Fi", 2, 1, 0, new Object()));
        require(adapter().normalize(source, 4, 4, true) == source,
                "unchanged geometry should retain the exact source list");
    }

    private static void widensPopulatedQuickTileBoxAndShiftsNeighbor() throws Exception {
        QuickTileBox innerGrid = new QuickTileBox();
        Object innerButton = new Object();
        innerGrid.tiles.add(innerButton);
        FakeQSPanelItem box = item("TileBox", 4, 1, pack(0, 0), innerGrid);
        FakeQSPanelItem neighbor = item("Wi-Fi", 1, 1, pack(4, 0), new Object());
        List<?> result = adapter().normalize(Arrays.asList(box, neighbor), 4, 8, true);
        FakeQSPanelItem normalizedBox = (FakeQSPanelItem) result.get(0);
        FakeQSPanelItem shifted = (FakeQSPanelItem) result.get(1);
        require(normalizedBox.spanWidth == 4,
                "populated QuickTileBox outer wrapper must keep its saved/native span (no forced full-width expansion)");
        require(normalizedBox.gridTileItem == innerGrid && innerGrid.tiles.get(0) == innerButton,
                "inner tile collection and identities must remain untouched");
        require(shifted.spanOffset == pack(4, 0),
                "neighbor should remain in place when QuickTileBox is not force-expanded");
        List<GridLayout.Tile> geometry = new ArrayList<>();
        for (Object value : result) {
            FakeQSPanelItem item = (FakeQSPanelItem) value;
            geometry.add(new GridLayout.Tile(item, item.label,
                    (int) (item.spanOffset >> 32), (int) item.spanOffset,
                    item.spanWidth, item.spanHeight, false));
        }
        GridLayout.validateNoOverlap(geometry, 8);
    }

    private static void preservesEmptyQuickTileBoxNativeSpan() throws Exception {
        QuickTileBox innerGrid = new QuickTileBox();
        FakeQSPanelItem box = item("TileBox", 4, 1, pack(0, 0), innerGrid);
        FakeQSPanelItem result = (FakeQSPanelItem) adapter()
                .normalize(Arrays.asList(box), 4, 8, true).get(0);
        require(result.spanWidth == 4,
                "empty QuickTileBox must retain native span for Samsung visibility logic");
        require(result.gridTileItem == innerGrid, "empty box model must remain unchanged");
    }

    private static void restoresDynamicMultiSimWidthFromItsSidecar() throws Exception {
        FakeQSPanelItem multiSim = item("Multi-SIM", 4, 1, 0, new MultiSimPreferredBar());
        FakeQSPanelItem restored = (FakeQSPanelItem) adapter()
                .normalize(Arrays.asList(multiSim), 4, 6, true, 3).get(0);
        require(restored.spanWidth == 3,
                "Multi-SIM wrapper must use its independently persisted custom span");
    }

    private static void keepsEveryItemAndResolvesCollisions() throws Exception {
        List<FakeQSPanelItem> source = Arrays.asList(
                item("A", 2, 1, 0, new Object()),
                item("B", 2, 1, pack(1, 0), new Object()),
                item("C", 1, 1, pack(3, 0), new Object()));
        List<?> result = adapter().normalize(source, 4, 5, true);
        require(result.size() == source.size(), "collision resolution must not drop entries");
        List<GridLayout.Tile> geometry = new ArrayList<>();
        for (Object value : result) {
            FakeQSPanelItem item = (FakeQSPanelItem) value;
            geometry.add(new GridLayout.Tile(item, item.label,
                    (int) (item.spanOffset >> 32), (int) item.spanOffset,
                    item.spanWidth, item.spanHeight, false));
        }
        GridLayout.validateNoOverlap(geometry, 5);
    }

    private static void rejectsUnexpectedPanelItemTypes() throws Exception {
        try {
            adapter().normalize(Arrays.asList("not a QSPanelItem"), 4, 8, true);
            throw new AssertionError("unexpected item type should be rejected");
        } catch (IllegalArgumentException expected) { }
    }

    private static void recognizesKotlinMangledCopyDefaultNames() {
        require(QSPanelItemAdapter.isCopyDefaultName("copy-ABC123$default"),
                "Kotlin mangled copy default name should be recognized");
        require(QSPanelItemAdapter.isCopyDefaultName("copy$default"),
                "plain copy default name should remain supported by fixtures");
        require(!QSPanelItemAdapter.isCopyDefaultName("copy-ABC123"),
                "non-default copy overload must not be recognized");
    }

    private static QSPanelItemAdapter adapter() throws Exception {
        return new QSPanelItemAdapter(FakeQSPanelItem.class);
    }

    private static FakeQSPanelItem item(String label, int width, int height, long offset, Object model) {
        return new FakeQSPanelItem(label, width, height, offset, model);
    }

    private static long pack(int x, int y) {
        return ((long) x << 32) | (y & 0xffffffffL);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
