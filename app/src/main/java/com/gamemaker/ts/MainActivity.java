package com.gamemaker.ts;

import android.app.*;
import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipOutputStream;

/** Интерфейс в стиле GameMaker. Всё создаётся кодом. */
public class MainActivity extends Activity {
    private static final int IMPORT = 1, EXPORT = 2, PNG = 3, SOUND = 4, DESK = 5;
    private int editFrame;
    private String soundName;
    private final Map<File, Workspace.Win> spriteWins = new HashMap<>();
    private File pngTarget;
    private int gridSize = 32;
    private boolean gridOn = true;
    private String activeLayer;
    private final Map<File, ArrayDeque<String>> roomHistory = new HashMap<>();
    private static final int BG = 0xff1b1b1b, PANEL = 0xff282828, KEY = 0xff3a3a3a, TEXT = 0xffd6d6d6, TEAL = 0xff4fd1a5, GREEN = 0xff2f6b45;
    private static final String[][] EVENTS = {{"Создать", "Create_0"}, {"Шаг", "Step_0"}, {"Изобразить", "Draw_0"}, {"Изобразить GUI", "Draw_64"}, {"Уничтожить", "Destroy_0"}};

    private File projects, project, current;
    private static final class Doc {
        EditText editor;
        View view;
        String original;
        boolean crlf;
    }
    private LinearLayout assets, inspector;
    private Workspace space;
    private LinearLayout pageBar;
    private FrameLayout stage;
    private String page = "";
    private final Map<String, View> pages = new LinkedHashMap<>();
    private TextView output;
    private boolean busy;
    private String query = "", selected;
    private final Map<File, Doc> docs = new LinkedHashMap<>();
    private final Set<String> expanded = new HashSet<>(Arrays.asList("objects", "scripts"));

    /** Уменьшает весь интерфейс: кнопки, текст и окна. */
    @Override protected void attachBaseContext(android.content.Context base) {
        android.content.res.Configuration c = new android.content.res.Configuration(base.getResources().getConfiguration());
        float k = base.getSharedPreferences("settings", 0).getFloat("scale", 0.8f);
        c.densityDpi = Math.round(c.densityDpi * k);
        c.screenWidthDp = Math.round(c.screenWidthDp / k);
        c.screenHeightDp = Math.round(c.screenHeightDp / k);
        c.smallestScreenWidthDp = Math.round(c.smallestScreenWidthDp / k);
        super.attachBaseContext(base.createConfigurationContext(c));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        projects = new File(getExternalFilesDir(null), "projects");
        projects.mkdirs();
        String name = state == null ? null : state.getString("project");
        if (name != null && new File(projects, name).isDirectory()) openProject(new File(projects, name));
        else showStart();
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private LinearLayout box(int orientation, int color) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(orientation);
        l.setBackgroundColor(color);
        return l;
    }

