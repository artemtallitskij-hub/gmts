package com.gamemaker.ts;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Рабочее пространство: перетаскиваемые окна, связи между ними, сдвиг и масштаб. */
final class Workspace extends FrameLayout {
    static final class Win extends LinearLayout {
        float wx, wy;
        LinearLayout body;
        Win from;
        Win(Context c) { super(c); }
    }
    private final Map<String, Win> wins = new LinkedHashMap<>();
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ScaleGestureDetector pinch;
    private float panX, panY, lastX, lastY, zoom = 1;

    Workspace(Context context) {
        super(context);
        applyDesk();
        setWillNotDraw(false);
        line.setColor(0xff8fa3a0);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(dp(2));
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) { zoom(d.getScaleFactor()); return true; }
        });
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    /** Фон из настроек: цвет или своя картинка. */
    void applyDesk() {
        int desk = getContext().getSharedPreferences("settings", 0).getInt("desk", 0);
        if (desk == 5) {
            String path = new java.io.File(getContext().getFilesDir(), "desk.img").getPath();
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            o.inSampleSize = 1;
            while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > 2048) o.inSampleSize *= 2;
            o.inJustDecodeBounds = false;
            Bitmap b = BitmapFactory.decodeFile(path, o);
            if (b != null) { setBackground(new android.graphics.drawable.BitmapDrawable(getResources(), b)); return; }
        }
        int[] colors = {0, 0xff1b1b1b, 0xff14263d, 0xff143222, 0xff2a1b3d};
        if (desk > 0 && desk < colors.length) setBackgroundColor(colors[desk]);
        else setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xff121d1f, 0xff2b2721, 0xff0f1b1e}));
    }

    /** Ближайшее к желаемому место, где новое окно никого не закрывает. */
    private void findPlace(Win w, float width, float height) {
        float x = w.wx, y = w.wy, gap = dp(16);
        List<float[]> spots = new ArrayList<>();
        spots.add(new float[]{x, y});
        for (Win o : wins.values()) {
            float right = o.wx + o.getLayoutParams().width + gap, below = o.wy + o.getLayoutParams().height + gap;
            spots.add(new float[]{right, o.wy});
            spots.add(new float[]{o.wx, below});
        }
        float best = Float.MAX_VALUE;
        for (float[] s : spots) {
            boolean free = true;
            for (Win o : wins.values())
                if (s[0] < o.wx + o.getLayoutParams().width && o.wx < s[0] + width && s[1] < o.wy + o.getLayoutParams().height && o.wy < s[1] + height) free = false;
            float far = (float) Math.hypot(s[0] - x, s[1] - y);
            if (free && far < best) { best = far; w.wx = s[0]; w.wy = s[1]; }
        }
    }

    Win open(String id, String title, int width, int height, Win from, Runnable closed) {
        Win old = wins.get(id);
        if (old != null) { old.bringToFront(); invalidate(); return old; }
        Win w = new Win(getContext());
        w.setOrientation(LinearLayout.VERTICAL);
        w.setBackgroundColor(0xff262626);
        w.setPadding(dp(1), dp(1), dp(1), dp(1));
        w.setClickable(true);
        w.from = from;
        int siblings = 0;
        for (Win other : wins.values()) if (other.from == from) siblings++;
        w.wx = from == null ? dp(16 + siblings * 26) - panX / zoom : from.wx + from.getLayoutParams().width + dp(30);
        w.wy = from == null ? dp(16 + siblings * 26) - panY / zoom : from.wy + dp(siblings * 34);

        LinearLayout bar = new LinearLayout(getContext());
        bar.setBackgroundColor(0xff3a3a3a);
        TextView name = text(title);
        TextView close = text("✕");
        bar.addView(name, new LinearLayout.LayoutParams(0, -1, 1));
        bar.addView(close, new LinearLayout.LayoutParams(dp(34), -1));
        w.addView(bar, -1, dp(30));
        w.body = new LinearLayout(getContext());
        w.body.setOrientation(LinearLayout.VERTICAL);
        w.addView(w.body, -1, -1);
        float[] last = new float[2];
        name.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) w.bringToFront();
            else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                w.wx += (e.getRawX() - last[0]) / zoom;
                w.wy += (e.getRawY() - last[1]) / zoom;
                place(w);
            }
            last[0] = e.getRawX();
            last[1] = e.getRawY();
            return true;
        });
        close.setOnClickListener(v -> {
            wins.remove(id);
            removeView(w);
            if (closed != null) closed.run();
            invalidate();
        });
        findPlace(w, dp(width), dp(height));
        addView(w, new FrameLayout.LayoutParams(dp(width), dp(height)));
        wins.put(id, w);
        focus(w);
        return w;
    }

    private TextView text(String s) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextColor(0xffd6d6d6);
        t.setTextSize(12);
        t.setSingleLine();
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(8), 0, dp(4), 0);
        return t;
    }

    private void place(Win w) {
        w.setPivotX(0);
        w.setPivotY(0);
        w.setScaleX(zoom);
        w.setScaleY(zoom);
        w.setTranslationX(panX + w.wx * zoom);
        w.setTranslationY(panY + w.wy * zoom);
        invalidate();
    }

    private void placeAll() { for (Win w : wins.values()) place(w); }

    void zoom(float factor) {
        float next = Math.max(0.3f, Math.min(2f, zoom * factor)), k = next / zoom;
        panX = getWidth() / 2f - (getWidth() / 2f - panX) * k;
        panY = getHeight() / 2f - (getHeight() / 2f - panY) * k;
        zoom = next;
        placeAll();
    }

    void focus(Win w) {
        panX = dp(8) - w.wx * zoom;
        panY = dp(8) - w.wy * zoom;
        placeAll();
    }

    void close(String id) {
        Win w = wins.remove(id);
        if (w != null) removeView(w);
        invalidate();
    }

    /** Расставить окна рядами. */
    void arrange() {
        float x = dp(8), y = dp(8), rowHeight = 0, limit = Math.max(getWidth() * 1.8f, dp(900)), gap = dp(16);
        for (Win w : wins.values()) {
            int width = w.getLayoutParams().width, height = w.getLayoutParams().height;
            if (x > dp(8) && x + width > limit) { x = dp(8); y += rowHeight + gap; rowHeight = 0; }
            w.wx = x;
            w.wy = y;
            x += width + gap;
            rowHeight = Math.max(rowHeight, height);
        }
        panX = panY = 0;
        placeAll();
    }

    void closeAll() { wins.clear(); removeAllViews(); panX = panY = 0; zoom = 1; invalidate(); }

    @Override protected void onDraw(Canvas c) {
        for (Win w : wins.values()) {
            if (w.from == null || !wins.containsValue(w.from)) continue;
            float x1 = w.from.getTranslationX() + w.from.getLayoutParams().width * zoom, y1 = w.from.getTranslationY() + dp(15) * zoom;
            float x2 = w.getTranslationX(), y2 = w.getTranslationY() + dp(15) * zoom, mid = (x1 + x2) / 2;
            Path p = new Path();
            p.moveTo(x1, y1);
            p.cubicTo(mid, y1, mid, y2, x2, y2);
            c.drawPath(p, line);
        }
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) { return e.getPointerCount() > 1; }

    @Override public boolean onTouchEvent(MotionEvent e) {
        pinch.onTouchEvent(e);
        if (e.getPointerCount() == 1 && e.getActionMasked() == MotionEvent.ACTION_MOVE && !pinch.isInProgress()) {
            float dx = e.getX() - lastX, dy = e.getY() - lastY;
            if (Math.abs(dx) < dp(60) && Math.abs(dy) < dp(60)) { panX += dx; panY += dy; placeAll(); }
        }
        lastX = e.getX();
        lastY = e.getY();
        return true;
    }
}
