package de.bode.tvstart;

import android.content.Context;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;

/** Kleiner Webserver im Heimnetz: liefert die Fernbedienungs-Seite und nimmt ihre Befehle an. */
final class RemoteServer extends Thread {

    static final int PORT = 8765;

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
    }

    private final Context context;

    RemoteServer(Context context) {
        super("tvstart-remote");
        this.context = context.getApplicationContext();
        setDaemon(true);
    }

    static String address() {
        try {
            Enumeration<NetworkInterface> nets = NetworkInterface.getNetworkInterfaces();
            while (nets != null && nets.hasMoreElements()) {
                NetworkInterface n = nets.nextElement();
                if (!n.isUp() || n.isLoopback()) {
                    continue;
                }
                Enumeration<InetAddress> addrs = n.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress a = addrs.nextElement();
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) {
                        return a.getHostAddress() + ":" + PORT;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    @Override
    public void run() {
        while (true) {
            try (ServerSocket server = new ServerSocket(PORT)) {
                while (true) {
                    final Socket socket = server.accept();
                    new Thread(new Runnable() {
                        @Override
                        public void run() {
                            handle(socket);
                        }
                    }).start();
                }
            } catch (Throwable t) {
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    private void handle(Socket socket) {
        try {
            socket.setSoTimeout(8000);
            BufferedReader in = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), "UTF-8"));
            String line = in.readLine();
            if (line == null) {
                return;
            }
            String[] parts = line.split(" ");
            String target = parts.length > 1 ? parts[1] : "/";
            String path = target;
            String query = "";
            int q = target.indexOf('?');
            if (q >= 0) {
                path = target.substring(0, q);
                query = target.substring(q + 1);
            }

            byte[] body;
            String type = "text/plain; charset=utf-8";
            if ("/".equals(path) || "/index.html".equals(path)) {
                body = asset("remote.html");
                type = "text/html; charset=utf-8";
            } else if ("/api/apps".equals(path)) {
                body = Apps.json(context).getBytes("UTF-8");
                type = "application/json; charset=utf-8";
            } else if ("/api/status".equals(path)) {
                JSONObject o = new JSONObject();
                o.put("adb", Adb.status());
                o.put("auto", Apps.autoMirror(context));
                body = o.toString().getBytes("UTF-8");
                type = "application/json; charset=utf-8";
            } else if ("/api/launch".equals(path)) {
                body = Apps.launch(context, param(query, "pkg"), false).getBytes("UTF-8");
            } else if ("/api/mirror".equals(path)) {
                body = Apps.mirror(context, false).getBytes("UTF-8");
            } else if ("/api/home".equals(path)) {
                body = Apps.home(context, false).getBytes("UTF-8");
            } else if ("/api/key".equals(path)) {
                body = key(param(query, "k")).getBytes("UTF-8");
            } else {
                body = "Nicht gefunden".getBytes("UTF-8");
            }

            OutputStream out = socket.getOutputStream();
            out.write(("HTTP/1.1 200 OK\r\nContent-Type: " + type + "\r\nContent-Length: "
                    + body.length + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n")
                    .getBytes("UTF-8"));
            out.write(body);
            out.flush();
        } catch (Throwable ignored) {
        } finally {
            try {
                socket.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private String key(String name) {
        Integer code = KEYS.get(name);
        if (code == null) {
            return "Unbekannte Taste";
        }
        if (!"power".equals(name)) {
            Apps.wake(context);
        }
        Adb.run(context, "input keyevent " + code);
        return Adb.connected() ? "Gesendet" : "Steuerung: " + Adb.status();
    }

    private static String param(String query, String name) {
        try {
            for (String pair : query.split("&")) {
                int eq = pair.indexOf('=');
                if (eq > 0 && pair.substring(0, eq).equals(name)) {
                    return URLDecoder.decode(pair.substring(eq + 1), "UTF-8");
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private byte[] asset(String name) throws Exception {
        try (InputStream in = context.getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }
}
