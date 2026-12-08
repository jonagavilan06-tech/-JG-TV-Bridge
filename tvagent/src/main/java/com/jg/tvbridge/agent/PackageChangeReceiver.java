package com.jg.tvbridge.agent;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class PackageChangeReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        final PendingResult pending = goAsync();
        final Context appContext = context.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                try { AppCatalog.refresh(appContext); }
                catch (Exception ignored) { }
                finally { pending.finish(); }
            }
        }, "JGAppCatalogRefresh").start();
    }
}
