package com.sumeet.originpdf;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

public class EinkIconDrawable extends Drawable {

    public enum IconType {
        FILE,
        FOUNTAIN_PEN,
        BALLPOINT_PEN,
        HIGHLIGHTER,
        ERASER_STROKE,
        ERASER_AREA,
        LASSO,
        SHAPE_FREE,
        SHAPE_LINE,
        SHAPE_RECT,
        SHAPE_OVAL,
        LAYERS,
        ADD_PAGE,
        UNDO,
        REDO,
        REFRESH,
        CLEAR_PAGE,
        CONTRAST,
        SAVE
    }

    private IconType type;
    private boolean active = false;
    private final int sizePx;
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    public EinkIconDrawable(IconType type, int sizePx) {
        this.type = type;
        this.sizePx = sizePx;
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        fillPaint.setStyle(Paint.Style.FILL);
    }

    public void setIconType(IconType newType) {
        this.type = newType;
        invalidateSelf();
    }

    public void setActive(boolean active) {
        this.active = active;
        invalidateSelf();
    }

    @Override
    public int getIntrinsicWidth() {
        return sizePx;
    }

    @Override
    public int getIntrinsicHeight() {
        return sizePx;
    }

    @Override
    public void draw(Canvas c) {
        Rect b = getBounds();
        float w = b.width() > 0 ? b.width() : sizePx;
        float h = b.height() > 0 ? b.height() : sizePx;
        float s = Math.min(w, h);
        float cx = b.left + w / 2f;
        float cy = b.top + h / 2f;

        int fg = active ? Color.WHITE : Color.BLACK;
        strokePaint.setColor(fg);
        fillPaint.setColor(fg);
        strokePaint.setPathEffect(null);
        strokePaint.setStrokeWidth(Math.max(2f, s * 0.085f));
        path.reset();

        switch (type) {
            case FILE:
                // Folder outline
                path.moveTo(cx - s * 0.36f, cy - s * 0.26f);
                path.lineTo(cx - s * 0.10f, cy - s * 0.26f);
                path.lineTo(cx - s * 0.02f, cy - s * 0.16f);
                path.lineTo(cx + s * 0.36f, cy - s * 0.16f);
                path.lineTo(cx + s * 0.36f, cy + s * 0.28f);
                path.lineTo(cx - s * 0.36f, cy + s * 0.28f);
                path.close();
                c.drawPath(path, strokePaint);
                break;

            case FOUNTAIN_PEN:
                // Calligraphy nib + ink slit
                path.moveTo(cx, cy - s * 0.36f);
                path.lineTo(cx + s * 0.24f, cy + s * 0.06f);
                path.lineTo(cx + s * 0.14f, cy + s * 0.32f);
                path.lineTo(cx - s * 0.14f, cy + s * 0.32f);
                path.lineTo(cx - s * 0.24f, cy + s * 0.06f);
                path.close();
                c.drawPath(path, strokePaint);
                c.drawLine(cx, cy - s * 0.34f, cx, cy + s * 0.06f, strokePaint);
                c.drawCircle(cx, cy + s * 0.08f, s * 0.045f, fillPaint);
                break;

            case BALLPOINT_PEN:
                // Angled sleek pen barrel
                path.moveTo(cx + s * 0.24f, cy - s * 0.32f);
                path.lineTo(cx + s * 0.34f, cy - s * 0.22f);
                path.lineTo(cx - s * 0.14f, cy + s * 0.26f);
                path.lineTo(cx - s * 0.32f, cy + s * 0.32f);
                path.lineTo(cx - s * 0.26f, cy + s * 0.14f);
                path.close();
                c.drawPath(path, strokePaint);
                break;

            case HIGHLIGHTER:
                // Chisel-tip marker + underline bar
                path.moveTo(cx + s * 0.14f, cy - s * 0.34f);
                path.lineTo(cx + s * 0.32f, cy - s * 0.16f);
                path.lineTo(cx - s * 0.06f, cy + s * 0.22f);
                path.lineTo(cx - s * 0.24f, cy + s * 0.04f);
                path.close();
                c.drawPath(path, strokePaint);
                c.drawLine(cx - s * 0.32f, cy + s * 0.32f, cx + s * 0.32f, cy + s * 0.32f, strokePaint);
                break;

            case ERASER_STROKE:
                // Tilted block eraser + diagonal slash
                path.moveTo(cx - s * 0.04f, cy - s * 0.30f);
                path.lineTo(cx + s * 0.30f, cy + s * 0.04f);
                path.lineTo(cx + s * 0.04f, cy + s * 0.30f);
                path.lineTo(cx - s * 0.30f, cy - s * 0.04f);
                path.close();
                c.drawPath(path, strokePaint);
                c.drawLine(cx - s * 0.30f, cy + s * 0.30f, cx + s * 0.32f, cy + s * 0.30f, strokePaint);
                break;

            case ERASER_AREA:
                // Dotted/partial block eraser
                path.moveTo(cx - s * 0.04f, cy - s * 0.30f);
                path.lineTo(cx + s * 0.30f, cy + s * 0.04f);
                path.lineTo(cx + s * 0.04f, cy + s * 0.30f);
                path.lineTo(cx - s * 0.30f, cy - s * 0.04f);
                path.close();
                c.drawPath(path, strokePaint);
                c.drawCircle(cx - s * 0.22f, cy + s * 0.28f, s * 0.04f, fillPaint);
                c.drawCircle(cx, cy + s * 0.28f, s * 0.04f, fillPaint);
                c.drawCircle(cx + s * 0.22f, cy + s * 0.28f, s * 0.04f, fillPaint);
                break;

            case LASSO:
                // Dashed selection loop + knot tail
                strokePaint.setPathEffect(new DashPathEffect(new float[]{s * 0.12f, s * 0.08f}, 0f));
                c.drawOval(new RectF(cx - s * 0.32f, cy - s * 0.28f, cx + s * 0.32f, cy + s * 0.20f), strokePaint);
                strokePaint.setPathEffect(null);
                c.drawLine(cx + s * 0.08f, cy + s * 0.20f, cx + s * 0.24f, cy + s * 0.36f, strokePaint);
                break;

            case SHAPE_FREE:
                // Smooth freehand wave curve
                path.moveTo(cx - s * 0.34f, cy + s * 0.14f);
                path.cubicTo(cx - s * 0.14f, cy - s * 0.34f, cx + s * 0.10f, cy + s * 0.34f, cx + s * 0.34f, cy - s * 0.14f);
                c.drawPath(path, strokePaint);
                break;

            case SHAPE_LINE:
                c.drawLine(cx - s * 0.30f, cy + s * 0.30f, cx + s * 0.30f, cy - s * 0.30f, strokePaint);
                break;

            case SHAPE_RECT:
                c.drawRect(cx - s * 0.30f, cy - s * 0.24f, cx + s * 0.30f, cy + s * 0.24f, strokePaint);
                break;

            case SHAPE_OVAL:
                c.drawOval(new RectF(cx - s * 0.32f, cy - s * 0.24f, cx + s * 0.32f, cy + s * 0.24f), strokePaint);
                break;

            case LAYERS:
                // Stacked isometric diamond planes
                path.moveTo(cx, cy - s * 0.32f);
                path.lineTo(cx + s * 0.34f, cy - s * 0.12f);
                path.lineTo(cx, cy + s * 0.08f);
                path.lineTo(cx - s * 0.34f, cy - s * 0.12f);
                path.close();
                c.drawPath(path, strokePaint);
                path.reset();
                path.moveTo(cx - s * 0.34f, cy + s * 0.10f);
                path.lineTo(cx, cy + s * 0.30f);
                path.lineTo(cx + s * 0.34f, cy + s * 0.10f);
                c.drawPath(path, strokePaint);
                break;

            case ADD_PAGE:
                // Document sheet with + sign
                c.drawRect(cx - s * 0.26f, cy - s * 0.34f, cx + s * 0.26f, cy + s * 0.34f, strokePaint);
                c.drawLine(cx - s * 0.13f, cy, cx + s * 0.13f, cy, strokePaint);
                c.drawLine(cx, cy - s * 0.13f, cx, cy + s * 0.13f, strokePaint);
                break;

            case UNDO:
                // Curved left-pointing arrow
                path.moveTo(cx - s * 0.28f, cy - s * 0.06f);
                path.lineTo(cx - s * 0.10f, cy - s * 0.24f);
                path.moveTo(cx - s * 0.28f, cy - s * 0.06f);
                path.lineTo(cx - s * 0.10f, cy + s * 0.12f);
                c.drawPath(path, strokePaint);
                c.drawArc(new RectF(cx - s * 0.26f, cy - s * 0.06f, cx + s * 0.28f, cy + s * 0.34f), 270f, 160f, false, strokePaint);
                break;

            case REDO:
                // Curved right-pointing arrow
                path.moveTo(cx + s * 0.28f, cy - s * 0.06f);
                path.lineTo(cx + s * 0.10f, cy - s * 0.24f);
                path.moveTo(cx + s * 0.28f, cy - s * 0.06f);
                path.lineTo(cx + s * 0.10f, cy + s * 0.12f);
                c.drawPath(path, strokePaint);
                c.drawArc(new RectF(cx - s * 0.28f, cy - s * 0.06f, cx + s * 0.26f, cy + s * 0.34f), 270f, -160f, false, strokePaint);
                break;

            case REFRESH:
                // Circular refresh arc + arrow head
                c.drawArc(new RectF(cx - s * 0.28f, cy - s * 0.28f, cx + s * 0.28f, cy + s * 0.28f), 35f, 290f, false, strokePaint);
                path.moveTo(cx + s * 0.12f, cy - s * 0.32f);
                path.lineTo(cx + s * 0.30f, cy - s * 0.22f);
                path.lineTo(cx + s * 0.16f, cy - s * 0.10f);
                c.drawPath(path, strokePaint);
                break;

            case CLEAR_PAGE:
                // Trash bin outline
                c.drawLine(cx - s * 0.30f, cy - s * 0.20f, cx + s * 0.30f, cy - s * 0.20f, strokePaint);
                c.drawLine(cx - s * 0.10f, cy - s * 0.30f, cx + s * 0.10f, cy - s * 0.30f, strokePaint);
                path.moveTo(cx - s * 0.22f, cy - s * 0.20f);
                path.lineTo(cx - s * 0.18f, cy + s * 0.30f);
                path.lineTo(cx + s * 0.18f, cy + s * 0.30f);
                path.lineTo(cx + s * 0.22f, cy - s * 0.20f);
                c.drawPath(path, strokePaint);
                break;

            case CONTRAST:
                // Half-filled contrast circle
                c.drawCircle(cx, cy, s * 0.28f, strokePaint);
                c.drawArc(new RectF(cx - s * 0.28f, cy - s * 0.28f, cx + s * 0.28f, cy + s * 0.28f), 270f, 180f, true, fillPaint);
                break;

            case SAVE:
                // Tray with upward export arrow
                path.moveTo(cx - s * 0.30f, cy + s * 0.08f);
                path.lineTo(cx - s * 0.30f, cy + s * 0.30f);
                path.lineTo(cx + s * 0.30f, cy + s * 0.30f);
                path.lineTo(cx + s * 0.30f, cy + s * 0.08f);
                c.drawPath(path, strokePaint);
                c.drawLine(cx, cy + s * 0.14f, cx, cy - s * 0.30f, strokePaint);
                c.drawLine(cx - s * 0.14f, cy - s * 0.16f, cx, cy - s * 0.30f, strokePaint);
                c.drawLine(cx + s * 0.14f, cy - s * 0.16f, cx, cy - s * 0.30f, strokePaint);
                break;
        }
    }

    @Override
    public void setAlpha(int alpha) {}

    @Override
    public void setColorFilter(ColorFilter colorFilter) {}

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}