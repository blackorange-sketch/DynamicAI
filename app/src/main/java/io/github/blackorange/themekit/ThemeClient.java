package io.github.blackorange.themekit;

import android.content.Context;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

// For a launcher: takes the theme applied last in Nubia Themes. The files are copied once per theme into the launcher's own folder,
// so it starts with them at once and keeps working when Nubia Themes is removed
public final class ThemeClient {
    public static final Uri URI = Uri.parse("content://io.github.blackorange.themes.share/");

    public static final class Theme {
        public String name = "";
        public long version;
        public int accent, tile, tileSign;                 // colours, ARGB; 0: the theme does not say
        public int cardDay, cardDayEdge, cardNight, cardNightEdge;
        public float cardCorner, cardEdge;                 // dp; 0: does not say
        public String iconShape = "";                      // path on a field of 100
        public File dir;

        private File file(String n) { File f = new File(dir, n); return f.exists() ? f : null; }
        public File home() { return file("home.jpg"); }
        public File lock() { return file("lock.jpg"); }
        // "folder", "folder_open", "dock", "dot_on", "dot_off", "search"; to stretch them properly use drawable()
        public File picture(String n) { return file("home_" + n + ".png"); }
        public File clockScript() { return file("clock"); }

        // the font in its regular weight; null: the theme has none. For other weights: font(int)
        public Typeface font() { return font(400); }
        private Typeface family;
        // Several weights may lie in one file, the lightest first, so each face is asked for its own
        public Typeface font(int weight) {
            File f = file("font");
            if (f == null) return null;
            try {
                if (family == null) {
                    int n = faces(f);
                    android.graphics.fonts.FontFamily.Builder b = null;
                    java.util.Set<Integer> had = new java.util.HashSet<>();
                    for (int i = 0; i < n; i++) {
                        android.graphics.fonts.Font.Builder q = new android.graphics.fonts.Font.Builder(f).setTtcIndex(i);
                        if (n == 4) q.setWeight(new int[]{300, 400, 500, 700}[i]); // the way Nubia Themes packs them
                        android.graphics.fonts.Font x = q.build();
                        if (!had.add(x.getStyle().getWeight() * 2 + x.getStyle().getSlant())) continue;
                        if (b == null) b = new android.graphics.fonts.FontFamily.Builder(x); else b.addFont(x);
                    }
                    if (b == null) return null;
                    family = new Typeface.CustomFallbackBuilder(b.build()).setSystemFallback("sans-serif").build();
                }
                return Typeface.create(family, Math.max(1, Math.min(1000, weight)), false);
            } catch (java.io.IOException | RuntimeException e) { return null; }
        }

        private static int faces(File f) throws java.io.IOException {
            try (java.io.DataInputStream i = new java.io.DataInputStream(new java.io.FileInputStream(f))) {
                if (i.readInt() != 0x74746366) return 1; // "ttcf"
                i.readInt();
                return Math.max(1, Math.min(16, i.readInt()));
            }
        }

        // a drawable that stretches the way the theme meant; null: the theme has no such picture
        public android.graphics.drawable.Drawable drawable(Context c, String n) {
            File f = picture(n);
            Bitmap b = f == null ? null : BitmapFactory.decodeFile(f.getPath());
            if (b == null) return null;
            b.setDensity(480);
            byte[] nine = b.getNinePatchChunk();
            return nine != null && android.graphics.NinePatch.isNinePatchChunk(nine) ? new android.graphics.drawable.NinePatchDrawable(c.getResources(), b, nine, new android.graphics.Rect(), n) : new android.graphics.drawable.BitmapDrawable(c.getResources(), b);
        }
    }

    private final Context c;
    private ContentObserver watch;
    public ThemeClient(Context c) { this.c = c.getApplicationContext(); }

    private File dir() { return new File(c.getFilesDir(), "nubia_theme"); }

    // the theme copied before, at once and without asking Nubia Themes; null: none yet
    public Theme saved() {
        File f = new File(dir(), "theme.json");
        try { return f.exists() ? read(new String(Maml.bytes(f), "UTF-8"), dir()) : null; } catch (Exception e) { return null; }
    }

