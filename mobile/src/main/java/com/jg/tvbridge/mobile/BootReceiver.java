package com.jg.tvbridge.mobile;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import androidx.core.content.ContextCompat;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;

        android.content.SharedPreferences prefs =
                context.getSharedPreferences("paired_tv", Context.MODE_PRIVATE);

        if (prefs.getString("token", "").isEmpty()
                || prefs.getString("host", "").isEmpty()) return;

        try {
            Intent service = new Intent(context, ReconnectService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, service);
            } else {
                context.startService(service);
            }
        } catch (RuntimeException error) {
            android.util.Log.e("JGTVBridge", "No se pudo iniciar la reconexión tras el arranque", error);
        }
    }
}