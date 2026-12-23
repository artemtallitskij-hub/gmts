package com.gamemaker.ts;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Runtime: по одному экземпляру каждого объекта, события Create, Step, Draw. */
final class GameView extends View implements Gml.Host {
    private static final class Obj {
        String name;
        Bitmap image;
        int ox, oy;
        float sx = 1, sy = 1, angle, fps = 30;
        List<Bitmap> frames = new ArrayList<>();
        Rect box = new Rect(0, 0, 64, 64);
        final Map<String, Gml.N> events = new TreeMap<>();
        final Map<String, Object> vars = new HashMap<>();
    }
    private final List<Obj> objects = new ArrayList<>();
    private int roomW = 1366, roomH = 768;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random = new Random();
    private final Set<Integer> keys = new HashSet<>(), pressed = new HashSet<>(), released = new HashSet<>();
    private boolean mouseDown, mouseUp;
    private final List<Obj> sprites = new ArrayList<>();
    private Obj current;
    private Canvas canvas;
    private boolean started, touching;
    private float mouseX, mouseY, scale = 1;
    private String error, where = "";

    GameView(Context context, File base) {
        super(context);
        root = base;
        Gml.FUNCS.clear();
        File[] scripts = new File(base, "scripts").listFiles(File::isDirectory);
        if (scripts != null) for (File d : scripts) {
            File code = new File(d, d.getName() + ".gml");
            try { if (code.exists()) Gml.parse(Sprites.read(code)); }
            catch (Exception e) {
                error = d.getName() + ": " + e.getMessage();
                errorWhere = d.getName();
                if (e instanceof Gml.LineError) errorLine = ((Gml.LineError) e).line;
                return;
            }
        }
        File[] dirs = new File(base, "objects").listFiles(File::isDirectory);
        if (dirs == null) { error = "В проекте нет объектов"; return; }
        Arrays.sort(dirs);
        try {
            File[] all = new File(base, "sprites").listFiles(File::isDirectory);
            if (all != null) for (File d : all) {
                Obj s = new Obj();
                s.name = d.getName();
                s.image = Sprites.picture(d);
                File yy = new File(d, s.name + ".yy");
                if (s.image == null || !yy.exists()) continue;
                String info = Sprites.read(yy);
                s.ox = Sprites.get(info, "xorigin", 0);
                s.oy = Sprites.get(info, "yorigin", 0);
                s.box = new Rect(Sprites.get(info, "bbox_left", 0), Sprites.get(info, "bbox_top", 0),
                        Sprites.get(info, "bbox_right", s.image.getWidth() - 1) + 1, Sprites.get(info, "bbox_bottom", s.image.getHeight() - 1) + 1);
                for (File png : Sprites.ordered(d)) s.frames.add(android.graphics.BitmapFactory.decodeFile(png.getPath()));
                s.fps = Float.parseFloat(Rooms.find(info, "\"playbackSpeed\"\\s*:\\s*([\\d.]+)", "30"));
                sprites.add(s);
            }
            for (File d : dirs) {
                Obj o = new Obj();
                o.name = d.getName();
                File[] code = d.listFiles((dir, n) -> n.endsWith(".gml"));
                if (code != null) for (File file : code) {
                    String event = file.getName().replace(".gml", "");
                    o.events.put(event, load(d, event));
                }
                String sprite = Sprites.of(d);
                for (Obj s : sprites) if (s.name.equals(sprite)) { o.image = s.image; o.ox = s.ox; o.oy = s.oy; o.box = s.box; o.frames = s.frames; o.fps = s.fps; }
                o.vars.put("x", 0.0);
                o.vars.put("y", 0.0);
                objects.add(o);
            }
            placeRoom(base);
        } catch (Exception e) {
            error = where + ": " + e.getMessage();
            errorWhere = where;
            if (e instanceof Gml.LineError) errorLine = ((Gml.LineError) e).line;
        }
    }

