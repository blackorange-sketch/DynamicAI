package io.github.blackorange.themekit;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// The formulas in the scripts of Xiaomi's themes: #name is a number, @name a text, and since the scripts are xml, { and } stand for
// less and greater and ** for "and". A value is a Double, a String or null. Nothing in them can reach beyond the variables
final class Formula {
    interface Names { Object get(String name); Object at(String name, int i); }

    interface Node { Object get(Names n); }

    private static final Map<String, Node> READY = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Node NOTHING = n -> null;

    static Object of(String s, Names n) { return parse(s).get(n); }
    static double num(String s, Names n) { return s == null ? 0 : num(of(s, n)); }

    static Node parse(String s) {
        Node e = READY.get(s);
        if (e == null) {
            try { Formula f = new Formula(s); e = f.or(); } catch (RuntimeException x) { e = NOTHING; }
            READY.put(s, e);
        }
        return e;
    }

    static double num(Object o) {
        if (o instanceof Double) return (Double) o;
        if (o == null) return 0;
        try { return Double.parseDouble(String.valueOf(o).trim()); } catch (NumberFormatException e) { return 0; }
    }

    static String text(Object o) {
        if (o == null) return "";
        if (!(o instanceof Double)) return String.valueOf(o);
        double d = (Double) o;
        return d == Math.rint(d) && Math.abs(d) < 1e15 ? String.valueOf((long) d) : String.valueOf(d);
    }

    private final String s;
    private int i;
    private Formula(String s) { this.s = s; }

    private boolean eat(String t) {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        if (!s.startsWith(t, i)) return false;
        i += t.length();
        return true;
    }

    private static Double yes(boolean b) { return b ? 1.0 : 0.0; }

    private Node or() {
        Node a = and();
        while (eat("||")) { Node x = a, y = and(); a = n -> yes(num(x.get(n)) > 0 || num(y.get(n)) > 0); }
        return a;
    }

    private Node and() {
        Node a = compare();
        while (eat("**") || eat("&&")) { Node x = a, y = compare(); a = n -> yes(num(x.get(n)) > 0 && num(y.get(n)) > 0); }
        return a;
    }

    private static final String[][] SIGNS = {{"==", "=="}, {"!=", "!="}, {"{=", "<="}, {"<=", "<="}, {"}=", ">="}, {">=", ">="}, {"{", "<"}, {"<", "<"}, {"}", ">"}, {">", ">"}};

    private Node compare() {
        Node a = sum();
        for (boolean more = true; more; ) {
            more = false;
            for (String[] g : SIGNS) if (eat(g[0])) {
                Node x = a, y = sum();
                String op = g[1];
                a = n -> {
                    Object p = x.get(n), q = y.get(n);
                    if (p instanceof String && q instanceof String && (op.equals("==") || op.equals("!="))) return yes(p.equals(q) == op.equals("=="));
                    double c = num(p) - num(q);
                    boolean same = Math.abs(c) < 1e-5;
                    return yes(op.equals("==") ? same : op.equals("!=") ? !same : op.equals("<=") ? c < 0 || same : op.equals(">=") ? c > 0 || same : op.equals("<") ? c < 0 && !same : c > 0 && !same);
                };
                more = true;
                break;
            }
        }
        return a;
    }

    private Node sum() {
        Node a = product();
        while (true) {
            if (eat("+")) { Node x = a, y = product(); a = n -> { Object p = x.get(n), q = y.get(n); return p instanceof String || q instanceof String ? (Object) (text(p) + text(q)) : (Object) (num(p) + num(q)); }; }
            else if (eat("-")) { Node x = a, y = product(); a = n -> num(x.get(n)) - num(y.get(n)); }
            else return a;
        }
    }

    private Node product() {
        Node a = unary();
        while (true) {
            eat("");
            if (s.startsWith("**", i)) return a;
            if (eat("*")) { Node x = a, y = unary(); a = n -> num(x.get(n)) * num(y.get(n)); }
            else if (eat("/")) { Node x = a, y = unary(); a = n -> { double d = num(y.get(n)); return d == 0 ? 0.0 : num(x.get(n)) / d; }; }
            else if (eat("%")) { Node x = a, y = unary(); a = n -> { double d = num(y.get(n)); return d == 0 ? 0.0 : num(x.get(n)) % d; }; }
            else return a;
        }
    }

    private Node unary() {
        if (eat("-")) { Node x = unary(); return n -> -num(x.get(n)); }
        if (eat("+")) return unary();
        eat("");
        if (!s.startsWith("!=", i) && eat("!")) { Node x = unary(); return n -> yes(num(x.get(n)) <= 0); }
        return one();
    }

    private String word() {
        int a = i;
        while (i < s.length() && (Character.isLetterOrDigit(s.charAt(i)) || s.charAt(i) == '_' || s.charAt(i) == '.')) i++;
        return s.substring(a, i);
    }

