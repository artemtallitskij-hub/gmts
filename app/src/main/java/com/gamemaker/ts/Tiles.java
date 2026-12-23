package com.gamemaker.ts;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Тайлы слоя. Хранятся в своём файле rooms/<рум>/<слой>.tiles. */
final class Tiles {
    String sprite = "";
    int size = 32;
    Bitmap sheet;
    final Map<Point, Point> cells = new HashMap<>(); // клетка рума -> клетка тайлсета

    static File file(File roomDir, String layer) { return new File(roomDir, layer + ".tiles"); }

    static boolean isTileLayer(String yy, String name) {
        Pattern p = Pattern.compile("\"%Name\"\\s*:\\s*\"" + Pattern.quote(name) + "\"");
        for (int[] b : Rooms.blocks(yy, "GMRTileLayer")) if (p.matcher(yy.substring(b[0], b[1])).find()) return true;
        return false;
    }

    static Tiles load(File base, File file) {
        Tiles t = new Tiles();
        if (!file.isFile()) return t;
        try {
            String[] lines = new String(Project.read(file), StandardCharsets.UTF_8).split("\n");
            String[] head = lines[0].split(" ");
            t.use(base, head[0], Integer.parseInt(head[1]));
            for (int i = 1; i < lines.length; i++) {
                String[] v = lines[i].split(" ");
                t.cells.put(new Point(Integer.parseInt(v[0]), Integer.parseInt(v[1])), new Point(Integer.parseInt(v[2]), Integer.parseInt(v[3])));
            }
        } catch (IOException | RuntimeException e) { t.cells.clear(); }
        return t;
    }

    /** Тайлсет: первый PNG выбранного спрайта. */
    void use(File base, String name, int cell) {
        sprite = name;
        size = cell;
        File[] png = new File(base, "sprites/" + name).listFiles((d, n) -> n.endsWith(".png"));
        if (png == null || png.length == 0) { sheet = null; return; }
        Arrays.sort(png);
        sheet = BitmapFactory.decodeFile(png[0].getPath());
    }

    String save() {
        StringBuilder s = new StringBuilder(sprite + " " + size + "\n");
        for (Map.Entry<Point, Point> e : cells.entrySet())
            s.append(e.getKey().x + " " + e.getKey().y + " " + e.getValue().x + " " + e.getValue().y + "\n");
        return s.toString();
    }

    void draw(Canvas c) {
        if (sheet == null) return;
        Paint p = new Paint();
        p.setFilterBitmap(false);
        for (Map.Entry<Point, Point> e : cells.entrySet()) {
            int x = e.getKey().x * size, y = e.getKey().y * size, u = e.getValue().x * size, v = e.getValue().y * size;
            c.drawBitmap(sheet, new Rect(u, v, u + size, v + size), new Rect(x, y, x + size, y + size), p);
        }
    }

    /** Слева тайлсет, справа рум. Касание слева выбирает тайл, справа рисует. */
    static final class Editor extends View {
        final Tiles t;
        final int roomW, roomH;
        boolean erase;
        private final Point chosen = new Point(0, 0);
        private final Paint p = new Paint();
        private float side, sheetScale, roomScale;

        Editor(Context c, Tiles t, int roomW, int roomH) { super(c); this.t = t; this.roomW = roomW; this.roomH = roomH; }

        @Override protected void onDraw(Canvas c) {
            side = getWidth() * 0.28f;
            sheetScale = Math.min((side - 12) / t.sheet.getWidth(), (float) getHeight() / t.sheet.getHeight());
            roomScale = Math.min((getWidth() - side) / roomW, (float) getHeight() / roomH);
            c.save();
            c.scale(sheetScale, sheetScale);
            p.setStyle(Paint.Style.FILL);
            c.drawBitmap(t.sheet, 0, 0, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3 / sheetScale);
            p.setColor(0xff4fd1a5);
            c.drawRect(chosen.x * t.size, chosen.y * t.size, (chosen.x + 1) * t.size, (chosen.y + 1) * t.size, p);
            c.restore();
            c.save();
            c.translate(side, 0);
            c.scale(roomScale, roomScale);
            c.clipRect(0, 0, roomW, roomH);
            c.drawColor(0xff333333);
            t.draw(c);
            p.setStrokeWidth(0);
            p.setColor(0x44ffffff);
            for (int x = 0; x <= roomW; x += t.size) c.drawLine(x, 0, x, roomH, p);
            for (int y = 0; y <= roomH; y += t.size) c.drawLine(0, y, roomW, y, p);
            c.restore();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_UP || sheetScale == 0) return true;
            if (e.getX() < side) {
                int x = (int) (e.getX() / sheetScale / t.size), y = (int) (e.getY() / sheetScale / t.size);
                if ((x + 1) * t.size <= t.sheet.getWidth() && (y + 1) * t.size <= t.sheet.getHeight()) chosen.set(x, y);
            } else {
                float x = (e.getX() - side) / roomScale, y = e.getY() / roomScale;
                if (x >= 0 && y >= 0 && x < roomW && y < roomH) {
                    Point at = new Point((int) (x / t.size), (int) (y / t.size));
                    if (erase) t.cells.remove(at);
                    else t.cells.put(at, new Point(chosen));
                }
            }
            invalidate();
            return true;
        }
    }
}