    /** Берёт экземпляры из стартового рума. Без румов: по одному объекту. */
    private void placeRoom(File base) throws IOException {
        File[] rooms = new File(base, "rooms").listFiles(File::isDirectory);
        if (rooms == null || rooms.length == 0) return;
        Arrays.sort(rooms);
        String start = rooms[0].getName();
        File[] root = base.listFiles((d, n) -> n.endsWith(".yyp"));
        if (root != null && root.length > 0) start = Rooms.find(Sprites.read(root[0]), "\"roomId\"\\s*:\\s*\\{\\s*\"name\"\\s*:\\s*\"(\\w+)\"", start);
        if (goRoom != null) start = goRoom;
        goRoom = null;
        room = start;
        String yy = Sprites.read(new File(base, "rooms/" + start + "/" + start + ".yy"));
        roomW = Rooms.size(yy, "Width", 1366);
        roomH = Rooms.size(yy, "Height", 768);
        background = Color.BLACK;
        for (int[] b : Rooms.blocks(yy, "GMRBackgroundLayer")) {
            String layer = yy.substring(b[0], b[1]);
            if (layer.matches("(?s).*\"visible\"\\s*:\\s*false.*")) continue;
            long v = Long.parseLong(Rooms.find(layer, "\"colour\"\\s*:\\s*(\\d+)", "4278190080"));
            background = Color.rgb((int) (v & 255), (int) (v >> 8 & 255), (int) (v >> 16 & 255));
        }
        tiles.clear();
        for (String layer : Rooms.layers(yy))
            if (Tiles.isTileLayer(yy, layer) && Rooms.visible(yy, layer))
                tiles.add(0, Tiles.load(base, Tiles.file(new File(base, "rooms/" + start), layer)));
        templates.addAll(objects);
        objects.clear();
        for (Rooms.Inst i : Rooms.parse(yy)) for (Obj t : templates) {
            if (!t.name.equals(i.object)) continue;
            Obj o = copy(t, i.x, i.y);
            o.sx = i.sx;
            o.sy = i.sy;
            o.angle = i.rotation;
            o.vars.put("image_xscale", (double) i.sx);
            o.vars.put("image_yscale", (double) i.sy);
            o.vars.put("image_angle", (double) i.rotation);
            objects.add(o);
        }
        if (objects.isEmpty()) error = "В руме " + start + " нет объектов. Поставьте их в редакторе румов.";
    }

    private Gml.N load(File dir, String event) throws IOException {
        File f = new File(dir, event + ".gml");
        if (!f.exists()) return null;
        where = dir.getName() + "/" + event;
        String code = new String(Project.read(f), StandardCharsets.UTF_8).replace("\uFEFF", "");
        return Gml.parse(code);
    }

    private void event(Obj o, String name) {
        Gml.N code = o.events.get(name);
        if (code == null || o.vars.containsKey("__gone")) return;
        where = o.name + "/" + name;
        current = o;
        code.run(new Gml.Ctx(o.vars, this));
    }

    void keyDown(int code) { if (keys.add(code)) pressed.add(code); }
    void keyUp(int code) { if (keys.remove(code)) released.add(code); }

    private static double left(Obj o) { return Gml.num(o.vars.get("x")) + Math.min((o.box.left - o.ox) * o.sx, (o.box.right - o.ox) * o.sx); }
    private static double top(Obj o) { return Gml.num(o.vars.get("y")) + Math.min((o.box.top - o.oy) * o.sy, (o.box.bottom - o.oy) * o.sy); }
    private static double wide(Obj o) { return o.box.width() * Math.abs(o.sx); }
    private static double high(Obj o) { return o.box.height() * Math.abs(o.sy); }

    private static boolean overlap(Obj a, Obj b) {
        return left(a) < left(b) + wide(b) && left(b) < left(a) + wide(a)
                && top(a) < top(b) + high(b) && top(b) < top(a) + high(a);
    }

    private boolean over(Obj o) {
        return mouseX >= left(o) && mouseX < left(o) + wide(o) && mouseY >= top(o) && mouseY < top(o) + high(o);
    }

    private void sprite(Obj s, double x, double y) {
        if (s.image == null) return;
        Paint p = new Paint();
        p.setFilterBitmap(false);
        draw(s, s.image, x, y, 1, 1, 0, p);
    }

    private void draw(Obj s, Bitmap image, double x, double y, float sx, float sy, float angle, Paint p) {
        canvas.save();
        canvas.translate((float) x, (float) y);
        canvas.rotate(-angle);
        canvas.scale(sx, sy);
        canvas.drawBitmap(image, -s.ox, -s.oy, p);
        canvas.restore();
    }

