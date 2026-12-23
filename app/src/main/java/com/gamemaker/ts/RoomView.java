package com.gamemaker.ts;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.*;

/** Холст рума: сетка, установка, перетаскивание и удаление объектов. */
final class RoomView extends View {
    static final int MOVE = 0, ADD = 1, DELETE = 2, CELL = 32;
    int cell = 32;
    final Set<String> hidden = new HashSet<>();
    interface Editor {
        void add(int x, int y);
        void move(int index, int x, int y);
        void delete(int index);
        void set(int index, String[] keys, float[] values);
    }
    int mode = MOVE, selected = -1;
    boolean grid = true;
    private final List<Rooms.Inst> items;
    private final Map<String, Bitmap> images;
    private final Map<String, Point> origins;
    private final int width, height;
    final Editor editor;
    Runnable selection;
    private final Paint paint = new Paint();
    float zoom, panX = 12, panY = 12, lastX, lastY;
    private int drag = -1;
    private boolean resizing;

    RoomView(Context c, int width, int height, List<Rooms.Inst> items, Map<String, Bitmap> images, Map<String, Point> origins, Editor editor) {
        super(c);
        this.width = width;
        this.height = height;
        this.items = items;
        this.images = images;
        this.origins = origins;
        this.editor = editor;
    }

    void refresh() { if (selection != null) selection.run(); invalidate(); }

    void zoom(float k) { zoom *= k; invalidate(); }

    private Matrix matrix(Rooms.Inst i) {
        Point o = origins.get(i.object);
        Matrix m = new Matrix();
        m.preTranslate(i.x, i.y);
        m.preRotate(-i.rotation);
        m.preScale(i.sx, i.sy);
        m.preTranslate(o == null ? 0 : -o.x, o == null ? 0 : -o.y);
        return m;
    }

    private RectF bounds(Rooms.Inst i) {
        Bitmap b = images.get(i.object);
        RectF r = new RectF(0, 0, b == null ? CELL : b.getWidth(), b == null ? CELL : b.getHeight());
        matrix(i).mapRect(r);
        return r;
    }

    @Override protected void onDraw(Canvas c) {
        if (zoom == 0) zoom = Math.max(0.1f, Math.min((getWidth() - 24f) / width, (getHeight() - 24f) / height));
        c.drawColor(0xff1b1b1b);
        c.save();
        c.translate(panX, panY);
        c.scale(zoom, zoom);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.BLACK);
        c.drawRect(0, 0, width, height, paint);
        paint.setFilterBitmap(false);
        for (int k = 0; k < items.size(); k++) {
            Rooms.Inst i = items.get(k);
            if (hidden.contains(i.layer)) continue;
            RectF r = bounds(i);
            Bitmap b = images.get(i.object);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            if (b != null) c.drawBitmap(b, matrix(i), paint);
            else {
                paint.setColor(0xff777777);
                c.drawCircle(r.centerX(), r.centerY(), CELL / 2f, paint);
                paint.setColor(Color.WHITE);
                paint.setTextSize(24);
                c.drawText("?", r.centerX() - 6, r.centerY() + 8, paint);
            }
            if (k == selected) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3 / zoom);
                paint.setColor(Color.WHITE);
                c.drawRect(r, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(r.right, r.bottom, 7 * getResources().getDisplayMetrics().density / zoom, paint);
            }
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1 / zoom);
        paint.setColor(0x55ffffff);
        if (grid) {
            for (int x = 0; x <= width; x += cell) c.drawLine(x, 0, x, height, paint);
            for (int y = 0; y <= height; y += cell) c.drawLine(0, y, width, y, paint);
        }
        paint.setColor(Color.WHITE);
        c.drawRect(0, 0, width, height, paint);
        c.restore();
    }

    private int snap(float v) { return grid ? (int) Math.floor(v / cell) * cell : (int) Math.floor(v); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (zoom == 0) return true;
        float x = (e.getX() - panX) / zoom, y = (e.getY() - panY) / zoom;
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            drag = -1;
            float reach = 18 * getResources().getDisplayMetrics().density / zoom;
            if (mode == MOVE && selected >= 0 && selected < items.size()) {
                RectF r = bounds(items.get(selected));
                resizing = Math.hypot(x - r.right, y - r.bottom) <= reach;
            } else resizing = false;
            if (resizing) drag = selected;
            else for (int k = items.size() - 1; k >= 0; k--) if (!hidden.contains(items.get(k).layer) && bounds(items.get(k)).contains(x, y)) { drag = k; break; }
            selected = drag;
            refresh();
        } else if (action == MotionEvent.ACTION_MOVE && mode == MOVE) {
            if (resizing) {
                Rooms.Inst i = items.get(drag);
                Bitmap b = images.get(i.object);
                Point o = origins.get(i.object);
                float w = (b == null ? CELL : b.getWidth()) - (o == null ? 0 : o.x);
                float h = (b == null ? CELL : b.getHeight()) - (o == null ? 0 : o.y);
                i.sx = Math.max(0.25f, Math.round((x - i.x) / Math.max(1, w) * 4) / 4f);
                i.sy = Math.max(0.25f, Math.round((y - i.y) / Math.max(1, h) * 4) / 4f);
            } else if (drag >= 0) {
                items.get(drag).x += (e.getX() - lastX) / zoom;
                items.get(drag).y += (e.getY() - lastY) / zoom;
            } else {
                panX += e.getX() - lastX;
                panY += e.getY() - lastY;
            }
        } else if (action == MotionEvent.ACTION_UP) {
            if (resizing) editor.set(drag, new String[]{"scaleX", "scaleY"}, new float[]{items.get(drag).sx, items.get(drag).sy});
            else if (mode == ADD && x >= 0 && y >= 0 && x < width && y < height) editor.add(snap(x), snap(y));
            else if (mode == DELETE && drag >= 0) editor.delete(drag);
            else if (mode == MOVE && drag >= 0) editor.move(drag, grid ? Math.round(items.get(drag).x / cell) * cell : Math.round(items.get(drag).x), grid ? Math.round(items.get(drag).y / cell) * cell : Math.round(items.get(drag).y));
        }
        lastX = e.getX();
        lastY = e.getY();
        invalidate();
        return true;
    }
}