    private TextView label(String text, int color, int size) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(color);
        t.setTextSize(size);
        t.setPadding(dp(8), dp(6), dp(8), dp(6));
        return t;
    }

    private TextView key(String text, int color, Runnable action) {
        TextView t = label(text, TEXT, 14);
        t.setBackgroundColor(color);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(dp(38));
        t.setMinWidth(dp(40));
        t.setOnClickListener(v -> { if (!busy) action.run(); });
        return t;
    }

    private void add(LinearLayout parent, View child, int w, int h, float weight) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h, weight);
        p.setMargins(dp(1), dp(1), dp(1), dp(1));
        parent.addView(child, p);
    }

    private void say(String text) {
        if (project != null && output != null) output.append(text + "\n");
        else Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private void fileMenu(View anchor) {
        PopupMenu m = new PopupMenu(this, anchor);
        String[] items = project == null ? new String[]{"New Project", "Import Project", "Settings", "Exit"}
                : new String[]{"New Project", "Open Project", "Import Project", "Save Project", "Export Project", "Backup", "Restore Backup", "Settings", "Exit"};
        for (String s : items) m.getMenu().add(s);
        m.setOnMenuItemClickListener(i -> {
            String s = i.getTitle().toString();
            if (!save()) return true;
            if (s.startsWith("New")) newProject();
            else if (s.startsWith("Open")) showStart();
            else if (s.startsWith("Settings")) settings();
            else if (s.startsWith("Import")) importZip();
            else if (s.startsWith("Save")) say("Проект сохранён");
            else if (s.startsWith("Export")) exportZip();
            else if (s.startsWith("Backup")) backup();
            else if (s.startsWith("Restore")) restore();
            else finish();
            return true;
        });
        m.show();
    }

    private void showStart() {
        if (!save()) return;
        project = current = null;
        docs.clear();
        LinearLayout root = box(1, BG);
        root.setFitsSystemWindows(true);

        LinearLayout bar = box(0, Color.BLACK);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.icon);
        bar.addView(logo, new LinearLayout.LayoutParams(dp(28), dp(28)));
        TextView file = key("File", Color.BLACK, () -> {});
        file.setOnClickListener(this::fileMenu);
        bar.addView(file);
        bar.addView(key("Layouts", Color.BLACK, this::showLayouts));
        bar.addView(key("Help", Color.BLACK, this::help));
        bar.addView(key("\u2699 Настройки", Color.BLACK, this::settings));
        bar.addView(label("GameMaker TS 0.15", TEXT, 14), new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(bar);

        LinearLayout body = box(0, BG);
        LinearLayout left = box(1, BG), right = box(1, BG);
        left.setPadding(dp(8), dp(4), dp(8), 0);

        left.addView(label("GET STARTED", TEAL, 16));
        LinearLayout row = box(0, BG);
        add(row, key("New", Color.BLACK, this::newProject), 0, dp(40), 1);
        add(row, key("Open", Color.BLACK, this::openDialog), 0, dp(40), 1);
        add(row, key("Import", Color.BLACK, this::importZip), 0, dp(40), 1);
        add(row, key("Tutorials", Color.BLACK, this::help), 0, dp(40), 1);
        left.addView(row);

        left.addView(label("RECENT PROJECTS", TEAL, 16));
        LinearLayout list = box(1, BG);
        for (File p : recent()) add(list, key("\u25C6   " + p.getName(), PANEL, () -> openProject(p)), -1, dp(52), 0);
        if (list.getChildCount() == 0) list.addView(label("Проектов пока нет. Нажмите New.", TEXT, 14));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        left.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        tile(right, "Новая игра", 0xff5b3a8e, this::newProject);
        tile(right, "Управление", 0xff1f6f78, this::showLayouts);
        tile(right, "Справка GML", 0xff9a5b24, this::help);

        body.addView(left, new LinearLayout.LayoutParams(0, -1, 2.4f));
        body.addView(right, new LinearLayout.LayoutParams(0, -1, 1));
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    private File[] recent() {
        File[] all = projects.listFiles(File::isDirectory);
        if (all == null) return new File[0];
        Arrays.sort(all, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return all;
    }

    private void tile(LinearLayout parent, String text, int color, Runnable action) {
        TextView t = key(text, color, action);
        t.setTextSize(20);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, 1);
        p.setMargins(dp(8), dp(4), dp(8), dp(4));
        parent.addView(t, p);
    }

    private void openDialog() {
        File[] all = recent();
        if (all.length == 0) { say("Проектов пока нет"); return; }
        String[] names = new String[all.length];
        for (int k = 0; k < all.length; k++) names[k] = all[k].getName();
        new AlertDialog.Builder(this).setTitle("Open Project")
                .setItems(names, (d, w) -> openProject(all[w])).show();
    }

    private void help() {
        new AlertDialog.Builder(this).setTitle("Справка GML")
                .setMessage("Движение:\nif (keyboard_check(vk_left)) x -= 6;\n\n"
                        + "Рисование:\ndraw_set_color(c_green);\ndraw_rectangle(x, y, x + 64, y + 64, false);\n\n"
                        + "Структура:\nvar p = { hp: 10, speed: 4 };\np.hp -= 1;")
                .setPositiveButton("OK", null).show();
    }

    private void openTiles(File file, int w, int h) {
        Tiles t = Tiles.load(base(), file);
        if (t.sheet != null) { tileEditor(t, file, w, h); return; }
        String[] names = new File(base(), "sprites").list();
        if (names == null || names.length == 0) { say("Сначала импортируйте спрайт с картинкой тайлов"); return; }
        new AlertDialog.Builder(this).setTitle("Картинка тайлов (спрайт)").setItems(names, (d, i) -> {
            String[] sizes = {"16", "32", "64"};
            new AlertDialog.Builder(this).setTitle("Размер тайла").setItems(sizes, (d2, k) -> {
                t.use(base(), names[i], Integer.parseInt(sizes[k]));
                t.cells.clear();
                if (t.sheet == null || t.sheet.getWidth() < t.size || t.sheet.getHeight() < t.size) say("Картинка меньше тайла или не найдена");
                else tileEditor(t, file, w, h);
            }).show();
        }).show();
    }

    private void tileEditor(Tiles t, File file, int w, int h) {
        Dialog d = new Dialog(this, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        LinearLayout root = box(1, BG), bar = box(0, Color.BLACK);
        Tiles.Editor editor = new Tiles.Editor(this, t, w, h);
        TextView mode = key("Кисть", KEY, () -> {});
        mode.setOnClickListener(v -> { editor.erase = !editor.erase; mode.setText(editor.erase ? "Ластик" : "Кисть"); });
        add(bar, mode, 0, -2, 1);
        add(bar, key("Сохранить", GREEN, () -> {
            try { put(file, t.save()); d.dismiss(); }
            catch (IOException e) { say("Ошибка: " + e.getMessage()); }
        }), 0, -2, 1);
        add(bar, key("Отмена", KEY, d::dismiss), 0, -2, 1);
        root.addView(bar);
        root.addView(editor, new LinearLayout.LayoutParams(-1, 0, 1));
        d.setContentView(root);
        d.show();
    }

    private void settings() {
        new AlertDialog.Builder(this).setTitle("Настройки")
                .setItems(new String[]{"Размер интерфейса", "Фон рабочего стола"}, (d, k) -> {
                    if (k == 0) sizeSettings(); else deskSettings();
                }).show();
    }

    private void deskSettings() {
        String[] names = {"Стандартный", "Тёмный", "Синий", "Зелёный", "Фиолетовый", "Своя картинка"};
        new AlertDialog.Builder(this).setTitle("Фон рабочего стола").setItems(names, (d, k) -> {
            if (k == 5) startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), DESK);
            else setDesk(k);
        }).show();
    }

    private void setDesk(int k) {
        getSharedPreferences("settings", 0).edit().putInt("desk", k).apply();
        if (space != null) space.applyDesk();
    }

    private void sizeSettings() {
        String[] names = {"Очень мелкий", "Мелкий", "Обычный", "Крупный", "Очень крупный"};
        float[] values = {0.6f, 0.7f, 0.8f, 0.9f, 1.0f};
        float now = getSharedPreferences("settings", 0).getFloat("scale", 0.8f);
        int at = 2;
        for (int k = 0; k < values.length; k++) if (Math.abs(values[k] - now) < 0.01f) at = k;
        new AlertDialog.Builder(this).setTitle("Размер интерфейса")
                .setSingleChoiceItems(names, at, (d, k) -> {
                    d.dismiss();
                    if (!save()) return;
                    getSharedPreferences("settings", 0).edit().putFloat("scale", values[k]).commit();
                    recreate();
                }).setNegativeButton("Отмена", null).show();
    }

    /** Редактор кода с полосой готовых строк. */
    private View withSnippets(EditText e) {
        String[][] items = {
                {"if", "if () {\n    \n}\n"},
                {"влево", "if (keyboard_check(vk_left)) x -= 6;\n"},
                {"вправо", "if (keyboard_check(vk_right)) x += 6;\n"},
                {"прыжок", "if (keyboard_check_pressed(vk_space)) y -= 40;\n"},
                {"спрайт", "draw_self();\n"},
                {"текст", "draw_text(16, 16, \"Привет\");\n"},
                {"повтор", "for (var i = 0; i < 10; i++) {\n    \n}\n"},
                {"{ }", "{\n    \n}"}, {"( )", "()"}, {";", ";"}};
        LinearLayout strip = box(0, PANEL);
        add(strip, key("\u26A1 Когда \u2192 Сделать", GREEN, () -> visual(e)), -2, -2, 0);
        for (String[] item : items) add(strip, key(item[0], KEY, () -> insert(e, item[1])), -2, -2, 0);
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.addView(strip);
        LinearLayout column = box(1, BG);
        column.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        assist(e, column, strip);
        column.addView(e, new LinearLayout.LayoutParams(-1, 0, 1));
        return column;
    }

    private void insert(EditText e, String code) {
        int a = Math.max(0, e.getSelectionStart()), b = Math.max(0, e.getSelectionEnd());
        e.getText().replace(Math.min(a, b), Math.max(a, b), code);
        e.requestFocus();
    }

    /** Два нажатия: условие и действие, в код вставляется обычный GML. */
    private void visual(EditText e) {
        String[] when = {"Всегда", "Нажато влево", "Нажато вправо", "Нажато вверх", "Нажато вниз", "Нажат пробел", "Касаюсь obj_player"};
        String[] tests = {"", "keyboard_check(vk_left)", "keyboard_check(vk_right)", "keyboard_check(vk_up)",
                "keyboard_check(vk_down)", "keyboard_check_pressed(vk_space)", "place_meeting(x, y, obj_player)"};
        String[] what = {"Идти влево", "Идти вправо", "Идти вверх", "Идти вниз", "Удалить себя", "Начать рум заново"};
        String[] code = {"x -= 6;", "x += 6;", "y -= 6;", "y += 6;", "instance_destroy();", "room_restart();"};
        new AlertDialog.Builder(this).setTitle("Когда (вставляйте в событие Шаг)").setItems(when, (d, i) ->
                new AlertDialog.Builder(this).setTitle(when[i] + " \u2192 сделать").setItems(what, (d2, k) ->
                        insert(e, (tests[i].isEmpty() ? code[k] : "if (" + tests[i] + ") " + code[k]) + "\n")).show()).show();
    }

    private final Map<File, ArrayDeque<String>> roomFuture = new HashMap<>();
    private final android.os.Handler timer = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable autosave = new Runnable() {
        @Override public void run() {
            if (project != null && save()) autoCopy();
            timer.postDelayed(this, 600000);
        }
    };

    /** Копия раз в 10 минут, хранятся 6 последних. Восстановление: Файл, Restore Backup. */
    private void autoCopy() {
        File dir = backups();
        dir.mkdirs();
        String prefix = "auto-" + project.getName() + "-";
        File out = new File(dir, prefix + System.currentTimeMillis() + ".zip");
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(out))) { Project.zip(project, "", z); }
        catch (IOException e) { out.delete(); say("Автокопия не создана: " + e.getMessage()); return; }
        File[] old = dir.listFiles((d, n) -> n.startsWith(prefix));
        if (old == null) return;
        Arrays.sort(old);
        for (int k = 0; k < old.length - 6; k++) old[k].delete();
    }

    private void search() {
        ask("Поиск по коду", "", word -> {
            if (!save()) return;
            List<String> paths = new ArrayList<>(), found = new ArrayList<>();
            List<File> files = new ArrayList<>();
            Project.list(base(), "", paths);
            for (String path : paths) {
                if (!path.endsWith(".gml") && !path.endsWith(".yy")) continue;
                try {
                    String[] rows = text(new File(base(), path)).split("\n");
                    for (int k = 0; k < rows.length && found.size() < 100; k++)
                        if (rows[k].toLowerCase(Locale.ROOT).contains(word.toLowerCase(Locale.ROOT))) {
                            found.add(path + " : " + (k + 1));
                            files.add(new File(base(), path));
                            if (path.endsWith(".yy")) break;
                        }
                } catch (IOException ignored) { }
            }
            if (found.isEmpty()) say("Не найдено: " + word);
            else new AlertDialog.Builder(this).setTitle("Найдено: " + found.size())
                    .setItems(found.toArray(new String[0]), (d, i) -> openFile(files.get(i))).show();
        });
    }

    private void copyAsset(String id, String fresh) {
        String folder = id.substring(0, id.indexOf('/')), old = id.substring(id.indexOf('/') + 1);
        File from = new File(base(), id), to = new File(base(), folder + "/" + fresh), yyp = GmFormat.findYyp(project);
        if (to.exists() || !save()) { say("Такое имя уже есть"); return; }
        try {
            String registered = yyp == null ? null : GmFormat.register(text(yyp), folder, fresh);
            List<String> paths = new ArrayList<>();
            Project.list(from, "", paths);
            for (String path : paths) {
                String target = path.equals(old + ".yy") ? fresh + ".yy" : path.equals(old + ".gml") ? fresh + ".gml" : path;
                File out = new File(to, target);
                out.getParentFile().mkdirs();
                Sprites.copy(new File(from, path), out);
                if (target.equals(fresh + ".yy")) put(out, text(out)
                        .replaceAll("(\"(?:%Name|name)\"\\s*:\\s*)\"" + old + "\"", "$1\"" + fresh + "\"")
                        .replace(folder + "/" + old + "/" + old + ".yy", folder + "/" + fresh + "/" + fresh + ".yy"));
                if (target.equals(fresh + ".gml")) put(out, text(out).replace("function " + old + "(", "function " + fresh + "("));
            }
            if (yyp != null) put(yyp, registered);
            drawAssets();
        } catch (IOException e) { Project.delete(to); say("Ошибка: " + e.getMessage()); }
    }

    /** Отмена, повтор, подсказки и проверка синтаксиса для редактора кода. */
    private void assist(EditText e, LinearLayout column, LinearLayout strip) {
        ArrayDeque<String> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
        boolean[] busyText = {false};
        long[] last = {0};
        java.util.function.BiConsumer<ArrayDeque<String>, ArrayDeque<String>> step = (from, to) -> {
            if (from.isEmpty()) return;
            to.push(e.getText().toString());
            busyText[0] = true;
            int at = e.getSelectionStart();
            e.setText(from.pop());
            e.setSelection(Math.max(0, Math.min(at, e.length())));
            busyText[0] = false;
            last[0] = 0;
        };
        add(strip, key("\u21B6", KEY, () -> step.accept(undo, redo)), -2, -2, 0);
        add(strip, key("\u21B7", KEY, () -> step.accept(redo, undo)), -2, -2, 0);
        LinearLayout hints = box(0, BG);
        TextView problem = label("", 0xffff8080, 11);
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.addView(hints);
        column.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        column.addView(problem);
        List<String> words = new ArrayList<>(Arrays.asList("keyboard_check", "keyboard_check_pressed", "draw_self", "draw_text", "draw_sprite",
                "draw_rectangle", "draw_circle", "draw_set_color", "instance_create_layer", "instance_destroy", "place_meeting", "room_goto",
                "room_restart", "audio_play_sound", "irandom_range", "point_direction", "ds_list_create", "ds_map_create", "ini_write_real", "ini_read_real"));
        for (String folder : new String[]{"objects", "sprites", "sounds", "rooms"}) {
            String[] names = new File(base(), folder).list();
            if (names != null) Collections.addAll(words, names);
        }
        Runnable check = () -> {
            android.text.Editable t = e.getText();
            for (Object o : t.getSpans(0, t.length(), android.text.style.BackgroundColorSpan.class)) t.removeSpan(o);
            try { Gml.parse(t.toString()); problem.setText(""); }
            catch (Gml.LineError x) {
                problem.setText(x.getMessage());
                String[] rows = t.toString().split("\n", -1);
                int at = 0, k = 0;
                for (; k < x.line - 1 && k < rows.length - 1; k++) at += rows[k].length() + 1;
                t.setSpan(new android.text.style.BackgroundColorSpan(0x66ff3030), at, at + rows[k].length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        };
        e.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
                if (busyText[0] || System.currentTimeMillis() - last[0] < 700) return;
                last[0] = System.currentTimeMillis();
                undo.push(s.toString());
                redo.clear();
                if (undo.size() > 60) undo.removeLast();
            }
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(android.text.Editable t) {
                e.removeCallbacks(check);
                e.postDelayed(check, 900);
                hints.removeAllViews();
                int end = Math.max(0, e.getSelectionStart()), from = end;
                while (from > 0 && (Character.isLetterOrDigit(t.charAt(from - 1)) || t.charAt(from - 1) == '_')) from--;
                if (end - from < 2) return;
                String typed = t.subSequence(from, end).toString();
                int start = from;
                for (String word : words)
                    if (word.startsWith(typed) && !word.equals(typed))
                        add(hints, key(word, KEY, () -> e.getText().replace(start, Math.max(start, e.getSelectionStart()), word)), -2, -2, 0);
            }
        });
        check.run();
    }

    private interface NewLayer { void make(String type, String name, long colour); }

    /** Окно выбора типа слоя. */
    private void layerDialog(List<String> used, NewLayer done) {
        String[][] types = {{"\u25A3", "Background", "Backgrounds"}, {"\u25CF", "Instance", "Instances"}, {"\u25C6", "Tile", "Tiles"},
                {"\u21B1", "Path", "Paths"}, {"\u229E", "Asset", "Assets"}, {"\u2726", "Effect", "Effects"}, {"\u2750", "UI", "UI"}};
        LinearLayout grid = box(1, PANEL);
        AlertDialog d = new AlertDialog.Builder(this).setTitle("Create Layer").setView(grid).create();
        LinearLayout row = null;
        for (int k = 0; k < types.length; k++) {
            if (k % 4 == 0) { row = box(0, PANEL); grid.addView(row); }
            String[] t = types[k];
            TextView cell = key(t[0] + "\n" + t[1], KEY, () -> {
                int n = 1;
                while (used.contains(t[2] + "_" + n)) n++;
                String name = t[2] + "_" + n;
                d.dismiss();
                if (!t[1].equals("Background")) { done.make(t[1], name, 0); return; }
                String[] names = {"Чёрный", "Небо", "Трава", "Белый"};
                long[] abgr = {0xff000000L, 0xffebce87L, 0xff3c8c3cL, 0xffffffffL};
                new AlertDialog.Builder(this).setTitle("Цвет фона")
                        .setItems(names, (x, w) -> done.make(t[1], name, abgr[w])).show();
            });
            cell.setGravity(Gravity.CENTER);
            add(row, cell, dp(92), dp(80), 0);
        }
        d.show();
    }

    private void ask(String title, String value, java.util.function.Consumer<String> done) {
        EditText input = new EditText(this);
        input.setSingleLine();
        input.setText(value);
        new AlertDialog.Builder(this).setTitle(title).setView(input)
                .setPositiveButton("Создать", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.matches("[A-Za-z_][A-Za-z0-9_]{0,60}")) done.accept(name);
                    else say("Имя: латинские буквы, цифры и _, не начиная с цифры");
                }).setNegativeButton("Отмена", null).show();
    }

    private void newProject() {
        ask("New Project", "MyGame", name -> {
            File p = new File(projects, name);
            if (p.exists()) { say("Такой проект уже есть"); return; }
            try {
                create(new File(p, name + ".yyp"), GmFormat.projectFile(name));
                create(new File(p, "rooms/Room1/Room1.yy"), GmFormat.room(name));
                openProject(p);
                addAsset(0, "obj_player");
                addAsset(1, "scr_main");
                File dir = new File(p, "objects/obj_player"), yy = new File(dir, "obj_player.yy");
                put(new File(dir, "Create_0.gml"), "// Начальные значения объекта\n");
                File room = new File(p, "rooms/Room1/Room1.yy");
                put(room, Rooms.add(text(room), "Room1", "Instances", "obj_player", 608, 352));
                create(new File(dir, "Step_0.gml"), "if (keyboard_check(vk_left)) x -= 6;\nif (keyboard_check(vk_right)) x += 6;\n");
                create(new File(dir, "Draw_0.gml"), "draw_set_color(c_green);\ndraw_rectangle(x, y, x + 64, y + 64, false);\n");
                put(yy, GmFormat.addEvent(GmFormat.addEvent(text(yy), "Step_0"), "Draw_0"));
                drawInspector();
            } catch (IOException e) { say("Ошибка: " + e.getMessage()); }
        });
    }

    private String text(File f) throws IOException { return new String(Project.read(f), StandardCharsets.UTF_8); }

    private void put(File f, String text) throws IOException {
        Project.write(f, text.getBytes(StandardCharsets.UTF_8), getExternalCacheDir());
        Doc doc = docs.get(f);
        if (doc != null && doc.editor != null) {
            doc.original = text.replace("\r\n", "\n");
            doc.editor.setText(doc.original);
        }
    }

    private File base() {
        File yyp = GmFormat.findYyp(project);
        return yyp == null ? project : yyp.getParentFile();
    }

    private void addAsset(int type, String n) throws IOException {
        File yyp = GmFormat.findYyp(project), base = base();
        String folder = new String[]{"objects", "scripts", "shaders"}[type];
        File dir = new File(base, folder + "/" + n);
        if (dir.exists()) throw new IOException("Уже существует: " + n);
        String registered = null, owner = null;
        if (yyp != null) {
            registered = GmFormat.register(text(yyp), folder, n);
            owner = yyp.getName().substring(0, yyp.getName().length() - 4);
        }
        File main;
        if (type == 0) {
            main = new File(dir, "Create_0.gml");
            create(main, "");
            if (yyp != null) create(new File(dir, n + ".yy"), GmFormat.addEvent(GmFormat.object(n, owner), "Create_0"));
        } else if (type == 1) {
            main = new File(dir, n + ".gml");
            create(main, "function " + n + "() {\n\n}\n");
            if (yyp != null) create(new File(dir, n + ".yy"), GmFormat.script(n, owner));
        } else {
            main = new File(dir, n + ".fsh");
            create(new File(dir, n + ".vsh"), "attribute vec3 in_Position;\nuniform mat4 gm_Matrices[5];\nvoid main() {\n    gl_Position = gm_Matrices[4] * vec4(in_Position, 1.0);\n}\n");
            create(main, "void main() {\n    gl_FragColor = vec4(1.0);\n}\n");
            if (yyp != null) create(new File(dir, n + ".yy"), GmFormat.shader(n, owner));
        }
        if (yyp != null) put(yyp, registered);
        expanded.add(folder);
        drawAssets();
        openFile(main);
    }

    private void create(File f, String text) throws IOException {
        if (f.exists()) throw new IOException("Уже существует: " + f.getName());
        if (!f.getParentFile().isDirectory() && !f.getParentFile().mkdirs()) throw new IOException("Не создана папка");
        Project.write(f, text.getBytes(StandardCharsets.UTF_8), getExternalCacheDir());
    }

    private void openProject(File p) {
        if (!save()) return;
        project = p;
        current = null;
        selected = null;
        query = "";
        docs.clear();
        LinearLayout root = box(1, BG);
        root.setFitsSystemWindows(true);
        LinearLayout bar = box(0, PANEL), body = box(0, BG), middle = box(1, BG), res = box(1, PANEL);
        inspector = box(1, PANEL);
        assets = box(1, PANEL);
        spriteWins.clear();
        space = new Workspace(this);
        ScrollView left = new ScrollView(this), list = new ScrollView(this);
        left.addView(inspector);
        list.addView(assets);
        TextView file = key("Файл", PANEL, () -> {});
        file.setOnClickListener(this::fileMenu);
        add(bar, file, -2, -2, 0);
        add(bar, key("Создать", PANEL, this::newAsset), -2, -2, 0);
        add(bar, key("Закрыть окна", PANEL, () -> { if (save()) { space.closeAll(); docs.clear(); } }), -2, -2, 0);
        add(bar, key("Порядок", PANEL, () -> { showPage(""); space.arrange(); }), -2, -2, 0);
        add(bar, key("\uD83D\uDD0D", KEY, this::search), -2, -2, 0);
        add(bar, key("⌂", KEY, this::showStart), -2, -2, 0);
        add(bar, key("💾", KEY, () -> { if (save()) say("Проект сохранён"); }), -2, -2, 0);
        add(bar, key("▶", GREEN, this::run), -2, -2, 0);
        add(bar, key("−", KEY, () -> space.zoom(0.8f)), -2, -2, 0);
        add(bar, key("+", KEY, () -> space.zoom(1.25f)), -2, -2, 0);
        add(bar, label(p.getName(), TEXT, 12), 0, -2, 1);
        add(bar, key("Инспектор", PANEL, () -> toggle(left)), -2, -2, 0);
        add(bar, key("Ресурсы", PANEL, () -> toggle(res)), -2, -2, 0);
        root.addView(bar);

        pageBar = box(0, PANEL);
        HorizontalScrollView pageScroll = new HorizontalScrollView(this);
        pageScroll.addView(pageBar);
        middle.addView(pageScroll, -1, -2);
        stage = new FrameLayout(this);
        add(middle, stage, -1, 0, 1);
        pages.clear();
        page = "";
        showPage("");
        output = label("", TEXT, 11);
        ScrollView log = new ScrollView(this);
        log.addView(output);
        add(middle, log, -1, dp(34), 0);

        add(res, label("Браузер актива", TEXT, 13), -1, -2, 0);
        EditText search = new EditText(this);
        search.setHint("Поиск...");
        search.setSingleLine();
        search.setTextSize(13);
        search.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            public void onTextChanged(CharSequence c, int a, int b, int d) {}
            public void afterTextChanged(android.text.Editable t) { query = t.toString().toLowerCase(Locale.ROOT); drawAssets(); }
        });
        LinearLayout find = box(0, PANEL);
        add(find, search, 0, -2, 1);
        add(find, key("⊕", KEY, this::newAsset), -2, -2, 0);
        res.addView(find);
        add(res, list, -1, 0, 1);

        add(body, left, dp(170), -1, 0);
        add(body, middle, 0, -1, 1);
        add(body, res, dp(200), -1, 0);
        add(root, body, -1, 0, 1);
        setContentView(root);
        if (getResources().getConfiguration().screenWidthDp < 600) left.setVisibility(View.GONE);
        drawAssets();
        drawInspector();
        say(GmFormat.findYyp(p) != null ? "Проект GameMaker. Сохраняйте копию на ПК." : "Нет .yyp: это не проект GameMaker");
    }

    private void toggle(View v) { v.setVisibility(v.getVisibility() == View.GONE ? View.VISIBLE : View.GONE); }

    private void drawAssets() {
        assets.removeAllViews();
        File root = base();
        boolean gm = GmFormat.findYyp(project) != null;
        List<String> all = new ArrayList<>();
        Project.list(root, "", all);
        TreeMap<String, String> items = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (String path : all) {
            String[] part = path.split("/");
            boolean asset = part.length > 2 && part[0].matches("objects|sprites|scripts|shaders|rooms|sounds|fonts|tilesets|paths|sequences|timelines|notes");
            if (gm && !asset) continue;
            String id = asset ? part[0] + "/" + part[1] : path;
            String name = asset ? part[1] : path;
            items.put(name + "\n" + id, id);
        }
        for (Map.Entry<String, String> item : items.entrySet()) {
            String id = item.getValue(), name = item.getKey().substring(0, item.getKey().indexOf('\n'));
            if (!name.toLowerCase(Locale.ROOT).contains(query)) continue;
            String icon = id.startsWith("objects/") ? "▢" : id.startsWith("rooms/") ? "▦" : id.startsWith("scripts/") ? "📜" : "◇";
            TextView row = key("•  " + icon + "  " + name, id.equals(selected) ? 0xff566078 : PANEL, () -> openAsset(id));
            String sprite = id.startsWith("sprites/") ? name : id.startsWith("objects/") ? Sprites.of(new File(root, id)) : null;
            Bitmap b = sprite == null ? null : Sprites.picture(new File(root, "sprites/" + sprite));
            if (b != null) {
                android.graphics.drawable.BitmapDrawable drawable = new android.graphics.drawable.BitmapDrawable(getResources(), b);
                drawable.setFilterBitmap(false);
                drawable.setBounds(0, 0, dp(20), dp(20));
                row.setText("•  " + name);
                row.setCompoundDrawables(drawable, null, null, null);
            }
            if (id.matches("(objects|sprites|scripts)/\\w+")) row.setOnLongClickListener(v -> {
                ask("Копия: " + name, name + "_copy", fresh -> copyAsset(id, fresh));
                return true;
            });
            add(assets, row, -1, -2, 0);
        }
    }

    private void openAsset(String id) {
        selected = id;
        File f = new File(base(), id);
        String name = f.getName();
        if (f.isFile()) openFile(f);
        else if (id.startsWith("objects/")) showObject(f);
        else if (id.startsWith("sprites/")) showSprite(f);
        else if (id.startsWith("rooms/")) { pages.put(id, null); showPage(id); }
        else {
            String[] order = {name + ".txt", name + ".gml", name + ".vsh", name + ".fsh", name + ".yy"};
            boolean found = false;
            for (String n : order) {
                File file = new File(f, n);
                if (file.exists() && !(found && n.endsWith(".yy"))) { openFile(file); found = true; }
            }
        }
        drawAssets();
        drawInspector();
    }

    private Workspace.Win showObject(File dir) {
        if (!page.isEmpty()) showPage("");
        Workspace.Win object = space.open("o:" + dir, "Объект: " + dir.getName(), 170, 210, null, null);
        object.body.removeAllViews();
        add(object.body, label("Имя: " + dir.getName(), TEXT, 13), -1, -2, 0);
        String sprite = Sprites.of(dir);
        if (sprite != null) {
            Bitmap b = Sprites.picture(new File(base(), "sprites/" + sprite));
            if (b != null) {
                ImageView image = new ImageView(this);
                android.graphics.drawable.BitmapDrawable drawable = new android.graphics.drawable.BitmapDrawable(getResources(), b);
                drawable.setFilterBitmap(false);
                image.setImageDrawable(drawable);
                add(object.body, image, -1, dp(64), 0);
            }
        }
        add(object.body, key("Спрайт: " + (sprite == null ? "нет" : sprite), KEY, () -> pickSprite(dir)), -1, -2, 0);
        add(object.body, key("События", KEY, () -> showObject(dir)), -1, -2, 0);
        Workspace.Win events = space.open("e:" + dir, "События", 180, 220, object, null);
        events.body.removeAllViews();
        LinearLayout rows = box(1, PANEL);
        String[] found = dir.list((d, n) -> n.endsWith(".gml"));
        if (found != null) {
            Arrays.sort(found);
            for (String n : found) {
                File f = new File(dir, n);
                String event = n.replace(".gml", "");
                String icon = event.startsWith("Create") ? "💡" : event.startsWith("Draw") ? "🖼" : event.startsWith("Alarm") ? "⏰" : event.startsWith("Key") ? "⌨" : event.startsWith("Mouse") ? "🖱" : event.startsWith("Collision") ? "💥" : "▶";
                LinearLayout row = box(0, PANEL);
                add(row, key(icon + "  " + title(event), f.equals(current) ? 0xff4a525c : PANEL, () -> openFile(f)), 0, -2, 1);
                add(row, key("✕", PANEL, () -> confirm("Удалить событие " + title(event) + " вместе с кодом?", () -> removeEvent(dir, f))), -2, -2, 0);
                rows.addView(row);
            }
        }
        add(rows, key("Добавить событие", KEY, () -> chooseEvent(dir)), -1, -2, 0);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(rows);
        events.body.addView(scroll);
        return events;
    }

    private void newAsset() {
        String[] types = {"▢  Объект", "▦  Рум", "📜  Скрипт", "◇  Спрайт", "▨  Шейдер", "✎  Примечание", "♪  Звук"};
        String[] names = {"obj_new", "rm_new", "scr_new", "spr_new", "shd_new", "note_new", "snd_new"};
        new AlertDialog.Builder(this).setTitle("Создать").setItems(types, (d, i) ->
                ask(types[i].substring(types[i].lastIndexOf(' ') + 1), names[i], n -> {
                    if (!save()) return;
                    try {
                        if (i == 0) addAsset(0, n);
                        else if (i == 2) addAsset(1, n);
                        else if (i == 4) addAsset(2, n);
                        else if (i == 3) addSprite(n, 64);
                        else if (i == 6) {
                            if (!n.matches("\\w+")) { say("Имя: латиница, цифры и _"); return; }
                            soundName = n;
                            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("audio/*").addCategory(Intent.CATEGORY_OPENABLE), SOUND);
                        } else addRoomOrNote(i == 1, n);
                    } catch (IOException e) { say("Ошибка: " + e.getMessage()); }
                })).show();
    }

    private void addRoomOrNote(boolean room, String n) throws IOException {
        String folder = room ? "rooms" : "notes";
        File yyp = GmFormat.findYyp(project), dir = new File(base(), folder + "/" + n);
        if (dir.exists()) throw new IOException("Уже существует: " + n);
        String registered = yyp == null ? null : GmFormat.register(text(yyp), folder, n);
        String owner = yyp == null ? project.getName() : yyp.getName().substring(0, yyp.getName().length() - 4);
        if (room) {
            create(new File(dir, n + ".yy"), GmFormat.room(owner).replace("\"Room1\"", "\"" + n + "\""));
            if (yyp != null) registered = GmFormat.order(registered, n);
        } else {
            create(new File(dir, n + ".txt"), "");
            create(new File(dir, n + ".yy"), GmFormat.note(n, owner));
        }
        if (yyp != null) put(yyp, registered);
        openAsset(folder + "/" + n);
    }

    private void showPage(String id) {
        page = id;
        stage.removeAllViews();
        if (id.isEmpty()) {
            stage.addView(space);
            for (Map.Entry<File, Workspace.Win> e : spriteWins.entrySet()) fillSprite(e.getValue(), e.getKey());
        }
        else if (id.startsWith("rooms/")) stage.addView(roomPage(id));
        else stage.addView(pages.get(id));
        drawPages();
    }

    private void drawPages() {
        pageBar.removeAllViews();
        List<String> ids = new ArrayList<>(pages.keySet());
        ids.add(0, "");
        for (String id : ids) {
            boolean active = id.equals(page);
            int color = active ? GREEN : KEY;
            LinearLayout tab = box(0, color);
            tab.addView(key(id.isEmpty() ? "Рабочее пространство" : id.substring(id.indexOf('/') + 1), color, () -> showPage(id)));
            if (!id.isEmpty()) tab.addView(key("✕", color, () -> {
                pages.remove(id);
                if (active) showPage(""); else drawPages();
            }));
            add(pageBar, tab, -2, -2, 0);
        }
    }

    private View roomPage(String id) {
        String name = id.substring(id.indexOf('/') + 1);
        File yy = new File(base(), id + "/" + name + ".yy");
        LinearLayout root = box(0, BG), side = box(1, PANEL), main = box(1, BG), tools = box(0, PANEL);
        try {
            String text = text(yy);
            List<Rooms.Inst> items = Rooms.parse(text);
            Map<String, Bitmap> images = new HashMap<>();
            Map<String, Point> origins = new HashMap<>();
            String[] objects = new File(base(), "objects").list();
            if (objects == null) objects = new String[0];
            Arrays.sort(objects);
            for (String object : objects) {
                String sprite = Sprites.of(new File(base(), "objects/" + object));
                if (sprite == null) continue;
                File dir = new File(base(), "sprites/" + sprite);
                Bitmap b = Sprites.picture(dir);
                File info = new File(dir, sprite + ".yy");
                if (b == null || !info.exists()) continue;
                images.put(object, b);
                origins.put(object, new Point(Sprites.get(text(info), "xorigin", 0), Sprites.get(text(info), "yorigin", 0)));
            }
            String[] chosen = {objects.length == 0 ? null : objects[0]};
            String[] list = objects;
            RoomView[] view = new RoomView[1];
            view[0] = new RoomView(this, Rooms.size(text, "Width", 1366), Rooms.size(text, "Height", 768), items, images, origins, new RoomView.Editor() {
                private void apply(String updated) throws IOException {
                    remember(yy);
                    put(yy, updated);
                    RoomView old = view[0];
                    showPage(id);
                    RoomView now = (RoomView) stage.findViewWithTag("room");
                    now.mode = old.mode;
                    now.zoom = old.zoom;
                    now.panX = old.panX;
                    now.panY = old.panY;
                    now.selected = old.selected < Rooms.parse(updated).size() ? old.selected : -1;
                    now.refresh();
                }
                public void add(int x, int y) {
                    if (chosen[0] == null) { say("Сначала создайте объект"); return; }
                    try { apply(Rooms.add(text(yy), name, activeLayer, chosen[0], x, y)); }
                    catch (IOException | RuntimeException e) { say("Ошибка: " + e.getMessage()); }
                }
                public void move(int k, int x, int y) {
                    try { apply(Rooms.move(text(yy), items.get(k), x, y)); }
                    catch (IOException | RuntimeException e) { say("Ошибка: " + e.getMessage()); }
                }
                public void set(int k, String[] keys, float[] values) {
                    try { apply(Rooms.set(text(yy), items.get(k), keys, values)); }
                    catch (IOException | RuntimeException e) { say("Ошибка: " + e.getMessage()); }
                }
                public void delete(int k) {
                    view[0].selected = -1;
                    try { apply(Rooms.remove(text(yy), items.get(k))); }
                    catch (IOException | RuntimeException e) { say("Ошибка: " + e.getMessage()); }
                }
            });
            view[0].setTag("room");
            LinearLayout props = box(1, PANEL);
            Runnable inspect = () -> {
                props.removeAllViews();
                int k = view[0].selected;
                if (k < 0 || k >= items.size()) return;
                Rooms.Inst i = items.get(k);
                add(props, label("Экземпляр: " + i.name, TEAL, 11), -1, -2, 0);
                String[] titles = {"X", "Y", "Масштаб X", "Масштаб Y", "Вращение"}, keys = {"x", "y", "scaleX", "scaleY", "rotation"};
                float[] values = {i.x, i.y, i.sx, i.sy, i.rotation}, steps = {1, 1, 0.25f, 0.25f, 15};
                for (int n = 0; n < keys.length; n++) {
                    String key = keys[n], title = titles[n];
                    float v = values[n], step = steps[n];
                    java.util.function.Consumer<Float> set = f -> view[0].editor.set(k, new String[]{key}, new float[]{f});
                    add(props, label(title, TEXT, 11), -1, -2, 0);
                    LinearLayout row = box(0, PANEL);
                    add(row, key("−", KEY, () -> set.accept(v - step)), 0, -2, 1);
                    add(row, key(String.valueOf(v), BG, () -> number(title, v, set)), 0, -2, 2);
                    add(row, key("+", KEY, () -> set.accept(v + step)), 0, -2, 1);
                    props.addView(row);
                }
            };
            view[0].selection = inspect;
            side.addView(props);
            add(side, label("Слои", TEAL, 12), -1, -2, 0);
            List<String> layers = Rooms.layers(text);
            if (!layers.contains(activeLayer)) activeLayer = layers.contains("Instances") ? "Instances" : layers.isEmpty() ? null : layers.get(0);
            view[0].cell = gridSize;
            view[0].grid = gridOn;
            for (String layer : layers) {
                boolean shown = Rooms.visible(text, layer);
                if (!shown) view[0].hidden.add(layer);
                LinearLayout row = box(0, PANEL);
                add(row, key(shown ? "◉" : "○", PANEL, () -> editRoom(id, yy, s -> Rooms.toggle(s, layer))), -2, -2, 0);
                add(row, key(layer, layer.equals(activeLayer) ? GREEN : PANEL, () -> { activeLayer = layer; showPage(id); }), 0, -2, 1);
                add(row, key("✕", PANEL, () -> confirm("Удалить слой " + layer + " и объекты на нём?", () -> editRoom(id, yy, s -> Rooms.removeLayer(s, layer)))), -2, -2, 0);
                side.addView(row);
            }
            add(side, key("\u2295 Create Layer", KEY, () -> layerDialog(layers, (newType, newName, newColour) -> {
                activeLayer = newName;
                if (newType.equals("Tile")) Tiles.file(yy.getParentFile(), newName).delete();
                editRoom(id, yy, s -> Rooms.addTyped(s, newType, newName, -100 * layers.size(), newColour));
            })), -1, -2, 0);
            if (activeLayer != null && Tiles.isTileLayer(text, activeLayer)) {
                String tileLayer = activeLayer;
                int tileRoomW = Rooms.size(text, "Width", 1366), tileRoomH = Rooms.size(text, "Height", 768);
                add(side, key("Рисовать тайлы", GREEN, () -> openTiles(Tiles.file(yy.getParentFile(), tileLayer), tileRoomW, tileRoomH)), -1, -2, 0);
            }
            TextView[] pick = new TextView[1];
            pick[0] = key("Ставить: " + (chosen[0] == null ? "нет объектов" : chosen[0]), KEY, () ->
                    new AlertDialog.Builder(this).setTitle("Объект").setItems(list, (d, i) -> {
                        chosen[0] = list[i];
                        pick[0].setText("Ставить: " + list[i]);
                        view[0].mode = RoomView.ADD;
                    }).show());
            add(side, pick[0], -1, -2, 0);
            for (int k = 0; k < items.size(); k++) {
                int index = k;
                add(side, key("▢ " + items.get(k).object, PANEL, () -> { view[0].selected = index; view[0].refresh(); }), -1, -2, 0);
            }
            add(tools, key("✋", KEY, () -> view[0].mode = RoomView.MOVE), 0, -2, 1);
            add(tools, key("✏", KEY, () -> view[0].mode = RoomView.ADD), 0, -2, 1);
            add(tools, key("🗑", KEY, () -> view[0].mode = RoomView.DELETE), 0, -2, 1);
            add(tools, key("Сетка", KEY, () -> { gridOn = view[0].grid = !view[0].grid; view[0].invalidate(); }), 0, -2, 1);
            add(tools, key("▦ " + gridSize, KEY, () -> number("Размер клетки", gridSize, f -> {
                gridSize = Math.max(4, Math.min(512, Math.round(f)));
                showPage(id);
            })), 0, -2, 1);
            add(tools, key("↶", KEY, () -> {
                ArrayDeque<String> past = roomHistory.get(yy);
                if (past == null || past.isEmpty()) { say("Отменять нечего"); return; }
                try { roomFuture.computeIfAbsent(yy, k -> new ArrayDeque<>()).push(text(yy)); put(yy, past.pop()); showPage(id); }
                catch (IOException e) { say("Ошибка: " + e.getMessage()); }
            }), 0, -2, 1);
            add(tools, key("\u21B7", KEY, () -> {
                ArrayDeque<String> next = roomFuture.get(yy);
                if (next == null || next.isEmpty()) { say("Повторять нечего"); return; }
                try { roomHistory.computeIfAbsent(yy, k -> new ArrayDeque<>()).push(text(yy)); put(yy, next.pop()); showPage(id); }
                catch (IOException e) { say("Ошибка: " + e.getMessage()); }
            }), 0, -2, 1);
            add(tools, key("−", KEY, () -> view[0].zoom(0.8f)), 0, -2, 1);
            add(tools, key("+", KEY, () -> view[0].zoom(1.25f)), 0, -2, 1);
            main.addView(tools);
            add(main, view[0], -1, 0, 1);
        } catch (IOException e) { say("Ошибка: " + e.getMessage()); }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(side);
        add(root, scroll, dp(150), -1, 0);
        add(root, main, 0, -1, 1);
        return root;
    }

    private void editRoom(String id, File yy, java.util.function.UnaryOperator<String> change) {
        try {
            String updated = change.apply(text(yy));
            remember(yy);
            put(yy, updated);
            showPage(id);
        } catch (IOException | RuntimeException e) { say("Ошибка: " + e.getMessage()); }
    }

    private void remember(File yy) throws IOException {
        ArrayDeque<String> past = roomHistory.computeIfAbsent(yy, k -> new ArrayDeque<>());
        past.push(text(yy));
        roomFuture.remove(yy);
        if (past.size() > 30) past.removeLast();
    }

    private void deleteAsset(String id) {
        try {
            if (!save()) return;
            String name = id.substring(id.lastIndexOf('/') + 1), quoted = java.util.regex.Pattern.quote(name);
            File dir = new File(base(), id), yyp = GmFormat.findYyp(project);
            if (yyp != null) put(yyp, text(yyp).replaceAll("\\{\\s*\"(id|roomId)\"\\s*:\\s*\\{[^{}]*\"" + id + "/[^{}]*\\}\\s*,?\\s*\\}\\s*,?", ""));
            if (id.startsWith("objects/")) {
                File[] rooms = new File(base(), "rooms").listFiles(File::isDirectory);
                if (rooms != null) for (File r : rooms) {
                    File yy = new File(r, r.getName() + ".yy");
                    if (!yy.exists()) continue;
                    String s = text(yy);
                    for (boolean found = true; found; ) {
                        found = false;
                        for (Rooms.Inst i : Rooms.parse(s)) if (i.object.equals(name)) { s = Rooms.remove(s, i); found = true; break; }
                    }
                    put(yy, s);
                }
            }
            if (id.startsWith("sprites/")) {
                File[] objects = new File(base(), "objects").listFiles(File::isDirectory);
                if (objects != null) for (File o : objects) {
                    File yy = new File(o, o.getName() + ".yy");
                    if (yy.exists() && name.equals(Sprites.of(o))) put(yy, Sprites.assign(text(yy), null));
                }
            }
            docs.keySet().removeIf(f -> f.getParentFile().equals(dir));
            roomHistory.clear();
            Project.delete(dir);
            selected = null;
            current = null;
            openProject(project);
        } catch (IOException e) { say("Ошибка: " + e.getMessage()); }
    }

    private void confirm(String question, Runnable yes) {
        new AlertDialog.Builder(this).setMessage(question).setPositiveButton("Удалить", (d, w) -> yes.run()).setNegativeButton("Отмена", null).show();
    }

    private void removeEvent(File dir, File f) {
        try {
            if (!save()) return;
            File yy = new File(dir, dir.getName() + ".yy");
            if (yy.exists()) put(yy, GmFormat.removeEvent(text(yy), f.getName().replace(".gml", "")));
            if (!f.delete()) throw new IOException("Файл не удалён");
            docs.remove(f);
            if (f.equals(current)) current = null;
            space.close("c:" + dir);
            showObject(dir);
        } catch (IOException e) { say("Ошибка: " + e.getMessage()); }
    }

    private void addSprite(String n, int size) {
        try {
            File yyp = GmFormat.findYyp(project), dir = new File(base(), "sprites/" + n);
            if (dir.exists()) throw new IOException("Уже существует: " + n);
            String registered = yyp == null ? null : GmFormat.register(text(yyp), "sprites", n);
            String owner = yyp == null ? project.getName() : yyp.getName().substring(0, yyp.getName().length() - 4);
            Sprites.create(dir, n, owner, size);
            if (yyp != null) put(yyp, registered);
            expanded.add("sprites");
            openAsset("sprites/" + n);
        } catch (IOException e) { say("Ошибка: " + e.getMessage()); }
    }

    private void pickSprite(File object) {
        String[] found = new File(base(), "sprites").list();
        List<String> names = new ArrayList<>();
        names.add("Нет спрайта");
        if (found != null) { Arrays.sort(found); names.addAll(Arrays.asList(found)); }
        new AlertDialog.Builder(this).setTitle("Спрайт объекта").setItems(names.toArray(new String[0]), (d, i) -> {
            File yy = new File(object, object.getName() + ".yy");
            try {
                if (!save()) return;
                if (!yy.exists()) throw new IOException("У объекта нет файла .yy");
                put(yy, Sprites.assign(text(yy), i == 0 ? null : names.get(i)));
                showObject(object);
                drawAssets();
            } catch (IOException e) { say("Ошибка: " + e.getMessage()); }
        }).show();
    }

    private void number(String title, float value, java.util.function.Consumer<Float> done) {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        e.setText(String.valueOf(value));
        new AlertDialog.Builder(this).setTitle(title).setView(e).setPositiveButton("OK", (d, w) -> {
            try { done.accept(Float.parseFloat(e.getText().toString().replace(',', '.'))); }
            catch (NumberFormatException x) { say("Нужно число"); }
        }).setNegativeButton("Отмена", null).show();
    }

    private void showSprite(File dir) {
        if (!new File(dir, dir.getName() + ".yy").exists() || Sprites.picture(dir) == null) { say("В спрайте нет PNG или .yy"); return; }
        if (!page.isEmpty()) showPage("");
        Workspace.Win w = space.open("s:" + dir, "Спрайт: " + dir.getName(), 500, 300, null, () -> spriteWins.remove(dir));
        spriteWins.put(dir, w);
        fillSprite(w, dir);
        space.focus(w);
    }

    private void fillSprite(Workspace.Win w, File dir) {
        w.body.removeAllViews();
        try {
            File yy = new File(dir, dir.getName() + ".yy");
            String info = text(yy);
            List<Bitmap> frames = new ArrayList<>();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\$GMSpriteFrame\"\\s*:\\s*\"[^\"]*\"\\s*,\\s*\"%Name\"\\s*:\\s*\"([^\"]+)\"").matcher(info);
            while (m.find()) {
                Bitmap b = BitmapFactory.decodeFile(new File(dir, m.group(1) + ".png").getPath());
                if (b != null) frames.add(b);
            }
            if (frames.isEmpty()) frames.add(Sprites.picture(dir));
            int width = frames.get(0).getWidth(), height = frames.get(0).getHeight();
            int[] at = {0};
            int[] origin = {Sprites.get(info, "xorigin", 0), Sprites.get(info, "yorigin", 0)};
            float[] zoom = {1};
            float fps = Float.parseFloat(Rooms.find(info, "\"playbackSpeed\"\\s*:\\s*([\\d.]+)", "30"));
            boolean[] playing = {false};
            View preview = new View(this) {
                final Paint p = new Paint();
                @Override protected void onDraw(Canvas c) {
                    float s = Math.min(getWidth() / (float) width, getHeight() / (float) height) * 0.8f * zoom[0];
                    float x = (getWidth() - width * s) / 2, y = (getHeight() - height * s) / 2;
                    c.clipRect(0, 0, getWidth(), getHeight());
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0xff363636);
                    c.drawRect(x, y, x + width * s, y + height * s, p);
                    p.setFilterBitmap(false);
                    p.setColor(Color.BLACK);
                    c.drawBitmap(frames.get(at[0]), null, new RectF(x, y, x + width * s, y + height * s), p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setColor(0xffaaaacc);
                    float ox = x + origin[0] * s, oy = y + origin[1] * s;
                    c.drawCircle(ox, oy, dp(4), p);
                    c.drawLine(ox - dp(7), oy, ox + dp(7), oy, p);
                    c.drawLine(ox, oy - dp(7), ox, oy + dp(7), p);
                }
            };
            LinearLayout split = box(0, 0xff262626), left = box(1, PANEL), right = box(1, BG);
            add(left, label("Имя:", TEXT, 11), -1, -2, 0);
            add(left, label(dir.getName(), TEXT, 12), -1, -2, 0);
            add(left, label("Изображение:  Ш: " + width + "  В: " + height + " px", TEXT, 11), -1, -2, 0);
            add(left, key("Изменить размер", KEY, () -> resizeDialog(dir)), -1, -2, 0);
            add(left, key("Редактировать", KEY, () -> { editFrame = at[0]; editSprite(dir, PixelView.PEN); }), -1, -2, 0);
            add(left, key("+ Кадр", KEY, () -> {
                try { Sprites.addFrame(dir); fillSprite(w, dir); }
                catch (IOException | RuntimeException e) { say("Ошибка: " + e.getMessage()); }
            }), -1, -2, 0);
            add(left, key("Импортировать", KEY, () -> {
                if (Sprites.frames(dir).length != 1) { say("Импорт пока только для спрайта с одним кадром"); return; }
                pngTarget = dir;
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/png").addCategory(Intent.CATEGORY_OPENABLE), PNG);
            }), -1, -2, 0);
            section(left, "Настройки текстуры", "Группа: " + Rooms.find(info, "\"textureGroupId\"\\s*:\\s*\\{\\s*\"name\"\\s*:\\s*\"([^\"]*)\"", "Default"));
            section(left, "Маска столкновения", "Лево " + Sprites.get(info, "bbox_left", 0) + ", верх " + Sprites.get(info, "bbox_top", 0)
                    + ", право " + Sprites.get(info, "bbox_right", 0) + ", низ " + Sprites.get(info, "bbox_bottom", 0));
            add(left, key("Изменить маску", KEY, () -> { editFrame = at[0]; editSprite(dir, PixelView.MASK); }), -1, -2, 0);
            section(left, "Nine Slice", "Пока не поддерживается");

            LinearLayout top = box(0, PANEL), bottom = box(0, PANEL), strip = box(0, BG);
            add(top, key("Fps " + fps, KEY, () -> number("Кадров в секунду", fps, f -> {
                try {
                    put(yy, text(yy).replaceFirst("(\"playbackSpeed\"\\s*:\\s*)[\\d.]+", "$1" + Math.max(1, f)));
                    fillSprite(w, dir);
                } catch (IOException e) { say("Ошибка: " + e.getMessage()); }
            })), 0, -2, 1);
            String[] places = {"Вверху слева", "Вверху по центру", "Вверху справа", "Посередине слева", "Посередине по центру", "Посередине справа", "Внизу слева", "Внизу по центру", "Внизу справа"};
            add(top, key("Источник " + origin[0] + " × " + origin[1] + " ▾", KEY, () -> new AlertDialog.Builder(this).setTitle("Источник").setItems(places, (d, k) -> {
                try {
                    String s = Sprites.set(text(yy), "xorigin", width * (k % 3) / 2);
                    s = Sprites.set(s, "yorigin", height * (k / 3) / 2);
                    put(yy, Sprites.set(s, "origin", k));
                    fillSprite(w, dir);
                } catch (IOException e) { say("Ошибка: " + e.getMessage()); }
            }).show()), 0, -2, 2);
            add(top, key("−", KEY, () -> { zoom[0] *= 0.8f; preview.invalidate(); }), -2, -2, 0);
            add(top, key("+", KEY, () -> { zoom[0] *= 1.25f; preview.invalidate(); }), -2, -2, 0);

            TextView count = label("", TEXT, 11);
            Runnable shown = () -> { count.setText("Кадр: " + (at[0] + 1) + " / " + frames.size()); preview.invalidate(); };
            java.util.function.IntConsumer step = d -> { at[0] = (at[0] + d + frames.size()) % frames.size(); shown.run(); };
            Runnable[] tick = new Runnable[1];
            tick[0] = () -> {
                if (!playing[0] || !preview.isAttachedToWindow()) return;
                step.accept(1);
                preview.postDelayed(tick[0], (long) (1000 / Math.max(1, fps)));
            };
            add(bottom, count, 0, -2, 1);
            add(bottom, key("⏮", KEY, () -> step.accept(-1)), -2, -2, 0);
            add(bottom, key("▶ / ⏸", KEY, () -> {
                playing[0] = !playing[0];
                preview.removeCallbacks(tick[0]);
                preview.post(tick[0]);
            }), -2, -2, 0);
            add(bottom, key("⏭", KEY, () -> step.accept(1)), -2, -2, 0);
            for (int k = 0; k < frames.size(); k++) {
                int index = k;
                android.graphics.drawable.BitmapDrawable d = new android.graphics.drawable.BitmapDrawable(getResources(), frames.get(k));
                d.setFilterBitmap(false);
                ImageView thumb = new ImageView(this);
                thumb.setImageDrawable(d);
                thumb.setBackgroundColor(0xff333333);
                thumb.setOnClickListener(v -> { at[0] = index; shown.run(); });
                add(strip, thumb, dp(42), dp(42), 0);
            }
            HorizontalScrollView timeline = new HorizontalScrollView(this);
            timeline.addView(strip);
            right.addView(top);
            add(right, preview, -1, 0, 1);
            right.addView(bottom);
            right.addView(timeline);
            shown.run();
            ScrollView scroll = new ScrollView(this);
            scroll.addView(left);
            split.addView(scroll, dp(150), -1);
            add(split, right, 0, -1, 1);
            w.body.addView(split, -1, -1);
        } catch (IOException e) { say("Ошибка: " + e.getMessage()); }
    }

    private void section(LinearLayout parent, String title, String details) {
        TextView body = label(details, TEXT, 11);
        body.setVisibility(View.GONE);
        add(parent, key("▸ " + title, KEY, () -> body.setVisibility(body.getVisibility() == View.GONE ? View.VISIBLE : View.GONE)), -1, -2, 0);
        add(parent, body, -1, -2, 0);
    }

    private void importPng(Uri uri) {
        File dir = pngTarget;
        if (dir == null || project == null) return;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            Bitmap b = BitmapFactory.decodeStream(in);
            if (b == null) { say("Не удалось открыть картинку"); return; }
            float k = Math.min(1f, 256f / Math.max(b.getWidth(), b.getHeight()));
            if (k < 1) b = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
            List<File> order = Sprites.ordered(dir);
            if (order.size() == 1) replaceImage(dir, b);
            else { // несколько кадров: картинка подгоняется под размер спрайта и заменяет выбранный
                File frame = order.get(Math.min(editFrame, order.size() - 1));
                Bitmap old = Sprites.picture(dir);
                Bitmap fit = Bitmap.createScaledBitmap(b, old.getWidth(), old.getHeight(), true);
                File[] layers = Sprites.frames(new File(dir, "layers/" + frame.getName().replace(".png", "")));
                if (layers.length != 1) { say("Импорт только для одного слоя"); return; }
                Sprites.png(fit, frame);
                Sprites.png(fit, layers[0]);
                drawAssets();
            }
            if (page.equals("sprites/" + dir.getName())) editSprite(dir, PixelView.PEN);
        } catch (IOException e) { say("Ошибка: " + e.getMessage()); }
    }

    private void play(File dir) {
        float fps = 30;
        try { fps = Float.parseFloat(Rooms.find(text(new File(dir, dir.getName() + ".yy")), "\"playbackSpeed\"\\s*:\\s*([\\d.]+)", "30")); }
        catch (IOException ignored) { }
        android.graphics.drawable.AnimationDrawable film = new android.graphics.drawable.AnimationDrawable();
        for (File f : Sprites.ordered(dir)) {
            android.graphics.drawable.BitmapDrawable frame = new android.graphics.drawable.BitmapDrawable(getResources(), BitmapFactory.decodeFile(f.getPath()));
            frame.setFilterBitmap(false);
            film.addFrame(frame, Math.max(16, Math.round(1000 / Math.max(1, fps))));
        }
        ImageView view = new ImageView(this);
        view.setMinimumHeight(dp(220));
        view.setImageDrawable(film);
        new AlertDialog.Builder(this).setTitle("Анимация").setView(view).setPositiveButton("Закрыть", null).show();
        view.post(film::start);
    }

    /** Масштабировать изображение или изменить холст, сразу во всех кадрах. */
    private void resizeDialog(File dir) {
        Bitmap old = Sprites.picture(dir);
        int ow = old.getWidth(), oh = old.getHeight();
        LinearLayout form = box(1, PANEL);
        form.setPadding(dp(12), dp(4), dp(12), dp(4));
        form.addView(label("Текущий: " + ow + " x " + oh, TEXT, 13));
        RadioGroup mode = new RadioGroup(this);
        String[] modes = {"Масштабировать изображение", "Изменить размер холста"};
        for (int k = 0; k < 2; k++) { RadioButton r = new RadioButton(this); r.setId(k + 1); r.setText(modes[k]); mode.addView(r); }
        mode.check(1);
        form.addView(mode);
        EditText width = new EditText(this), height = new EditText(this);
        LinearLayout sizes = box(0, PANEL);
        for (EditText e : new EditText[]{width, height}) {
            e.setInputType(InputType.TYPE_CLASS_NUMBER);
            e.setText(String.valueOf(e == width ? ow : oh));
            sizes.addView(label(e == width ? "Ширина" : "Высота", TEXT, 12));
            sizes.addView(e, new LinearLayout.LayoutParams(0, -2, 1));
        }
        form.addView(sizes);
        CheckBox ratio = new CheckBox(this), smooth = new CheckBox(this);
        ratio.setText("Сохранить соотношение сторон");
        smooth.setText("Сглаживание (интерполяция)");
        ratio.setChecked(true);
        form.addView(ratio);
        form.addView(smooth);
        form.addView(label("Привязка холста", TEXT, 12));
        int[] anchor = {4};
        TextView[] cells = new TextView[9];
        String[] arrows = {"\u2196", "\u2191", "\u2197", "\u2190", "\u25CF", "\u2192", "\u2199", "\u2193", "\u2198"};
        LinearLayout line = null;
        for (int k = 0; k < 9; k++) {
            if (k % 3 == 0) { line = box(0, PANEL); form.addView(line); }
            int at = k;
            cells[k] = key(arrows[k], k == 4 ? GREEN : KEY, () -> {
                cells[anchor[0]].setBackgroundColor(KEY);
                cells[at].setBackgroundColor(GREEN);
                anchor[0] = at;
            });
            cells[k].setGravity(Gravity.CENTER);
            add(line, cells[k], dp(40), dp(36), 0);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        new AlertDialog.Builder(this).setTitle("Изменить размер: " + dir.getName()).setView(scroll)
                .setPositiveButton("Применить", (d, w) -> {
                    try {
                        int nw = Integer.parseInt(width.getText().toString()), nh = Integer.parseInt(height.getText().toString());
                        if (ratio.isChecked()) { // меняли одну сторону: вторая считается сама
                            if (nw != ow) nh = Math.round(nw * oh / (float) ow);
                            else nw = Math.round(nh * ow / (float) oh);
                        }
                        if (nw < 1 || nh < 1 || nw > 256 || nh > 256) { say("Размер от 1 до 256"); return; }
                        boolean scale = mode.getCheckedRadioButtonId() == 1;
                        List<File> all = new ArrayList<>();
                        for (File frame : Sprites.frames(dir)) {
                            all.add(frame);
                            Collections.addAll(all, Sprites.frames(new File(dir, "layers/" + frame.getName().replace(".png", ""))));
                        }
                        for (File f : all) {
                            Bitmap src = BitmapFactory.decodeFile(f.getPath());
                            Bitmap out = Bitmap.createBitmap(nw, nh, Bitmap.Config.ARGB_8888);
                            if (scale) out = Bitmap.createScaledBitmap(src, nw, nh, smooth.isChecked());
                            else new Canvas(out).drawBitmap(src, (nw - ow) * (anchor[0] % 3) / 2, (nh - oh) * (anchor[0] / 3) / 2, null);
                            Sprites.png(out, f);
                        }
                        File yy = new File(dir, dir.getName() + ".yy");
                        String s = text(yy);
                        String[] keys = {"width", "height", "bbox_left", "bbox_top", "bbox_right", "bbox_bottom"};
                        int[] values = {nw, nh, 0, 0, nw - 1, nh - 1};
                        for (int k = 0; k < keys.length; k++) s = Sprites.set(s, keys[k], values[k]);
                        put(yy, s);
                        drawAssets();
                        if (page.equals("sprites/" + dir.getName())) editSprite(dir, PixelView.PEN);
                        else if (spriteWins.containsKey(dir)) fillSprite(spriteWins.get(dir), dir);
                    } catch (IOException | NumberFormatException e) { say("Ошибка: " + e.getMessage()); }
                }).setNegativeButton("Отменить", null).show();
    }

    private void replaceImage(File dir, Bitmap b) {
        try {
            File[] frames = Sprites.frames(dir);
            File[] layers = Sprites.frames(new File(dir, "layers/" + frames[0].getName().replace(".png", "")));
            if (frames.length != 1 || layers.length != 1) { say("Импорт только для одного кадра и слоя"); return; }
            Sprites.png(b, frames[0]);
            Sprites.png(b, layers[0]);
            File yy = new File(dir, dir.getName() + ".yy");
            String s = text(yy);
            String[] keys = {"width", "height", "bbox_left", "bbox_top", "bbox_right", "bbox_bottom"};
            int[] values = {b.getWidth(), b.getHeight(), 0, 0, b.getWidth() - 1, b.getHeight() - 1};
            for (int k = 0; k < keys.length; k++) s = Sprites.set(s, keys[k], values[k]);
            put(yy, s);
            drawAssets();
            if (spriteWins.containsKey(dir)) fillSprite(spriteWins.get(dir), dir);
        } catch (IOException e) { say("Ошибка: " + e.getMessage()); }
    }

    private void editSprite(File dir, int startTool) {
        File yy = new File(dir, dir.getName() + ".yy");
        Bitmap image = Sprites.picture(dir);
        if (image == null || !yy.exists()) { say("В спрайте нет PNG или .yy"); return; }
        if (image.getWidth() > 256 || image.getHeight() > 256) { say("Редактор поддерживает до 256x256"); return; }
        try {
            String info = text(yy);
            List<File> order = Sprites.ordered(dir);
            File[] frames = {order.get(Math.min(editFrame, order.size() - 1))};
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inMutable = true;
            options.inScaled = false;
            Bitmap shown = BitmapFactory.decodeFile(frames[0].getPath(), options);
            String frame = frames[0].getName().replace(".png", "");
            File[] layers = Sprites.frames(new File(dir, "layers/" + frame));
            boolean editable = layers.length == 1;
            Rect mask = new Rect(Sprites.get(info, "bbox_left", 0), Sprites.get(info, "bbox_top", 0),
                    Sprites.get(info, "bbox_right", image.getWidth() - 1) + 1, Sprites.get(info, "bbox_bottom", image.getHeight() - 1) + 1);
            String id = "sprites/" + dir.getName();
            LinearLayout body = box(1, BG);
            PixelView[] view = new PixelView[1];
            view[0] = new PixelView(this, shown, mask, editable, () -> {
                try {
                    Sprites.png(view[0].image, frames[0]);
                    Sprites.png(view[0].image, layers[0]);
                    String s = text(yy);
                    s = Sprites.set(s, "bboxMode", 2);
                    s = Sprites.set(s, "bbox_left", mask.left);
                    s = Sprites.set(s, "bbox_top", mask.top);
                    s = Sprites.set(s, "bbox_right", mask.right - 1);
                    s = Sprites.set(s, "bbox_bottom", mask.bottom - 1);
                    put(yy, s);
                    drawAssets();
                } catch (IOException e) { say("Не сохранено: " + e.getMessage()); }
            });
            PixelView pv = view[0];
            LinearLayout side = box(1, PANEL), row = null;
            side.addView(label("Кисти", TEXT, 13));
            row = box(0, PANEL);
            for (int k = 0; k < 8; k++) {
                int size = k % 4 + 1;
                boolean circle = k >= 4;
                add(row, key((circle ? "\u25CF" : "\u25A0") + size, KEY, () -> { pv.brush = circle && size > 1 ? size + 2 : size; pv.round = circle; }), 0, -2, 1);
                if (k % 4 == 3) { side.addView(row); row = box(0, PANEL); }
            }
            side.addView(label("Цвета", TEXT, 13));
            TextView current = label("Текущий цвет", Color.BLACK, 12);
            current.setBackgroundColor(Color.WHITE);
            pv.color = Color.WHITE;
            java.util.function.IntConsumer choose = v -> {
                pv.color = v;
                current.setBackgroundColor(v);
                current.setTextColor(Color.green(v) > 128 ? Color.BLACK : Color.WHITE);
            };
            pv.picked = choose;
            int[] palette = {Color.BLACK, 0xff555555, 0xffaaaaaa, Color.WHITE, Color.RED, 0xffff9800, Color.YELLOW, Color.GREEN,
                    0xff1e7f34, Color.CYAN, Color.BLUE, 0xff2e3192, Color.MAGENTA, 0xff9c27b0, 0xff795548, 0xffffcc99};
            for (int k = 0; k < palette.length; k++) {
                int value = palette[k];
                add(row, key("", value, () -> choose.accept(value)), 0, dp(30), 1);
                if (k % 8 == 7) { side.addView(row); row = box(0, PANEL); }
            }
            side.addView(current);
            side.addView(label("Панель инструментов", TEXT, 13));
            String[] names = {"\u270F", "Ластик", "Заливка", "Маска", "Линия", "\u25AD", "\u25EF", "Пипетка"};
            for (int k = 0; k < names.length; k++) {
                int tool = k;
                add(row, key(names[k], KEY, () -> pv.tool = tool), 0, -2, 1);
                if (k % 4 == 3) { side.addView(row); row = box(0, PANEL); }
            }
            add(row, key("\u21B6", KEY, pv::undo), 0, -2, 1);
            add(row, key("\u27F3", KEY, () -> pv.transform(1, 1, 90)), 0, -2, 1);
            add(row, key("\u2194", KEY, () -> pv.transform(-1, 1, 0)), 0, -2, 1);
            add(row, key("\u2195", KEY, () -> pv.transform(1, -1, 0)), 0, -2, 1);
            side.addView(row);
            row = box(0, PANEL);
            add(row, key("Выделить", KEY, () -> pv.tool = PixelView.SELECT), 0, -2, 1);
            add(row, key("Палочка", KEY, () -> pv.tool = PixelView.WAND), 0, -2, 1);
            add(row, key("Стереть выд.", KEY, pv::clearSelected), 0, -2, 1);
            add(row, key("T", KEY, () -> {
                EditText input = new EditText(this);
                input.setSingleLine();
                input.setText(pv.text);
                new AlertDialog.Builder(this).setTitle("Текст, затем коснитесь холста").setView(input)
                        .setPositiveButton("OK", (d, w) -> { pv.text = input.getText().toString(); pv.tool = PixelView.TEXT; }).show();
            }), 0, -2, 1);
            side.addView(row);
            add(side, key("\u25B6 Проиграть", KEY, () -> play(dir)), -1, -2, 0);
            add(side, key("Вставить картинку", GREEN, () -> {
                pngTarget = dir;
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), PNG);
            }), -1, -2, 0);
            add(side, key("Изменить размер", KEY, () -> resizeDialog(dir)), -1, -2, 0);
            add(side, key("Origin по центру", KEY, () -> {
                try {
                    String s = Sprites.set(text(yy), "xorigin", image.getWidth() / 2);
                    s = Sprites.set(s, "yorigin", image.getHeight() / 2);
                    put(yy, Sprites.set(s, "origin", 4));
                } catch (IOException e) { say("Ошибка: " + e.getMessage()); }
            }), -1, -2, 0);

            LinearLayout strip = box(0, BG);
            add(strip, key("  \u2295  ", KEY, () -> {
                try { Sprites.addFrame(dir); editFrame = order.size(); editSprite(dir, pv.tool); }
                catch (IOException | RuntimeException e) { say("Ошибка: " + e.getMessage()); }
            }), dp(48), dp(48), 0);
            for (int k = 0; k < order.size(); k++) {
                int index = k;
                ImageView thumb = new ImageView(this);
                thumb.setImageBitmap(BitmapFactory.decodeFile(order.get(k).getPath()));
                thumb.setBackgroundColor(order.get(k).equals(frames[0]) ? GREEN : KEY);
                thumb.setPadding(dp(4), dp(4), dp(4), dp(4));
                thumb.setOnClickListener(v -> { editFrame = index; editSprite(dir, pv.tool); });
                add(strip, thumb, dp(48), dp(48), 0);
            }
            HorizontalScrollView frameScroll = new HorizontalScrollView(this);
            frameScroll.addView(strip);
            ScrollView sideScroll = new ScrollView(this);
            sideScroll.addView(side);
            LinearLayout left = box(1, BG), main = box(0, BG);
            add(left, pv, -1, 0, 1);
            left.addView(label("Размер: " + image.getWidth() + " x " + image.getHeight() + "     Кадр "
                    + (order.indexOf(frames[0]) + 1) + "/" + order.size(), TEXT, 12));
            add(main, left, 0, -1, 1.3f);
            add(main, sideScroll, 0, -1, 1);
            body.addView(frameScroll);
            add(body, main, -1, 0, 1);
            view[0].tool = startTool;
            if (!editable) say("Несколько слоёв: только просмотр");
            pages.put(id, body);
            showPage(id);
        } catch (IOException e) { say("Ошибка: " + e.getMessage()); }
    }

    private void drawInspector() {
        inspector.removeAllViews();
        add(inspector, label("Инспектор", TEAL, 13), -1, -2, 0);
        if (selected == null) { add(inspector, label("Ничего не выбрано", TEXT, 12), -1, -2, 0); return; }
        String id = selected, name = id.substring(id.lastIndexOf('/') + 1);
        add(inspector, label("Инспектор: " + name, TEXT, 13), -1, -2, 0);
        add(inspector, label(id.startsWith("objects/") ? "Объект" : "Ресурс", TEXT, 12), -1, -2, 0);
        add(inspector, label(name, TEXT, 14), -1, -2, 0);
        add(inspector, key("Открыть редактор", KEY, () -> openAsset(id)), -1, -2, 0);
        if (id.matches("(objects|sprites|scripts|rooms|sounds)/\\w+"))
            add(inspector, key("Удалить ресурс", KEY, () -> confirm("Удалить " + name + " навсегда?", () -> deleteAsset(id))), -1, -2, 0);
    }

    private static final String[] KEY_CODES = {"37", "38", "39", "40", "32"};
    private static final String[] KEY_NAMES = {"←", "↑", "→", "↓", "Space"};
    private static final String[][] MOUSE = {{"0", "Left Down"}, {"4", "Left Pressed"}, {"7", "Left Released"}, {"50", "Global Down"}, {"53", "Global Pressed"}, {"56", "Global Released"}};

    private String title(String file) {
        for (String[] e : EVENTS) if (e[1].equals(file)) return e[0];
        String kind = file.substring(0, Math.max(0, file.indexOf('_'))), rest = file.substring(file.indexOf('_') + 1);
        int k = Arrays.asList(KEY_CODES).indexOf(rest);
        if (kind.startsWith("Key")) return kind + " " + (k < 0 ? rest : KEY_NAMES[k]);
        if (kind.equals("Mouse")) for (String[] e : MOUSE) if (e[0].equals(rest)) return "Mouse " + e[1];
        return file.replace("Alarm_", "Тревога ").replace("Collision_", "Столкновение ");
    }

    private void chooseEvent(File dir) {
        String[] groups = {"Основные", "Alarm", "Keyboard", "Mouse", "Collision"};
        new AlertDialog.Builder(this).setTitle("Событие").setItems(groups, (d, g) -> {
            List<String> files = new ArrayList<>();
            if (g == 0) for (String[] e : EVENTS) files.add(e[1]);
            if (g == 1) for (int k = 0; k < 12; k++) files.add("Alarm_" + k);
            if (g == 2) for (String kind : new String[]{"Keyboard", "KeyPress", "KeyRelease"}) for (String k : KEY_CODES) files.add(kind + "_" + k);
            if (g == 3) for (String[] e : MOUSE) files.add("Mouse_" + e[0]);
            if (g == 4) {
                String[] all = dir.getParentFile().list();
                if (all != null) for (String n : all) files.add("Collision_" + n);
            }
            files.removeIf(n -> new File(dir, n + ".gml").exists());
            if (files.isEmpty()) { say("Все события этой группы уже есть"); return; }
            String[] names = new String[files.size()];
            for (int k = 0; k < names.length; k++) names[k] = title(files.get(k));
            new AlertDialog.Builder(this).setTitle(groups[g]).setItems(names, (x, i) -> addEvent(dir, files.get(i))).show();
        }).show();
    }

    private void addEvent(File dir, String event) {
        try {
            if (!save()) return;
            File f = new File(dir, event + ".gml"), yy = new File(dir, dir.getName() + ".yy");
            String updated = yy.exists() ? GmFormat.addEvent(text(yy), event) : null;
            create(f, "");
            if (updated != null) put(yy, updated);
            drawAssets();
            openFile(f);
        } catch (IOException e) { say("Ошибка: " + e.getMessage()); }
    }

    /** Одно окно кода на ассет, файлы внутри него открываются вкладками. */
    private void openFile(File f) {
        try {
            File dir = f.getParentFile();
            boolean object = dir.getParentFile().getName().equals("objects");
            current = f;
            if (!page.isEmpty()) showPage("");
            Workspace.Win from = object && f.getName().endsWith(".gml") ? showObject(dir) : null;
            if (!docs.containsKey(f)) {
                Doc doc = load(f, dir);
                if (doc == null) return;
                docs.put(f, doc);
            }
            Workspace.Win w = space.open("c:" + dir, object ? dir.getName() + ": События" : dir.getName(), 380, 260, from, () -> {
                for (File file : new ArrayList<>(docs.keySet()))
                    if (file.getParentFile().equals(dir)) { write(file, docs.get(file)); docs.remove(file); }
            });
            w.body.removeAllViews();
            LinearLayout bar = box(0, 0xff1f1f1f);
            for (File file : docs.keySet()) {
                if (!file.getParentFile().equals(dir)) continue;
                boolean active = file.equals(f);
                String name = object ? title(file.getName().replace(".gml", "")) : file.getName();
                LinearLayout tab = box(0, active ? 0xff353b41 : PANEL);
                tab.addView(key(name, active ? 0xff353b41 : PANEL, () -> openFile(file)));
                tab.addView(key("✕", active ? 0xff353b41 : PANEL, () -> closeTab(file)));
                add(bar, tab, -2, -2, 0);
            }
            HorizontalScrollView scroll = new HorizontalScrollView(this);
            scroll.addView(bar);
            w.body.addView(scroll, -1, -2);
            View view = docs.get(f).view;
            w.body.addView(view, -1, -1);
            space.focus(from == null ? w : from);
        } catch (IOException e) { say("Ошибка: " + e.getMessage()); }
    }

    private void closeTab(File file) {
        if (!write(file, docs.get(file))) return;
        docs.remove(file);
        File dir = file.getParentFile();
        for (File other : docs.keySet()) if (other.getParentFile().equals(dir)) { openFile(other); return; }
        space.close("c:" + dir);
    }

    private Doc load(File f, File dir) throws IOException {
        if (f.length() > 500_000) { say("Файл слишком большой для редактора"); return null; }
        byte[] data = Project.read(f);
        Doc doc = new Doc();
        if (f.getName().toLowerCase(Locale.ROOT).matches(".*\\.(png|jpg|jpeg|gif)")) {
            ImageView image = new ImageView(this);
            image.setImageBitmap(BitmapFactory.decodeByteArray(data, 0, data.length));
            doc.view = image;
            return doc;
        }
        String text = new String(data, StandardCharsets.UTF_8);
        if (text.indexOf('\0') >= 0 || !Arrays.equals(data, text.getBytes(StandardCharsets.UTF_8))) {
            say(f.getName() + ": двоичный файл, не изменяется");
            return null;
        }
        EditText e = new EditText(this) {
            private final Paint gutter = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c) {
                super.onDraw(c);
                int x = getScrollX(), y = getScrollY();
                gutter.setColor(0xff2b333b);
                c.drawRect(x, y, x + dp(34), y + getHeight(), gutter);
                gutter.setColor(0xff4aa3df);
                gutter.setTextSize(dp(11));
                for (int i = 0; i < getLineCount(); i++) c.drawText(String.valueOf(i + 1), x + dp(6), getLineBounds(i, null), gutter);
            }
        };
        e.setTypeface(Typeface.MONOSPACE);
        e.setTextSize(13);
        e.setTextColor(TEXT);
        e.setBackgroundColor(0xff1d1f21);
        e.setPadding(dp(40), dp(4), dp(4), dp(4));
        e.setGravity(Gravity.TOP);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        e.setHorizontallyScrolling(true);
        e.setText(text.replace("\r\n", "\n"));
        if (f.getName().matches(".*\\.(gml|fsh|vsh)")) highlight(e);
        e.setOnFocusChangeListener((v, has) -> {
            if (!has) return;
            current = f;
            space.focus(space.open("c:" + dir, "", 380, 260, null, null));
        });
        doc.editor = e;
        doc.view = f.getName().endsWith(".gml") ? withSnippets(e) : e;
        doc.crlf = text.contains("\r\n");
        doc.original = e.getText().toString();
        return doc;
    }

    private boolean write(File f, Doc doc) {
        if (doc == null || doc.editor == null) return true;
        String text = doc.editor.getText().toString();
        if (text.equals(doc.original)) return true;
        try {
            String out = doc.crlf ? text.replace("\n", "\r\n") : text;
            Project.write(f, out.getBytes(StandardCharsets.UTF_8), getExternalCacheDir());
            doc.original = text;
            project.setLastModified(System.currentTimeMillis());
            return true;
        } catch (IOException e) { say("Не сохранено: " + e.getMessage()); return false; }
    }

    private boolean save() {
        boolean ok = true;
        for (Map.Entry<File, Doc> d : docs.entrySet()) ok &= write(d.getKey(), d.getValue());
        return ok;
    }

    private void highlight(EditText e) {
        android.text.TextWatcher w = new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(android.text.Editable t) {
                if (t.length() > 20000) return;
                for (Object o : t.getSpans(0, t.length(), android.text.style.ForegroundColorSpan.class)) t.removeSpan(o);
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("(//[^\n]*)|(\"[^\"\n]*\")|\\b(var|if|else|for|while|repeat|function|return|exit|void|uniform|attribute|varying)\\b|\\b(\\d+(?:\\.\\d+)?)\\b").matcher(t);
                while (m.find()) {
                    int color = m.group(1) != null ? 0xff5cb85c : m.group(2) != null ? 0xffffe08a : m.group(3) != null ? 0xffffb871 : 0xffff8080;
                    t.setSpan(new android.text.style.ForegroundColorSpan(color), m.start(), m.end(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
        };
        e.addTextChangedListener(w);
        w.afterTextChanged(e.getText());
    }

    private void run() {
        if (!save()) return;
        Dialog d = new Dialog(this, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        LinearLayout root = box(1, Color.BLACK), bar = box(0, PANEL);
        FrameLayout stage = new FrameLayout(this);
        GameView[] game = {new GameView(this, base())};
        stage.addView(game[0]);
        add(bar, key("■ Stop", KEY, d::dismiss), 0, -2, 1);
        add(bar, key("К ошибке", KEY, () -> {
            if (game[0].errorLine == 0) { say("Ошибок в коде нет"); return; }
            String where = game[0].errorWhere;
            int line = game[0].errorLine;
            File f = new File(base(), where.contains("/") ? "objects/" + where + ".gml" : "scripts/" + where + "/" + where + ".gml");
            d.dismiss();
            openFile(f);
            Doc doc = docs.get(f);
            if (doc != null && doc.editor != null) {
                EditText code = doc.editor;
                String[] rows = code.getText().toString().split("\n", -1);
                int at = 0;
                for (int k = 0; k < line - 1 && k < rows.length; k++) at += rows[k].length() + 1;
                code.requestFocus();
                code.setSelection(Math.min(at, code.length()));
            }
        }), 0, -2, 1);
        add(bar, key("Restart", KEY, () -> {
            game[0] = new GameView(this, base());
            stage.removeAllViews();
            stage.addView(game[0]);
        }), 0, -2, 1);
        FrameLayout screen = new FrameLayout(this), pad = new FrameLayout(this);
        screen.addView(stage);
        screen.addView(pad);
        Runnable show = () -> {
            pad.removeAllViews();
            org.json.JSONArray items = Controls.all(this).optJSONArray(Controls.prefs(this).getString("current", "WASD"));
            if (items != null) pad.addView(new Controls(this, items, (code, down) -> {
                if (down) game[0].keyDown(code); else game[0].keyUp(code);
            }, null));
        };
        show.run();
        View ball = new View(this);
        android.graphics.drawable.GradientDrawable round = new android.graphics.drawable.GradientDrawable();
        round.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        round.setColor(TEAL);
        ball.setBackground(round);
        ball.setContentDescription("Выбрать раскладку");
        ball.setOnClickListener(v -> {
            List<String> names = layoutNames();
            names.add("Без раскладки");
            new AlertDialog.Builder(this).setTitle("Раскладка").setItems(names.toArray(new String[0]), (x, k) -> {
                Controls.prefs(this).edit().putString("current", k == names.size() - 1 ? "" : names.get(k)).apply();
                show.run();
            }).show();
        });
        screen.addView(ball, new FrameLayout.LayoutParams(dp(30), dp(30), Gravity.TOP | Gravity.END));
        add(root, screen, -1, 0, 1);
        root.addView(bar);
        d.setContentView(root);
        d.show();
    }

    private List<String> layoutNames() {
        List<String> names = new ArrayList<>();
        Controls.all(this).keys().forEachRemaining(names::add);
        Collections.sort(names);
        return names;
    }

    private void showLayouts() {
        List<String> names = layoutNames();
        names.add("⊕ Новая раскладка");
        new AlertDialog.Builder(this).setTitle("Раскладки").setItems(names.toArray(new String[0]), (d, i) -> {
            if (i < names.size() - 1) { editLayout(names.get(i)); return; }
            EditText input = new EditText(this);
            input.setHint("Название");
            new AlertDialog.Builder(this).setTitle("Новая раскладка").setView(input).setPositiveButton("Создать", (x, w) -> {
                String name = input.getText().toString().trim();
                if (name.isEmpty() || layoutNames().contains(name)) { say("Нужно новое название"); return; }
                org.json.JSONObject all = Controls.all(this);
                try { all.put(name, new org.json.JSONArray()); } catch (org.json.JSONException e) { return; }
                Controls.save(this, all);
                editLayout(name);
            }).show();
        }).show();
    }

    private void editLayout(String name) {
        org.json.JSONObject all = Controls.all(this);
        org.json.JSONArray items = all.optJSONArray(name);
        if (items == null) return;
        Dialog d = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout root = box(1, Color.BLACK), bar = box(0, PANEL);
        Runnable save = () -> Controls.save(this, all);
        Controls pad = new Controls(this, items, null, save);
        java.util.function.BiConsumer<String, int[]> put = (type, codes) -> {
            StringBuilder title = new StringBuilder();
            for (int code : codes) for (int k = 0; k < Controls.CODES.length; k++)
                if (Controls.CODES[k] == code) title.append(title.length() > 0 ? "+" : "").append(Controls.NAMES[k]);
            try { items.put(Controls.item(type, title.toString(), 0.5, 0.5, codes)); }
            catch (org.json.JSONException e) { return; }
            save.run();
            pad.rebuild();
        };
        add(bar, key("+ Кнопка", KEY, () -> new AlertDialog.Builder(this).setTitle("Клавиша")
                .setItems(Controls.NAMES, (x, k) -> put.accept("key", new int[]{Controls.CODES[k]})).show()), 0, -2, 1);
        add(bar, key("+ Джойстик", KEY, () -> new AlertDialog.Builder(this).setTitle("Джойстик").setItems(new String[]{"WASD", "Стрелки"},
                (x, k) -> put.accept("stick", k == 0 ? new int[]{87, 65, 83, 68} : new int[]{38, 37, 40, 39})).show()), 0, -2, 1);
        add(bar, key("+ Сочетание", KEY, () -> {
            boolean[] chosen = new boolean[Controls.NAMES.length];
            new AlertDialog.Builder(this).setTitle("Сочетание клавиш")
                    .setMultiChoiceItems(Controls.NAMES, chosen, (x, k, on) -> chosen[k] = on)
                    .setPositiveButton("Добавить", (x, w) -> {
                        List<Integer> codes = new ArrayList<>();
                        for (int k = 0; k < chosen.length; k++) if (chosen[k]) codes.add(Controls.CODES[k]);
                        if (!codes.isEmpty()) put.accept("key", codes.stream().mapToInt(Integer::intValue).toArray());
                    }).show();
        }), 0, -2, 1);
        add(bar, key("Удалить", KEY, () -> confirm("Удалить раскладку " + name + "?", () -> {
            all.remove(name);
            save.run();
            d.dismiss();
        })), 0, -2, 1);
        add(bar, key("Готово", GREEN, d::dismiss), 0, -2, 1);
        root.addView(bar);
        add(root, pad, -1, 0, 1);
        d.setContentView(root);
        d.show();
    }

    private void importSound(Uri uri) {
        if (project == null || soundName == null) return;
        String n = soundName, type = getContentResolver().getType(uri);
        String ext = type == null ? ".ogg" : type.contains("wav") ? ".wav" : type.contains("mpeg") ? ".mp3" : ".ogg";
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            File yyp = GmFormat.findYyp(project), dir = new File(base(), "sounds/" + n);
            if (dir.exists()) throw new IOException("Уже существует: " + n);
            String registered = yyp == null ? null : GmFormat.register(text(yyp), "sounds", n);
            String owner = yyp == null ? project.getName() : yyp.getName().substring(0, yyp.getName().length() - 4);
            if (!dir.mkdirs()) throw new IOException("Не создана папка");
            Sprites.copy(in, new File(dir, n + ext));
            create(new File(dir, n + ".yy"), "{\n  \"$GMSound\":\"v2\",\n  \"%Name\":\"" + n + "\",\n  \"audioGroupId\":{\"name\":\"audiogroup_default\",\"path\":\"audiogroups/audiogroup_default\",},\n  \"bitDepth\":1,\n  \"bitRate\":128,\n  \"compression\":0,\n  \"conversionMode\":0,\n  \"duration\":0.0,\n  \"name\":\"" + n
                    + "\",\n  \"parent\":{\"name\":\"" + owner + "\",\"path\":\"" + owner + ".yyp\",},\n  \"preload\":false,\n  \"resourceType\":\"GMSound\",\n  \"resourceVersion\":\"2.0\",\n  \"sampleRate\":44100,\n  \"soundFile\":\"" + n + ext + "\",\n  \"type\":0,\n  \"volume\":1.0,\n}");
            if (yyp != null) put(yyp, registered);
            expanded.add("sounds");
            drawAssets();
            say("Звук добавлен: " + n);
        } catch (IOException e) { say("Ошибка: " + e.getMessage()); }
    }

    private File backups() { return new File(getExternalFilesDir(null), "backups"); }

    private void backup() {
        File dir = backups();
        dir.mkdirs();
        File out = new File(dir, project.getName() + "-" + System.currentTimeMillis() + ".zip");
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(out))) {
            Project.zip(project, "", z);
            say("Копия создана: " + out.getName());
        } catch (IOException e) { out.delete(); say("Ошибка: " + e.getMessage()); }
    }

    private void restore() {
        String[] names = backups().list();
        if (names == null || names.length == 0) { say("Копий пока нет"); return; }
        Arrays.sort(names, Collections.reverseOrder());
        new AlertDialog.Builder(this).setTitle("Восстановить как новый проект").setItems(names, (d, i) -> {
            File p = new File(projects, "restored-" + System.currentTimeMillis());
            try (InputStream in = new FileInputStream(new File(backups(), names[i]))) {
                Project.unzip(in, p);
                openProject(p);
            } catch (IOException e) { Project.delete(p); say("Ошибка: " + e.getMessage()); }
        }).show();
    }

    private void importZip() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*");
        startActivityForResult(i.addCategory(Intent.CATEGORY_OPENABLE), IMPORT);
    }

    private void exportZip() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip");
        i.addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, project.getName() + "-export.zip");
        startActivityForResult(i, EXPORT);
    }

    @Override protected void onPause() { timer.removeCallbacks(autosave); save(); super.onPause(); }
    @Override protected void onResume() { super.onResume(); timer.postDelayed(autosave, 600000); }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (project != null) out.putString("project", project.getName());
    }

    @Override public void onBackPressed() {
        if (busy) return;
        if (project != null) showStart(); else super.onBackPressed();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (request == PNG) { importPng(uri); return; }
        if (request == DESK) {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                Sprites.copy(in, new File(getFilesDir(), "desk.img"));
                setDesk(5);
            } catch (IOException e) { say("Ошибка: " + e.getMessage()); }
            return;
        }
        if (request == SOUND) { importSound(uri); return; }
        File source = project;
        if (request == EXPORT && source == null) return;
        busy = true;
        say(request == IMPORT ? "Импортирую…" : "Экспортирую…");
        new Thread(() -> {
            String message;
            File tmp = new File(getExternalCacheDir(), "import");
            try {
                if (request == IMPORT) {
                    Project.delete(tmp);
                    try (InputStream in = getContentResolver().openInputStream(uri)) { Project.unzip(in, tmp); }
                    if (!tmp.renameTo(new File(projects, "project-" + System.currentTimeMillis()))) throw new IOException("Не удалось создать проект");
                    message = "Проект импортирован";
                } else {
                    try (ZipOutputStream z = new ZipOutputStream(getContentResolver().openOutputStream(uri, "wt"))) { Project.zip(source, "", z); }
                    message = "Экспорт готов";
                }
            } catch (Exception e) {
                Project.delete(tmp);
                message = "Ошибка: " + e.getMessage();
            }
            String done = message;
            runOnUiThread(() -> { busy = false; say(done); if (request == IMPORT) showStart(); });
        }).start();
    }
}
