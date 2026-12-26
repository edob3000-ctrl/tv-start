package de.bode.tvremote;

import android.content.Context;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dadb.AdbKeyPair;
import dadb.Dadb;

/**
 * ADB-Verbindung vom Handy zum Fire TV Stick (Port 5555 im Heimnetz).
 * Beim ersten Mal fragt der Fernseher "USB-Debugging zulassen?".
 */
final class PhoneAdb {

    private static final ExecutorService QUEUE = Executors.newSingleThreadExecutor();
    private static Dadb conn;
    private static String connectedHost = "";
    private static volatile String status = "nicht verbunden";

    private PhoneAdb() {
    }

    static String status() {
        return status;
    }

    static void run(Context context, final String host, final String command) {
        final Context app = context.getApplicationContext();
        QUEUE.execute(new Runnable() {
            @Override
            public void run() {
                exec(app, host, command);
            }
        });
    }

    private static synchronized void exec(Context context, String host, String command) {
        if (host == null || host.isEmpty()) {
            status = "Stick-Adresse fehlt";
            return;
        }
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                if (conn == null || !host.equals(connectedHost)) {
                    close();
                    status = "verbinde … bitte am Fernseher zulassen";
                    File dir = context.getFilesDir();
                    File priv = new File(dir, "adbkey");
                    File pub = new File(dir, "adbkey.pub");
                    if (!priv.exists() || !pub.exists()) {
                        AdbKeyPair.generate(priv, pub);
                    }
                    conn = Dadb.create(host, 5555, AdbKeyPair.read(priv, pub));
                    connectedHost = host;
                    // Erlaubt der Stick-App den Autostart und Starts aus dem Hintergrund.
                    conn.shell("appops set de.bode.tvstart SYSTEM_ALERT_WINDOW allow");
                    status = "verbunden";
                }
                conn.shell(command);
                status = "verbunden";
                return;
            } catch (Throwable t) {
                close();
                String msg = t.getMessage();
                status = "Fehler: " + (msg != null ? msg : t.getClass().getSimpleName());
            }
        }
    }

    static synchronized void reset() {
        close();
        status = "nicht verbunden";
    }

    private static void close() {
        try {
            if (conn != null) {
                conn.close();
            }
        } catch (Throwable ignored) {
        }
        conn = null;
        connectedHost = "";
    }
}
