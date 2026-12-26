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
    private static final String KEY_AUTO_TARGET = "autoTarget";
    private static final String KEY_HOME = "homeRedirect";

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
                o.put("cmp", e.component);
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

    /** Darf die App Fenster aus dem Hintergrund oeffnen? Erst nach der Freigabe durch die Fold-App. */
    static boolean mayStartFromBackground(Context context) {
        try {
            return Settings.canDrawOverlays(context);
        } catch (Throwable t) {
            return false;
        }
    }

    static String launch(Context context, String packageName) {
        for (Entry e : wall(context)) {
            if (e.packageName.equals(packageName)) {
                try {
                    context.startActivity(e.intent);
                } catch (Exception ignored) {
                }
                return e.label + " startet";
            }
        }
        return "App nicht gefunden";
    }

    static String mirror(Context context) {
        try {
            Intent sink = new Intent();
            sink.setComponent(new ComponentName("com.amazon.cast.sink",
                    "com.amazon.cast.sink.DisplayMirroringSinkActivity"));
            sink.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(sink);
        } catch (Exception ignored) {
        }
        return "Bildschirmspiegelung startet";
    }

    static String home(Context context) {
        MainActivity.launch(context, false);
        return "Zur Kommandozentrale";
    }

    // ---------- Was beim Einschalten startet ----------

    /** "" = nichts, "mirror" = Bildschirmspiegelung, sonst der Paketname einer App der Wand. */
    static String autoTarget(Context context) {
        android.content.SharedPreferences p =
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (p.contains(KEY_AUTO_TARGET)) {
            return p.getString(KEY_AUTO_TARGET, "");
        }
        return p.getBoolean(KEY_AUTO_MIRROR, true) ? "mirror" : "";
    }

    static String autoLabel(Context context) {
        String target = autoTarget(context);
        if (target.isEmpty()) {
            return "Nichts";
        }
        if ("mirror".equals(target)) {
            return "Bildschirm spiegeln";
        }
        for (Entry e : wall(context)) {
            if (e.packageName.equals(target)) {
                return e.label;
            }
        }
        return "Nichts";
    }

    /** Schaltet zur naechsten Moeglichkeit weiter: Spiegeln, jede App der Wand, nichts. */
    static String cycleAuto(Context context) {
        List<String> options = new ArrayList<String>();
        options.add("mirror");
        for (Entry e : wall(context)) {
            options.add(e.packageName);
        }
        options.add("");
        int i = options.indexOf(autoTarget(context));
        String next = options.get((i + 1) % options.size());
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_AUTO_TARGET, next).apply();
        return autoLabel(context);
    }

    static void runAuto(Context context) {
        String target = autoTarget(context);
        if ("mirror".equals(target)) {
            mirror(context);
        } else if (!target.isEmpty()) {
            launch(context, target);
        }
    }

    // ---------- Home-Taste ----------

    /** Soll die Home-Taste in die Hoehle fuehren statt auf Amazons Startseite? */
    static boolean homeRedirect(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_HOME, true);
    }

    static boolean toggleHomeRedirect(Context context) {
        boolean on = !homeRedirect(context);
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_HOME, on).apply();
        return on;
    }

    /** Darf die App sehen, welche App gerade vorn ist? Noetig fuer die Home-Taste. */
    static boolean maySeeForeground(Context context) {
        try {
            android.app.AppOpsManager ops = (android.app.AppOpsManager)
                    context.getSystemService(Context.APP_OPS_SERVICE);
            int mode = ops.checkOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                    android.os.Process.myUid(), context.getPackageName());
            return mode == android.app.AppOpsManager.MODE_ALLOWED;
        } catch (Throwable t) {
            return false;
        }
    }
}
