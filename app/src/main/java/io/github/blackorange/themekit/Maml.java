package io.github.blackorange.themekit;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import org.w3c.dom.Element;
import org.w3c.dom.Node;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// Plays the scripts that draw lock screens, clocks and moving wallpapers of Xiaomi's themes: time, date, battery, pictures, shapes
// and their animations. It only draws: commands that would start something on the phone, notifications and music are left out
public final class Maml implements Formula.Names {
    // ---- the files of a script, kept under names of our own

    public static String name(String path) {
        try {
            StringBuilder b = new StringBuilder();
            for (byte x : java.security.MessageDigest.getInstance("SHA-1").digest(path.getBytes("UTF-8"))) b.append(String.format("%02x", x));
            return b.toString();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    static byte[] bytes(File f) throws java.io.IOException {
        byte[] b = new byte[(int) f.length()];
        try (java.io.DataInputStream i = new java.io.DataInputStream(new java.io.FileInputStream(f))) { i.readFully(b); }
        return b;
    }

    private final File dir;
    private File file(String path) { while (path.startsWith("/") || path.startsWith("./")) path = path.substring(path.startsWith("/") ? 1 : 2); return new File(dir, name(path)); }

    // ---- elements

    private static final class El {
        String tag;
        final Map<String, String> a = new HashMap<>();
        final List<El> in = new ArrayList<>();
        final List<Anim> anims = new ArrayList<>();
        String get(String... names) { for (String n : names) { String v = a.get(n); if (v != null) return v; } return null; }
        boolean is(String... tags) { for (String t : tags) if (tag.equals(t)) return true; return false; }
        // a variable
        boolean seen;
        Object old;
        El over;            // what it lies in
        Boolean pressable;
        int kind = -1;      // what it tells: see CLOCK, DATE, WEATHER
    }

    private static final class Anim {
        El el;
        String kind;
        List<El> keys = new ArrayList<>();
        double[] time;
        boolean loop, on, first = true, fresh; // fresh: waits for its first command and changes nothing till then
        long start, delay;
        double from, to = -1, at; // to < 0: to the end
        boolean ended;
        double length() { return time.length == 0 ? 0 : time[time.length - 1]; }
    }

    private final El root;
    private final Map<String, El> named = new HashMap<>();
    private final Map<String, El> functions = new HashMap<>();
    private final Map<String, Object> vars = new HashMap<>();
    private final Map<String, Boolean> shown = new HashMap<>();
    private final List<Anim> all = new ArrayList<>();
    private static final class Later { long at; El e; }
    private final List<Later> later = new ArrayList<>();
    final float width;                       // of the field the script is written for
    public float whole;                             // height of the whole screen in its units, for a clock that fills only a part of it
    public float w, h, k = 1;                       // the field and its scale on the screen
    private long now, wall, begun = -1;
    public int battery = 80;
    public boolean charging, hours24 = true;
    public Bitmap wallpaper;
    private final Map<Integer, Bitmap> blurred = new HashMap<>();
    private long sign;                       // of what was drawn: the same as before means nothing to redraw
    private Canvas c;
    private int depth, pressed;
    public boolean told;                            // something that shows the time was drawn
    public float bottom;                            // its lower edge, in pixels
    public boolean still;                           // drawn once a minute: seconds would stand
    private float down;                      // how far the groups around have moved it

    // sub: folder of the script inside dir's names
    public Maml(File dir, Locale l) throws Exception {
        this.dir = dir;
        String lang = l.getLanguage(), land = lang + "_" + l.getCountry();
        File f = null;
        for (String n : new String[]{"manifest_" + land + ".xml", "manifest_" + lang + ".xml", "manifest_en_US.xml", "manifest_en.xml", "manifest.xml"}) if (f == null && file(n).exists()) f = file(n);
        if (f == null) throw new java.io.IOException("no manifest");
        root = read(xml(f));
        for (String n : new String[]{"config.xml", "config_en_US.xml", "config_en.xml", "config_" + lang + ".xml", "config_" + land + ".xml"}) if (file(n).exists()) try { defaults(xml(file(n))); } catch (Exception ignored) {}
        for (String n : new String[]{"strings/strings.xml", "strings/strings_en_US.xml", "strings/strings_en.xml", "strings/strings_" + lang + ".xml", "strings/strings_" + land + ".xml"}) if (file(n).exists()) try { strings(xml(file(n))); } catch (Exception ignored) {}
        float sw = (float) Formula.num(root.get("screenWidth"));
        width = sw < 100 ? 1080 : sw;
        index(root);
        empty(root);
        chosen(root);
    }

    // Weather, music and notifications belong to Xiaomi's own apps. What they would fill stays empty here, and so do the variables
    // made of them: a text or a picture that depends on one is not drawn, or a lonely "°C" would hang there
    private final java.util.Set<String> hollow = new java.util.HashSet<>();
    private static final java.util.regex.Pattern NAME = java.util.regex.Pattern.compile("[#@]+([A-Za-z_][A-Za-z0-9_]*)");

    private boolean hollow(String s) {
        if (s == null) return false;
        boolean r = false;
        for (java.util.regex.Matcher m = NAME.matcher(s); m.find(); ) { if (filled.contains(m.group(1))) return false; r |= hollow.contains(m.group(1)); } // many ask several sources in turn: one that answers is enough
        return r;
    }

    private final java.util.Set<String> filled = new java.util.HashSet<>();

    // Weather for the script. Each row is a day, today first; the keys are Xiaomi's columns: city_name, temperature, weather_type,
    // description, temperature_range, tmphighs, tmplows, humidity, wind, pressure, sunrise, sunset, temperature_unit. Empty: none
    public void weather(List<Map<String, Object>> days) {
        filled.clear();
        hollow.clear();
        fill(root, days == null ? new ArrayList<>() : days);
        for (int i = 0, had = -1; i < 6 && had != filled.size(); i++) { had = filled.size(); passOn(root); }
        empty(root);
        hollow.removeAll(filled);
        forget(root);
    }
    private void forget(El e) { e.kind = -1; for (El x : e.in) forget(x); }

    private void fill(El e, List<Map<String, Object>> days) {
        if (e.is("ContentProviderBinder") && String.valueOf(e.get("uri", "uriFormat")).startsWith("content://weather/") && !String.valueOf(e.get("uri")).endsWith("/raw")) {
            set(e.get("countName"), (double) days.size());
            for (El x : e.in) if (x.is("Variable") && x.get("name") != null) {
                String col = x.get("column"), t = String.valueOf(x.get("type")), n = x.get("name");
                boolean text = t.startsWith("string");
                if (t.endsWith("[]")) {
                    Object[] r = new Object[days.size()];
                    boolean any = false;
                    for (int i = 0; i < r.length; i++) { Object v = days.get(i).get(col); any |= v != null; r[i] = v == null ? null : text ? Formula.text(v) : (Object) Formula.num(v); }
                    if (any) { set(n, r); filled.add(n); } else set(n, null);
                    continue;
                }
                int i = (int) Formula.num(x.get("row"));
                Object v = i < 0 || i >= days.size() ? null : days.get(i).get(col);
                if (v instanceof Integer) v = (double) (Integer) v;
                if (v == null) { if (!filled.contains(n)) set(n, null); continue; }
                set(n, text ? Formula.text(v) : (Object) Formula.num(v));
                filled.add(n);
            }
            if (!days.isEmpty()) for (El x : e.in) if (x.is("Trigger")) run(x);
        }
        for (El x : e.in) fill(x, days);
    }
    private void passOn(El e) {
        if (e.is("Var", "VariableCommand") && e.get("name") != null && e.get("expression") != null) for (java.util.regex.Matcher m = NAME.matcher(e.get("expression")); m.find(); ) if (filled.contains(m.group(1))) { filled.add(e.get("name")); break; }
        for (El x : e.in) passOn(x);
    }

    private void empty(El e) {
        binders(e);
        for (int i = 0, had = -1; i < 6 && had != hollow.size(); i++) { had = hollow.size(); spread(e); }
    }
    private void binders(El e) {
        if (e.is("ContentProviderBinder")) for (El x : e.in) if (x.is("Variable") && x.get("name") != null) hollow.add(x.get("name"));
        if (e.is("MusicControl") && e.get("name") != null) hollow.add(e.get("name"));
        for (El x : e.in) binders(x);
    }
    private void spread(El e) {
        if (e.is("Var", "VariableCommand") && e.get("name") != null && e.anims.isEmpty() && hollow(e.get("expression"))) hollow.add(e.get("name"));
        for (El x : e.in) spread(x);
    }

    // Some open with a page where a style is to be chosen, until a button has been pressed once. Nothing can be pressed here
    private void chosen(El e) {
        if (e.is("VariableCommand") && "true".equals(e.get("persist")) && e.get("expression") != null && get(e.get("name")) == null
                && e.get("expression").replace(" ", "").matches("(int)?\\(#" + java.util.regex.Pattern.quote(String.valueOf(e.get("name"))) + "\\+1\\)%2") && page(root, e.get("name"))) vars.put(e.get("name"), 1.0);
        for (El x : e.in) chosen(x);
    }
    private static boolean page(El e, String n) {
        String v = e.get("visibility");
        if (v != null && (v.replace(" ", "").equals("eq(#" + n + ",0)") || v.replace(" ", "").equals("#" + n + "==0"))) for (El x : e.in) if (x.is("Wallpaper")) return true;
        for (El x : e.in) if (page(x, n)) return true;
        return false;
    }

    private static Element xml(File f) throws Exception {
        String s = new String(bytes(f), "UTF-8").trim();
        while (s.startsWith("\uFEFF")) s = s.substring(1);
        s = s.replaceAll("(?s)<!DOCTYPE.*?>", ""); // no entities from outside
        javax.xml.parsers.DocumentBuilder b = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder();
        b.setErrorHandler(null);
        try { return b.parse(new ByteArrayInputStream(s.getBytes("UTF-8"))).getDocumentElement(); }
        catch (org.xml.sax.SAXException e) { // Xiaomi's reader forgives what xml does not: comments with dashes inside and the same attribute twice
            s = s.replaceAll("(?s)<!--.*?-->", "").replaceAll("&(?!(amp|lt|gt|quot|apos|#x?[0-9a-fA-F]+);)", "&amp;");
            StringBuffer o = new StringBuffer();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("<[A-Za-z][^<>\"']*(?:(?:\"[^\"]*\"|'[^']*')[^<>\"']*)*>").matcher(s);
            while (m.find()) m.appendReplacement(o, java.util.regex.Matcher.quoteReplacement(once(m.group())));
            m.appendTail(o);
            return b.parse(new ByteArrayInputStream(o.toString().getBytes("UTF-8"))).getDocumentElement();
        }
    }

    private static String once(String tag) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("([\\w:.-]+)\\s*=\\s*(\"[^\"]*\"|'[^']*')").matcher(tag);
        Map<String, String> a = new LinkedHashMap<>();
        while (m.find()) a.put(m.group(1), m.group(2).charAt(0) + m.group(2).substring(1, m.group(2).length() - 1).replace("<", "&lt;") + m.group(2).charAt(0));
        StringBuilder b = new StringBuilder(tag.replaceAll("(?s)^(<[\\w:.-]+).*$", "$1"));
        for (Map.Entry<String, String> e : a.entrySet()) b.append(' ').append(e.getKey()).append('=').append(e.getValue());
        return b.append(tag.endsWith("/>") ? "/>" : ">").toString();
    }

    private El read(Element x) {
        El e = new El();
        e.tag = x.getTagName();
        for (int i = 0; i < x.getAttributes().getLength(); i++) e.a.put(x.getAttributes().item(i).getNodeName(), x.getAttributes().item(i).getNodeValue());
        for (Node n = x.getFirstChild(); n != null; n = n.getNextSibling()) if (n instanceof Element) e.in.add(read((Element) n));
        return e;
    }

    private void defaults(Element x) {
        String id = x.getAttribute("id");
        if (!id.isEmpty() && x.hasAttribute("default")) vars.put(id, x.getAttribute("default"));
        for (Node n = x.getFirstChild(); n != null; n = n.getNextSibling()) if (n instanceof Element) defaults((Element) n);
    }

    private void strings(Element x) {
        for (Node n = x.getFirstChild(); n != null; n = n.getNextSibling()) if (n instanceof Element && !((Element) n).getAttribute("name").isEmpty()) {
            String v = ((Element) n).hasAttribute("value") ? ((Element) n).getAttribute("value") : n.getTextContent();
            vars.put(((Element) n).getAttribute("name"), v.replace("\\'", "'").replace("\\n", "\n"));
        }
    }

    private void index(El e) {
        String n = e.get("name");
        if (n != null && !e.is("VariableCommand", "Extra", "BinderCommand", "Variable")) { if (e.is("Function")) functions.put(n, e); else if (!named.containsKey(n) || !e.is("VariableAnimation")) named.put(n, e); }
        if (e.is("Var", "SetVar") && n != null && e.get("persist") != null && e.get("default") != null) vars.put(n, e.get("default"));
        for (El x : e.in) {
            x.over = e;
            if (x.tag.endsWith("Animation")) {
                Anim a = new Anim();
                a.el = x;
                a.kind = x.tag;
                for (El q : x.in) if (!q.is("Triggers", "Trigger")) a.keys.add(q);
                a.time = new double[a.keys.size()];
                for (int i = 0; i < a.time.length; i++) a.time[i] = Math.min(1e12, Formula.num(a.keys.get(i).get("time")));
                a.loop = !"false".equals(x.get("loop"));
                a.on = !"true".equals(x.get("initPause"));
                a.fresh = !a.on;
                a.delay = (long) Formula.num(x.get("delay"));
                e.anims.add(a);
                all.add(a);
                if (x.get("name") != null) named.put(x.get("name"), x);
            }
            index(x);
        }
    }

    // ---- variables

    @Override public Object get(String n) {
        Object o = vars.get(n);
        if (o != null) return o;
        switch (n) {
            case "screen_width": case "view_width": return (double) w;
            case "view_height": return (double) h;
            case "screen_height": return (double) (whole > 0 ? whole : h);
            case "raw_screen_width": return (double) w * k;
            case "raw_screen_height": return (double) (whole > 0 ? whole : h) * k;
            case "time": return (double) now;
            case "time_sys": return (double) wall;
            case "time_format": return hours24 ? 1.0 : 0.0;
            case "battery_level": return (double) battery;
            case "battery_state": return charging ? battery >= 100 ? 3.0 : 1.0 : battery <= 10 ? 2.0 : 0.0;
            case "hour24": return field(Calendar.HOUR_OF_DAY);
            case "hour12": { double x = field(Calendar.HOUR); return x == 0 ? 12.0 : x; }
            case "hour": return field(Calendar.HOUR_OF_DAY);
            case "minute": return field(Calendar.MINUTE);
            case "second": return field(Calendar.SECOND);
            case "msec": return field(Calendar.MILLISECOND);
            case "ampm": return field(Calendar.AM_PM);
            case "day_of_week": return field(Calendar.DAY_OF_WEEK);
            case "date": return field(Calendar.DATE);
            case "month": return field(Calendar.MONTH);
            case "month1": return field(Calendar.MONTH) + 1;
            case "year": return field(Calendar.YEAR);
            case "frame_rate": return 60.0;
            case "__darkmode": case "darkmode": return 1.0;
            case "next_alarm_time": return "";
            case "__miui_version_code": return 14.0;
        }
        return null;
    }

    @Override public Object at(String n, int i) {
        Object o = vars.get(n);
        return o instanceof Object[] && i >= 0 && i < ((Object[]) o).length ? ((Object[]) o)[i] : o instanceof Object[] ? null : o;
    }

    private Calendar cal = Calendar.getInstance();
    private double field(int f) { return cal.get(f); }

    private double num(El e, String a, double or) { String s = e.a.get(a); return s == null || s.isEmpty() ? or : Formula.num(s, this); }
    private double num(El e, String a) { return num(e, a, 0); }
    private String text(El e, String plain, String formula) {
        String s = e.a.get(formula);
        if (s != null) return Formula.text(Formula.of(s, this));
        s = e.a.get(plain);
        return s == null ? null : s.startsWith("@") ? Formula.text(get(s.substring(1))) : s.replace("\\n", "\n");
    }

    private boolean seen(El e) {
        String n = e.get("name");
        Boolean b = n == null ? null : shown.get(n);
        if (b != null && !b) return false;
        String v = e.get("visibility");
        return v == null || v.equals("true") || !v.equals("false") && Formula.num(v, this) > 0;
    }

    private void set(String n, Object v) { if (n != null) { if (v == null) vars.remove(n); else vars.put(n, v); } }

    private Object typed(El e, Object v) {
        String t = e.get("type");
        boolean s = t != null && t.startsWith("string");
        return v == null ? null : s ? Formula.text(v) : t == null && v instanceof String && !((String) v).matches("-?[0-9.]+") ? (Object) 0.0 : v instanceof Object[] ? v : (Object) Formula.num(v);
    }

    private void variable(El e) {
        String n = e.get("name"), x = e.get("expression"), t = e.get("type");
        Object v = null;
        if (!e.anims.isEmpty()) { v = value(e.anims.get(0), 0, "value", 0); }
        else if (e.get("values") != null) {
            if (e.seen && "true".equals(e.get("const"))) return;
            List<String> l = split(e.get("values"));
            Object[] r = new Object[l.size()];
            for (int i = 0; i < r.length; i++) r[i] = typed(e, Formula.of(l.get(i), this));
            set(n, r);
            e.seen = true;
            return;
        } else if (t != null && t.endsWith("[]") && n != null) {
            Object o = vars.get(n);
            int size = Math.max(1, Math.min(2000, (int) num(e, "size", 1))), i = (int) num(e, "index");
            Object[] r = o instanceof Object[] ? (Object[]) o : new Object[size];
            vars.put(n, r);
            if (x != null && i >= 0 && i < r.length) r[i] = typed(e, Formula.of(x, this));
            return;
        } else if (x != null) {
            if (e.seen && "true".equals(e.get("const"))) return;
            v = typed(e, Formula.of(x, this));
        } else return;
        set(n, v);
        double edge = Formula.num(e.get("threshold", "threhold"));
        boolean fire = e.seen && (v instanceof String ? !v.equals(e.old) : Math.abs(Formula.num(v) - Formula.num(e.old)) >= Math.max(edge, 1e-6));
        if (!e.seen || fire) e.old = v;
        e.seen = true;
        if (fire) for (El q : e.in) if (q.is("Trigger")) run(q); else if (q.is("Triggers")) for (El z : q.in) run(z);
    }

    private static List<String> split(String s) {
        List<String> l = new ArrayList<>();
        int d = 0, from = 0;
        boolean said = false;
        for (int i = 0; i < s.length(); i++) {
            char x = s.charAt(i);
            if (x == '\'') said = !said;
            else if (!said && x == '(') d++;
            else if (!said && x == ')') d--;
            else if (!said && d == 0 && x == ',') { l.add(s.substring(from, i).trim()); from = i + 1; }
        }
        l.add(s.substring(from).trim());
        return l;
    }

    private void array(El e) {
        List<El> items = new ArrayList<>();
        for (El x : e.in) if (x.is("Items")) items.addAll(x.in);
        for (El x : e.in) if (x.is("Vars")) for (El v : x.in) {
            int i = (int) num(v, "index");
            if (i < 0 || i >= items.size()) continue;
            El it = items.get(i);
            Object o = it.get("expression") != null ? Formula.of(it.get("expression"), this) : it.get("value");
            boolean s = e.get("type") != null && e.get("type").startsWith("string");
            set(v.get("name"), o == null ? null : s ? Formula.text(o) : (Object) Formula.num(o));
        }
    }

    // ---- animations

    private double ease(String n, double t) {
        if (n == null || t <= 0 || t >= 1) return Math.max(0, Math.min(1, t));
        int paren = n.indexOf('(');
        if (paren > 0) n = n.substring(0, paren);
        String kind = n.replaceAll("Ease(In|Out|InOut|OutIn)$", ""), way = n.substring(Math.min(n.length(), kind.length()));
        switch (way) {
            case "EaseIn": return in(kind, t);
            case "EaseOut": return 1 - in(kind, 1 - t);
            case "EaseInOut": return t < .5 ? in(kind, 2 * t) / 2 : 1 - in(kind, 2 - 2 * t) / 2;
            case "EaseOutIn": return t < .5 ? (1 - in(kind, 1 - 2 * t)) / 2 : .5 + in(kind, 2 * t - 1) / 2;
        }
        return t;
    }

    private static double in(String kind, double t) {
        switch (kind) {
            case "Quad": return t * t;
            case "Cubic": return t * t * t;
            case "Quart": return t * t * t * t;
            case "Quint": return t * t * t * t * t;
            case "Sine": return 1 - Math.cos(t * Math.PI / 2);
            case "Expo": return Math.pow(2, 10 * (t - 1));
            case "Circ": return 1 - Math.sqrt(Math.max(0, 1 - t * t));
            case "Back": return t * t * (2.70158 * t - 1.70158);
            case "Elastic": return -Math.pow(2, 10 * (t - 1)) * Math.sin((t - 1 - .075) * 2 * Math.PI / .3);
            case "Bounce": { double u = 1 - t; return 1 - (u < 1 / 2.75 ? 7.5625 * u * u : u < 2 / 2.75 ? 7.5625 * (u -= 1.5 / 2.75) * u + .75 : u < 2.5 / 2.75 ? 7.5625 * (u -= 2.25 / 2.75) * u + .9375 : 7.5625 * (u -= 2.625 / 2.75) * u + .984375); }
            default: return t;
        }
    }

    // where the animation stands now
    private void tick(Anim a) {
        if (a.first) { a.first = false; a.start = now + a.delay; }
        if (!a.on) return;
        double t = now - a.start, len = a.length(), end = a.to >= 0 ? Math.min(a.to, 1e12) : len;
        if (t < 0) { a.at = a.from; return; }
        if (a.from > end) { t = a.from - t; if (t <= end) { a.at = end; end(a); } else a.at = t; return; } // played backwards
        t += a.from;
        if (t >= end) {
            if (a.loop && a.to < 0 && len > 0) { t = t % len; if (t < a.at) a.start = now - (long) t; } else { a.at = end; end(a); return; }
        }
        a.at = t;
    }

    private void end(Anim a) {
        a.on = false;
        if (a.ended) return;
        a.ended = true;
        String n = a.el.get("name");
        if (n != null) vars.put(n + ".current_frame", -1.0);
        for (El q : a.el.in) if (q.is("Triggers")) for (El z : q.in) if (z.is("Trigger") && "end".equals(z.get("action"))) run(z); else {} else if (q.is("Trigger") && "end".equals(q.get("action"))) run(q);
    }

    // value of one of its attributes now; before: what stands before the first key
    private double value(Anim a, int unused, String attr, double before) {
        tick(a);
        int n = a.keys.size();
        if (n == 0) return before;
        for (int i = 0; i < n; i++) {
            if (a.at > a.time[i]) continue;
            double v = key(a.keys.get(i), attr);
            if (i == 0) return a.time[0] <= 0 ? v : before + (v - before) * ease(a.keys.get(0).get("easeType"), a.at / a.time[0]);
            double u = key(a.keys.get(i - 1), attr), d = a.time[i] - a.time[i - 1];
            return d <= 0 ? v : u + (v - u) * ease(a.keys.get(i - 1).get("easeType"), (a.at - a.time[i - 1]) / d);
        }
        return key(a.keys.get(n - 1), attr);
    }

    private double key(El e, String attr) { return num(e, attr); }

    private double animated(El e, String kind, String attr, double none) {
        double v = none;
        for (Anim a : e.anims) if (a.kind.equals(kind) && !a.fresh) v = value(a, 0, attr, none);
        return v;
    }

    private void play(Anim a, String how) {
        String s = how == null ? "play" : how.trim();
        int p = s.indexOf('(');
        List<String> l = p < 0 ? new ArrayList<>() : split(s.substring(p + 1, s.lastIndexOf(')') < p ? s.length() : s.lastIndexOf(')')));
        String verb = p < 0 ? s : s.substring(0, p);
        a.first = false;
        if (verb.equals("play") || verb.equals("loop")) a.fresh = false;
        switch (verb) {
            case "play": case "loop":
                a.from = l.isEmpty() ? 0 : Formula.num(l.get(0), this);
                a.to = l.size() < 2 ? -1 : Formula.num(l.get(1), this);
                a.loop = verb.equals("loop") || !"false".equals(a.el.get("loop")) && a.to < 0;
                a.start = now + (l.isEmpty() ? a.delay : 0);
                a.at = a.from;
                a.on = true;
                a.ended = false;
                if (a.el.get("name") != null) vars.put(a.el.get("name") + ".current_frame", 0.0);
                break;
            case "stop": a.on = false; a.at = 0; break;
            case "pause": a.on = false; break;
            case "resume": if (!a.on && !a.ended) { a.on = true; a.start = now - (long) (a.at - a.from); } break;
        }
    }

    private void play(String target, String how) {
        El e = named.get(target);
        if (e == null) return;
        if (e.tag.endsWith("Animation")) { for (Anim a : all) if (a.el == e) play(a, how); }
        else for (Anim a : e.anims) play(a, how);
    }

    // ---- triggers and commands: only what changes the picture

    private void run(El t) {
        if (depth > 12) return;
        String c0 = t.get("condition");
        if (c0 != null && Formula.num(c0, this) <= 0) return;
        depth++;
        try { for (El x : t.in) command(x); } finally { depth--; }
    }

    private void command(El x) {
        String q = x.get("condition"), d = x.get("delay");
        if (q != null && Formula.num(q, this) <= 0) return;
        if (d != null && Formula.num(d) > 0 && later.size() < 200) { Later l = new Later(); l.at = now + (long) Formula.num(d); l.e = x; later.add(l); return; }
        act(x);
    }

    private void act(El x) {
        String t = x.get("target");
        switch (x.tag) {
            case "VariableCommand": case "SetVar": {
                String e = x.get("expression", "value"), n = x.get("name", "var");
                Object v = e == null ? null : typed(x, Formula.of(e, this));
                if (x.get("index") != null && vars.get(n) instanceof Object[]) { Object[] r = (Object[]) vars.get(n); int i = (int) num(x, "index"); if (i >= 0 && i < r.length) r[i] = v; }
                else set(n, v);
                break;
            }
            case "AnimationCommand": if (t != null) for (String n : t.split(",")) play(n.trim(), x.get("command")); break;
            case "Command": {
                if (t == null) break;
                int p = t.lastIndexOf('.');
                String n = p < 0 ? t : t.substring(0, p), what = p < 0 ? "" : t.substring(p + 1), v = x.get("value");
                if (what.equals("animation")) play(n, v);
                else if (what.equals("visibility") && v != null) { Boolean had = shown.get(n); shown.put(n, v.equals("toggle") ? had != null && !had : v.equals("true") || !v.equals("false") && Formula.num(v, this) > 0); }
                break;
            }
            case "MultiCommand": case "IfCommand": run(x); break;
            case "LoopCommand": {
                int n = Math.max(0, Math.min(100, (int) num(x, "count")));
                String i = x.get("indexName");
                for (int j = 0; j < n; j++) { set(i, (double) j); depth++; try { if (depth < 12) for (El z : x.in) command(z); } finally { depth--; } }
                break;
            }
            case "FunctionCommand": { El f = functions.get(t); if (f != null) run(f); break; }
        }
    }

    // runs the first seconds unseen: the entrance is over and everything stands where it belongs
    public void settle(int ms, long real) {
        for (int t = 0; t <= ms; t += t < 4000 ? 50 : 250) { time(t, real); if (t == 0) event("init"); if (t == 50) event("resume"); bottom = 0; told = false; draw(null); }
    }

    // init, resume, pause: what the script does when its screen appears and goes
    public void event(String name) {
        for (El e : root.in) if (e.is("ExternalCommands", "Triggers")) for (El t : e.in) if (t.is("Trigger") && t.get("action") != null && java.util.Arrays.asList(t.get("action").split("\\s*,\\s*")).contains(name)) run(t);
    }

    // ---- a frame

    // the size of the screen in pixels
    public void size(int pw, int ph) { k = pw / width; w = width; h = ph / k; blurred.clear(); }

    public void time(long ms, long real) {
        if (begun < 0) begun = ms;
        now = ms - begun;
        wall = real;
        cal = Calendar.getInstance();
        cal.setTimeInMillis(real);
        for (int i = 0; i < later.size(); i++) if (later.get(i).at <= now) { El x = later.remove(i--).e; act(x); if (later.size() > 200) later.clear(); }
    }

    // null: only counts what would be drawn and returns its signature
    public long draw(Canvas on) {
        c = on;
        sign = 1469598103934665603L;
        down = 0;
        int keep = 0;
        if (c != null) { keep = c.save(); c.scale(k, k); }
        try { children(root, 1); } finally { if (c != null) c.restoreToCount(keep); }
        return sign;
    }

    public long nothing() { return 1469598103934665603L; }
    private void mark(double v) { sign = (sign ^ Double.doubleToLongBits(Math.rint(v * 4))) * 1099511628211L; }
    private void mark(String v) { sign = (sign ^ (v == null ? 0 : v.hashCode())) * 1099511628211L; }

    private void children(El p, float alpha) { // one odd element must not hide the rest
        for (El e : p.in) {
            float[] had = zones == null ? null : m.clone();
            try { element(e, alpha); } catch (RuntimeException ignored) {}
            if (had != null) m = had;
        }
    }

    // ---- what a touch means

    public static final int CLOCK = 1, DATE = 2, WEATHER = 3;
    private List<float[]> zones, buttons;    // left, top, right, bottom, kind; null: nobody asks
    private float[] m = {1, 0, 0, 1, 0, 0};  // from the element to the field: x = m0 * x + m2 * y + m4, y = m1 * x + m3 * y + m5
    private java.util.Set<String> ofDate, ofTime;

    private void move(float x, float y) { m[4] += m[0] * x + m[2] * y; m[5] += m[1] * x + m[3] * y; }
    private void turn(float deg, float sx, float sy, float px, float py) {
        move(px, py);
        double r = Math.toRadians(deg);
        float s = (float) Math.sin(r), o = (float) Math.cos(r), a = m[0], b = m[1], q = m[2], d = m[3];
        m[0] = (a * o + q * s) * sx; m[1] = (b * o + d * s) * sx; m[2] = (q * o - a * s) * sy; m[3] = (d * o - b * s) * sy;
        move(-px, -py);
    }
    private void zone(List<float[]> to, int kind, float x, float y, float ew, float eh) {
        float[] r = {1e9f, 1e9f, -1e9f, -1e9f, kind};
        for (int i = 0; i < 4; i++) {
            float px = x + (i & 1) * ew, py = y + (i >> 1) * eh, tx = m[0] * px + m[2] * py + m[4], ty = m[1] * px + m[3] * py + m[5];
            r[0] = Math.min(r[0], tx); r[1] = Math.min(r[1], ty); r[2] = Math.max(r[2], tx); r[3] = Math.max(r[3], ty);
        }
        r[0] = Math.max(0, r[0]); r[1] = Math.max(0, r[1]); r[2] = Math.min(w, r[2]); r[3] = Math.min(h, r[3]);
        if (r[2] - r[0] < 2 || r[3] - r[1] < 2 || (r[2] - r[0]) * (r[3] - r[1]) > w * h * .6f) return; // rain over everything is no sign of the weather
        for (int i = 0; i < 4; i++) r[i] *= k;
        to.add(r);
    }
    private void zone(El e, float x, float y, float ew, float eh) { if (zones != null && kind(e) > 0) zone(zones, kind(e), x, y, ew, eh); }

    private int kind(El e) {
        if (e.kind >= 0) return e.kind;
        if (ofDate == null) {
            ofDate = new java.util.HashSet<>(java.util.Arrays.asList("date", "month", "month1", "year", "day_of_week"));
            ofTime = new java.util.HashSet<>(java.util.Arrays.asList("hour", "hour12", "hour24", "minute", "second", "ampm"));
            for (int i = 0, had = -1; i < 6 && had != ofDate.size() + ofTime.size(); i++) { had = ofDate.size() + ofTime.size(); follow(root); }
        }
        boolean time = e.is("Time") || e.is("DateTime") && e.get("format", "formatExp") == null, date = false, sky = false;
        for (String q : new String[]{"src", "srcExp", "srcid", "srcIdExp", "text", "textExp", "paras", "string", "number", "expression", "format", "formatExp"}) {
            String v = e.get(q);
            if (v == null) continue;
            if (q.startsWith("src") && v.toLowerCase(Locale.ROOT).contains("weather")) sky = true;
            for (java.util.regex.Matcher r = NAME.matcher(v); r.find(); ) { String n = r.group(1); sky |= filled.contains(n); time |= ofTime.contains(n); date |= ofDate.contains(n); }
            if (v.contains("formatDate(")) { if (hours(v.replaceAll("[#@]\\w+|[A-Za-z]+\\(", ""))) time = true; else date = true; }
        }
        if (e.is("DateTime") && !time) { if (hours(String.valueOf(text(e, "format", "formatExp")).replaceAll("'[^']*'", ""))) time = true; else date = true; }
        return e.kind = sky ? WEATHER : time ? CLOCK : date ? DATE : 0;
    }
    private static boolean hours(String f) { return f.matches("(?s).*(H|h|mm|k).*"); }
    private void follow(El e) {
        String n = e.get("name"), v = e.get("expression");
        if (e.is("Var", "VariableCommand") && n != null && v != null) for (java.util.regex.Matcher r = NAME.matcher(v); r.find(); ) { if (ofTime.contains(r.group(1))) ofTime.add(n); if (ofDate.contains(r.group(1))) ofDate.add(n); }
        for (El x : e.in) follow(x);
    }
    // the theme says itself what some places open
    private static int opens(El e) {
        String p = String.valueOf(e.get("package")) + e.get("action") + e.get("class");
        if (e.is("IntentCommand", "Intent")) { if (p.contains("weather")) return WEATHER; if (p.contains("calendar")) return DATE; if (p.contains("deskclock")) return CLOCK; }
        for (El x : e.in) { int r = opens(x); if (r > 0) return r; }
        return 0;
    }

    // Places that open something: left, top, right, bottom in pixels and what. Later ones lie on top; everywhere else is the clock
    public List<float[]> areas() {
        List<float[]> l = new ArrayList<>();
        look();
        buttons.addAll(zones);
        for (float[] r : buttons) {
            boolean had = r[4] == CLOCK;
            if (had) for (float[] q : buttons) if (q[4] != CLOCK && q[0] < r[2] && r[0] < q[2] && q[1] < r[3] && r[1] < q[3] && size(q) > size(r)) had = false; // digits over a wide place of the date
            for (float[] q : l) had |= q[4] == r[4] && q[0] <= r[0] + 4 && q[1] <= r[1] + 4 && q[2] >= r[2] - 4 && q[3] >= r[3] - 4;
            if (!had) l.add(r);
        }
        java.util.Collections.sort(l, (a, b) -> Float.compare(size(b), size(a)));
        zones = buttons = null;
        return l;
    }
    private static float size(float[] r) { return (r[2] - r[0]) * (r[3] - r[1]); }
    private void look() { zones = new ArrayList<>(); buttons = new ArrayList<>(); m = new float[]{1, 0, 0, 1, 0, 0}; draw(null); }

    // what lies at this point: a text or picture nearby, or a place of the theme's own; the clock when nothing says otherwise
    public int at(float x, float y) {
        look();
        float best = 28 * k, size = 0;
        int r = 0;
        for (float[] q : zones) {
            float far = Math.max(Math.max(q[0] - x, x - q[2]), Math.max(0, Math.max(q[1] - y, y - q[3]))), s = (q[2] - q[0]) * (q[3] - q[1]);
            if (far < best || far == best && r > 0 && s < size) { best = far; size = s; r = (int) q[4]; }
        }
        if (r == 0 || r == CLOCK && best > 0) for (float[] q : buttons) if (x >= q[0] && x <= q[2] && y >= q[1] && y <= q[3]) r = (int) q[4];
        zones = buttons = null;
        return r == 0 ? CLOCK : r;
    }

    private void element(El e, float alpha) {
        switch (e.tag) {
            case "Var": case "Variable": case "SetVar": if (e.is("SetVar") && e.get("expression") == null) return; variable(e); return;
            case "VarArray": array(e); return;
            case "VariableBinders": for (El x : e.in) if (x.is("Var", "VarArray")) element(x, alpha); return;
            case "ContentProviderBinder": return;
            case "Image": case "ImageChars": case "ImageNumber": case "Time": case "DateTime": case "Text": case "Rectangle": case "Circle": case "Ellipse": case "Line": case "Arc": case "Wallpaper":
            case "Group": case "Layer": case "Button": case "Array": case "Normal": case "ElementGroup": break;
            default: return;
        }
        if (!seen(e)) { if (e.is("Group", "Layer")) vars(e); return; }
        float a = alpha * (float) Math.max(0, Math.min(1, num(e, "alpha", 255) / 255)) * (float) Math.max(0, Math.min(1, animated(e, "AlphaAnimation", "a", 255) / 255));
        if (a < .004f) { if (e.is("Group", "Layer")) vars(e); if (!e.is("Text")) return; }
        if (pressed > 0 && !e.is("Group", "Layer", "Array", "Normal", "Time", "DateTime", "ImageChars", "Button")) return; // buttons do not work on a wallpaper: only a clock that sits in one is drawn
        for (String q : new String[]{"src", "srcExp", "srcid", "text", "textExp", "paras"}) { String v = e.get(q); if (v != null && (hollow(v) || v.toLowerCase(Locale.ROOT).matches("(?s).*(finger|\\bfod).*"))) return; } // the phone shows its own sensor
        String cat = e.get("category");
        if (cat != null) { double st = (Double) get("battery_state"); if (cat.equals("Charging") ? st != 1 : cat.equals("BatteryFull") ? st != 3 : cat.equals("BatteryLow") ? st != 2 : cat.equals("Normal") && st != 0) return; }
        if (e.is("Image", "Rectangle", "Circle") && button(e)) return;
        if (e.is("Array")) {
            int n = Math.max(0, Math.min(200, (int) num(e, "count")));
            String i = e.get("indexName");
            for (int j = 0; j < n; j++) { set(i, (double) j); group(e, a); }
            return;
        }
        if (buttons != null && e.is("Button")) {
            float bw = (float) num(e, "w", num(e, "width")), bh = (float) num(e, "h", num(e, "height"));
            int o = opens(e);
            if (o > 0) zone(buttons, o, x(e) + shift(e.get("align", "alignH"), bw), y(e) + shift(e.get("alignV"), bh), bw, bh);
        }
        if (e.is("Group", "Layer", "Button", "Normal", "ElementGroup")) { int had = pressed; if (e.is("Button")) pressed++; try { group(e, a); } finally { pressed = had; } return; }
        if (e.is("Wallpaper")) { wall(e, a); return; }
        if (e.is("Rectangle", "Circle", "Ellipse", "Line", "Arc")) { shape(e, a); return; }
        if (e.is("Text", "DateTime") && !(e.is("DateTime") && e.get("src") != null)) { words(e, a); return; }
        if (e.is("Image")) { image(e, a); return; }
        row(e, a);
    }

    // the sign of something to press: it answers touches itself, or a small button lies over it. Digits of a clock are none
    private boolean button(El e) {
        if (e.pressable != null) return e.pressable;
        boolean r = false;
        String all0 = e.get("srcid") + e.get("srcExp") + e.get("src");
        if (!all0.matches("(?s).*(hour|minute|time|second|week|battery).*")) {
            for (El t : e.in) if ("true".equals(e.get("touchable")) && t.is("Trigger", "Triggers")) r = true;
            if (e.is("Image") && e.over != null) {
                Bitmap b = e.get("w") == null ? picture(text(e, "src", "srcExp")) : null;
                double iw = num(e, "w", b == null ? 0 : b.getWidth()), ih = num(e, "h", b == null ? iw : b.getHeight()), ix = num(e, "x") + shift(e.get("align", "alignH"), (float) iw) + iw / 2, iy = num(e, "y") + shift(e.get("alignV"), (float) ih) + ih / 2;
                if (iw < 420 && ih < 420) for (El q : e.over.in) if (q.is("Button")) {
                    double bw = num(q, "w"), bh = num(q, "h"), bx = num(q, "x") + shift(q.get("align", "alignH"), (float) bw) + bw / 2, by = num(q, "y") + shift(q.get("alignV"), (float) bh) + bh / 2;
                    if (bw < 420 && bh < 420 && Math.abs(bx - ix) < Math.max(bw, 60) / 2 && Math.abs(by - iy) < Math.max(bh, 60) / 2) r = true;
                }
            }
        }
        return e.pressable = r;
    }

    // variables of a hidden group live on
    private void vars(El e) { for (El x : e.in) try { if (x.is("Var", "VarArray")) element(x, 0); else if (x.is("Group", "Layer")) vars(x); } catch (RuntimeException ignored) {} }

    private float x(El e) { return (float) (num(e, "x", e.is("Image") ? num(e, "centerX") : 0) + animated(e, "PositionAnimation", "x", 0)); }
    private float y(El e) { return (float) (num(e, "y", e.is("Image") ? num(e, "centerY") : 0) + animated(e, "PositionAnimation", "y", 0)); }

    private static float shift(String align, float size) {
        if (align == null) return 0;
        String a = align.toLowerCase(Locale.ROOT);
        return a.equals("center") ? -size / 2 : a.equals("right") || a.equals("bottom") ? -size : 0;
    }

    // moves, turns and scales the field for an element of this size; the pivot is counted from its corner
    private void place(El e, float x, float y, float ew, float eh) {
        float turn = (float) (num(e, "rotation", num(e, "rotationZ")) + animated(e, "RotationAnimation", "angle", 0));
        float s = (float) num(e, "scale", 1), sx = (float) num(e, "scaleX", s), sy = (float) num(e, "scaleY", s);
        for (Anim q : e.anims) if (q.kind.equals("ScaleAnimation") && !q.fresh) { double v = q.keys.isEmpty() ? 1 : q.keys.get(0).get("value") != null ? value(q, 0, "value", 1) : 1; sx *= v; sy *= v; }
        float px = (float) num(e, "pivotX", e.is("Image", "Time", "ImageChars", "ImageNumber") && e.get("pivotX") == null && turn == 0 ? ew / 2 : 0), py = (float) num(e, "pivotY", e.is("Image", "Time", "ImageChars", "ImageNumber") && e.get("pivotY") == null && turn == 0 ? eh / 2 : 0);
        x += shift(e.get("align", "alignH"), ew);
        y += shift(e.get("alignV"), eh);
        mark(x); mark(y); mark(ew); mark(eh); mark(turn * 16); mark(sx * 400); mark(sy * 400);
        if (e.get("name") != null) { vars.put(e.get("name") + ".actual_x", (double) x); vars.put(e.get("name") + ".actual_y", (double) y); vars.put(e.get("name") + ".actual_w", (double) ew); vars.put(e.get("name") + ".actual_h", (double) eh); }
        if (zones != null) { move(x, y); if (turn != 0 || sx != 1 || sy != 1) turn(turn, sx, sy, px, py); }
        if (c == null) return;
        c.translate(x, y);
        if (turn != 0) c.rotate(turn, px, py);
        if (sx != 1 || sy != 1) c.scale(sx, sy, px, py);
    }

    private final Paint soft = new Paint();

    private void clock(float y, float height) { told = true; float b = down + y + height; if (b < h * .8f) bottom = Math.max(bottom, b * k); } // some keep a spare one below the screen

    private void group(El e, float a) {
        boolean plain = e.is("Normal") || e.is("Button") && !"true".equals(e.get("alignChildren"));
        float gw = (float) num(e, "w", num(e, "width")), gh = (float) num(e, "h", num(e, "height"));
        int keep = c == null ? 0 : c.save();
        float high = down;
        if (!plain) { place(e, x(e), y(e), gw, gh); down += y(e) + shift(e.get("alignV"), gh); }
        boolean layer = "true".equals(e.get("layered"));
        if (c != null && "true".equals(e.get("clip")) && gw > 0 && gh > 0) c.clipRect(0, 0, gw, gh);
        if (c != null && layer) { soft.setAlpha(Math.round(a * 255)); c.saveLayer(null, soft); }
        children(e, layer ? 1 : a);
        down = high;
        if (c != null) c.restoreToCount(keep);
    }

    // ---- pictures

    private static final long ROOM = 72L << 20;
    private long used;
    private final LinkedHashMap<String, Bitmap> pictures = new LinkedHashMap<>(64, .75f, true);
    private final Map<String, int[]> stretch = new HashMap<>(); // of nine-patches: x from, to, y from, to
    private final java.util.Set<String> missing = new java.util.HashSet<>();

    private Bitmap picture(String n) {
        if (n == null || n.isEmpty() || missing.contains(n)) return null;
        Bitmap b = pictures.get(n);
        if (b != null) return b;
        File f = file(n);
        try {
            if (f.exists()) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(f.getPath(), o);
                o.inJustDecodeBounds = false;
                if (o.outWidth > 0 && (long) o.outWidth * o.outHeight < 24_000_000L) b = BitmapFactory.decodeFile(f.getPath(), o);
                if (b != null && n.endsWith(".9.png")) stretch(n, bytes(f), b);
            }
        } catch (OutOfMemoryError | java.io.IOException ignored) {}
        if (b == null) { missing.add(n); return null; }
        pictures.put(n, b);
        used += 4L * b.getWidth() * b.getHeight();
        for (java.util.Iterator<Bitmap> i = pictures.values().iterator(); used > ROOM && i.hasNext(); ) { Bitmap old = i.next(); if (old == b) break; used -= 4L * old.getWidth() * old.getHeight(); i.remove(); }
        return b;
    }

