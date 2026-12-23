package com.gamemaker.ts;

import java.util.*;
import java.util.regex.*;

/** Интерпретатор подмножества GML. Неподдерживаемое даёт ошибку, код не меняется. */
final class Gml {
    interface N { Object run(Ctx c); }
    interface Host { Object call(String name, Object[] args, Ctx c); Map<String, Object> scope(String name, Ctx c); List<Map<String, Object>> all(String name, Ctx c); }
    static final class LineError extends RuntimeException {
        final int line;
        LineError(int line, String message) { super("строка " + line + ": " + message); this.line = line; }
    }
    private final List<Integer> lines = new ArrayList<>();
    private int line() { return lines.isEmpty() ? 1 : lines.get(Math.min(i, lines.size() - 1)); }
    static int lineAt(String src, int at) {
        int n = 1;
        for (int k = 0; k < at; k++) if (src.charAt(k) == '\n') n++;
        return n;
    }
    static final class Fn { List<String> params = new ArrayList<>(); N body; }
    static final Map<String, Fn> FUNCS = new HashMap<>();
    static final class Ctx {
        final Map<String, Object> self, local = new HashMap<>();
        final Host host;
        int loops;
        boolean exit;
        int jump; // 1 break, 2 continue
        Object result = 0.0;
        Ctx(Map<String, Object> self, Host host) { this.self = self; this.host = host; }
    }
    private static final Pattern TOKEN = Pattern.compile("\\s+|//[^\n]*|/\\*(?s:.*?)\\*/|#(?:end)?region[^\n]*|(\\d+(?:\\.\\d+)?|\\.\\d+|\\$[0-9A-Fa-f]+|[A-Za-z_]\\w*|\"[^\"\n]*\"|==|!=|<=|>=|&&|\\|\\||\\+=|-=|\\*=|/=|\\+\\+|--|[-+*/%<>=!(){};,.?:\\[\\]])|(.)");
    private final List<String> t = new ArrayList<>();
    private int i;

    static N parse(String src) {
        Gml p = new Gml();
        Matcher m = TOKEN.matcher(src);
        while (m.find()) {
            if (m.group(2) != null) throw new LineError(lineAt(src, m.start()), "не поддерживается символ " + m.group(2));
            if (m.group(1) != null) { p.t.add(m.group(1)); p.lines.add(lineAt(src, m.start())); }
        }
        List<N> all = new ArrayList<>();
        try { while (p.i < p.t.size()) all.add(p.statement()); }
        catch (LineError e) { throw e; }
        catch (RuntimeException e) { throw new LineError(p.line(), e.getMessage()); }
        return block(all);
    }

    private String peek(int k) { return i + k < t.size() ? t.get(i + k) : ""; }
    private boolean eat(String s) { if (!peek(0).equals(s)) return false; i++; return true; }
    private void need(String s) { if (!eat(s)) throw new RuntimeException("ожидалось " + s + ", получено " + peek(0)); }
    private String next() { if (i >= t.size()) throw new RuntimeException("неожиданный конец кода"); return t.get(i++); }

    private static N block(List<N> list) {
        return c -> { for (N n : list) { if (c.exit || c.jump != 0) break; n.run(c); } return 0.0; };
    }

