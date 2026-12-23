package com.gamemaker.ts;

import java.util.*;
import java.util.regex.*;

/** Чтение и точечная правка .yy рума. Остальное содержимое не переписывается. */
final class Rooms {
    static final class Inst {
        String name, object, layer;
        float x, y, sx = 1, sy = 1, rotation;
        int start, end;
    }

    /** Границы {начало, конец} всех блоков "$type". */
    static List<int[]> blocks(String yy, String type) {
        List<int[]> list = new ArrayList<>();
        Matcher m = Pattern.compile("\"\\$" + type + "\"\\s*:").matcher(yy);
        while (m.find()) {
            int start = yy.lastIndexOf('{', m.start()), depth = 0;
            boolean quoted = false;
            for (int k = start; k < yy.length(); k++) {
                char c = yy.charAt(k);
                if (quoted) { if (c == '\\') k++; else if (c == '"') quoted = false; }
                else if (c == '"') quoted = true;
                else if (c == '{') depth++;
                else if (c == '}' && --depth == 0) { list.add(new int[]{start, k + 1}); break; }
            }
        }
        return list;
    }

    private static int[] layer(String yy, String name) {
        for (int[] b : blocks(yy, "GMR\\w*Layer"))
            if (find(yy.substring(b[0], b[1]), "\\{\\s*\"\\$GMR\\w*Layer\"\\s*:\\s*\"[^\"]*\"\\s*,\\s*\"%Name\"\\s*:\\s*\"([^\"]*)\"", "").equals(name)) return b;
        throw new IllegalStateException("Нет слоя " + name);
    }

    static boolean visible(String yy, String name) {
        int[] b = layer(yy, name);
        String s = yy.substring(b[0], b[1]);
        return !s.substring(Math.max(0, s.lastIndexOf("\"visible\""))).matches("(?s)\"visible\"\\s*:\\s*false.*");
    }

    static String toggle(String yy, String name) {
        int[] b = layer(yy, name);
        String s = yy.substring(b[0], b[1]);
        int at = s.lastIndexOf("\"visible\"");
        if (at < 0) return yy;
        s = s.substring(0, at) + s.substring(at).replaceFirst("(true|false)", String.valueOf(!visible(yy, name)));
        return yy.substring(0, b[0]) + s + yy.substring(b[1]);
    }

    static String addLayer(String yy, String name, int depth) {
        return insert(yy, "layers", "{\"$GMRInstanceLayer\":\"\",\"%Name\":\"" + name + "\",\"depth\":" + depth + ",\"effectEnabled\":true,\"effectType\":null,\"gridX\":32,\"gridY\":32,\"hierarchyFrozen\":false,\"inheritLayerDepth\":false,\"inheritLayerSettings\":false,\"inheritSubLayers\":true,\"inheritVisibility\":true,\"instances\":[],\"layers\":[],\"name\":\"" + name + "\",\"properties\":[],\"resourceType\":\"GMRInstanceLayer\",\"resourceVersion\":\"2.0\",\"userdefinedDepth\":false,\"visible\":true,},");
    }

    static String addTyped(String yy, String type, String name, int depth, long colour) {
        String s = addLayer(yy, name, depth);
        int[] b = layer(s, name);
        String block = s.substring(b[0], b[1]).replace("GMRInstanceLayer", "GMR" + type + "Layer");
        if (!type.equals("Instance")) block = block.replace("\"instances\":[],", "");
        String extra = type.equals("Background") ? "\"animationFPS\":15.0,\"animationSpeedType\":0,\"colour\":" + colour + ",\"hspeed\":0.0,\"htiled\":false,\"spriteId\":null,\"stretch\":false,\"vspeed\":0.0,\"vtiled\":false,\"x\":0,\"y\":0,"
                : type.equals("Tile") ? "\"tiles\":{\"SerialiseHeight\":0,\"SerialiseWidth\":0,\"TileCompressedData\":[],\"TileDataFormat\":1,},\"tilesetId\":null,\"x\":0,\"y\":0,"
                : type.equals("Path") ? "\"colour\":4278190335,\"pathId\":null,"
                : type.equals("Asset") ? "\"assets\":[]," : "";
        block = block.replace("\"depth\":", extra + "\"depth\":");
        return s.substring(0, b[0]) + block + s.substring(b[1]);
    }

    static String removeLayer(String yy, String name) {
        // после каждого удаления смещения меняются, поэтому читаем заново
        for (boolean found = true; found; ) {
            found = false;
            for (Inst i : parse(yy)) if (name.equals(i.layer)) { yy = remove(yy, i); found = true; break; }
        }
        int[] b = layer(yy, name);
        return yy.substring(0, b[0]) + yy.substring(b[1] < yy.length() && yy.charAt(b[1]) == ',' ? b[1] + 1 : b[1]);
    }

