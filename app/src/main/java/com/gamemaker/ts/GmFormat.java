package com.gamemaker.ts;

import java.io.*;
import java.util.*;

/** Файлы проекта в новом формате GameMaker ($GMProject, resourceVersion 2.0). */
final class GmFormat {
    static File findYyp(File project) {
        List<String> all = new ArrayList<>();
        Project.list(project, "", all);
        for (String n : all) if (n.endsWith(".yyp")) return new File(project, n);
        return null;
    }

    private static String q(String s) { return "\"" + s + "\""; }

    private static String head(String type, String version, String name) {
        return "{\n  \"$" + type + "\":" + q(version) + ",\n  \"%Name\":" + q(name) + ",\n  \"name\":" + q(name)
                + ",\n  \"resourceType\":" + q(type) + ",\n  \"resourceVersion\":\"2.0\",\n";
    }

    private static String parent(String p) { return "  \"parent\":{\"name\":" + q(p) + ",\"path\":" + q(p + ".yyp") + ",},\n"; }

    static String script(String name, String project) {
        return head("GMScript", "v1", name) + parent(project) + "  \"isCompatibility\":false,\n  \"isDnD\":false,\n}";
    }

    static String shader(String name, String project) {
        return head("GMShader", "", name) + parent(project) + "  \"type\":1,\n}";
    }

    static String object(String name, String project) {
        return head("GMObject", "", name) + parent(project)
                + "  \"eventList\":[],\n  \"managed\":true,\n  \"overriddenProperties\":[],\n  \"parentObjectId\":null,\n  \"persistent\":false,\n"
                + "  \"physicsAngularDamping\":0.1,\n  \"physicsDensity\":0.5,\n  \"physicsFriction\":0.2,\n  \"physicsGroup\":1,\n  \"physicsKinematic\":false,\n"
                + "  \"physicsLinearDamping\":0.1,\n  \"physicsObject\":false,\n  \"physicsRestitution\":0.1,\n  \"physicsSensor\":false,\n  \"physicsShape\":1,\n"
                + "  \"physicsShapePoints\":[],\n  \"physicsStartAwake\":true,\n  \"properties\":[],\n  \"solid\":false,\n  \"spriteId\":null,\n  \"spriteMaskId\":null,\n  \"visible\":true,\n}";
    }

    /** file: имя файла события без .gml, например Keyboard_37 или Collision_obj_wall. */
    static String addEvent(String yy, String file) throws IOException {
        int cut = file.indexOf('_');
        String kind = file.substring(0, cut), rest = file.substring(cut + 1);
        String[] kinds = {"Create", "Destroy", "Alarm", "Step", "Collision", "Keyboard", "Mouse", "", "Draw", "KeyPress", "KeyRelease"};
        int type = Arrays.asList(kinds).indexOf(kind);
        if (type < 0) throw new IOException("Неизвестное событие: " + file);
        boolean hit = kind.equals("Collision");
        String target = hit ? "{\"name\":" + q(rest) + ",\"path\":" + q("objects/" + rest + "/" + rest + ".yy") + ",}" : "null";
        return insert(yy, "eventList", "{\"$GMEvent\":\"v1\",\"%Name\":\"\",\"collisionObjectId\":" + target + ",\"eventNum\":" + (hit ? "0" : rest)
                + ",\"eventType\":" + type + ",\"isDnD\":false,\"name\":\"\",\"resourceType\":\"GMEvent\",\"resourceVersion\":\"2.0\",},");
    }

    static String removeEvent(String yy, String file) {
        int cut = file.indexOf('_');
        String kind = file.substring(0, cut), rest = file.substring(cut + 1);
        int type = Arrays.asList("Create", "Destroy", "Alarm", "Step", "Collision", "Keyboard", "Mouse", "", "Draw", "KeyPress", "KeyRelease").indexOf(kind);
        for (int[] b : Rooms.blocks(yy, "GMEvent")) {
            String e = yy.substring(b[0], b[1]);
            boolean same = Rooms.find(e, "\"eventType\"\\s*:\\s*(\\d+)", "").equals(String.valueOf(type))
                    && (kind.equals("Collision") ? e.contains("\"" + rest + "\"") : Rooms.find(e, "\"eventNum\"\\s*:\\s*(\\d+)", "").equals(rest));
            if (same) return yy.substring(0, b[0]) + yy.substring(b[1] < yy.length() && yy.charAt(b[1]) == ',' ? b[1] + 1 : b[1]);
        }
        return yy;
    }