    private void stretch(String n, byte[] png, Bitmap b) {
        java.nio.ByteBuffer q = java.nio.ByteBuffer.wrap(png);
        for (int i = 8; i + 12 <= png.length; i += 12 + Math.max(0, q.getInt(i))) if (png[i + 4] == 'n' && png[i + 5] == 'p' && png[i + 6] == 'T' && png[i + 7] == 'c') {
            int nx = png[i + 9], ny = png[i + 10], at = i + 8 + 32;
            if (nx >= 2 && ny >= 2) stretch.put(n, new int[]{q.getInt(at), q.getInt(at + 4 * nx - 4), q.getInt(at + 4 * nx), q.getInt(at + 4 * nx + 4 * ny - 4)});
            return;
        }
        stretch.put(n, new int[]{b.getWidth() / 2, b.getWidth() / 2 + 1, b.getHeight() / 2, b.getHeight() / 2 + 1});
    }

    private static final PorterDuff.Mode[] MODES = {PorterDuff.Mode.CLEAR, PorterDuff.Mode.SRC, PorterDuff.Mode.DST, PorterDuff.Mode.SRC_OVER, PorterDuff.Mode.DST_OVER, PorterDuff.Mode.SRC_IN, PorterDuff.Mode.DST_IN, PorterDuff.Mode.SRC_OUT, PorterDuff.Mode.DST_OUT,
            PorterDuff.Mode.SRC_ATOP, PorterDuff.Mode.DST_ATOP, PorterDuff.Mode.XOR, PorterDuff.Mode.ADD, PorterDuff.Mode.MULTIPLY, PorterDuff.Mode.SCREEN, PorterDuff.Mode.OVERLAY, PorterDuff.Mode.DARKEN, PorterDuff.Mode.LIGHTEN};

