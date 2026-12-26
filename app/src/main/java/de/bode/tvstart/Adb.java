package de.bode.tvstart;

import android.content.Context;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dadb.AdbKeyPair;
import dadb.AdbShellResponse;
import dadb.Dadb;

/**
 * Verbindung der App zum ADB-Dienst des Sticks selbst (127.0.0.1:5555).
 * Darueber laufen Tasten, Lautstaerke, Aufwecken und Starts aus dem Hintergrund.
 * Beim ersten Mal fragt der Fernseher "USB-Debugging zulassen?".
 */
final class Adb {

    private static final ExecutorService QUEUE = Executors.newSingleThreadExecutor();
    private static Dadb conn;
    private static volatile String status = "nicht verbunden";

    private Adb() {
    }

    static String status() {
        return status;
    }

    static boolean connected() {
        return "verbunden".equals(status);
    }

    /** Befehl in die Warteschlange stellen, ohne auf das Ergebnis zu warten. */
    static void run(final Context context, final String command) {
        final Context app = context.getApplicationContext();
        QUEUE.execute(new Runnable() {
            @Override
            public void run() {
                exec(app, command);
            }
        });
    }

    /** Befehl ausfuehren und Ausgabe liefern; null bei Fehler. */
    static synchronized String exec(Context context, String command) {
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                if (conn == null) {
                    status = "wartet auf Freigabe am Fernseher";
                    File dir = context.getFilesDir();
                    File priv = new File(dir, "adbkey");
                    File pub = new File(dir, "adbkey.pub");
                    if (!priv.exists() || !pub.exists()) {
                        AdbKeyPair.generate(priv, pub);
                    }
                    conn = Dadb.create("127.0.0.1", 5555, AdbKeyPair.read(priv, pub));
                    // Erlaubt der App, sich selbst und andere Apps aus dem Hintergrund zu starten.
                    conn.shell("appops set " + context.getPackageName()
                            + " SYSTEM_ALERT_WINDOW allow");
                    status = "verbunden";
                }
                AdbShellResponse response = conn.shell(command);
                return response.getAllOutput();
            } catch (Throwable t) {
                close();
                String msg = t.getMessage();
                status = "Fehler: " + (msg != null ? msg : t.getClass().getSimpleName());
            }
        }
        return null;
    }

    private static void close() {
        try {
            if (conn != null) {
                conn.close();
            }
        } catch (Throwable ignored) {
        }
        conn = null;
    }
}