    // Asks for the present theme; not on the main thread. null: none is applied, or the stock one is back
    public Theme load() {
        String s;
        // Without this, "not installed" and "no theme" would look the same, and removing or updating Nubia Themes would take the look away
        android.content.ContentProviderClient there = null;
        try { there = c.getContentResolver().acquireUnstableContentProviderClient(URI); } catch (RuntimeException ignored) {}
        if (there == null) return saved();
        there.close();
        try (InputStream in = c.getContentResolver().openInputStream(Uri.withAppendedPath(URI, "theme.json"))) { s = in == null ? null : new String(all(in), "UTF-8"); }
        catch (java.io.FileNotFoundException e) { clear(dir()); return null; }  // Nubia Themes answers: there is no theme
        catch (Exception e) { return saved(); }                                  // it is not there or cannot answer now
        File tmp = new File(c.getFilesDir(), "nubia_theme_new");
        try {
            if (s == null) return saved();
            JSONObject o = new JSONObject(s);
            Theme had = saved();
            if (had != null && had.version == o.getLong("version")) return had;
            clear(tmp);
            tmp.mkdirs();
            JSONArray l = o.getJSONArray("files");
            for (int i = 0; i < l.length(); i++) {
                String n = l.getString(i);
                if (!n.matches("[A-Za-z0-9_]+(\\.[a-z0-9]+)?")) continue;
                try (InputStream in = c.getContentResolver().openInputStream(Uri.withAppendedPath(URI, n))) {
                    if (in == null) continue;
                    if (n.endsWith(".zip")) unzip(in, new File(tmp, n.substring(0, n.length() - 4))); else pump(in, new File(tmp, n));
                }
            }
            try (OutputStream w = new FileOutputStream(new File(tmp, "theme.json"))) { w.write(s.getBytes("UTF-8")); }
            clear(dir());
            if (!tmp.renameTo(dir())) return null;
            return saved();
        } catch (Exception e) { clear(tmp); return saved(); }
    }

    // calls back on the main thread each time a theme is applied, until stop()
    public void watch(Runnable changed) {
        stop();
        watch = new ContentObserver(new Handler(Looper.getMainLooper())) { @Override public void onChange(boolean self) { changed.run(); } };
        try { c.getContentResolver().registerContentObserver(URI, true, watch); } catch (SecurityException e) { watch = null; } // Nubia Themes is not installed
    }
    public void stop() { if (watch != null) c.getContentResolver().unregisterContentObserver(watch); watch = null; }

    private static Theme read(String s, File dir) throws Exception {
        JSONObject o = new JSONObject(s);
        Theme t = new Theme();
        t.dir = dir;
        t.name = o.optString("name"); t.version = o.getLong("version"); t.iconShape = o.optString("iconShape");
        t.accent = o.optInt("accent"); t.tile = o.optInt("tile"); t.tileSign = o.optInt("tileSign");
        t.cardDay = o.optInt("cardDay"); t.cardDayEdge = o.optInt("cardDayEdge"); t.cardNight = o.optInt("cardNight"); t.cardNightEdge = o.optInt("cardNightEdge");
        t.cardCorner = (float) o.optDouble("cardCorner", 0); t.cardEdge = (float) o.optDouble("cardEdge", 0);
        return t;
    }

    private static byte[] all(InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] b = new byte[65536];
        for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        return o.toByteArray();
    }
    private static void pump(InputStream in, File to) throws java.io.IOException {
        try (OutputStream o = new FileOutputStream(to)) { byte[] b = new byte[65536]; for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n); }
    }
    private static void unzip(InputStream in, File to) throws java.io.IOException {
        to.mkdirs();
        ZipInputStream z = new ZipInputStream(new java.io.BufferedInputStream(in));
        for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
            String n = e.getName().substring(e.getName().lastIndexOf('/') + 1);
            if (!e.isDirectory() && n.matches("[A-Za-z0-9_-]+(\\.png)?")) pump(z, new File(to, n));
        }
    }
    static void clear(File d) { File[] l = d.listFiles(); if (l != null) for (File f : l) clear(f); d.delete(); }
}
