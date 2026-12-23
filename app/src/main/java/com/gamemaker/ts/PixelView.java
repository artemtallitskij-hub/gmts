package com.gamemaker.ts;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.ArrayDeque;

/** Пиксельный холст. Режимы: карандаш, ластик, заливка, маска коллизии. */
final class PixelView extends View {
    static final int PEN = 0, ERASE = 1, FILL = 2, MASK = 3, LINE = 4, RECT = 5, OVAL = 6, PICK = 7, SELECT = 8, WAND = 9, TEXT = 10;
    String text = "";
    private boolean[] sel;
    private boolean moving;
    int brush = 1;
    boolean round;
    java.util.function.IntConsumer picked;
    private final ArrayDeque<int[]> history = new ArrayDeque<>();
    private int[] before;
    final Bitmap image;
    final Rect mask;
    int tool = PEN, color = Color.GREEN;
    private final Paint paint = new Paint();
    private final boolean editable;
    private final Runnable changed;
    private float size = 1;
    private int startX, startY, lastX, lastY;

    PixelView(Context c, Bitmap image, Rect mask, boolean editable, Runnable changed) {
        super(c);
        this.image = image;
        this.mask = mask;
        this.editable = editable;
        this.changed = changed;
    }

    private int[] pixels() {
        int[] p = new int[image.getWidth() * image.getHeight()];
        image.getPixels(p, 0, image.getWidth(), 0, 0, image.getWidth(), image.getHeight());
        return p;
    }

    private void restore(int[] p) { image.setPixels(p, 0, image.getWidth(), 0, 0, image.getWidth(), image.getHeight()); }

    void undo() {
        if (!editable || history.isEmpty()) return;
        restore(history.pop());
        invalidate();
        changed.run();
    }