    private Node one() {
        eat("");
        if (i >= s.length()) throw new IllegalStateException();
        char c = s.charAt(i);
        if (c == '(') { i++; Node a = or(); eat(")"); return a; }
        if (c == '\'') {
            StringBuilder b = new StringBuilder();
            for (i++; i < s.length() && s.charAt(i) != '\''; i++) { if (s.charAt(i) == '\\' && i + 1 < s.length()) { i++; b.append(s.charAt(i) == 'n' ? '\n' : s.charAt(i)); } else b.append(s.charAt(i)); }
            i++;
            String t = b.toString();
            return n -> t;
        }
        if (c == '#' || c == '@' || c == '$') {
            while (i < s.length() && "#@$".indexOf(s.charAt(i)) >= 0) i++; // some write it twice
            String name = word();
            if (eat("[")) {
                Node x = or();
                eat("]");
                return c == '@' ? n -> { Object o = n.at(name, (int) num(x.get(n))); return o == null ? null : text(o); } : n -> n.at(name, (int) num(x.get(n)));
            }
            return c == '@' ? n -> { Object o = n.get(name); return o == null ? null : text(o); } : c == '#' ? n -> { Object o = n.get(name); return o == null ? null : (Object) num(o); } : n -> n.get(name);
        }
        if (Character.isDigit(c) || c == '.') {
            int a = i;
            while (i < s.length() && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) i++;
            double d = Double.parseDouble(s.substring(a, i));
            return n -> d;
        }
        String f = word();
        if (f.isEmpty()) throw new IllegalStateException();
        List<Node> l = new ArrayList<>();
        if (!eat("(")) return n -> n.get(f);
        if (!eat(")")) { do l.add(or()); while (eat(",")); eat(")"); }
        return call(f, l.toArray(new Node[0]));
    }

    private static Node call(String f, Node[] a) {
        if (f.equals("ifelse")) return n -> { int k = 0; for (; k + 1 < a.length; k += 2) if (num(a[k].get(n)) > 0) return a[k + 1].get(n); return k < a.length ? a[k].get(n) : null; };
        if (f.equals("isnull")) return n -> yes(a[0].get(n) == null);
        if (f.equals("eval") || f.equals("preciseeval")) return n -> { Object o = a[0].get(n); return o == null ? null : String.valueOf(o).length() > 200 ? null : of(String.valueOf(o), n); };
        return n -> {
            Object[] v = new Object[a.length];
            for (int k = 0; k < v.length; k++) v[k] = a[k].get(n);
            return function(f, v);
        };
    }

    private static Object function(String f, Object[] v) {
        double x = v.length > 0 ? num(v[0]) : 0, y = v.length > 1 ? num(v[1]) : 0;
        String s = v.length > 0 ? text(v[0]) : "", t = v.length > 1 ? text(v[1]) : "";
        switch (f) {
            case "eq": return yes(Math.abs(x - y) < 1e-5);
            case "ne": return yes(Math.abs(x - y) >= 1e-5);
            case "gt": return yes(x > y);
            case "ge": return yes(x >= y);
            case "lt": return yes(x < y);
            case "le": return yes(x <= y);
            case "eqs": return yes(s.equals(t));
            case "not": return yes(x <= 0);
            case "int": return (double) (long) x;
            case "round": return (double) Math.round(x);
            case "floor": return Math.floor(x);
            case "ceil": return Math.ceil(x);
            case "abs": return Math.abs(x);
            case "sin": return Math.sin(x);
            case "cos": return Math.cos(x);
            case "tan": return Math.tan(x);
            case "asin": return Math.asin(x);
            case "acos": return Math.acos(x);
            case "atan": return Math.atan(x);
            case "sqrt": return x < 0 ? 0.0 : Math.sqrt(x);
            case "pow": return Math.pow(x, y);
            case "log": case "ln": return x <= 0 ? 0.0 : Math.log(x);
            case "rand": return Math.random();
            case "digit": return y < 1 ? -1.0 : (double) ((long) (Math.abs(x) / Math.pow(10, y - 1)) % 10);
            case "min": { double m = x; for (Object o : v) m = Math.min(m, num(o)); return m; }
            case "max": { double m = x; for (Object o : v) m = Math.max(m, num(o)); return m; }
            case "len": return (double) s.length();
            case "substr": { int a = Math.max(0, Math.min(s.length(), (int) y)), b = v.length > 2 ? Math.max(a, Math.min(s.length(), a + (int) num(v[2]))) : s.length(); return s.substring(a, b); }
            case "strIsEmpty": return yes(s.isEmpty());
            case "strContains": return yes(s.contains(t));
            case "strStartsWith": return yes(s.startsWith(t));
            case "strEndsWith": return yes(s.endsWith(t));
            case "strIndexOf": return (double) s.indexOf(t);
            case "strLastIndexOf": return (double) s.lastIndexOf(t);
            case "strToLowerCase": return s.toLowerCase(Locale.getDefault());
            case "strToUpperCase": return s.toUpperCase(Locale.getDefault());
            case "strTrim": return s.trim();
            case "strReplace": case "strReplaceAll": return v.length < 3 || t.isEmpty() ? s : s.replace(t, text(v[2]));
            case "strReplaceFirst": { int k = t.isEmpty() ? -1 : s.indexOf(t); return k < 0 || v.length < 3 ? s : s.substring(0, k) + text(v[2]) + s.substring(k + t.length()); }
            case "formatDate": return date(s, (long) y);
            case "argb": case "rgb": { int k = v.length > 3 ? 1 : 0; return String.format(Locale.ROOT, "#%02x%02x%02x%02x", k == 0 ? 255 : byteOf(v[0]), byteOf(v[k]), byteOf(v.length > k + 1 ? v[k + 1] : null), byteOf(v.length > k + 2 ? v[k + 2] : null)); }
            default: return null;
        }
    }

    private static int byteOf(Object o) { return Math.max(0, Math.min(255, (int) num(o))); }

    // the letters Android knows; the moon calendar and the like, which only Xiaomi has, are left out
    static String date(String format, long at) {
        if (format.isEmpty()) return "";
        try {
            StringBuilder f = new StringBuilder();
            boolean said = false;
            for (int k = 0; k < format.length(); k++) {
                char c = format.charAt(k);
                if (c == '\'') said = !said;
                if (said || "Netf".indexOf(c) < 0) f.append(c);
            }
            return new java.text.SimpleDateFormat(f.toString(), Locale.getDefault()).format(new java.util.Date(at));
        } catch (IllegalArgumentException e) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(at);
            return String.format(Locale.getDefault(), "%tR", c);
        }
    }
}
