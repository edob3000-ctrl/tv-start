package de.bode.tvstart;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Die Apps der Monitorwand: Auswahl, Bilder, Starten. */
final class Apps {

    /** Reihenfolge der Wand. Gezeigt wird je Stichwort die erste App, deren Name es enthaelt. */
    private static final String[] WALL = {
            "luna", "youtube", "waipu", "netflix", "prime video", "airscreen", "downloader"
    };

    private static final String PREFS = "tvstart";
    private static final String KEY_AUTO_MIRROR = "autoMirror";

    static final class Entry {
        String packageName;
        String component;
        String label;
        String icon;
        Intent intent;
    }

    private static List<Entry> cache;

    private Apps() {
    }

    static synchronized void invalidate() {
        cache = null;
    }

    static synchronized List<Entry> wall(Context context) {
        if (cache != null) {
            return cache;
        }
        PackageManager pm = context.getPackageManager();
        List<Entry> all = new ArrayList<Entry>();
        Set<String> seen = new HashSet<String>();
        seen.add(context.getPackageName());
        String[] categories = {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER};
        for (String category : categories) {
            Intent query = new Intent(Intent.ACTION_MAIN);
            query.addCategory(category);
            List<ResolveInfo> found;
            try {
                found = pm.queryIntentActivities(query, 0);
            } catch (Exception e) {
                continue;
            }
            for (ResolveInfo ri : found) {
                if (ri.activityInfo == null || !seen.add(ri.activityInfo.packageName)) {
                    continue;
                }
                Entry e = new Entry();
                e.packageName = ri.activityInfo.packageName;
                e.component = e.packageName + "/" + ri.activityInfo.name;
                CharSequence l = ri.loadLabel(pm);
                e.label = l != null ? l.toString() : e.packageName;
                Intent launch = new Intent(Intent.ACTION_MAIN);
                launch.addCategory(category);
                launch.setComponent(new ComponentName(e.packageName, ri.activityInfo.name));
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                e.intent = launch;
                Drawable image = null;
                try {
                    image = ri.activityInfo.loadBanner(pm);
                    if (image == null) {
                        image = ri.activityInfo.applicationInfo.loadBanner(pm);
                    }
                    if (image == null) {
                        image = ri.loadIcon(pm);
                    }
                } catch (Exception ignored) {
                }
                e.icon = encode(image);
                all.add(e);
            }
        }

        List<Entry> wall = new ArrayList<Entry>();
        for (String word : WALL) {
            for (Entry e : all) {
                if (e.label.toLowerCase(Locale.ROOT).contains(word) && !wall.contains(e)) {
                    wall.add(e);
                    break;
                }
            }
        }
        cache = wall;
        return wall;
    }

    static String json(Context context) {
        JSONArray arr = new JSONArray();
        try {
            for (Entry e : wall(context)) {
                JSONObject o = new JSONObject();
                o.put("pkg", e.packageName);
                o.put("label", e.label);
                o.put("icon", e.icon == null ? "" : e.icon);
                arr.put(o);
            }
        } catch (Exception ignored) {
        }
        return arr.toString();
    }

    private static String encode(Drawable d) {
        if (d == null) {
            return null;
        }
        try {
            int w = d.getIntrinsicWidth();
            int h = d.getIntrinsicHeight();
            if (w <= 0 || h <= 0) {
                w = 320;
                h = 180;
            }
            float scale = Math.min(1f, 320f / w);
            int bw = Math.max(1, Math.round(w * scale));
            int bh = Math.max(1, Math.round(h * scale));
            Bitmap bmp;
            if (d instanceof BitmapDrawable && ((BitmapDrawable) d).getBitmap() != null
                    && scale == 1f) {
                bmp = ((BitmapDrawable) d).getBitmap();
            } else {
                bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(bmp);
                d.setBounds(0, 0, bw, bh);
                d.draw(c);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            return "data:image/png;base64," + Base64.encodeToString(out.toByteArray(),
                    Base64.NO_WRAP);
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------- Starten ----------

    /** Darf die App Fenster aus dem Hintergrund oeffnen? Erst nach der ADB-Freigabe. */
    private static boolean mayStartFromBackground(Context context) {
        try {
            return Settings.canDrawOverlays(context);
        } catch (Throwable t) {
            return false;
        }
    }

    static void wake(Context context) {
        try {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (pm != null && !pm.isInteractive()) {
                Adb.run(context, "input keyevent 224");
            }
        } catch (Throwable ignored) {
        }
    }

    static String launch(Context context, String packageName, boolean foreground) {
        for (Entry e : wall(context)) {
            if (e.packageName.equals(packageName)) {
                wake(context);
                if (foreground || mayStartFromBackground(context)) {
                    try {
                        context.startActivity(e.intent);
                        return e.label + " startet";
                    } catch (Exception ignored) {
                    }
                }
                Adb.run(context, "am start -n " + e.component);
                return e.label + " startet";
            }
        }
        return "App nicht gefunden";
    }

    static String mirror(Context context, boolean foreground) {
        wake(context);
        if (foreground || mayStartFromBackground(context)) {
            try {
                Intent sink = new Intent();
                sink.setComponent(new ComponentName("com.amazon.cast.sink",
                        "com.amazon.cast.sink.DisplayMirroringSinkActivity"));
                sink.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(sink);
                return "Bildschirmspiegelung startet";
            } catch (Exception ignored) {
            }
        }
        Adb.run(context, "am start -n com.amazon.cast.sink/.DisplayMirroringSinkActivity");
        return "Bildschirmspiegelung startet";
    }

    static String home(Context context, boolean auto) {
        wake(context);
        if (mayStartFromBackground(context)) {
            MainActivity.launch(context, auto);
        } else {
            Adb.run(context, "am start -n " + context.getPackageName() + "/.MainActivity");
        }
        return "Zur Kommandozentrale";
    }

    static boolean autoMirror(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_AUTO_MIRROR, true);
    }

    static boolean toggleAutoMirror(Context context) {
        boolean on = !autoMirror(context);
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_AUTO_MIRROR, on).apply();
        return on;
    }
}