    private void self(Obj o) {
        if (o.image == null) return;
        sync(o);
        Paint p = new Paint();
        p.setFilterBitmap(false);
        draw(o, frame(o, Gml.num(o.vars.getOrDefault("image_index", 0.0))), Gml.num(o.vars.get("x")), Gml.num(o.vars.get("y")), o.sx, o.sy, o.angle, p);
    }

    private Bitmap frame(Obj o, double index) {
        if (o.frames.isEmpty()) return o.image;
        return o.frames.get(Math.floorMod((int) Math.floor(index), o.frames.size()));
    }

    private void animate(Obj o) {
        if (o.frames.size() < 2) return;
        double next = Gml.num(o.vars.getOrDefault("image_index", 0.0)) + Gml.num(o.vars.getOrDefault("image_speed", 1.0)) * o.fps / 60;
        o.vars.put("image_index", ((next % o.frames.size()) + o.frames.size()) % o.frames.size());
    }

    private void sync(Obj o) {
        o.sx = (float) Gml.num(o.vars.getOrDefault("image_xscale", 1.0));
        o.sy = (float) Gml.num(o.vars.getOrDefault("image_yscale", 1.0));
        o.angle = (float) Gml.num(o.vars.getOrDefault("image_angle", 0.0));
    }

    private void update() {
        List<Obj> fresh = new ArrayList<>(born);
        born.clear();
        for (Obj o : fresh) { objects.add(o); event(o, "Create_0"); }
        for (Obj o : objects) { sync(o); animate(o); }
        for (Obj o : objects) {
            for (int k = 0; k < 12; k++) {
                Object left = o.vars.get("alarm" + k);
                if (left == null || Gml.num(left) <= 0) continue;
                double now = Math.max(0, Math.ceil(Gml.num(left)) - 1);
                o.vars.put("alarm" + k, now == 0 ? -1.0 : now);
                if (now == 0) event(o, "Alarm_" + k);
            }
            for (int k : pressed) event(o, "KeyPress_" + k);
            for (int k : keys) event(o, "Keyboard_" + k);
            for (int k : released) event(o, "KeyRelease_" + k);
            if (mouseDown) { event(o, "Mouse_53"); if (over(o)) event(o, "Mouse_4"); }
            if (touching) { event(o, "Mouse_50"); if (over(o)) event(o, "Mouse_0"); }
            if (mouseUp) { event(o, "Mouse_56"); if (over(o)) event(o, "Mouse_7"); }
            event(o, "Step_0");
        }
        for (Obj a : objects) for (Obj b : objects)
            if (a != b && !a.vars.containsKey("__dead") && !b.vars.containsKey("__dead") && overlap(a, b)) { other = b.vars; event(a, "Collision_" + b.name); }
        for (Obj o : objects) if (o.vars.containsKey("__dead")) { event(o, "Destroy_0"); o.vars.put("__gone", 1.0); }
        objects.removeIf(o -> o.vars.containsKey("__gone"));
        pressed.clear();
        released.clear();
        mouseDown = mouseUp = false;
    }

    private int background = Color.BLACK;
    private final List<Tiles> tiles = new ArrayList<>();

