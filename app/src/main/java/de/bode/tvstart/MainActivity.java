package de.bode.tvstart;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.KeyEvent;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.Toast;

import org.json.JSONObject;

/** Der Startbildschirm: die Hoehle mit der Monitorwand, gezeichnet in assets/tv.html. */
public class MainActivity extends Activity {

    static final String EXTRA_AUTO = "auto";

    private WebView web;

    static void launch(Context context, boolean auto) {
        try {
            Intent i = new Intent(context, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            i.putExtra(EXTRA_AUTO, auto);
            context.startActivity(i);
        } catch (Exception ignored) {
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Apps.invalidate();

        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setAllowFileAccess(true);
        web.getSettings().setUseWideViewPort(true);
        web.getSettings().setLoadWithOverviewMode(true);
        web.getSettings().setTextZoom(100);
        web.getSettings().setSupportZoom(false);
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.loadUrl("file:///android_asset/tv.html");
        setContentView(web);
        web.requestFocus();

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
        js("window.refresh && refresh()");
    }

    private void handleIntent(Intent intent) {
        if (intent != null && intent.getBooleanExtra(EXTRA_AUTO, false)) {
            intent.removeExtra(EXTRA_AUTO);
            Apps.runAuto(this);
        }
    }

    private void js(String code) {
        if (web != null) {
            web.evaluateJavascript(code, null);
        }
    }

    /** Fernbedienungstasten direkt an die Seite reichen. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        String key = null;
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_UP:
                key = "up";
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                key = "down";
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                key = "left";
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                key = "right";
                break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                key = "ok";
                break;
            case KeyEvent.KEYCODE_BACK:
                return true;
            default:
                break;
        }
        if (key == null) {
            return super.dispatchKeyEvent(event);
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            js("window.onKey && onKey('" + key + "')");
        }
        return true;
    }

    private final class Bridge {

        @JavascriptInterface
        public String getApps() {
            return Apps.json(MainActivity.this);
        }

        @JavascriptInterface
        public String info() {
            JSONObject o = new JSONObject();
            try {
                o.put("address", RemoteServer.address());
                o.put("autostart", Apps.mayStartFromBackground(MainActivity.this));
                o.put("auto", Apps.autoLabel(MainActivity.this));
                o.put("home", Apps.homeRedirect(MainActivity.this));
                o.put("usage", Apps.maySeeForeground(MainActivity.this));
            } catch (Exception ignored) {
            }
            return o.toString();
        }

        @JavascriptInterface
        public void launch(final String pkg) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Apps.launch(MainActivity.this, pkg);
                }
            });
        }

        @JavascriptInterface
        public void mirror() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Apps.mirror(MainActivity.this);
                }
            });
        }

        @JavascriptInterface
        public String toggleAuto() {
            return Apps.cycleAuto(MainActivity.this);
        }

        @JavascriptInterface
        public boolean toggleHome() {
            return Apps.toggleHomeRedirect(MainActivity.this);
        }

        @JavascriptInterface
        public void settings() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));
                    } catch (Exception e) {
                        Toast.makeText(MainActivity.this, "Einstellungen nicht erreichbar",
                                Toast.LENGTH_LONG).show();
                    }
                }
            });
        }
    }
}
