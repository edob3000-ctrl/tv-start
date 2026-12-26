package de.bode.tvstart;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Startet nach dem Hochfahren den Hintergrunddienst und die Oberflaeche. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        WakeService.start(context);
        MainActivity.launch(context, true);
    }
}
