package io.github.hyeokyoo.tabqp;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.OvershootInterpolator;

import com.google.android.material.color.MaterialColors;

/**
 * Small illustration of the selected portrait grid: two rows of one-cell tiles plus one tile
 * stretched across the full width (the kind of span this module allows). It is purely visual and
 * never touches SystemUI. Colors come from the current Material theme, so it follows dynamic
 * color and light/dark mode.
 */
public final class GridPreviewView extends View {
    private static final long POP_MS = 320L;

    private final Paint panelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint primaryPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint secondaryPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint widePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float density;

    private int columns = GridColumns.DEFAULT;
    private float pop = 1f;
    private ValueAnimator animator;

    public GridPreviewView(Context context) {
        this(context, null);
    }

    public GridPreviewView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = context.getResources().getDisplayMetrics().density;
        panelPaint.setColor(MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorSurfaceContainerLowest, 0xFFFFFFFF));
        primaryPaint.setColor(MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorSecondaryContainer, 0xFF3978E8));
        secondaryPaint.setColor(MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorSecondary, 0xFF5B6B8C));
        widePaint.setColor(MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorTertiary, 0xFF7A5C8E));
        updateDescription();
    }

    /** Shows {@code newColumns} (clamped to the supported range), with a short springy pop. */
    public void setColumns(int newColumns, boolean animate) {
        int clamped = GridColumns.clamp(newColumns);
        if (clamped == columns) return;
        columns = clamped;
        updateDescription();
        if (animator != null) animator.cancel();
        if (!animate) {
            pop = 1f;
            invalidate();
            return;
        }
        animator = ValueAnimator.ofFloat(0.7f, 1f);
        animator.setDuration(POP_MS);
        animator.setInterpolator(new OvershootInterpolator(2.2f));
        animator.addUpdateListener(a -> {
            pop = (Float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) animator.cancel();
        super.onDetachedFromWindow();
    }

    private void updateDescription() {
        setContentDescription(getContext().getString(R.string.preview_description, columns));
    }

    private float dp(float value) {
        return value * density;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float width = getWidth();
        float height = getHeight();
        if (width <= 0f || height <= 0f) return;

        rect.set(0f, 0f, width, height);
        canvas.drawRoundRect(rect, dp(20), dp(20), panelPaint);

        float padding = dp(12);
        float gap = dp(6);
        float cellHeight = dp(26);
        float cellWidth = (width - 2f * padding - gap * (columns - 1)) / columns;
        float contentHeight = 3f * cellHeight + 2f * gap;
        float top = (height - contentHeight) / 2f;
        float radius = Math.min(cellWidth, cellHeight) * 0.38f;

        for (int row = 0; row < 2; row++) {
            Paint paint = row == 0 ? primaryPaint : secondaryPaint;
            float y = top + row * (cellHeight + gap);
            for (int col = 0; col < columns; col++) {
                float x = padding + col * (cellWidth + gap);
                drawPopped(canvas, x, y, cellWidth, cellHeight, radius, paint);
            }
        }

        float wideY = top + 2f * (cellHeight + gap);
        drawPopped(canvas, padding, wideY, width - 2f * padding, cellHeight,
                cellHeight / 2f, widePaint);
    }

    private void drawPopped(Canvas canvas, float x, float y, float w, float h,
                            float radius, Paint paint) {
        float dx = (w - w * pop) / 2f;
        float dy = (h - h * pop) / 2f;
        rect.set(x + dx, y + dy, x + w - dx, y + h - dy);
        canvas.drawRoundRect(rect, radius, radius, paint);
    }
}