    private Paint paint(El e, float a) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setAlpha(Math.round(a * 255));
        String m = e.get("xfermode"), n = e.get("xfermodeNum");
        int i = -1;
        if (n != null) i = (int) Formula.num(n, this);
        else if (m != null) for (int j = 0; j < MODES.length; j++) if (MODES[j].name().equalsIgnoreCase(m)) i = j;
        if (i >= 0 && i < MODES.length && i != 3) p.setXfermode(new PorterDuffXfermode(MODES[i]));
        mark(a * 64); mark(i);
        return p;
    }

    private String numbered(String src, Object id) {
        String s = id == null ? "" : id instanceof Double ? String.valueOf((long) (double) (Double) id) : String.valueOf(id);
        int d = src.lastIndexOf('.');
        return d < 0 ? src + "_" + s : src.substring(0, d) + "_" + s + src.substring(d);
    }

    private void image(El e, float a) {
        String src = text(e, "src", "srcExp"), id = e.get("srcid", "srcIdExp"), type = e.get("srcType");
        if (type != null && !type.equals("ResourceImage")) return;
        for (Anim q : e.anims) if (q.kind.equals("SourcesAnimation") && !q.fresh) {
            tick(q);
            El now0 = null;
            for (int i = 0; i < q.keys.size() && now0 == null; i++) if (q.at <= q.time[i]) now0 = q.keys.get(i);
            if (now0 == null && !q.keys.isEmpty()) now0 = q.keys.get(q.keys.size() - 1);
            if (now0 != null) src = now0.get("src");
        }
        if (src == null || src.isEmpty()) return;
        if (id != null) src = numbered(src, Formula.of(id, this));
        Bitmap b = picture(src);
        if (b == null) return;
        String n = e.get("name");
        if (n != null) { vars.put(n + ".bmp_width", (double) b.getWidth()); vars.put(n + ".bmp_height", (double) b.getHeight()); }
        float bw = (float) num(e, "w", 0), bh = (float) num(e, "h", 0);
        if (bw <= 0 && bh <= 0) { bw = b.getWidth(); bh = b.getHeight(); } else if (bw <= 0) bw = b.getWidth() * bh / b.getHeight(); else if (bh <= 0) bh = b.getHeight() * bw / b.getWidth();
        for (Anim q : e.anims) if (q.kind.equals("SizeAnimation") && !q.fresh) { bw = (float) value(q, 0, "w", 0); bh = (float) value(q, 0, "h", 0); }
        int keep = c == null ? 0 : c.save();
        float ix = x(e), iy = y(e);
        place(e, ix, iy, bw, bh);
        mark(src);
        zone(e, 0, 0, bw, bh);
        if (id != null && id.matches("(?s).*#(hour|minute).*")) clock(iy + shift(e.get("alignV"), bh), bh);
        List<El> masks = new ArrayList<>();
        for (El m : e.in) if (m.is("Mask")) masks.add(m);
        Paint p = paint(e, a);
        if (c != null && !masks.isEmpty()) { c.saveLayer(null, p); p = new Paint(Paint.FILTER_BITMAP_FLAG); }
        if (c != null) picture(b, stretch.get(src), bw, bh, p);
        for (El m : masks) {
            String s = text(m, "src", "srcExp");
            Bitmap mb = picture(s);
            if (mb == null) continue;
            float mw = (float) num(m, "w", mb.getWidth()), mh = (float) num(m, "h", mb.getHeight());
            int kept = c == null ? 0 : c.save();
            place(m, x(m), y(m), mw, mh);
            Paint in = new Paint(Paint.FILTER_BITMAP_FLAG);
            in.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            if (c != null) { c.saveLayer(null, in); c.drawBitmap(mb, null, new RectF(0, 0, mw, mh), null); c.restoreToCount(kept); }
        }
        if (c != null) c.restoreToCount(keep);
    }

    private void picture(Bitmap b, int[] nine, float bw, float bh, Paint p) {
        if (nine == null || bw == b.getWidth() && bh == b.getHeight()) { c.drawBitmap(b, null, new RectF(0, 0, bw, bh), p); return; }
        float r = Math.min(1, Math.min(bw / (nine[0] + b.getWidth() - nine[1] + 1f), bh / (nine[2] + b.getHeight() - nine[3] + 1f)));
        int[] sx = {0, nine[0], nine[1], b.getWidth()}, sy = {0, nine[2], nine[3], b.getHeight()};
        float[] tx = {0, nine[0] * r, bw - (b.getWidth() - nine[1]) * r, bw}, ty = {0, nine[2] * r, bh - (b.getHeight() - nine[3]) * r, bh};
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) if (sx[i + 1] > sx[i] && sy[j + 1] > sy[j] && tx[i + 1] > tx[i] && ty[j + 1] > ty[j]) c.drawBitmap(b, new Rect(sx[i], sy[j], sx[i + 1], sy[j + 1]), new RectF(tx[i], ty[j], tx[i + 1], ty[j + 1]), p);
    }

    // a row of pictures: the time by default
    private void row(El e, float a) {
        String src = text(e, "src", "srcExp"), s;
        if (src == null) return;
        if (e.is("Time", "DateTime")) { String f = text(e, "format", "formatExp"); s = Formula.date(f == null || f.isEmpty() ? hours24 ? "HH:mm" : "h:mm" : plain(f), wall); }
        else if (e.is("ImageNumber")) s = Formula.text((double) (long) Formula.num(e.get("number") == null ? e.get("expression") : e.get("number"), this));
        else { s = e.get("string") != null ? Formula.text(Formula.of(e.get("string"), this)) : text(e, "text", "textExp"); }
        if (s == null) return;
        Map<Character, String> other = new HashMap<>();
        other.put(':', "dot");
        if (e.get("charNameMap") != null) for (String q : e.get("charNameMap").split(",")) if (q.length() > 1) other.put(q.charAt(0), q.substring(1));
        List<Bitmap> l = new ArrayList<>();
        float space = (float) num(e, "space"), tw = 0, th = 0;
        for (char ch : s.toCharArray()) {
            Bitmap b = picture(numbered(src, other.containsKey(ch) ? other.get(ch) : String.valueOf(ch)));
            if (b == null) continue;
            tw += b.getWidth() + (l.isEmpty() ? 0 : space);
            th = Math.max(th, b.getHeight());
            l.add(b);
        }
        if (l.isEmpty()) return;
        String n = e.get("name");
        if (n != null) { vars.put(n + ".bmp_width", (double) tw); vars.put(n + ".bmp_height", (double) th); }
        float fit = num(e, "w") > 0 ? (float) num(e, "w") / tw : num(e, "h") > 0 ? (float) num(e, "h") / th : 1;
        int keep = c == null ? 0 : c.save();
        place(e, x(e), y(e), tw * fit, th * fit);
        mark(s);
        zone(e, 0, 0, tw * fit, th * fit);
        if (!e.is("ImageNumber")) clock(y(e) + shift(e.get("alignV"), th * fit), th * fit);
        Paint p = paint(e, a);
        if (c != null) {
            if (fit != 1) c.scale(fit, fit);
            float at = 0;
            for (Bitmap b : l) { c.drawBitmap(b, null, new RectF(at, 0, at + b.getWidth(), b.getHeight()), p); at += b.getWidth() + space; }
            c.restoreToCount(keep);
        }
    }

    // made small, smoothed there and stretched back by the screen
    private static Bitmap blur(Bitmap b, int d) {
        int bw = Math.max(8, b.getWidth() / d), bh = Math.max(8, b.getHeight() / d);
        Bitmap z = b;
        for (int nw = b.getWidth() / 2, nh = b.getHeight() / 2; z.getWidth() > bw; nw /= 2, nh /= 2) {
            Bitmap s = Bitmap.createBitmap(Math.max(bw, nw), Math.max(bh, nh), Bitmap.Config.ARGB_8888);
            new Canvas(s).drawBitmap(z, null, new RectF(0, 0, s.getWidth(), s.getHeight()), new Paint(Paint.FILTER_BITMAP_FLAG));
            z = s;
        }
        int[] p = new int[bw * bh], q = new int[p.length];
        z.getPixels(p, 0, bw, 0, 0, bw, bh);
        for (int i = 0; i < 3; i++) { smooth(p, q, bw, bh); smooth(q, p, bh, bw); } // each pass also turns the picture on its side
        z = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        z.setPixels(p, 0, bw, 0, 0, bw, bh);
        return z;
    }

    private static void smooth(int[] from, int[] to, int w, int h) {
        final int r = 3, n = 2 * r + 1;
        for (int y = 0; y < h; y++) {
            int a = 0, b = 0, c = 0;
            for (int x = -r; x < w + r; x++) {
                int in = from[y * w + Math.max(0, Math.min(w - 1, x + r))];
                if (x == -r) for (int i = -r; i < r; i++) { int v = from[y * w + Math.max(0, Math.min(w - 1, i))]; a += v >> 16 & 255; b += v >> 8 & 255; c += v & 255; }
                if (x < 0) continue;
                if (x >= w) break;
                a += in >> 16 & 255; b += in >> 8 & 255; c += in & 255;
                to[x * h + y] = 0xff000000 | a / n << 16 | b / n << 8 | c / n;
                int out = from[y * w + Math.max(0, x - r)];
                a -= out >> 16 & 255; b -= out >> 8 & 255; c -= out & 255;
            }
        }
    }

    // the wallpaper chosen for the lock screen, over the whole field
    private void wall(El e, float a) {
        Bitmap b = wallpaper;
        if (b == null) return;
        int blur = (int) num(e, "blur");
        if (blur > 0) {
            Bitmap z = blurred.get(blur / 10);
            if (z == null) {
                z = blur(b, Math.max(2, Math.min(12, blur / 8)));
                if (blurred.size() > 3) blurred.clear();
                blurred.put(blur / 10, z);
            }
            b = z;
        }
        int keep = c == null ? 0 : c.save();
        place(e, x(e), y(e), w, h);
        mark(b.getWidth());
        Paint p = paint(e, a);
        if (c == null) return;
        float s = Math.max(w / b.getWidth(), h / b.getHeight()), bw = b.getWidth() * s, bh = b.getHeight() * s;
        c.drawBitmap(b, null, new RectF((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2), p);
        c.restoreToCount(keep);
    }

    // ---- shapes

    private Integer colour(String s) {
        if (s == null) return null;
        s = s.trim();
        if (!s.startsWith("#")) s = s.startsWith("@") ? Formula.text(get(s.substring(1))) : Formula.text(Formula.of(s, this));
        try {
            String x = s.substring(1);
            long v = Long.parseLong(x, 16);
            return x.length() == 6 ? (int) (v | 0xff000000L) : x.length() == 8 ? (Integer) (int) v : null;
        } catch (RuntimeException e) { return null; }
    }

    private static int with(int colour, float a) { return Math.round((colour >>> 24) * a) << 24 | colour & 0xffffff; }

    private Shader gradient(El e, float a) {
        for (El f : e.in) if (f.is("FillShaders")) for (El g : f.in) if (g.is("LinearGradient")) {
            List<El> s = new ArrayList<>();
            for (El q : g.in) if (q.is("GradientStop")) s.add(q);
            if (s.size() < 2) return null;
            int[] col = new int[s.size()];
            float[] pos = new float[col.length];
            for (int i = 0; i < col.length; i++) { Integer v = colour(s.get(i).get("color")); col[i] = v == null ? 0 : with(v, a); pos[i] = (float) num(s.get(i), "position"); mark(col[i]); }
            return new LinearGradient((float) num(g, "x"), (float) num(g, "y"), (float) num(g, "x1"), (float) num(g, "y1"), col, pos, Shader.TileMode.CLAMP);
        }
        return null;
    }

    private void shape(El e, float a) {
        Integer fill = colour(e.get("fillColor")), line = colour(e.get("strokeColor"));
        float wide = (float) num(e, "weight", 1), sw = (float) num(e, "w"), sh = (float) num(e, "h"), r = (float) num(e, "r");
        for (Anim q : e.anims) if (q.kind.equals("SizeAnimation") && !q.fresh) { sw = (float) value(q, 0, "w", 0); sh = (float) value(q, 0, "h", 0); }
        if (e.is("Circle")) sw = sh = 2 * r;
        int keep = c == null ? 0 : c.save();
        if (e.is("Line")) {
            float x = x(e), y = y(e), x1 = (float) num(e, "x1"), y1 = (float) num(e, "y1");
            Integer col = line != null ? line : fill;
            mark(x); mark(y); mark(x1); mark(y1);
            Paint p = paint(e, 1);
            if (col == null) return;
            mark(with(col, a));
            p.setColor(with(col, a));
            p.setStrokeWidth(wide);
            p.setStyle(Paint.Style.STROKE);
            if ("round".equals(e.get("cap"))) p.setStrokeCap(Paint.Cap.ROUND);
            if (c != null) c.drawLine(x, y, x1, y1, p);
            return;
        }
        float ox = x(e), oy = y(e);
        if (!e.is("Rectangle")) { ox -= sw / 2; oy -= sh / 2; } // round ones are placed by the middle
        if (e.is("Rectangle")) place(e, ox, oy, sw, sh);
        else {
            mark(ox); mark(oy); mark(sw); mark(sh);
            float turn = (float) (num(e, "rotation") + animated(e, "RotationAnimation", "angle", 0));
            mark(turn * 16);
            if (c != null) { c.translate(ox, oy); if (turn != 0) c.rotate(turn, sw / 2, sh / 2); }
        }
        float[] round = {0, 0};
        if (e.get("cornerRadius") != null) { List<String> l = split(e.get("cornerRadius")); round[0] = (float) Formula.num(l.get(0), this); round[1] = l.size() > 1 ? (float) Formula.num(l.get(1), this) : round[0]; mark(round[0]); }
        for (int pass = 0; pass < 2; pass++) {
            Integer col = pass == 0 ? fill : line;
            Shader sd = pass == 0 ? gradient(e, a) : null;
            Paint p = paint(e, 1);
            if (col == null && sd == null || sw <= 0 || sh <= 0) continue;
            mark(col == null ? 0 : with(col, a));
            p.setColor(col == null ? with(0xff000000, a) : with(col, a));
            if (sd != null) p.setShader(sd);
            float in = 0;
            if (pass == 1 || e.is("Arc") && !"true".equals(e.get("close")) && line == null && e.get("weight") != null) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(wide);
                if ("round".equals(e.get("cap"))) p.setStrokeCap(Paint.Cap.ROUND);
                in = "outer".equals(e.get("strokeAlign")) ? -wide / 2 : "center".equals(e.get("strokeAlign")) ? 0 : wide / 2;
            }
            RectF f = new RectF(in, in, sw - in, sh - in);
            if (e.is("Arc")) { mark(num(e, "startAngle") * 4); mark(num(e, "sweep") * 4); }
            if (c == null) continue;
            if (e.is("Rectangle")) c.drawRoundRect(f, Math.max(0, round[0] - in), Math.max(0, round[1] - in), p);
            else if (e.is("Arc")) c.drawArc(f, (float) num(e, "startAngle"), (float) num(e, "sweep"), "true".equals(e.get("close")), p);
            else c.drawOval(f, p);
        }
        if (c != null) c.restoreToCount(keep);
    }

    // ---- text

    private final Map<String, Typeface> faces = new HashMap<>();

    private Typeface face(El e) {
        boolean bold = e.get("bold") != null && (e.get("bold").equals("true") || !e.get("bold").equals("false") && Formula.num(e.get("bold"), this) > 0);
        String path = e.get("fontPath"), fam = String.valueOf(e.get("fontFamily")).toLowerCase(Locale.ROOT), key = path + "/" + fam + bold;
        if (faces.containsKey(key)) return faces.get(key);
        Typeface t = null;
        if (path != null && file(path).exists()) try { t = Typeface.createFromFile(file(path)); } catch (RuntimeException ignored) {}
        if (t == null) {
            String n = fam.contains("thin") || fam.contains("extralight") ? "sans-serif-thin" : fam.contains("light") ? "sans-serif-light" : fam.contains("medium") || fam.contains("demi") || fam.contains("semi") ? "sans-serif-medium" : fam.contains("bold") || fam.contains("heavy") || fam.contains("black") ? "bold" : "sans-serif";
            t = n.equals("bold") ? Typeface.DEFAULT_BOLD : Typeface.create(n, bold ? Typeface.BOLD : Typeface.NORMAL);
        }
        faces.put(key, t);
        return t;
    }

    private void words(El e, float a) {
        String s;
        if (e.is("DateTime")) s = Formula.date(plain(String.valueOf(text(e, "format", "formatExp"))), e.get("value") == null ? wall : (long) Formula.num(e.get("value"), this));
        else if (e.get("textExp") != null) s = Formula.text(Formula.of(e.get("textExp"), this));
        else if (e.get("format") != null) s = format(text(e, "format", "formatExp"), e.get("paras") == null ? new ArrayList<>() : split(e.get("paras")));
        else s = text(e, "text", "textExp");
        if (s == null) s = "";
        Paint p = paint(e, 1);
        p.setTypeface(face(e));
        p.setTextSize((float) num(e, "size", 18));
        Integer col = colour(e.get("color"));
        p.setColor(with(col == null ? 0xffffffff : col, a));
        Integer sc = colour(e.get("shadowColor"));
        if (sc != null && num(e, "shadowRadius") > 0) p.setShadowLayer((float) num(e, "shadowRadius"), (float) num(e, "shadowDx"), (float) num(e, "shadowDy"), sc);
        float most = (float) num(e, "w"), high = p.getFontMetrics().descent - p.getFontMetrics().ascent, wide = 0;
        List<String> lines = new ArrayList<>();
        for (String l : s.split("\n")) {
            if (most <= 0 || p.measureText(l) <= most) { lines.add(l); continue; }
            if (!"true".equals(e.get("multiLine"))) { int n = l.length(); while (n > 1 && p.measureText(l.substring(0, n) + "…") > most) n--; lines.add(l.substring(0, n) + "…"); continue; } // it would run along there
            String had = "";
            for (String q : l.split(" ")) { String t = had.isEmpty() ? q : had + " " + q; if (had.isEmpty() || p.measureText(t) <= most) had = t; else { lines.add(had); had = q; } }
            lines.add(had);
        }
        for (String l : lines) wide = Math.max(wide, p.measureText(l));
        if (e.get("name") != null) { vars.put(e.get("name") + ".text_width", (double) wide); vars.put(e.get("name") + ".text_height", (double) high * lines.size()); }
        if (a < .004f || s.isEmpty()) return;
        String al = e.get("align", "alignH");
        float all0 = high * lines.size(), x = x(e), y = y(e) + shift(e.get("alignV"), num(e, "h") > 0 && e.get("alignV") == null ? 0 : all0), turn = (float) (num(e, "rotation", num(e, "rotationZ")) + animated(e, "RotationAnimation", "angle", 0));
        mark(x); mark(y); mark(turn * 16); mark(s); mark(p.getTextSize()); mark(with(col == null ? 0xffffffff : col, a));
        if (e.is("DateTime") || s.matches("\\d{1,2}[:.]?\\d{0,2}")) clock(y, all0);
        zone(e, x + shift(al, wide), y, wide, all0);
        if (c == null) return;
        int keep = c.save();
        if (turn != 0) c.rotate(turn, x + (float) num(e, "pivotX"), y(e) + (float) num(e, "pivotY"));
        y -= p.getFontMetrics().ascent;
        for (String l : lines) { c.drawText(l, x + shift(al, p.measureText(l)), y, p); y += high; }
        c.restoreToCount(keep);
    }

    private String plain(String f) { return still ? f.replaceAll("[^A-Za-z']?ss", "") : f; }

    private String format(String f, List<String> paras) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (int i = 0; f != null && i < f.length(); i++) {
            char ch = f.charAt(i);
            if (ch != '%' || i + 1 >= f.length()) { b.append(ch); continue; }
            if (f.charAt(i + 1) == '%') { b.append('%'); i++; continue; }
            int j = i + 1;
            while (j < f.length() && "0123456789.+-$,".indexOf(f.charAt(j)) >= 0) j++;
            if (j >= f.length()) break;
            Object v = n < paras.size() ? Formula.of(paras.get(n), this) : null;
            n++;
            try { b.append(f.charAt(j) == 's' ? Formula.text(v) : f.charAt(j) == 'f' ? String.format(f.substring(i, j + 1), Formula.num(v)) : String.format(f.substring(i, j) + "d", (long) Formula.num(v))); } catch (RuntimeException ignored) {}
            i = j;
        }
        return b.toString();
    }
}
