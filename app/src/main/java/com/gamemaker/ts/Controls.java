package com.gamemaker.ts;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.view.*;
import android.widget.FrameLayout;
import java.util.*;
import org.json.*;

/** Экранные раскладки: кнопки, сочетания клавиш и джойстики. */
final class Controls extends FrameLayout {
    interface Keys { void set(int code, boolean down); }
    static final String[] NAMES = {"W", "A", "S", "D", "E", "Q", "R", "F", "Z", "X", "C", "Space", "Shift", "Ctrl", "Enter", "Esc", "←", "↑", "→", "↓", "1", "2", "3"};
    static final int[] CODES = {87, 65, 83, 68, 69, 81, 82, 70, 90, 88, 67, 32, 16, 17, 13, 27, 37, 38, 39, 40, 49, 50, 51};

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("controls", Context.MODE_PRIVATE); }

    static JSONObject all(Context c) {
        try {
            String saved = prefs(c).getString("layouts", null);
            if (saved != null) return new JSONObject(saved);
            JSONObject o = new JSONObject();
            o.put("WASD", preset(87, 65, 83, 68));
            o.put("Стрелки", preset(38, 37, 40, 39));
            return o;
        } catch (JSONException e) { return new JSONObject(); }
    }

    static void save(Context c, JSONObject all) { prefs(c).edit().putString("layouts", all.toString()).apply(); }

    private static JSONArray preset(int... dirs) throws JSONException {
        return new JSONArray().put(item("stick", "", 0.18, 0.75, dirs)).put(item("key", "Space", 0.85, 0.75, 32));
    }

    /** Для джойстика клавиши идут в порядке: вверх, влево, вниз, вправо. */
    static JSONObject item(String type, String label, double x, double y, int... keys) throws JSONException {
        JSONArray k = new JSONArray();
        for (int key : keys) k.put(key);
        return new JSONObject().put("type", type).put("label", label).put("x", x).put("y", y).put("size", type.equals("stick") ? 130 : 64).put("keys", k);
    }

    private final JSONArray items;
    private final Keys keys;
    private final Runnable changed;

    /** keys == null означает режим редактирования. */
    Controls(Context c, JSONArray items, Keys keys, Runnable changed) {
        super(c);
        this.items = items;
        this.keys = keys;
        this.changed = changed;
        rebuild();
    }

    void rebuild() {
        removeAllViews();
        float density = getResources().getDisplayMetrics().density;
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            int size = Math.round(o.optInt("size", 64) * density);
            addView(new Item(getContext(), o, i), new LayoutParams(size, size));
        }
    }

    @Override protected void onLayout(boolean changedSize, int l, int t, int r, int b) {
        for (int i = 0; i < getChildCount(); i++) {
            Item v = (Item) getChildAt(i);
            int s = v.getMeasuredWidth();
            int x = (int) (v.data.optDouble("x") * (r - l)) - s / 2, y = (int) (v.data.optDouble("y") * (b - t)) - s / 2;
            v.layout(x, y, x + s, y + s);
        }
    }

    private final class Item extends View {
        final JSONObject data;
        private final int index;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Set<Integer> held = new HashSet<>();
        private float knobX, knobY, startX, startY;
        private boolean moved;

        Item(Context c, JSONObject data, int index) {
            super(c);
            this.data = data;
            this.index = index;
        }

        @Override protected void onDraw(Canvas c) {
            float r = getWidth() / 2f;
            paint.setColor(held.isEmpty() ? 0x55ffffff : 0x99ffffff);
            c.drawCircle(r, r, r, paint);
            paint.setColor(0xddffffff);
            if (data.optString("type").equals("stick")) c.drawCircle(r + knobX, r + knobY, r * 0.4f, paint);
            else {
                String text = data.optString("label");
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTextSize(Math.min(r * 0.7f, r * 3f / Math.max(1, text.length())));
                c.drawText(text, r, r + paint.getTextSize() / 3, paint);
            }
        }

        private void hold(Set<Integer> now) {
            for (int k : held) if (!now.contains(k)) keys.set(k, false);
            for (int k : now) if (!held.contains(k)) keys.set(k, true);
            held.clear();
            held.addAll(now);
            invalidate();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int action = e.getActionMasked();
            boolean end = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
            if (keys == null) { edit(e, action); return true; }
            JSONArray codes = data.optJSONArray("keys");
            Set<Integer> now = new HashSet<>();
            if (data.optString("type").equals("stick")) {
                float r = getWidth() / 2f, dx = end ? 0 : e.getX() - r, dy = end ? 0 : e.getY() - r;
                float k = Math.min(1, r * 0.6f / Math.max(1, (float) Math.hypot(dx, dy)));
                knobX = dx * k;
                knobY = dy * k;
                if (dy < -r * 0.3f) now.add(codes.optInt(0));
                if (dx < -r * 0.3f) now.add(codes.optInt(1));
                if (dy > r * 0.3f) now.add(codes.optInt(2));
                if (dx > r * 0.3f) now.add(codes.optInt(3));
            } else if (!end) for (int i = 0; i < codes.length(); i++) now.add(codes.optInt(i));
            hold(now);
            return true;
        }

        private void edit(MotionEvent e, int action) {
            if (action == MotionEvent.ACTION_DOWN) { startX = e.getRawX(); startY = e.getRawY(); moved = false; }
            float dx = e.getRawX() - startX, dy = e.getRawY() - startY;
            if (Math.hypot(dx, dy) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) moved = true;
            if (action == MotionEvent.ACTION_MOVE && moved) { setTranslationX(dx); setTranslationY(dy); }
            if (action != MotionEvent.ACTION_UP) return;
            View parent = (View) getParent();
            try {
                if (moved) {
                    data.put("x", Math.max(0.05, Math.min(0.95, data.optDouble("x") + dx / parent.getWidth())));
                    data.put("y", Math.max(0.05, Math.min(0.95, data.optDouble("y") + dy / parent.getHeight())));
                    changed.run();
                    rebuild();
                } else new AlertDialog.Builder(getContext()).setItems(new String[]{"Больше", "Меньше", "Удалить"}, (d, which) -> {
                    try {
                        if (which == 2) items.remove(index);
                        else data.put("size", Math.max(40, Math.min(240, data.optInt("size") + (which == 0 ? 16 : -16))));
                    } catch (JSONException x) { return; }
                    changed.run();
                    rebuild();
                }).show();
            } catch (JSONException x) { setTranslationX(0); setTranslationY(0); }
        }

        @Override protected void onDetachedFromWindow() {
            if (keys != null) hold(new HashSet<>());
            super.onDetachedFromWindow();
        }
    }
}
