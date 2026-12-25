package io.github.hyeokyoo.tabqp;

/** Test-only stand-in for the mapped QSPanelItem data-class wrapper. */
public final class FakeQSPanelItem {
    public final String label;
    public final int spanWidth;
    public final int spanHeight;
    public final long spanOffset;
    public final Object gridTileItem;

    public FakeQSPanelItem(String label, int spanWidth, int spanHeight,
                           long spanOffset, Object gridTileItem) {
        this.label = label;
        this.spanWidth = spanWidth;
        this.spanHeight = spanHeight;
        this.spanOffset = spanOffset;
        this.gridTileItem = gridTileItem;
    }

    public static FakeQSPanelItem copy$default(FakeQSPanelItem self, String label,
                                                int spanWidth, int spanHeight,
                                                long spanOffset, Object gridTileItem,
                                                int mask, Object marker) {
        if ((mask & 1) != 0) label = self.label;
        if ((mask & 2) != 0) spanWidth = self.spanWidth;
        if ((mask & 4) != 0) spanHeight = self.spanHeight;
        if ((mask & 8) != 0) spanOffset = self.spanOffset;
        if ((mask & 16) != 0) gridTileItem = self.gridTileItem;
        return new FakeQSPanelItem(label, spanWidth, spanHeight, spanOffset, gridTileItem);
    }
}
