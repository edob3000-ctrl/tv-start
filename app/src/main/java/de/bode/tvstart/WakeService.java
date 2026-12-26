package de.bode.tvstart;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

/**
 * Laeuft im Hintergrund: holt die Oberflaeche nach vorn, wenn der Stick aufwacht,
 * und haelt den Webserver fuer die Fernbedienung am Leben.
 */
public class WakeService extends Service {

    private static final String CHANNEL = "tvstart";
    private static RemoteServer server;

    private final BroadcastReceiver screenOn = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            quietUntil = System.currentTimeMillis() + 8000;
            MainActivity.launch(context, true);
        }
    };

    private static final String AMAZON_HOME = "com.amazon.tv.launcher";

    /** Nach dem Einschalten kurz nicht eingreifen, damit der Autostart nicht gestoert wird. */
    private static volatile long quietUntil = 0;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private long lastSeen = System.currentTimeMillis();

    /** Schaut nach, ob Amazons Startseite nach vorn gekommen ist, und holt dann die Hoehle. */
    private final Runnable homeWatch = new Runnable() {
        @Override
        public void run() {
            try {
                checkHome();
            } catch (Throwable ignored) {
            }
            handler.postDelayed(this, 400);
        }
    };

    private void checkHome() {
        long now = System.currentTimeMillis();
        UsageStatsManager usm = (UsageStatsManager) getSystemService(USAGE_STATS_SERVICE);
        if (usm == null) {
            return;
        }
        UsageEvents events = usm.queryEvents(lastSeen, now + 1000);
        UsageEvents.Event e = new UsageEvents.Event();
        boolean amazonOnTop = false;
        while (events.hasNextEvent()) {
            events.getNextEvent(e);
            if (e.getTimeStamp() >= lastSeen) {
                lastSeen = e.getTimeStamp() + 1;
            }
            if (e.getEventType() == UsageEvents.Event.ACTIVITY_RESUMED) {
                amazonOnTop = AMAZON_HOME.equals(e.getPackageName());
            }
        }
        if (amazonOnTop && now > quietUntil && Apps.homeRedirect(this)) {
            MainActivity.launch(this, false);
        }
    }

    private boolean registered = false;
    private PowerManager.WakeLock wakeLock;

    static void start(Context context) {
        try {
            Intent i = new Intent(context, WakeService.class);
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(i);
            } else {
                context.startService(i);
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            NotificationChannel ch = new NotificationChannel(CHANNEL, "TV Start",
                    NotificationManager.IMPORTANCE_MIN);
            nm.createNotificationChannel(ch);
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this);
        }
        Notification n = b.setContentTitle("TV Start")
                .setContentText("Kommandozentrale aktiv")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .build();
        startForeground(1, n);

        registerReceiver(screenOn, new IntentFilter(Intent.ACTION_SCREEN_ON));
        registered = true;

        // Damit die Fernbedienung den Stick auch im Schlaf erreicht.
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tvstart:remote");
            wakeLock.acquire();
        } catch (Throwable ignored) {
        }

        handler.postDelayed(homeWatch, 400);

        synchronized (WakeService.class) {
            if (server == null) {
                server = new RemoteServer(this);
                server.start();
            }
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(homeWatch);
        if (registered) {
            try {
                unregisterReceiver(screenOn);
            } catch (Exception ignored) {
            }
        }
        try {
            if (wakeLock != null && wakeLock.isHeld()) {
                wakeLock.release();
            }
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
