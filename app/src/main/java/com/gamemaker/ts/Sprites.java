package com.gamemaker.ts;

import android.graphics.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Спрайты: чтение и запись .yy и PNG. */
final class Sprites {
    static String read(File f) throws IOException { return new String(Project.read(f), StandardCharsets.UTF_8); }

    static int get(String yy, String key, int fallback) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*(-?\\d+)").matcher(yy);
        return m.find() ? Integer.parseInt(m.group(1)) : fallback;
    }

    static String set(String yy, String key, int value) {
        return yy.replaceFirst("(\"" + key + "\"\\s*:\\s*)-?\\d+", "$1" + value);
    }

    /** Имя спрайта объекта или null. */
    static String of(File objectDir) {
        try {
            Matcher m = Pattern.compile("\"spriteId\"\\s*:\\s*\\{\\s*\"name\"\\s*:\\s*\"(\\w+)\"").matcher(read(new File(objectDir, objectDir.getName() + ".yy")));
            return m.find() ? m.group(1) : null;
        } catch (IOException e) { return null; }
    }

    static String assign(String objectYy, String sprite) {
        String value = sprite == null ? "null" : "{\"name\":\"" + sprite + "\",\"path\":\"sprites/" + sprite + "/" + sprite + ".yy\",}";
        return objectYy.replaceFirst("(\"spriteId\"\\s*:\\s*)(null|\\{[^}]*\\})", "$1" + Matcher.quoteReplacement(value));
    }

    static File[] frames(File dir) {
        File[] all = dir.listFiles((d, n) -> n.endsWith(".png"));
        if (all == null) return new File[0];
        Arrays.sort(all);
        return all;
    }

    static Bitmap picture(File dir) {
        File[] f = frames(dir);
        if (f.length == 0) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inMutable = true;
        o.inScaled = false;
        return BitmapFactory.decodeFile(f[0].getPath(), o);
    }

    /** Кадры в порядке из .yy. */
    static List<File> ordered(File dir) {
        List<File> list = new ArrayList<>();
        try {
            Matcher m = Pattern.compile("\\$GMSpriteFrame\"\\s*:\\s*\"[^\"]*\"\\s*,\\s*\"%Name\"\\s*:\\s*\"([^\"]+)\"").matcher(read(new File(dir, dir.getName() + ".yy")));
            while (m.find()) {
                File f = new File(dir, m.group(1) + ".png");
                if (f.exists()) list.add(f);
            }
        } catch (IOException ignored) { }
        if (list.isEmpty()) Collections.addAll(list, frames(dir));
        return list;
    }

    private static int closing(String s, int open) {
        int depth = 0;
        boolean quoted = false;
        for (int k = open; k < s.length(); k++) {
            char c = s.charAt(k);
            if (quoted) { if (c == '\\') k++; else if (c == '"') quoted = false; }
            else if (c == '"') quoted = true;
            else if (c == '[') depth++;
            else if (c == ']' && --depth == 0) return k;
        }
        throw new IllegalStateException("Повреждён .yy спрайта");
    }

    /** Копия последнего кадра в конец анимации. */
    static void addFrame(File dir) throws IOException {
        File yy = new File(dir, dir.getName() + ".yy");
        List<File> old = ordered(dir);
        File last = old.get(old.size() - 1);
        String frame = UUID.randomUUID().toString(), name = dir.getName();
        String s = read(yy);
        int a = closing(s, s.indexOf('[', s.indexOf("\"frames\"")));
        s = s.substring(0, a) + "{\"$GMSpriteFrame\":\"v1\",\"%Name\":" + q(frame) + ",\"name\":" + q(frame) + "," + tail("GMSpriteFrame") + "}," + s.substring(a);
        int store = s.indexOf("\"$KeyframeStore<SpriteFrameKeyframe>\"");
        int b = closing(s, s.indexOf('[', s.indexOf("\"Keyframes\"", store)));
        String key = "{\"$Keyframe<SpriteFrameKeyframe>\":\"\",\"Channels\":{\"0\":{\"$SpriteFrameKeyframe\":\"\",\"Id\":{\"name\":" + q(frame) + ",\"path\":" + q("sprites/" + name + "/" + name + ".yy") + ",}," + tail("SpriteFrameKeyframe")
                + "},},\"Disabled\":false,\"id\":" + q(UUID.randomUUID().toString()) + ",\"IsCreationKey\":false,\"Key\":" + old.size() + ".0,\"Length\":1.0," + tail("Keyframe<SpriteFrameKeyframe>") + "\"Stretch\":false,},";
        s = s.substring(0, b) + key + s.substring(b);
        s = s.replaceFirst("(\"length\"\\s*:\\s*)[\\d.]+", "$1" + (old.size() + 1) + ".0");
        copy(last, new File(dir, frame + ".png"));
        File from = new File(dir, "layers/" + last.getName().replace(".png", "")), to = new File(dir, "layers/" + frame);
        if (!to.mkdirs()) throw new IOException("Не создана папка кадра");
        for (File layer : frames(from)) copy(layer, new File(to, layer.getName()));
        Project.write(yy, s.getBytes(StandardCharsets.UTF_8), dir);
    }

    static void copy(File from, File to) throws IOException {
        try (InputStream in = new FileInputStream(from)) { copy(in, to); }
    }

    static void copy(InputStream in, File to) throws IOException {
        try (OutputStream out = new FileOutputStream(to)) {
            byte[] part = new byte[8192];
            for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);
        }
    }

    static void png(Bitmap b, File f) throws IOException {
        File parent = f.getParentFile();
        if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("Не создана папка");
        try (OutputStream out = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }

    private static String q(String s) { return "\"" + s + "\""; }
    private static String tail(String type) { return "\"resourceType\":" + q(type) + ",\"resourceVersion\":\"2.0\","; }
    private static String store(String type, String items) {
        return "{\"$KeyframeStore<" + type + ">\":\"\",\"Keyframes\":[" + items + "]," + tail("KeyframeStore<" + type + ">") + "}";
    }

    static void create(File dir, String name, String project, int size) throws IOException {
        String frame = UUID.randomUUID().toString(), layer = UUID.randomUUID().toString();
        Bitmap empty = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        png(empty, new File(dir, frame + ".png"));
        png(empty, new File(dir, "layers/" + frame + "/" + layer + ".png"));
        String self = "\"path\":" + q("sprites/" + name + "/" + name + ".yy") + ",";
        String key = "{\"$Keyframe<SpriteFrameKeyframe>\":\"\",\"Channels\":{\"0\":{\"$SpriteFrameKeyframe\":\"\",\"Id\":{\"name\":" + q(frame) + "," + self + "}," + tail("SpriteFrameKeyframe")
                + "},},\"Disabled\":false,\"id\":" + q(UUID.randomUUID().toString()) + ",\"IsCreationKey\":false,\"Key\":0.0,\"Length\":1.0," + tail("Keyframe<SpriteFrameKeyframe>") + "\"Stretch\":false,},";
        String sequence = "{\"$GMSequence\":\"v1\",\"%Name\":" + q(name) + ",\"autoRecord\":true,\"backdropHeight\":768,\"backdropImageOpacity\":0.5,\"backdropImagePath\":\"\",\"backdropWidth\":1366,\"backdropXOffset\":0.0,\"backdropYOffset\":0.0,"
                + "\"events\":" + store("MessageEventKeyframe", "") + ",\"eventStubScript\":null,\"eventToFunction\":{},\"length\":1.0,\"lockOrigin\":false,\"moments\":" + store("MomentsEventKeyframe", "") + ",\"name\":" + q(name)
                + ",\"playback\":1,\"playbackSpeed\":30.0,\"playbackSpeedType\":0," + tail("GMSequence") + "\"showBackdrop\":true,\"showBackdropImage\":false,\"timeUnits\":1,\"tracks\":[{\"$GMSpriteFramesTrack\":\"\",\"builtinName\":0,\"events\":[],\"inheritsTrackColour\":true,\"interpolation\":1,\"isCreationTrack\":false,\"keyframes\":"
                + store("SpriteFrameKeyframe", key) + ",\"modifiers\":[],\"name\":\"frames\"," + tail("GMSpriteFramesTrack") + "\"spriteId\":null,\"trackColour\":0,\"tracks\":[],\"traits\":0,},],\"visibleRange\":null,\"volume\":1.0,\"xorigin\":0,\"yorigin\":0,}";
        String yy = "{\n  \"$GMSprite\":\"\",\n  \"%Name\":" + q(name) + ",\n  \"bboxMode\":2,\n  \"bbox_bottom\":" + (size - 1) + ",\n  \"bbox_left\":0,\n  \"bbox_right\":" + (size - 1) + ",\n  \"bbox_top\":0,\n  \"collisionKind\":1,\n  \"collisionTolerance\":0,\n  \"DynamicTexturePage\":false,\n  \"edgeFiltering\":false,\n  \"For3D\":false,\n"
                + "  \"frames\":[{\"$GMSpriteFrame\":\"v1\",\"%Name\":" + q(frame) + ",\"name\":" + q(frame) + "," + tail("GMSpriteFrame") + "},],\n  \"gridX\":0,\n  \"gridY\":0,\n  \"height\":" + size + ",\n  \"HTile\":false,\n"
                + "  \"layers\":[{\"$GMImageLayer\":\"\",\"%Name\":" + q(layer) + ",\"blendMode\":0,\"displayName\":\"default\",\"isLocked\":false,\"name\":" + q(layer) + ",\"opacity\":100.0," + tail("GMImageLayer") + "\"visible\":true,},],\n"
                + "  \"name\":" + q(name) + ",\n  \"nineSlice\":null,\n  \"origin\":0,\n  \"parent\":{\"name\":" + q(project) + ",\"path\":" + q(project + ".yyp") + ",},\n  \"preMultiplyAlpha\":false,\n  \"resourceType\":\"GMSprite\",\n  \"resourceVersion\":\"2.0\",\n  \"sequence\":" + sequence
                + ",\n  \"swatchColours\":null,\n  \"swfPrecision\":2.525,\n  \"textureGroupId\":{\"name\":\"Default\",\"path\":\"texturegroups/Default\",},\n  \"type\":0,\n  \"VTile\":false,\n  \"width\":" + size + ",\n}";
        Project.write(new File(dir, name + ".yy"), yy.getBytes(StandardCharsets.UTF_8), dir);
    }
}