    private static boolean broke(Ctx c) {
        boolean stop = c.jump == 1;
        c.jump = 0;
        return stop;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cast(Object o) { return (Map<String, Object>) o; }

    static double num(Object o) {
        if (o instanceof Double) return (Double) o;
        throw new RuntimeException("ожидалось число: " + o);
    }
    private static boolean truth(Object o) { return num(o) > 0.5; }

    private static void guard(Ctx c) { if (++c.loops > 100000) throw new RuntimeException("слишком долгий цикл"); }

    private N statement() {
        int at = line();
        N s = simple();
        eat(";");
        return c -> {
            try { return s.run(c); }
            catch (LineError e) { throw e; }
            catch (RuntimeException e) { throw new LineError(at, e.getMessage()); }
        };
    }

    private N simple() {
        if (eat("{")) {
            List<N> list = new ArrayList<>();
            while (!eat("}")) { if (i >= t.size()) need("}"); list.add(statement()); }
            return block(list);
        }
        if (eat("if")) {
            N cond = expr(0), yes = statement(), no = eat("else") ? statement() : null;
            return c -> { if (truth(cond.run(c))) yes.run(c); else if (no != null) no.run(c); return 0.0; };
        }
        if (eat("while")) {
            N cond = expr(0), body = statement();
            return c -> { while (!c.exit && truth(cond.run(c))) { guard(c); body.run(c); if (broke(c)) break; } return 0.0; };
        }
        if (eat("repeat")) {
            N count = expr(0), body = statement();
            return c -> { double n = num(count.run(c)); for (int k = 0; k < n && !c.exit; k++) { guard(c); body.run(c); if (broke(c)) break; } return 0.0; };
        }
        if (eat("for")) {
            need("(");
            N init = statement(), cond = expr(0);
            need(";");
            N step = simple();
            need(")");
            N body = statement();
            return c -> { for (init.run(c); !c.exit && truth(cond.run(c)); step.run(c)) { guard(c); body.run(c); if (broke(c)) break; } return 0.0; };
        }
        if (eat("break")) return c -> { c.jump = 1; return 0.0; };
        if (eat("continue")) return c -> { c.jump = 2; return 0.0; };
        if (eat("return")) {
            N value = peek(0).equals(";") || peek(0).equals("}") ? c -> 0.0 : expr(0);
            return c -> { c.result = value.run(c); c.exit = true; return 0.0; };
        }
        if (eat("with")) {
            N target = expr(0), body = statement();
            return c -> {
                Object who = target.run(c);
                List<Map<String, Object>> list = new ArrayList<>();
                if (who instanceof Map) list.add(cast(who));
                else list.addAll(c.host.all(String.valueOf(who), c));
                for (Map<String, Object> m : list) {
                    Ctx in = new Ctx(m, c.host);
                    in.local.putAll(c.local);
                    in.loops = c.loops;
                    body.run(in);
                    for (String k : c.local.keySet()) c.local.put(k, in.local.get(k));
                    c.loops = in.loops;
                    if (in.jump == 1) break;
                }
                return 0.0;
            };
        }
        if (eat("switch")) {
            N subject = expr(0);
            need("{");
            List<N> body = new ArrayList<>(), values = new ArrayList<>();
            List<Integer> starts = new ArrayList<>();
            int[] fallback = {-1};
            while (!eat("}")) {
                if (eat("case")) { values.add(expr(0)); starts.add(body.size()); need(":"); }
                else if (eat("default")) { fallback[0] = body.size(); need(":"); }
                else { if (i >= t.size()) need("}"); body.add(statement()); }
            }
            return c -> {
                Object v = subject.run(c);
                int from = fallback[0];
                for (int k = 0; k < values.size(); k++) if (v.equals(values.get(k).run(c))) { from = starts.get(k); break; }
                for (int k = from; k >= 0 && k < body.size() && !c.exit && c.jump == 0; k++) body.get(k).run(c);
                if (c.jump == 1) c.jump = 0;
                return 0.0;
            };
        }
        if (eat("function")) {
            String name = next();
            Fn fn = new Fn();
            need("(");
            while (!eat(")")) { fn.params.add(next()); if (!eat(",")) { need(")"); break; } }
            fn.body = statement();
            FUNCS.put(name, fn);
            return c -> 0.0;
        }
        if (eat("exit")) return c -> { c.exit = true; return 0.0; };
        if (eat("var")) {
            List<N> list = new ArrayList<>();
            do {
                String name = next();
                N value = eat("=") ? expr(0) : c -> 0.0;
                list.add(c -> c.local.put(name, value.run(c)));
            } while (eat(","));
            return block(list);
        }
        if (peek(0).equals("alarm") && peek(1).equals("[")) {
            i += 2;
            N index = expr(0);
            need("]");
            need("=");
            N value = expr(0);
            return c -> c.self.put("alarm" + (int) num(index.run(c)), num(value.run(c)));
        }
        int start = i;
        if (peek(0).matches("[A-Za-z_]\\w*") && !peek(1).equals("(")) {
            Ref r = ref(next());
            String op = peek(0);
            if (op.matches("=|\\+=|-=|\\*=|/=|\\+\\+|--")) {
                i++;
                N value = op.equals("++") || op.equals("--") ? c -> 1.0 : expr(0);
                return c -> {
                    Object v = value.run(c);
                    if (!op.equals("=")) v = math(r.get(c), op.substring(0, 1), v);
                    r.set(c, v);
                    return 0.0;
                };
            }
            i = start;
        }
        if (peek(1).equals("(") || peek(1).equals(".")) return expr(0);
        throw new RuntimeException("не поддерживается: " + peek(0));
    }

    /** Переменная: имя, поле другого объекта (obj.x) и индексы массива. */
    private final class Ref {
        String owner, name;
        final List<N> index = new ArrayList<>();
        private Map<String, Object> map(Ctx c) {
            if (owner != null) {
                Object own = c.local.containsKey(owner) ? c.local.get(owner) : c.self.get(owner);
                if (own instanceof Map) return cast(own);
                Map<String, Object> m = c.host.scope(owner, c);
                if (m == null) throw new RuntimeException("нет объекта: " + owner);
                return m;
            }
            return c.local.containsKey(name) ? c.local : c.self;
        }
        @SuppressWarnings("unchecked")
        private List<Object> list(Object o) {
            if (o instanceof List) return (List<Object>) o;
            throw new RuntimeException("это не массив: " + name);
        }
        Object get(Ctx c) {
            Map<String, Object> m = map(c);
            Object v = m.get(name);
            if (v == null) {
                if (owner != null) throw new RuntimeException("переменная не задана: " + owner + "." + name);
                v = c.host.call(name, null, c);
            }
            for (N n : index) v = list(v).get((int) num(n.run(c)));
            return v;
        }
        void set(Ctx c, Object value) {
            Map<String, Object> m = map(c);
            if (index.isEmpty()) { m.put(name, value); return; }
            Object v = m.get(name);
            if (v == null) m.put(name, v = new ArrayList<>());
            for (int k = 0; k < index.size(); k++) {
                List<Object> l = list(v);
                int at = (int) num(index.get(k).run(c));
                while (l.size() <= at) l.add(0.0);
                if (k == index.size() - 1) l.set(at, value);
                else v = l.get(at);
            }
        }
    }

    private Ref ref(String first) {
        Ref r = new Ref();
        r.name = first;
        if (eat(".")) { r.owner = first; r.name = next(); }
        while (eat("[")) {
            r.index.add(expr(0));
            while (eat(",")) r.index.add(expr(0));
            need("]");
        }
        return r;
    }

    private static final String[] LEVELS = {" || or ", " && and ", " == != = < > <= >= ", " + - ", " * / % mod "};

    private N expr(int level) {
        if (level == 0) {
            N cond = binary(0);
            if (!eat("?")) return cond;
            N yes = expr(0);
            need(":");
            N no = expr(0);
            return c -> truth(cond.run(c)) ? yes.run(c) : no.run(c);
        }
        return binary(level);
    }

    private N binary(int level) {
        if (level == LEVELS.length) return unary();
        N left = binary(level + 1);
        while (!peek(0).isEmpty() && LEVELS[level].contains(" " + peek(0) + " ")) {
            String op = next();
            N a = left, b = binary(level + 1);
            left = c -> math(a.run(c), op, b.run(c));
        }
        return left;
    }

    private static Object math(Object a, String op, Object b) {
        if (op.equals("+") && a instanceof String && b instanceof String) return (String) a + b;
        if (op.equals("==") || op.equals("=")) return a.equals(b) ? 1.0 : 0.0;
        if (op.equals("!=")) return a.equals(b) ? 0.0 : 1.0;
        double x = num(a), y = num(b);
        switch (op) {
            case "+": return x + y;
            case "-": return x - y;
            case "*": return x * y;
            case "/": return x / y;
            case "%": case "mod": return x % y;
            case "<": return x < y ? 1.0 : 0.0;
            case ">": return x > y ? 1.0 : 0.0;
            case "<=": return x <= y ? 1.0 : 0.0;
            case ">=": return x >= y ? 1.0 : 0.0;
            case "&&": case "and": return x > 0.5 && y > 0.5 ? 1.0 : 0.0;
            default: return x > 0.5 || y > 0.5 ? 1.0 : 0.0;
        }
    }

    private N unary() {
        if (eat("-")) { N v = unary(); return c -> -num(v.run(c)); }
        if (eat("!") || eat("not")) { N v = unary(); return c -> truth(v.run(c)) ? 0.0 : 1.0; }
        String s = next();
        if (s.equals("{")) { // структура: { имя: значение, ... }
            List<String> keys = new ArrayList<>();
            List<N> values = new ArrayList<>();
            while (!eat("}")) {
                String k = next();
                if (k.startsWith("\"")) k = k.substring(1, k.length() - 1);
                need(":");
                keys.add(k);
                values.add(expr(0));
                if (!eat(",")) { need("}"); break; }
            }
            return c -> {
                Map<String, Object> m = new HashMap<>();
                for (int k = 0; k < keys.size(); k++) m.put(keys.get(k), values.get(k).run(c));
                return m;
            };
        }
        if (s.equals("(")) { N v = expr(0); need(")"); return v; }
        if (s.equals("[")) {
            List<N> items = new ArrayList<>();
            while (!eat("]")) { items.add(expr(0)); if (!eat(",")) { need("]"); break; } }
            return c -> { List<Object> l = new ArrayList<>(); for (N n : items) l.add(n.run(c)); return l; };
        }
        if (s.charAt(0) == '$') { double d = 0xff000000 | Integer.parseInt(s.substring(1), 16); return c -> d; }
        if (Character.isDigit(s.charAt(0)) || s.charAt(0) == '.') { double d = Double.parseDouble(s); return c -> d; }
        if (s.charAt(0) == '"') { String v = s.substring(1, s.length() - 1); return c -> v; }
        if (!s.matches("[A-Za-z_]\\w*")) throw new RuntimeException("неожиданно: " + s);
        if (s.equals("alarm") && eat("[")) {
            N index = expr(0);
            need("]");
            return c -> c.self.getOrDefault("alarm" + (int) num(index.run(c)), -1.0);
        }
        if (eat("(")) {
            List<N> args = new ArrayList<>();
            while (!eat(")")) { args.add(expr(0)); if (!eat(",")) { need(")"); break; } }
            return c -> {
                Object[] v = new Object[args.size()];
                for (int k = 0; k < v.length; k++) v[k] = args.get(k).run(c);
                Fn fn = FUNCS.get(s);
                if (fn == null) return c.host.call(s, v, c);
                Ctx in = new Ctx(c.self, c.host);
                for (int k = 0; k < fn.params.size(); k++) in.local.put(fn.params.get(k), k < v.length ? v[k] : 0.0);
                fn.body.run(in);
                return in.result;
            };
        }
        Ref r = ref(s);
        return r::get;
    }
}
