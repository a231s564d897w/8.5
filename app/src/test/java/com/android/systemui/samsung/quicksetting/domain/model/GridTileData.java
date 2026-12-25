package com.android.systemui.samsung.quicksetting.domain.model;

/** Test-only mirror of Samsung's mapped six-field GridTileData value. */
public final class GridTileData {
    public final String type;
    public final String spec;
    public final int spanX;
    public final int spanY;
    public final int spanWidth;
    public final int spanHeight;

    public GridTileData(String type, String spec, int spanX, int spanY,
                        int spanWidth, int spanHeight) {
        this.type = type;
        this.spec = spec;
        this.spanX = spanX;
        this.spanY = spanY;
        this.spanWidth = spanWidth;
        this.spanHeight = spanHeight;
    }
}
