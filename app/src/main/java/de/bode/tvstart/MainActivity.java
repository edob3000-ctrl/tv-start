package de.bode.tvstart;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {

    static final String EXTRA_AUTO = "auto";
    private static final String PREFS = "tvstart";
    private static final String KEY_AUTO_MIRROR = "autoMirror";

    private static final int COLUMNS = 4;
    private static final int BG = Color.parseColor("#101418");
    private static final int TILE = Color.parseColor("#1E252D");
    private static final int ACCENT = Color.parseColor("#3DDC97");
    private static final int TEXT = Color.parseColor("#E8EDF2");
    private static final int MUTED = Color.parseColor("#8A96A3");

    /** Reihenfolge der Favoriten: Apps, deren Name eines dieser Woerter enthaelt, stehen vorn. */
    private static final String[] FAVORITES = {
            "silk", "youtube", "waipu", "netflix", "prime video"
    };

    private GridLayout grid;
    private TextView autoLabel;
    private View firstTile;

    static void launch(Context context, boolean auto) {
        try {
            Intent i = new Intent(context, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            i.putExtra(EXTRA_AUTO, auto);
            context.startActivity(i);
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        WakeService.start(this);
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        fillGrid();
    }

    private void handleIntent(Intent intent) {
        if (intent != null && intent.getBooleanExtra(EXTRA_AUTO, false)) {
            intent.removeExtra(EXTRA_AUTO);
            if (prefs().getBoolean(KEY_AUTO_MIRROR, true)) {
                startMirroring();
            }
        }
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    // ---------- Oberflaeche ----------

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(48), dp(28), dp(48), dp(0));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("TV Start");
        title.setTextColor(TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextClock clock = new TextClock(this);
        clock.setFormat24Hour("HH:mm");
        clock.setFormat12Hour("HH:mm");
        clock.setTextColor(MUTED);
        clock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        header.addView(clock);

        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, dp(20), 0, dp(40));

        grid = new GridLayout(this);
        grid.setColumnCount(COLUMNS);
        scroll.addView(grid);

        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
    }

    private void fillGrid() {
        View focused = getCurrentFocus();
        Object focusedTag = focused != null ? focused.getTag() : null;

        grid.removeAllViews();
        firstTile = null;

        addTile("mirror", "Bildschirm spiegeln", null, new Runnable() {
            @Override
            public void run() {
                startMirroring();
            }
        });

        PackageManager pm = getPackageManager();
        for (final AppEntry app : loadApps(pm)) {
            addTile(app.packageName, app.label, app.image, new Runnable() {
                @Override
                public void run() {
                    try {
                        startActivity(app.intent);
                    } catch (Exception e) {
                        toast("Konnte " + app.label + " nicht starten");
                    }
                }
            });
        }

        View auto = addTile("auto", autoText(), null, new Runnable() {
            @Override
            public void run() {
                boolean on = !prefs().getBoolean(KEY_AUTO_MIRROR, true);
                prefs().edit().putBoolean(KEY_AUTO_MIRROR, on).apply();
                if (autoLabel != null) {
                    autoLabel.setText(autoText());
                }
            }
        });
        autoLabel = (TextView) auto.findViewWithTag("label");

        addTile("settings", "Einstellungen", null, new Runnable() {
            @Override
            public void run() {
                try {
                    startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));
                } catch (Exception e) {
                    toast("Einstellungen nicht erreichbar");
                }
            }
        });

        View target = focusedTag != null ? grid.findViewWithTag(focusedTag) : null;
        if (target == null) {
            target = firstTile;
        }
        if (target != null) {
            target.requestFocus();
        }
    }

    private String autoText() {
        return prefs().getBoolean(KEY_AUTO_MIRROR, true)
                ? "Spiegeln beim Einschalten: AN"
                : "Spiegeln beim Einschalten: AUS";
    }

    private View addTile(String tag, String label, Drawable image, final Runnable action) {
        int margin = dp(8);
        int width = (getResources().getDisplayMetrics().widthPixels - dp(96)) / COLUMNS
                - 2 * margin;
        int height = width * 9 / 16 + dp(34);

        final LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(dp(10), dp(10), dp(10), dp(8));
        tile.setFocusable(true);
        tile.setFocusableInTouchMode(false);
        tile.setClickable(true);
        tile.setTag(tag);
        tile.setBackground(tileBackground(false));

        if (image != null) {
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(image);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            tile.addView(iv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        }

        TextView tv = new TextView(this);
        tv.setTag("label");
        tv.setText(label);
        tv.setTextColor(TEXT);
        tv.setGravity(Gravity.CENTER);
        tv.setMaxLines(image != null ? 1 : 3);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, image != null ? 13 : 17);
        if (image == null) {
            tv.setTypeface(Typeface.DEFAULT_BOLD);
        }
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = image != null ? dp(6) : 0;
        tile.addView(tv, tlp);

        tile.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                v.setBackground(tileBackground(hasFocus));
                float s = hasFocus ? 1.06f : 1f;
                v.animate().scaleX(s).scaleY(s).setDuration(120).start();
            }
        });
        tile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                action.run();
            }
        });

        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = width;
        lp.height = height;
        lp.setMargins(margin, margin, margin, margin);
        grid.addView(tile, lp);

        if (firstTile == null) {
            firstTile = tile;
        }
        return tile;
    }

    private GradientDrawable tileBackground(boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(TILE);
        d.setCornerRadius(dp(12));
        d.setStroke(dp(3), focused ? ACCENT : TILE);
        return d;
    }

    // ---------- Apps ----------

    private static class AppEntry {
        String packageName;
        String label;
        Drawable image;
        Intent intent;
        int rank;
    }

    private List<AppEntry> loadApps(PackageManager pm) {
        List<AppEntry> out = new ArrayList<AppEntry>();
        Set<String> seen = new HashSet<String>();
        seen.add(getPackageName());

        String[] categories = {
                Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER
        };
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
                if (ri.activityInfo == null) {
                    continue;
                }
                String pkg = ri.activityInfo.packageName;
                if (!seen.add(pkg)) {
                    continue;
                }
                AppEntry a = new AppEntry();
                a.packageName = pkg;
                CharSequence l = ri.loadLabel(pm);
                a.label = l != null ? l.toString() : pkg;
                Drawable banner = null;
                try {
                    banner = ri.activityInfo.loadBanner(pm);
                    if (banner == null) {
                        banner = ri.activityInfo.applicationInfo.loadBanner(pm);
                    }
                } catch (Exception ignored) {
                }
                a.image = banner != null ? banner : ri.loadIcon(pm);
                Intent launch = new Intent(Intent.ACTION_MAIN);
                launch.addCategory(category);
                launch.setComponent(new ComponentName(pkg, ri.activityInfo.name));
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                a.intent = launch;
                a.rank = rankOf(a.label);
                out.add(a);
            }
        }

        Collections.sort(out, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry x, AppEntry y) {
                if (x.rank != y.rank) {
                    return x.rank - y.rank;
                }
                return x.label.compareToIgnoreCase(y.label);
            }
        });
        return out;
    }

    private static int rankOf(String label) {
        String l = label.toLowerCase(Locale.ROOT);
        for (int i = 0; i < FAVORITES.length; i++) {
            if (l.contains(FAVORITES[i])) {
                return i;
            }
        }
        return FAVORITES.length;
    }

    // ---------- Bildschirmspiegelung ----------

    private void startMirroring() {
        // Fire OS: eingebauter Miracast-Empfaenger ("Bildschirmspiegelung aktivieren").
        Intent sink = new Intent();
        sink.setComponent(new ComponentName("com.amazon.cast.sink",
                "com.amazon.cast.sink.DisplayMirroringSinkActivity"));
        sink.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(sink);
            return;
        } catch (Exception ignored) {
        }
        try {
            Intent cast = new Intent("android.settings.CAST_SETTINGS");
            cast.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(cast);
            return;
        } catch (Exception ignored) {
        }
        toast("Bildschirmspiegelung liess sich nicht starten");
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }
}