    @Override protected void onDraw(Canvas c) {
        canvas = c;
        c.drawColor(Color.BLACK);
        paint.setColor(Color.WHITE);
        paint.setTextSize(28);
        scale = Math.min(getWidth() / (camW > 0 ? camW : roomW), getHeight() / (camH > 0 ? camH : roomH));
        c.save();
        c.scale(scale, scale);
        if (error == null) try {
            if (goRoom != null) changeRoom();
            if (!started) { for (Obj o : objects) event(o, "Create_0"); started = true; }
            update();
            c.clipRect(0, 0, camW > 0 ? camW : roomW, camH > 0 ? camH : roomH);
            c.save();
            c.clipRect(0, 0, camW > 0 ? camW : roomW, camH > 0 ? camH : roomH);
            c.drawColor(background);
            c.translate(-camX, -camY);
            for (Tiles t : tiles) t.draw(c);
            for (Obj o : objects) {
                current = o;
                if (o.events.containsKey("Draw_0")) event(o, "Draw_0");
                else self(o);
            }
            c.restore();
            for (Obj o : objects) event(o, "Draw_64");
        } catch (RuntimeException | StackOverflowError e) {
            error = where + ": " + e.getMessage();
            errorWhere = where;
            if (e instanceof Gml.LineError) errorLine = ((Gml.LineError) e).line;
        }
        c.restoreToCount(1);
        if (error == null) postInvalidateDelayed(16);
        else { paint.setColor(Color.RED); c.drawText(error, 20, 40, paint); }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) mouseDown = true;
        if (e.getActionMasked() == MotionEvent.ACTION_UP) mouseUp = true;
        touching = e.getActionMasked() != MotionEvent.ACTION_UP && e.getActionMasked() != MotionEvent.ACTION_CANCEL;
        mouseX = e.getX() / scale + camX;
        mouseY = e.getY() / scale + camY;
        return true;
    }

    private static float f(Object[] a, int i) { return (float) Gml.num(a[i]); }

    private File root;
    private String room, goRoom;

    @Override public List<Map<String, Object>> all(String name, Gml.Ctx c) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Obj o : objects) if (name.equals("all") || o.name.equals(name)) list.add(o.vars);
        return list;
    }

    private boolean meeting(Map<String, Object> self, float x, float y, String name) {
        for (Obj me : objects) if (me.vars == self) {
            Object oldX = self.get("x"), oldY = self.get("y");
            self.put("x", (double) x);
            self.put("y", (double) y);
            boolean hit = false;
            for (Obj o : objects) if (o != me && o.name.equals(name) && !o.vars.containsKey("__dead") && overlap(me, o)) hit = true;
            self.put("x", oldX);
            self.put("y", oldY);
            return hit;
        }
        return false;
    }

    private void changeRoom() {
        objects.clear();
        objects.addAll(templates);
        templates.clear();
        born.clear();
        started = false;
        camX = camY = camW = camH = 0;
        try { placeRoom(root); }
        catch (IOException e) { error = "Не открыт рум: " + e.getMessage(); }
    }

    private float camX, camY, camW, camH;
    int errorLine;
    String errorWhere;
    private final List<android.media.MediaPlayer> players = new ArrayList<>();
    private final Map<android.media.MediaPlayer, String> playing = new HashMap<>();

    private void play(String name, boolean loop) {
        File[] files = new File(root, "sounds/" + name).listFiles((d, n) -> !n.endsWith(".yy"));
        if (files == null || files.length == 0) throw new RuntimeException("нет звука: " + name);
        if (players.size() >= 16) return;
        android.media.MediaPlayer m = new android.media.MediaPlayer();
        try {
            m.setDataSource(files[0].getPath());
            m.prepare();
        } catch (IOException e) { m.release(); throw new RuntimeException("звук не открылся: " + name); }
        m.setLooping(loop);
        m.setOnCompletionListener(done -> { players.remove(done); playing.remove(done); done.release(); });
        players.add(m);
        playing.put(m, name);
        m.start();
    }

    private void stop(String name) {
        for (android.media.MediaPlayer m : new ArrayList<>(players))
            if (name == null || name.equals(playing.get(m))) { players.remove(m); playing.remove(m); m.release(); }
    }

    @Override protected void onDetachedFromWindow() {
        stop(null);
        super.onDetachedFromWindow();
    }

    private final Map<String, Object> globals = new HashMap<>();
    private final List<Obj> templates = new ArrayList<>(), born = new ArrayList<>();
    private Map<String, Object> other;

    @Override public Map<String, Object> scope(String name, Gml.Ctx c) {
        if (name.equals("global")) return globals;
        if (name.equals("self")) return c.self;
        if (name.equals("other")) return other;
        for (Obj o : objects) if (o.name.equals(name)) return o.vars;
        return null;
    }

    private Obj copy(Obj t, double x, double y) {
        Obj o = new Obj();
        o.name = t.name;
        o.image = t.image;
        o.ox = t.ox;
        o.oy = t.oy;
        o.box = t.box;
        o.frames = t.frames;
        o.fps = t.fps;
        o.vars.put("image_index", 0.0);
        o.vars.put("image_speed", 1.0);
        o.events.putAll(t.events);
        o.vars.put("x", x);
        o.vars.put("y", y);
        o.vars.put("image_xscale", 1.0);
        o.vars.put("image_yscale", 1.0);
        o.vars.put("image_angle", 0.0);
        return o;
    }

    private String ini = "";
    private android.content.SharedPreferences store() { return getContext().getSharedPreferences("save_" + root.getName(), 0); }
    @SuppressWarnings("unchecked") private static List<Object> list(Object o) { return (List<Object>) o; }
    @SuppressWarnings("unchecked") private static Map<Object, Object> map(Object o) { return (Map<Object, Object>) o; }

    @Override public Object call(String name, Object[] a, Gml.Ctx c) {
        if (a == null) for (int i = 0; i < sprites.size(); i++) if (sprites.get(i).name.equals(name)) return (double) i;
        if (a == null) for (Obj t : templates) if (t.name.equals(name)) return name;
        if (a == null && new File(root, "rooms/" + name).isDirectory()) return name;
        if (a == null && new File(root, "sounds/" + name).isDirectory()) return name;
        if (a == null) switch (name) {
            case "view_camera": return new ArrayList<>(Collections.singletonList(0.0));
            case "room_width": return (double) roomW;
            case "room_height": return (double) roomH;
            case "all": return "all";
            case "vk_left": return 37.0;
            case "vk_up": return 38.0;
            case "vk_right": return 39.0;
            case "vk_down": return 40.0;
            case "vk_space": return 32.0;
            case "vk_shift": return 16.0;
            case "vk_control": return 17.0;
            case "vk_enter": return 13.0;
            case "vk_escape": return 27.0;
            case "mouse_x": return (double) mouseX;
            case "mouse_y": return (double) mouseY;
            case "mb_left": return 1.0;
            case "true": return 1.0;
            case "false": return 0.0;
            case "c_white": return (double) Color.WHITE;
            case "c_red": return (double) Color.RED;
            case "c_green": return (double) Color.GREEN;
            case "c_blue": return (double) Color.BLUE;
            case "c_yellow": return (double) Color.YELLOW;
            case "c_black": return (double) Color.BLACK;
            default: throw new RuntimeException("переменная не поддерживается или не задана: " + name);
        }
        paint.setStyle(Paint.Style.FILL);
        switch (name) {
            case "ds_list_create": return new ArrayList<Object>();
            case "ds_list_add": for (int i = 1; i < a.length; i++) list(a[0]).add(a[i]); return 0.0;
            case "ds_list_size": return (double) list(a[0]).size();
            case "ds_list_find_value": return list(a[0]).get((int) Gml.num(a[1]));
            case "ds_map_create": return new HashMap<Object, Object>();
            case "ds_map_set": map(a[0]).put(a[1], a[2]); return 0.0;
            case "ds_map_find_value": { Object v = map(a[0]).get(a[1]); return v == null ? 0.0 : v; }
            case "ds_map_exists": return map(a[0]).containsKey(a[1]) ? 1.0 : 0.0;
            case "ini_open": ini = String.valueOf(a[0]); return 0.0;
            case "ini_close": ini = ""; return 0.0;
            case "ini_write_real": store().edit().putString(ini + "/" + a[0] + "/" + a[1], String.valueOf(Gml.num(a[2]))).apply(); return 0.0;
            case "ini_read_real": return Double.parseDouble(store().getString(ini + "/" + a[0] + "/" + a[1], String.valueOf(Gml.num(a[2]))));
            case "abs": return Math.abs(Gml.num(a[0]));
            case "floor": return Math.floor(Gml.num(a[0]));
            case "ceil": return Math.ceil(Gml.num(a[0]));
            case "round": return Math.rint(Gml.num(a[0]));
            case "sign": return Math.signum(Gml.num(a[0]));
            case "min": return Math.min(Gml.num(a[0]), Gml.num(a[1]));
            case "max": return Math.max(Gml.num(a[0]), Gml.num(a[1]));
            case "clamp": return Math.max(Gml.num(a[1]), Math.min(Gml.num(a[2]), Gml.num(a[0])));
            case "array_length": return (double) ((List<?>) a[0]).size();
            case "choose": return a[random.nextInt(a.length)];
            case "irandom_range": return Gml.num(a[0]) + random.nextInt((int) (f(a, 1) - f(a, 0)) + 1);
            case "point_distance": return Math.hypot(f(a, 2) - f(a, 0), f(a, 3) - f(a, 1));
            case "point_direction": return (Math.toDegrees(Math.atan2(f(a, 1) - f(a, 3), f(a, 2) - f(a, 0))) + 360) % 360;
            case "lengthdir_x": return f(a, 0) * Math.cos(Math.toRadians(f(a, 1)));
            case "lengthdir_y": return -f(a, 0) * Math.sin(Math.toRadians(f(a, 1)));
            case "instance_create_layer": case "instance_create_depth":
                for (Obj t : templates) if (t.name.equals(a[3])) {
                    Obj o = copy(t, f(a, 0), f(a, 1));
                    born.add(o);
                    return o.vars;
                }
                throw new RuntimeException("нет объекта: " + a[3]);
            case "place_meeting": return meeting(c.self, f(a, 0), f(a, 1), String.valueOf(a[2])) ? 1.0 : 0.0;
            case "instance_exists": return all(String.valueOf(a[0]), c).isEmpty() ? 0.0 : 1.0;
            case "instance_number": return (double) all(String.valueOf(a[0]), c).size();
            case "room_goto": goRoom = String.valueOf(a[0]); return 0.0;
            case "room_restart": goRoom = room; return 0.0;
            case "draw_self": self(current); return 0.0;
            case "draw_sprite": {
                Obj s = sprites.get((int) f(a, 0));
                draw(s, frame(s, Gml.num(a[1])), Gml.num(a[2]), Gml.num(a[3]), 1, 1, 0, null);
                return 0.0;
            }
            case "camera_set_view_pos": camX = f(a, 1); camY = f(a, 2); return 0.0;
            case "camera_set_view_size": camW = f(a, 1); camH = f(a, 2); return 0.0;
            case "camera_get_view_x": return (double) camX;
            case "camera_get_view_y": return (double) camY;
            case "camera_get_view_width": return (double) (camW > 0 ? camW : roomW);
            case "camera_get_view_height": return (double) (camH > 0 ? camH : roomH);
            case "audio_play_sound": play(String.valueOf(a[0]), a.length > 2 && Gml.num(a[2]) > 0.5); return 0.0;
            case "audio_stop_sound": stop(String.valueOf(a[0])); return 0.0;
            case "audio_stop_all": stop(null); return 0.0;
            case "keyboard_check": return keys.contains((int) f(a, 0)) ? 1.0 : 0.0;
            case "keyboard_check_pressed": return pressed.contains((int) f(a, 0)) ? 1.0 : 0.0;
            case "keyboard_check_released": return released.contains((int) f(a, 0)) ? 1.0 : 0.0;
            case "ord": return (double) String.valueOf(a[0]).charAt(0);
            case "mouse_check_button": return touching && f(a, 0) == 1 ? 1.0 : 0.0;
            case "draw_set_color": case "draw_set_colour": paint.setColor((int) Gml.num(a[0])); return 0.0;
            case "draw_rectangle":
                if (Gml.num(a[4]) > 0.5) paint.setStyle(Paint.Style.STROKE);
                canvas.drawRect(f(a, 0), f(a, 1), f(a, 2), f(a, 3), paint); return 0.0;
            case "draw_circle":
                if (Gml.num(a[3]) > 0.5) paint.setStyle(Paint.Style.STROKE);
                canvas.drawCircle(f(a, 0), f(a, 1), f(a, 2), paint); return 0.0;
            case "draw_line": canvas.drawLine(f(a, 0), f(a, 1), f(a, 2), f(a, 3), paint); return 0.0;
            case "draw_text": canvas.drawText(String.valueOf(a[2]), f(a, 0), f(a, 1) + 28, paint); return 0.0;
            case "string": return a[0] instanceof Double && (Double) a[0] % 1 == 0 ? String.valueOf(((Double) a[0]).longValue()) : String.valueOf(a[0]);
            case "random": return random.nextDouble() * Gml.num(a[0]);
            case "irandom": return (double) random.nextInt((int) f(a, 0) + 1);
            case "instance_destroy": c.self.put("__dead", 1.0); return 0.0;
            default: throw new RuntimeException("функция пока не поддерживается: " + name);
        }
    }
}