    static List<Inst> parse(String yy) {
        List<Inst> list = new ArrayList<>();
        Matcher m = Pattern.compile("\"\\$GMRInstance\"\\s*:").matcher(yy);
        while (m.find()) {
            Inst i = new Inst();
            i.start = yy.lastIndexOf('{', m.start());
            int depth = 0;
            boolean quoted = false;
            for (int k = i.start; k < yy.length(); k++) {
                char c = yy.charAt(k);
                if (quoted) { if (c == '\\') k++; else if (c == '"') quoted = false; }
                else if (c == '"') quoted = true;
                else if (c == '{') depth++;
                else if (c == '}' && --depth == 0) { i.end = k + 1; break; }
            }
            if (i.end == 0) continue;
            String block = yy.substring(i.start, i.end);
            i.name = find(block, "\"%Name\"\\s*:\\s*\"([^\"]*)\"", "");
            i.object = find(block, "\"objectId\"\\s*:\\s*\\{\\s*\"name\"\\s*:\\s*\"([^\"]*)\"", "");
            i.x = Float.parseFloat(find(block, "\"x\"\\s*:\\s*(-?[\\d.]+)", "0"));
            i.y = Float.parseFloat(find(block, "\"y\"\\s*:\\s*(-?[\\d.]+)", "0"));
            i.sx = Float.parseFloat(find(block, "\"scaleX\"\\s*:\\s*(-?[\\d.]+)", "1"));
            i.sy = Float.parseFloat(find(block, "\"scaleY\"\\s*:\\s*(-?[\\d.]+)", "1"));
            i.rotation = Float.parseFloat(find(block, "\"rotation\"\\s*:\\s*(-?[\\d.]+)", "0"));
            for (String n : layers(yy)) {
                int[] b = layer(yy, n);
                if (b[0] < i.start && i.end < b[1]) i.layer = n;
            }
            list.add(i);
        }
        List<String> order = layers(yy);
        list.sort((a, b) -> order.indexOf(b.layer) - order.indexOf(a.layer));
        return list;
    }

    static String find(String text, String regex, String fallback) {
        Matcher m = Pattern.compile(regex).matcher(text);
        return m.find() ? m.group(1) : fallback;
    }

    static int size(String yy, String key, int fallback) {
        return Integer.parseInt(find(yy, "\"" + key + "\"\\s*:\\s*(\\d+)", String.valueOf(fallback)));
    }

    static List<String> layers(String yy) {
        List<String> list = new ArrayList<>();
        Matcher m = Pattern.compile("\"\\$GMR\\w*Layer\"\\s*:\\s*\"[^\"]*\"\\s*,\\s*\"%Name\"\\s*:\\s*\"([^\"]*)\"").matcher(yy);
        while (m.find()) list.add(m.group(1));
        return list;
    }

    private static String insert(String yy, String array, String item) {
        int key = yy.indexOf("\"" + array + "\""), at = key < 0 ? -1 : yy.indexOf('[', key);
        if (at < 0) throw new IllegalStateException("В руме нет списка " + array);
        return yy.substring(0, at + 1) + "\n    " + item + yy.substring(at + 1);
    }

    static String add(String yy, String room, String layer, String object, int x, int y) {
        String n = "inst_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        String item = "{\"$GMRInstance\":\"v4\",\"%Name\":\"" + n + "\",\"colour\":4294967295,\"frozen\":false,\"hasCreationCode\":false,\"ignore\":false,\"imageIndex\":0,\"imageSpeed\":1.0,\"inheritCode\":false,\"inheritedItemId\":null,\"inheritItemSettings\":false,\"isDnd\":false,\"name\":\"" + n
                + "\",\"objectId\":{\"name\":\"" + object + "\",\"path\":\"objects/" + object + "/" + object + ".yy\",},\"properties\":[],\"resourceType\":\"GMRInstance\",\"resourceVersion\":\"2.0\",\"rotation\":0.0,\"scaleX\":1.0,\"scaleY\":1.0,\"x\":" + x + ".0,\"y\":" + y + ".0,},";
        int[] b = layer(yy, layer);
        String block = yy.substring(b[0], b[1]);
        if (!block.contains("\"instances\"")) throw new IllegalStateException("Выберите слой экземпляров");
        yy = yy.substring(0, b[0]) + insert(block, "instances", item) + yy.substring(b[1]);
        return insert(yy, "instanceCreationOrder", "{\"name\":\"" + n + "\",\"path\":\"rooms/" + room + "/" + room + ".yy\",},");
    }

    static String move(String yy, Inst i, int x, int y) {
        String block = yy.substring(i.start, i.end)
                .replaceFirst("(\"x\"\\s*:\\s*)-?[\\d.]+", "$1" + x + ".0")
                .replaceFirst("(\"y\"\\s*:\\s*)-?[\\d.]+", "$1" + y + ".0");
        return yy.substring(0, i.start) + block + yy.substring(i.end);
    }

    static String set(String yy, Inst i, String[] keys, float[] values) {
        String block = yy.substring(i.start, i.end);
        for (int k = 0; k < keys.length; k++)
            block = block.replaceFirst("(\"" + keys[k] + "\"\\s*:\\s*)-?[\\d.]+", "$1" + values[k]);
        return yy.substring(0, i.start) + block + yy.substring(i.end);
    }

    static String remove(String yy, Inst i) {
        int end = i.end < yy.length() && yy.charAt(i.end) == ',' ? i.end + 1 : i.end;
        String out = yy.substring(0, i.start) + yy.substring(end);
        return out.replaceFirst("\\{\\s*\"name\"\\s*:\\s*\"" + Pattern.quote(i.name) + "\"\\s*,\\s*\"path\"\\s*:\\s*\"rooms/[^\"]*\"\\s*,?\\s*\\}\\s*,?", "");
    }
}
