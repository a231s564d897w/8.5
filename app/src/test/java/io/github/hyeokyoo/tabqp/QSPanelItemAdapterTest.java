package io.github.hyeokyoo.tabqp;

import com.android.systemui.samsung.quicksetting.domain.model.items.MultiSimPreferredBar;
import com.android.systemui.samsung.quicksetting.domain.model.items.QuickTileBox;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;

public final class QSPanelItemAdapterTest {
    @Test
    public void scalesNativeItemSpansUsingCopyDefault() throws Exception {
        FakeQSPanelItem wifi = item("Wi-Fi", 2, 1, 0, new Object());
        FakeQSPanelItem bluetooth = item("Bluetooth", 2, 1, pack(2, 0), new Object());
        List<?> result = adapter().normalize(Arrays.asList(wifi, bluetooth), 4, 8, true);
        FakeQSPanelItem nextWifi = (FakeQSPanelItem) result.get(0);
        FakeQSPanelItem nextBluetooth = (FakeQSPanelItem) result.get(1);
        assertEquals(4, nextWifi.spanWidth);
        assertEquals(4, nextBluetooth.spanWidth);
        assertNotSame(wifi, nextWifi);
        assertEquals("Wi-Fi", nextWifi.label);
        assertSame(wifi.gridTileItem, nextWifi.gridTileItem);
    }

    @Test
    public void returnsOriginalListWhenGeometryIsUnchanged() throws Exception {
        List<FakeQSPanelItem> source = Arrays.asList(item("Wi-Fi", 2, 1, 0, new Object()));
        assertSame(source, adapter().normalize(source, 4, 4, true));
    }

    @Test
    public void keepsQuickTileBoxAtStockOuterSpanWithoutChangingInnerModel() throws Exception {
        QuickTileBox inner = new QuickTileBox();
        FakeQSPanelItem box = item("TileBox", 4, 1, pack(0, 2), inner);
        FakeQSPanelItem result = (FakeQSPanelItem) adapter().normalize(
                Arrays.asList(box), 4, 8, true).get(0);
        assertEquals(4, result.spanWidth);
        assertSame(inner, result.gridTileItem);
    }

    @Test
    public void restoresDynamicMultiSimSpanFromItsIndependentSidecarWidth() throws Exception {
        FakeQSPanelItem multiSim = item("Multi-SIM", 4, 1, 0, new MultiSimPreferredBar());
        FakeQSPanelItem restored = (FakeQSPanelItem) adapter()
                .normalize(Arrays.asList(multiSim), 4, 6, true, 3).get(0);
        assertEquals(3, restored.spanWidth);
    }

    @Test
    public void recognizesMangledKotlinCopyDefaultBridge() {
        org.junit.Assert.assertTrue(QSPanelItemAdapter.isCopyDefaultName("copy-Abc123$default"));
        org.junit.Assert.assertTrue(QSPanelItemAdapter.isCopyDefaultName("copy$default"));
        org.junit.Assert.assertFalse(QSPanelItemAdapter.isCopyDefaultName("copy-Abc123"));
    }

    @Test
    public void keepsQuickTileBoxAtFourColumnsWhenSourceAndTargetWidthsAlreadyMatch() throws Exception {
        QuickTileBox inner = new QuickTileBox();
        FakeQSPanelItem box = item("TileBox", 4, 1, pack(0, 0), inner);
        FakeQSPanelItem result = (FakeQSPanelItem) adapter().normalize(
                Arrays.asList(box), 8, 8, true).get(0);
        assertEquals(4, result.spanWidth);
        assertSame(inner, result.gridTileItem);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsUnexpectedListElementTypes() throws Exception {
        adapter().normalize(Arrays.asList("not a panel item"), 4, 8, true);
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
}
