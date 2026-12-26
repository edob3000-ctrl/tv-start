package de.bode.tvremote;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.EditText;

import java.util.HashMap;
import java.util.Map;

/** Die Fernbedienung auf dem Fold: zeigt remote.html und schickt die Befehle per ADB zum Stick. */
public class RemoteActivity extends Activity {

    private static final String PREFS = "remote";
    private static final String KEY_HOST = "host";
    private static final String DEFAULT_HOST = "192.168.2.101";

    private static final Map<String, Integer> KEYS = new HashMap<String, Integer>();

    static {
        KEYS.put("up", 19);
        KEYS.put("down", 20);
        KEYS.put("left", 21);
        KEYS.put("right", 22);
        KEYS.put("ok", 23);
        KEYS.put("back", 4);
        KEYS.put("play", 85);
        KEYS.put("louder", 24);
        KEYS.put("quieter", 25);
        KEYS.put("mute", 164);
        KEYS.put("power", 26);
        KEYS.put("wake", 224);
    }

    private WebView web;
    private SharedPreferences prefs;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        getWindow().setStatusBarColor(Color.parseColor("#020304"));
        getWindow().setNavigationBarColor(Color.parseColor("#020304"));

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#020304"));
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(true);
        web.getSettings().setAllowUniversalAccessFromFileURLs(true);
        web.addJavascriptInterface(new Bridge(), "Phone");
        web.loadUrl("file:///android_asset/remote.html");
        setContentView(web);

        if (host().isEmpty()) {
            askHost();
        } else {
            PhoneAdb.run(this, host(), "true");
        }
    }

    private String host() {
        return prefs.getString(KEY_HOST, "");
    }

    private void askHost() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setText(host().isEmpty() ? DEFAULT_HOST : host());
        new AlertDialog.Builder(this)
                .setTitle("Adresse des Fire TV Sticks")
                .setMessage("Steht am Fernseher unten in der Kommandozentrale.")
                .setView(input)
                .setPositiveButton("Speichern", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String value = input.getText().toString().trim();
                        int colon = value.indexOf(':');
                        if (colon > 0) {
                            value = value.substring(0, colon);
                        }
                        if (!value.matches("[A-Za-z0-9.\\-]+")) {
                            return;
                        }
                        prefs.edit().putString(KEY_HOST, value).apply();
                        PhoneAdb.reset();
                        PhoneAdb.run(RemoteActivity.this, value, "true");
                        web.reload();
                    }
                })
                .setNegativeButton("Abbrechen", null)
                .show();
    }

    private void adb(String command) {
        PhoneAdb.run(this, host(), command);
    }

    private final class Bridge {

        @JavascriptInterface
        public String host() {
            return RemoteActivity.this.host();
        }

        @JavascriptInterface
        public void askHost() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    RemoteActivity.this.askHost();
                }
            });
        }

        @JavascriptInterface
        public String status() {
            return PhoneAdb.status();
        }

        @JavascriptInterface
        public void key(String name) {
            Integer code = KEYS.get(name);
            if (code != null) {
                adb("input keyevent " + code);
            }
        }

        @JavascriptInterface
        public void launch(String component) {
            if (component != null && component.matches("[A-Za-z0-9._$]+/[A-Za-z0-9._$]+")) {
                adb("input keyevent 224; am start -n '" + component + "'");
            }
        }

        @JavascriptInterface
        public void mirror() {
            adb("input keyevent 224; am start -n com.amazon.cast.sink/.DisplayMirroringSinkActivity");
        }

        @JavascriptInterface
        public void home() {
            adb("input keyevent 224; am start -n de.bode.tvstart/.MainActivity");
        }
    }
}