    /** Добавляет ресурс в .yyp, не переписывая остальное содержимое. */
    static String register(String yyp, String folder, String name) throws IOException {
        if (!yyp.contains("\"$GMProject\"")) throw new IOException("Старый формат .yyp: сначала пересохраните проект в LTS 2026");
        if (yyp.matches("(?s).*\"name\"\\s*:\\s*\"" + name + "\".*")) throw new IOException("Имя уже занято: " + name);
        return insert(yyp, "resources", "{\"id\":{\"name\":" + q(name) + ",\"path\":" + q(folder + "/" + name + "/" + name + ".yy") + ",},},");
    }

    static String order(String yyp, String n) throws IOException {
        return insert(yyp, "RoomOrderNodes", "{\"roomId\":{\"name\":" + q(n) + ",\"path\":" + q("rooms/" + n + "/" + n + ".yy") + ",},},");
    }

    static String note(String name, String project) {
        return head("GMNotes", "v1", name) + parent(project) + "}";
    }

    private static String insert(String text, String array, String item) throws IOException {
        int key = text.indexOf("\"" + array + "\"");
        int at = key < 0 ? -1 : text.indexOf('[', key);
        if (at < 0) throw new IOException("Не найден список " + array);
        String nl = text.contains("\r\n") ? "\r\n" : "\n";
        return text.substring(0, at + 1) + nl + "    " + item + text.substring(at + 1);
    }

    static String projectFile(String name) {
        return "{\n  \"$GMProject\":\"v1\",\n  \"%Name\":" + q(name) + ",\n  \"AudioGroups\":[\n"
                + "    {\"$GMAudioGroup\":\"v1\",\"%Name\":\"audiogroup_default\",\"exportDir\":\"\",\"name\":\"audiogroup_default\",\"resourceType\":\"GMAudioGroup\",\"resourceVersion\":\"2.0\",\"targets\":-1,},\n"
                + "  ],\n  \"configs\":{\"children\":[],\"name\":\"Default\",},\n  \"defaultScriptType\":1,\n  \"Folders\":[],\n  \"IncludedFiles\":[],\n  \"isEcma\":false,\n  \"LibraryEmitters\":[],\n"
                + "  \"MetaData\":{\"IDEVersion\":\"2026.0.0.16\",},\n  \"name\":" + q(name) + ",\n  \"resources\":[\n"
                + "    {\"id\":{\"name\":\"Room1\",\"path\":\"rooms/Room1/Room1.yy\",},},\n  ],\n  \"resourceType\":\"GMProject\",\n  \"resourceVersion\":\"2.0\",\n"
                + "  \"RoomOrderNodes\":[\n    {\"roomId\":{\"name\":\"Room1\",\"path\":\"rooms/Room1/Room1.yy\",},},\n  ],\n  \"templateType\":null,\n  \"TextureGroups\":[\n    {\"$GMTextureGroup\":\"\",\"%Name\":\"Default\",\"autocrop\":true,\"border\":2,\"compressFormat\":\"bz2\",\"directory\":\"\",\"groupParent\":null,\"isScaled\":true,\"loadType\":\"default\",\"mipsToGenerate\":0,\"name\":\"Default\",\"resourceType\":\"GMTextureGroup\",\"resourceVersion\":\"2.0\",\"targets\":-1,},\n  ],\n}";
    }

    static String room(String project) {
        return head("GMRoom", "v1", "Room1") + parent(project)
                + "  \"creationCodeFile\":\"\",\n  \"inheritCode\":false,\n  \"inheritCreationOrder\":false,\n  \"inheritLayers\":false,\n  \"instanceCreationOrder\":[],\n  \"isDnd\":false,\n"
                + "  \"layers\":[\n    {\"$GMRInstanceLayer\":\"\",\"%Name\":\"Instances\",\"depth\":0,\"effectEnabled\":true,\"effectType\":null,\"gridX\":32,\"gridY\":32,\"hierarchyFrozen\":false,\"inheritLayerDepth\":false,\"inheritLayerSettings\":false,\"inheritSubLayers\":true,\"inheritVisibility\":true,\"instances\":[],\"layers\":[],\"name\":\"Instances\",\"properties\":[],\"resourceType\":\"GMRInstanceLayer\",\"resourceVersion\":\"2.0\",\"userdefinedDepth\":false,\"visible\":true,},\n  ],\n"
                + "  \"parentRoom\":null,\n  \"physicsSettings\":{\"inheritPhysicsSettings\":false,\"PhysicsWorld\":false,\"PhysicsWorldGravityX\":0.0,\"PhysicsWorldGravityY\":10.0,\"PhysicsWorldPixToMetres\":0.1,},\n"
                + "  \"roomSettings\":{\"Height\":768,\"inheritRoomSettings\":false,\"persistent\":false,\"Width\":1366,},\n  \"sequenceId\":null,\n  \"views\":[],\n  \"viewSettings\":{\"clearDisplayBuffer\":true,\"clearViewBackground\":false,\"enableViews\":false,\"inheritViewSettings\":false,},\n  \"volume\":1.0,\n}";
    }
}
