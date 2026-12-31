package io.github.blackorange.themekit;

import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.View;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// The clock of the theme as a live view: with seconds and animations, and with weather when it is given some. It redraws only when
// something has changed, and not at all while it is out of sight
public final class ThemeClockView extends View {
    private Maml script;
    private File shown;
    private List<Map<String, Object>> weather = new ArrayList<>();
    private long last, changed;
    private int sw, sh;
    private float left;      // in a low place the clock is drawn smaller, in the middle
    private boolean on;
    private final Runnable tick = this::tick;

    public ThemeClockView(Context c) { super(c); }

    // folder from Theme.clockScript(). false: the script cannot be read, show the usual clock
    public boolean script(File dir) {
        if (dir == null) { script = null; shown = null; invalidate(); return false; }
        if (dir.equals(shown) && script != null) return true;
        try { script = new Maml(dir, Locale.getDefault()); shown = dir; } catch (Exception e) { script = null; shown = null; return false; }
        script.weather(weather);
        sw = 0;
        ready();
        return true;
    }
    // the same folder may hold a new theme: forget what was read
    public void reset() { shown = null; }

    // today; days ahead may follow in the same form. type: see WeatherType
    public static Map<String, Object> day(String city, int now, int low, int high, String description, int type) {
        Map<String, Object> m = new HashMap<>();
        m.put("city_name", city); m.put("temperature", now); m.put("tmplows", low); m.put("tmphighs", high); m.put("temperature_range", low + "°~" + high + "°");
        m.put("description", description); m.put("weather_type", type); m.put("temperature_unit", 1);
        return m;
    }
    public void weather(List<Map<String, Object>> days) { weather = days == null ? new ArrayList<>() : days; if (script != null) { script.weather(weather); last = 0; again(0); } }

    // Xiaomi's number of the weather for a WMO code, the one Open-Meteo gives
    public static int weatherType(int wmo) {
        if (wmo <= 0) return 0;
        if (wmo <= 2) return 1;
        if (wmo == 3) return 2;
        if (wmo <= 48) return 3;
        if (wmo >= 95) return 7;
        if (wmo >= 85 || wmo >= 71 && wmo <= 77) return 17;
        if (wmo >= 80) return 8;
        return wmo == 66 || wmo == 67 ? 12 : wmo == 65 ? 9 : wmo == 63 ? 10 : 11;
    }

    private float touchX, touchY;
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) { if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) { touchX = e.getX(); touchY = e.getY(); } return super.dispatchTouchEvent(e); }
    // for the click listener: what the finger is on. CLOCK, DATE or WEATHER
    public static final int CLOCK = Maml.CLOCK, DATE = Maml.DATE, WEATHER = Maml.WEATHER;
    public int touched() { return script == null || sw == 0 ? CLOCK : script.at(touchX - left, touchY); }

    @Override protected void onMeasure(int w, int h) {
        int ww = MeasureSpec.getSize(w), hh = Math.round(ww * .52f);
        setMeasuredDimension(ww, MeasureSpec.getMode(h) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(h) : MeasureSpec.getMode(h) == MeasureSpec.AT_MOST ? Math.min(hh, MeasureSpec.getSize(h)) : hh);
    }

    private void ready() {
        if (script == null || getWidth() == 0 || getHeight() == 0) return;
        boolean first = sw == 0;
        if (sw != getWidth() || sh != getHeight()) {
            sw = getWidth(); sh = getHeight();
            int w = Math.min(sw, Math.round(sh / .46f));
            left = (sw - w) / 2f;
            script.size(w, sh);
            android.util.DisplayMetrics d = getResources().getDisplayMetrics();
            script.whole = Math.max(d.widthPixels, d.heightPixels) / script.k;
        }
        now();
        if (first) { script.event("init"); script.draw(null); script.event("resume"); }
        last = 0;
        again(0);
    }

    private void now() { script.hours24 = android.text.format.DateFormat.is24HourFormat(getContext()); script.time(SystemClock.uptimeMillis(), System.currentTimeMillis()); }
    private void again(long in) { removeCallbacks(tick); if (on && script != null) if (in == 0) postOnAnimation(tick); else postDelayed(tick, in); }

    private void tick() {
        if (!on || script == null || sw == 0) return;
        now();
        long s = script.draw(null), t = SystemClock.uptimeMillis();
        if (s != last) { last = s; changed = t; invalidate(); }
        again(t - changed < 400 ? 0 : 200);
    }

    @Override protected void onSizeChanged(int w, int h, int a, int b) { super.onSizeChanged(w, h, a, b); ready(); }
    @Override public void onVisibilityAggregated(boolean v) { super.onVisibilityAggregated(v); on = v; if (v) { if (script != null && sw > 0) { now(); script.event("resume"); } last = 0; again(0); } else removeCallbacks(tick); }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); on = false; removeCallbacks(tick); }
    @Override protected void onDraw(Canvas c) { if (script == null || sw == 0) return; int k = c.save(); c.translate(left, 0); script.draw(c); c.restoreToCount(k); }
}
