package com.jg.tvbridge.agent;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public final class AppCatalog {
    private AppCatalog() { }

    public static JSONObject refresh(Context context) throws Exception {
        final PackageManager manager = context.getPackageManager();
        List<ApplicationInfo> installed = manager.getInstalledApplications(0);
        Collections.sort(installed, new Comparator<ApplicationInfo>() {
            @Override public int compare(ApplicationInfo a, ApplicationInfo b) {
                String first = manager.getApplicationLabel(a).toString();
                String second = manager.getApplicationLabel(b).toString();
                return first.compareToIgnoreCase(second);
            }
        });

        JSONArray apps = new JSONArray();
        for (ApplicationInfo info : installed) {
            try {
                PackageInfo packageInfo = manager.getPackageInfo(info.packageName, 0);
                JSONObject item = new JSONObject()
                        .put("name", CustomAppNames.displayName(info.packageName, manager.getApplicationLabel(info).toString()))
                        .put("originalName", manager.getApplicationLabel(info).toString())
                        .put("package", info.packageName)
                        .put("version", packageInfo.versionName == null ? "" : packageInfo.versionName)
                        .put("versionCode", packageInfo.versionCode)
                        .put("enabled", info.enabled)
                        .put("system", (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0)
                        .put("launchable", manager.getLaunchIntentForPackage(info.packageName) != null);
                apps.put(item);
            } catch (Exception ignored) { }
        }

        JSONObject result = new JSONObject()
                .put("count", apps.length())
                .put("apps", apps)
                .put("updatedAt", System.currentTimeMillis());
        context.getSharedPreferences("jg_app_catalog", Context.MODE_PRIVATE)
                .edit().putString("catalog", result.toString())
                .putLong("updated_at", System.currentTimeMillis()).apply();
        return result;
    }
}