    private void line(int x0, int y0, int x1, int y1, int value) {
        int steps = Math.max(1, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
        for (int i = 0; i <= steps; i++)
            dot(x0 + Math.round((x1 - x0) * i / (float) steps), y0 + Math.round((y1 - y0) * i / (float) steps), value);
    }

    private void dot(int cx, int cy, int value) {
        float mid = (brush - 1) / 2f;
        for (int dy = 0; dy < brush; dy++)
            for (int dx = 0; dx < brush; dx++) {
                if (round && brush > 2 && (dx - mid) * (dx - mid) + (dy - mid) * (dy - mid) > brush * brush / 4f) continue;
                int x = cx + dx - brush / 2, y = cy + dy - brush / 2;
                if (x >= 0 && y >= 0 && x < image.getWidth() && y < image.getHeight()) image.setPixel(x, y, value);
            }
    }

    /** Отражение или поворот (поворот только для квадрата). */
    void transform(float sx, float sy, int degrees) {
        if (!editable || (degrees != 0 && image.getWidth() != image.getHeight())) return;
        history.push(pixels());
        Matrix m = new Matrix();
        m.postScale(sx, sy);
        m.postRotate(degrees);
        Bitmap out = Bitmap.createBitmap(image, 0, 0, image.getWidth(), image.getHeight(), m, false);
        int[] data = new int[image.getWidth() * image.getHeight()];
        out.getPixels(data, 0, image.getWidth(), 0, 0, image.getWidth(), image.getHeight());
        restore(data);
        invalidate();
        changed.run();
    }

    @Override protected void onDraw(Canvas c) {
        size = Math.min(getWidth() / (float) image.getWidth(), getHeight() / (float) image.getHeight());
        paint.setStyle(Paint.Style.FILL);
        float cell = size * Math.max(1, image.getWidth() / 16);
        for (int y = 0; y * cell < image.getHeight() * size; y++)
            for (int x = 0; x * cell < image.getWidth() * size; x++) {
                paint.setColor((x + y) % 2 == 0 ? 0xff555555 : 0xff444444);
                c.drawRect(x * cell, y * cell, Math.min((x + 1) * cell, image.getWidth() * size), Math.min((y + 1) * cell, image.getHeight() * size), paint);
            }
        paint.setColor(Color.BLACK);
        paint.setFilterBitmap(false);
        paint.setAntiAlias(false);
        c.drawBitmap(image, null, new RectF(0, 0, image.getWidth() * size, image.getHeight() * size), paint);
        paint.setStyle(Paint.Style.STROKE);
        if (size >= 6) {
            paint.setStrokeWidth(1);
            paint.setColor(0x33ffffff);
            for (int x = 0; x <= image.getWidth(); x++) c.drawLine(x * size, 0, x * size, image.getHeight() * size, paint);
            for (int y = 0; y <= image.getHeight(); y++) c.drawLine(0, y * size, image.getWidth() * size, y * size, paint);
        }
        if (sel != null) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x6600c8ff);
            for (int k = 0; k < sel.length; k++) if (sel[k]) {
                int x = k % image.getWidth(), y = k / image.getWidth();
                c.drawRect(x * size, y * size, (x + 1) * size, (y + 1) * size, paint);
            }
            paint.setStyle(Paint.Style.STROKE);
        }
        paint.setStrokeWidth(3);
        paint.setColor(Color.RED);
        c.drawRect(mask.left * size, mask.top * size, mask.right * size, mask.bottom * size, paint);
    }

    /** right и bottom здесь не включаются, как в android.graphics.Rect. */
    @Override public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (!editable || action == MotionEvent.ACTION_CANCEL) return true;
        int x = Math.max(0, Math.min(image.getWidth() - 1, (int) (e.getX() / size)));
        int y = Math.max(0, Math.min(image.getHeight() - 1, (int) (e.getY() / size)));
        if (tool == PICK) {
            if (picked != null) picked.accept(image.getPixel(x, y));
            return true;
        }
        if (tool == SELECT || tool == WAND) return select(action, x, y);
        sel = null;
        if (tool == TEXT) {
            if (action == MotionEvent.ACTION_DOWN && !text.isEmpty()) {
                history.push(pixels());
                Paint t = new Paint();
                t.setColor(color);
                t.setAntiAlias(false);
                t.setTextSize(Math.max(8, brush * 8));
                new Canvas(image).drawText(text, x, y, t);
                invalidate();
                changed.run();
            }
            return true;
        }
        if (action == MotionEvent.ACTION_DOWN) {
            startX = lastX = x; startY = lastY = y;
            if (tool != MASK) {
                before = pixels();
                history.push(before);
                if (history.size() > 30) history.removeLast();
            }
            if (tool == FILL) fill(x, y);
        }
        if (tool == MASK) mask.set(Math.min(x, startX), Math.min(y, startY), Math.max(x, startX) + 1, Math.max(y, startY) + 1);
        else if (tool == LINE || tool == RECT || tool == OVAL) {
            restore(before);
            if (tool == OVAL) {
                double cx = (startX + x) / 2.0, cy = (startY + y) / 2.0, rx = Math.abs(x - startX) / 2.0, ry = Math.abs(y - startY) / 2.0;
                for (int a = 0; a < 720; a++)
                    dot((int) Math.round(cx + rx * Math.cos(Math.toRadians(a / 2.0))), (int) Math.round(cy + ry * Math.sin(Math.toRadians(a / 2.0))), color);
            } else if (tool == LINE) line(startX, startY, x, y, color);
            else {
                line(startX, startY, x, startY, color);
                line(startX, y, x, y, color);
                line(startX, startY, startX, y, color);
                line(x, startY, x, y, color);
            }
        } else if (tool != FILL) line(lastX, lastY, x, y, tool == ERASE ? 0 : color);
        lastX = x;
        lastY = y;
        invalidate();
        if (action == MotionEvent.ACTION_UP) changed.run();
        return true;
    }

    /** Выделение прямоугольником или палочкой; протяните выделенное, чтобы переместить. */
    private boolean select(int action, int x, int y) {
        int w = image.getWidth(), h = image.getHeight();
        if (action == MotionEvent.ACTION_DOWN) {
            startX = x; startY = y;
            moving = sel != null && sel[y * w + x];
            if (!moving) {
                sel = new boolean[w * h];
                if (tool == WAND) wand(x, y);
            }
        }
        if (tool == SELECT && !moving)
            for (int k = 0; k < sel.length; k++)
                sel[k] = k % w >= Math.min(x, startX) && k % w <= Math.max(x, startX) && k / w >= Math.min(y, startY) && k / w <= Math.max(y, startY);
        if (action == MotionEvent.ACTION_UP && moving && (x != startX || y != startY)) {
            int[] from = pixels(), to = from.clone();
            history.push(from);
            boolean[] next = new boolean[sel.length];
            for (int k = 0; k < sel.length; k++) if (sel[k]) to[k] = 0;
            for (int k = 0; k < sel.length; k++) {
                int nx = k % w + x - startX, ny = k / w + y - startY;
                if (sel[k] && nx >= 0 && ny >= 0 && nx < w && ny < h) { to[ny * w + nx] = from[k]; next[ny * w + nx] = true; }
            }
            sel = next;
            restore(to);
            changed.run();
        }
        invalidate();
        return true;
    }

    private void wand(int x, int y) {
        int w = image.getWidth(), from = image.getPixel(x, y);
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[]{x, y});
        while (!queue.isEmpty()) {
            int[] p = queue.pop();
            if (p[0] < 0 || p[1] < 0 || p[0] >= w || p[1] >= image.getHeight() || sel[p[1] * w + p[0]] || image.getPixel(p[0], p[1]) != from) continue;
            sel[p[1] * w + p[0]] = true;
            queue.add(new int[]{p[0] + 1, p[1]});
            queue.add(new int[]{p[0] - 1, p[1]});
            queue.add(new int[]{p[0], p[1] + 1});
            queue.add(new int[]{p[0], p[1] - 1});
        }
    }

    void clearSelected() {
        if (!editable || sel == null) return;
        int[] data = pixels();
        history.push(data.clone());
        for (int k = 0; k < sel.length; k++) if (sel[k]) data[k] = 0;
        restore(data);
        sel = null;
        invalidate();
        changed.run();
    }

    private void fill(int x, int y) {
        int from = image.getPixel(x, y);
        if (from == color) return;
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[]{x, y});
        while (!queue.isEmpty()) {
            int[] p = queue.pop();
            if (p[0] < 0 || p[1] < 0 || p[0] >= image.getWidth() || p[1] >= image.getHeight() || image.getPixel(p[0], p[1]) != from) continue;
            image.setPixel(p[0], p[1], color);
            queue.add(new int[]{p[0] + 1, p[1]});
            queue.add(new int[]{p[0] - 1, p[1]});
            queue.add(new int[]{p[0], p[1] + 1});
            queue.add(new int[]{p[0], p[1] - 1});
        }
    }
}
