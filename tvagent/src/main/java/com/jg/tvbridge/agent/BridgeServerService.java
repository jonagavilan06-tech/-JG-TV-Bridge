// Release rebuild for JG TV Bridge remote/apps/mouse update.
package com.jg.tvbridge.agent;

import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.media.AudioManager;
import android.os.IBinder;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import java.io.ByteArrayOutputStream;
import android.util.Base64;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.SecureRandom;
import java.util.Locale;

import org.json.JSONObject;
import rikka.shizuku.Shizuku;

public class BridgeServerService extends Service {
    private volatile boolean running;
    private ServerSocket server;
    private SharedPreferences prefs;

    @Override public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences("bridge", MODE_PRIVATE);
        if (prefs.getString("auth_token", null) == null)
            prefs.edit().putString("auth_token", randomHex(32)).apply();
        if (prefs.getString("pair_secret", null) == null)
            prefs.edit().putString("pair_secret", randomHex(8)).apply();
        try { AppCatalog.refresh(this); } catch (Exception ignored) { }
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        if (!getSharedPreferences("bridge", MODE_PRIVATE).getBoolean("pointer_hidden", false)
                && (android.os.Build.VERSION.SDK_INT < 23 || android.provider.Settings.canDrawOverlays(this))) {
            try { startService(new Intent(this, PointerOverlayService.class)); }
            catch (Exception ignored) { }
        }
        startServer();
        return START_STICKY;
    }

    private synchronized void startServer() {
        if (running) return;
        running = true;
        new Thread(() -> {
            try {
                server = new ServerSocket();
                server.setReuseAddress(true);
                server.bind(new InetSocketAddress(8765));
                while (running && !server.isClosed()) {
                    Socket socket = server.accept();
                    new Thread(() -> handle(socket), "JGTVBridgeRequest").start();
                }
            } catch (Exception ignored) {
            } finally {
                running = false;
            }
        }, "JGTVBridgeServer").start();
    }

    private void handle(Socket socket) {
        try (Socket client = socket;
             InputStream in = client.getInputStream();
             OutputStream out = client.getOutputStream()) {

            String first = readHttpLine(in);
            String line;
            String supplied = "";
            int length = 0;

            while ((line = readHttpLine(in)) != null && !line.isEmpty()) {
                String low = line.toLowerCase(Locale.US);
                if (low.startsWith("x-jg-token:"))
                    supplied = line.substring(line.indexOf(':') + 1).trim();
                if (low.startsWith("content-length:"))
                    length = Integer.parseInt(line.substring(line.indexOf(':') + 1).trim());
            }

            if (length < 0 || length > 4096) {
                writeResponse(out, 400, new JSONObject().put("error", "invalid_content_length"));
                return;
            }

            byte[] data = new byte[length];
            int read = 0;
            while (read < length) {
                int count = in.read(data, read, length - read);
                if (count < 0) break;
                read += count;
            }
            String body = new String(data, 0, read, "UTF-8");

            int code = 401;
            JSONObject response = new JSONObject().put("error", "unauthorized");
            boolean authenticated = supplied.equals(prefs.getString("auth_token", ""));

            if ("POST /pair HTTP/1.1".equals(first)) {
                try {
                    JSONObject input = new JSONObject(body);
                    String expected = prefs.getString("pair_secret", "");
                    if (!expected.isEmpty() && expected.equals(input.optString("pairSecret", ""))) {
                        prefs.edit()
                                .putString("paired_device", input.optString("deviceName", "Android"))
                                .remove("pair_secret")
                                .putBoolean("connect_requested", false)
                                .apply();
                        code = 200;
                        response = new JSONObject()
                                .put("token", prefs.getString("auth_token", ""))
                                .put("deviceId", prefs.getString("device_id", ""));
                    } else {
                        response = new JSONObject().put("error", "invalid_pair_code");
                    }
                } catch (Exception e) {
                    code = 400;
                    response = new JSONObject().put("error", "bad_request");
                }
            } else if ("GET /status HTTP/1.1".equals(first) && authenticated) {
                code = 200;
                response = new JSONObject()
                        .put("app", "JG TV Bridge Agent")
                        .put("version", BuildConfig.VERSION_NAME)
                        .put("status", "online")
                        .put("device", android.os.Build.MODEL)
                        .put("capabilities", new org.json.JSONArray()
                                .put("tv_status").put("volume_get").put("volume_set")
                                .put("volume_up").put("volume_down").put("open_app").put("list_apps")
                                .put("remote_direction").put("remote_ok").put("mouse_move").put("mouse_click")
                                .put("smart_execute").put("analyze_screen").put("refresh_apps"));
            } else if ("POST /command HTTP/1.1".equals(first) && authenticated) {
                try {
                    JSONObject input = new JSONObject(body);
                    response = executeCommand(input);
                    code = response.optBoolean("ok", false) ? 200 : 400;
                } catch (Exception e) {
                    code = 400;
                    response = new JSONObject().put("ok", false).put("error", "bad_request");
                }
            } else if ("GET /connect-request HTTP/1.1".equals(first) && authenticated) {
                code = 200;
                response = new JSONObject().put("connect", prefs.getBoolean("connect_requested", false));
            } else if ("POST /connected HTTP/1.1".equals(first) && authenticated) {
                prefs.edit().putBoolean("connect_requested", false).apply();
                code = 200;
                response = new JSONObject().put("ok", true);
            }

            writeResponse(out, code, response);
        } catch (Exception ignored) {
        }
    }


    private String readHttpLine(InputStream input) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int value;
        while ((value = input.read()) != -1) {
            if (value == '\n') break;
            if (value != '\r') bytes.write(value);
            if (bytes.size() > 8192) throw new java.io.IOException("HTTP header too long");
        }
        if (value == -1 && bytes.size() == 0) return null;
        return new String(bytes.toByteArray(), "UTF-8");
    }

    private JSONObject executeCommand(JSONObject input) throws Exception {
        String action = input.optString("action", "");
        JSONObject params = input.optJSONObject("parameters");
        if (params == null) params = new JSONObject();

        if ("tv_status".equals(action) || "volume_get".equals(action)) {
            return new JSONObject().put("ok", true).put("result", volumeInfo());
        }

        if ("volume_up".equals(action) || "volume_down".equals(action)) {
            AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
            int direction = "volume_up".equals(action)
                    ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER;
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0);
            return new JSONObject().put("ok", true).put("result", volumeInfo());
        }

        if ("volume_set".equals(action)) {
            int percent = params.optInt("value", -1);
            if (percent < 0 || percent > 100)
                return new JSONObject().put("ok", false).put("error", "volume_out_of_range");
            AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
            int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int target = Math.round(max * (percent / 100f));
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0);
            return new JSONObject().put("ok", true).put("result", volumeInfo());
        }

        if ("remote_direction".equals(action)) {
            String direction = params.optString("direction", "");
            boolean sent = RemoteAccessibilityService.direction(direction);
            return sent ? new JSONObject().put("ok", true).put("result", "direction_sent")
                    : new JSONObject().put("ok", false).put("error", "accessibility_service_disabled_or_gesture_failed");
        }

        if ("remote_ok".equals(action)) {
            boolean sent = RemoteAccessibilityService.ok();
            return sent ? new JSONObject().put("ok", true).put("result", "ok_tap_sent")
                    : new JSONObject().put("ok", false).put("error", "accessibility_service_disabled_or_gesture_failed");
        }

        if ("pointer_hide".equals(action)) {
            getSharedPreferences("bridge", MODE_PRIVATE).edit().putBoolean("pointer_hidden", true).apply();
            stopService(new Intent(this, PointerOverlayService.class));
            RemoteAccessibilityService.setPointerVisible(false);
            return new JSONObject().put("ok", true).put("result", "pointer_hidden");
        }

        if ("pointer_show".equals(action)) {
            if (android.os.Build.VERSION.SDK_INT >= 23 && !android.provider.Settings.canDrawOverlays(this))
                return new JSONObject().put("ok", false).put("error", "overlay_permission_missing_on_tv");
            getSharedPreferences("bridge", MODE_PRIVATE).edit().putBoolean("pointer_hidden", false).apply();
            RemoteAccessibilityService.setPointerVisible(true);
            startService(new Intent(this, PointerOverlayService.class));
            return new JSONObject().put("ok", true).put("result", "pointer_visible");
        }

        if ("mouse_select".equals(action)) {
            int[] position = PointerOverlayService.getPointerPosition();
            if (position == null)
                return new JSONObject().put("ok", false).put("error", "pointer_not_visible");
            if (!Shizuku.pingBinder())
                return new JSONObject().put("ok", false).put("error", "shizuku_not_running_on_tv");
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED)
                return new JSONObject().put("ok", false).put("error", "shizuku_permission_not_granted_on_tv");
            try {
                java.lang.reflect.Method method = Shizuku.class.getDeclaredMethod(
                        "newProcess", String[].class, String[].class, String.class);
                method.setAccessible(true);
                Process process = (Process) method.invoke(null,
                        new String[]{"/system/bin/input", "tap", String.valueOf(position[0]), String.valueOf(position[1])},
                        null, null);
                int exitCode = process.waitFor();
                return exitCode == 0
                        ? new JSONObject().put("ok", true).put("result", "pointer_selected")
                        : new JSONObject().put("ok", false).put("error", "shizuku_tap_failed_" + exitCode);
            } catch (Exception error) {
                return new JSONObject().put("ok", false).put("error", "shizuku_tap_error: " + error.getMessage());
            }
        }

        if ("mouse_move".equals(action)) {
            float x = (float) params.optDouble("x", 0.5);
            float y = (float) params.optDouble("y", 0.5);
            if (getSharedPreferences("bridge", MODE_PRIVATE).getBoolean("pointer_hidden", false))
                return new JSONObject().put("ok", true).put("result", "pointer_hidden");
            boolean moved = PointerOverlayService.movePointer(x, y);
            if (!moved && (android.os.Build.VERSION.SDK_INT < 23 || android.provider.Settings.canDrawOverlays(this))) {
                try {
                    startService(new Intent(this, PointerOverlayService.class));
                    for (int attempt = 0; attempt < 10 && !moved; attempt++) {
                        Thread.sleep(50);
                        moved = PointerOverlayService.movePointer(x, y);
                    }
                } catch (Exception ignored) { }
            }
            if (!moved) moved = RemoteAccessibilityService.movePointer(x, y);
            if (moved) return new JSONObject().put("ok", true).put("result", "pointer_moved");
            boolean overlayAllowed = android.os.Build.VERSION.SDK_INT < 23 || android.provider.Settings.canDrawOverlays(this);
            return new JSONObject().put("ok", false).put("error",
                    overlayAllowed ? "pointer_service_not_running_accessibility_disabled"
                            : "overlay_permission_missing_on_tv");
        }

        if ("mouse_click".equals(action)) {
            boolean clicked = RemoteAccessibilityService.clickPointer(
                    (float) params.optDouble("x", 0.5),
                    (float) params.optDouble("y", 0.5));
            return clicked ? new JSONObject().put("ok", true).put("result", "click_sent")
                    : new JSONObject().put("ok", false).put("error", "accessibility_service_disabled_or_gesture_failed");
        }

        if ("smart_execute".equals(action)) {
            String instruction = params.optString("instruction", "").trim();
            if (instruction.isEmpty()) return new JSONObject().put("ok", false).put("error", "instruction_required");
            return SmartAutomation.execute(this, instruction);
        }

        if ("analyze_screen".equals(action)) {
            return SmartAutomation.analyzeCurrentScreen(this);
        }

        if ("refresh_apps".equals(action)) {
            JSONObject catalog = AppCatalog.refresh(this);
            return new JSONObject().put("ok", true).put("result", catalog);
        }

        if ("open_opera".equals(action)) {
            return openOpera(params);
        }

        if ("list_apps".equals(action)) {
            return listInstalledApps();
        }

        if ("open_app".equals(action)) {
            String requested = params.optString("app", "").trim();
            if (requested.isEmpty())
                requested = params.optString("package", "").trim();
            if (requested.isEmpty())
                return new JSONObject().put("ok", false).put("error", "app_name_required");

            PackageManager manager = getPackageManager();
            String packageName = findInstalledPackage(requested);
            if (packageName == null) {
                String alias = allowedPackage(requested.toLowerCase(Locale.US));
                if (alias != null) packageName = alias;
            }
            if (packageName == null)
                return new JSONObject().put("ok", false).put("error", "app_not_found")
                        .put("requested", requested);

            Intent launch = manager.getLaunchIntentForPackage(packageName);
            if (launch == null)
                return new JSONObject().put("ok", false).put("error", "app_not_launchable")
                        .put("requested", requested).put("package", packageName);
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(launch);
            String label = packageName;
            try {
                android.content.pm.ApplicationInfo info = manager.getApplicationInfo(packageName, 0);
                label = manager.getApplicationLabel(info).toString();
            } catch (Exception ignored) { }
            return new JSONObject().put("ok", true).put("result",
                    new JSONObject().put("opened", label).put("package", packageName));
        }

        return new JSONObject().put("ok", false).put("error", "unsupported_action");
    }

    private JSONObject listInstalledApps() throws Exception {
        try { AppCatalog.refresh(this); } catch (Exception ignored) { }
        PackageManager manager = getPackageManager();
        java.util.ArrayList<JSONObject> apps = new java.util.ArrayList<>();

        for (android.content.pm.ApplicationInfo info : manager.getInstalledApplications(0)) {
            try {
                String originalLabel = manager.getApplicationLabel(info).toString();
                String label = CustomAppNames.displayName(info.packageName, originalLabel);
                Intent launch = manager.getLaunchIntentForPackage(info.packageName);
                boolean system = (info.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
                JSONObject item = new JSONObject()
                        .put("name", label)
                        .put("originalName", originalLabel)
                        .put("package", info.packageName)
                        .put("type", system ? "system" : "user")
                        .put("enabled", info.enabled)
                        .put("launchable", launch != null)
                        .put("icon", appIconBase64(info.packageName));
                apps.add(item);
            } catch (Exception ignored) { }
        }

        java.util.Collections.sort(apps, (left, right) ->
                left.optString("name", "").compareToIgnoreCase(right.optString("name", "")));
        org.json.JSONArray result = new org.json.JSONArray();
        for (JSONObject item : apps) result.put(item);

        return new JSONObject().put("ok", true).put("result",
                new JSONObject().put("count", apps.size()).put("apps", result));
    }


    private String appIconBase64(String packageName) {
        try {
            Drawable drawable = getPackageManager().getApplicationIcon(packageName);
            Bitmap bitmap = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            drawable.setBounds(0, 0, 72, 72);
            drawable.draw(canvas);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
            byte[] bytes = output.toByteArray();
            bitmap.recycle();
            return Base64.encodeToString(bytes, Base64.NO_WRAP);
        } catch (Exception e) {
            return "";
        }
    }

    private String findInstalledPackage(String requested) {
        PackageManager manager = getPackageManager();
        String customPackage = CustomAppNames.packageForName(requested);
        if (customPackage != null) {
            try { manager.getApplicationInfo(customPackage, 0); return customPackage; }
            catch (Exception ignored) { return null; }
        }
        String exactLabel = null;
        String partialLabel = null;
        int partialMatches = 0;

        for (android.content.pm.ApplicationInfo info : manager.getInstalledApplications(0)) {
            if (info.packageName.equalsIgnoreCase(requested)) return info.packageName;
            try {
                String label = manager.getApplicationLabel(info).toString();
                if (label.equalsIgnoreCase(requested)) {
                    exactLabel = info.packageName;
                    break;
                }
                if (label.toLowerCase(Locale.US).contains(requested.toLowerCase(Locale.US))) {
                    partialLabel = info.packageName;
                    partialMatches++;
                }
            } catch (Exception ignored) { }
        }
        if (exactLabel != null) return exactLabel;
        if (partialMatches == 1) return partialLabel;
        return null;
    }

    private JSONObject volumeInfo() throws Exception {
        AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        int current = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int percent = max == 0 ? 0 : Math.round(current * 100f / max);
        return new JSONObject().put("device", android.os.Build.MODEL)
                .put("volume", current).put("maxVolume", max).put("volumePercent", percent);
    }

    private JSONObject openOpera(JSONObject params) throws Exception {
        PackageManager manager = getPackageManager();
        String operaPackage = null;
        String exactMatch = null;

        for (android.content.pm.ApplicationInfo appInfo : manager.getInstalledApplications(0)) {
            String label;
            try {
                label = manager.getApplicationLabel(appInfo).toString();
            } catch (Exception ignored) {
                continue;
            }
            if (label.equalsIgnoreCase("Opera")) {
                exactMatch = appInfo.packageName;
                break;
            }
            if (label.toLowerCase(Locale.US).contains("opera") && operaPackage == null) {
                operaPackage = appInfo.packageName;
            }
        }

        if (exactMatch != null) operaPackage = exactMatch;
        if (operaPackage == null) {
            return new JSONObject().put("ok", false)
                    .put("error", "opera_not_installed")
                    .put("message", "No se encontró una aplicación instalada cuyo nombre contenga Opera.");
        }

        String targetUrl = params.optString("url", "").trim();
        Intent launch;
        if (!targetUrl.isEmpty()) {
            launch = new Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl));
            launch.setPackage(operaPackage);
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (launch.resolveActivity(manager) == null) {
                return new JSONObject().put("ok", false)
                        .put("error", "opera_cannot_open_url")
                        .put("package", operaPackage);
            }
        } else {
            launch = manager.getLaunchIntentForPackage(operaPackage);
            if (launch == null) {
                return new JSONObject().put("ok", false)
                        .put("error", "opera_no_launch_activity")
                        .put("package", operaPackage);
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }

        startActivity(launch);
        JSONObject result = new JSONObject()
                .put("opened", "Opera")
                .put("package", operaPackage);
        if (!targetUrl.isEmpty()) result.put("url", targetUrl);
        return new JSONObject().put("ok", true).put("result", result);
    }

    private String allowedPackage(String app) {
        if ("youtube".equals(app)) return "com.google.android.youtube.tv";
        if ("youtube_mobile".equals(app)) return "com.google.android.youtube";
        if ("netflix".equals(app)) return "com.netflix.mediaclient";
        if ("prime_video".equals(app)) return "com.amazon.avod.thirdpartyclient";
        if ("disney_plus".equals(app)) return "com.disney.disneyplus";
        return null;
    }

    private void writeResponse(OutputStream out, int code, JSONObject response) throws Exception {
        String reason = code == 200 ? "OK" : (code == 400 ? "Bad Request" : "Unauthorized");
        byte[] bytes = response.toString().getBytes("UTF-8");
        String headers = "HTTP/1.1 " + code + " " + reason
                + "\r\nContent-Type: application/json; charset=utf-8"
                + "\r\nContent-Length: " + bytes.length
                + "\r\nConnection: close\r\n\r\n";
        out.write(headers.getBytes("UTF-8"));
        out.write(bytes);
        out.flush();
    }

    private String randomHex(int count) {
        byte[] bytes = new byte[count];
        new SecureRandom().nextBytes(bytes);
        StringBuilder result = new StringBuilder();
        for (byte value : bytes)
            result.append(String.format(Locale.US, "%02x", value & 255));
        return result.toString();
    }

    @Override public void onDestroy() {
        running = false;
        try { if (server != null) server.close(); } catch (Exception ignored) { }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}