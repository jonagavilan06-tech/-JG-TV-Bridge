package com.jg.tvbridge.agent;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.widget.Button;
import android.widget.TextView;
import androidx.core.content.FileProvider;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

public final class TvAgentUpdater {
    private static final String API = "https://api.github.com/repos/jonagavilan06-tech/-JG-TV-Bridge/releases?per_page=100";
    private static final String PREFIX = "tvagent-v";
    private static final String DOWNLOAD_PROXY = "https://jg-tv-bridge.jonagavilan06.workers.dev/updates/tvagent/v";
    private TvAgentUpdater() {}

    public static void check(Activity activity, TextView info, Button button) {
        info.setText("Buscando actualizaciones del agente de TV…");
        button.setEnabled(false);
        new Thread(() -> {
            HttpURLConnection connection = null;
            try {
                URL url = new URL(API);
                connection = (HttpURLConnection) url.openConnection();
                connection.setConnectTimeout(12000);
                connection.setReadTimeout(12000);
                connection.setRequestProperty("Accept", "application/vnd.github+json");
                connection.setRequestProperty("User-Agent", "JG-TV-Bridge-TV-Agent-Updater");
                int code = connection.getResponseCode();
                if (code != 200) throw new Exception("GitHub respondió HTTP " + code);
                String body = readAll(connection.getInputStream());
                JSONArray releases = new JSONArray(body);
                String current = activity.getPackageManager()
                        .getPackageInfo(activity.getPackageName(), 0).versionName;
                JSONObject best = null;
                String bestVersion = null;
                String apkUrl = null;
                for (int i = 0; i < releases.length(); i++) {
                    JSONObject release = releases.getJSONObject(i);
                    if (release.optBoolean("draft", true) || release.optBoolean("prerelease", true)) continue;
                    String tag = release.optString("tag_name", "");
                    if (!tag.startsWith(PREFIX)) continue;
                    String version = tag.substring(PREFIX.length());
                    if (compareVersions(version, current) <= 0) continue;
                    JSONArray assets = release.optJSONArray("assets");
                    if (assets == null) continue;
                    String expected = "jg-tv-bridge-tvagent-v" + version + ".apk";
                    for (int j = 0; j < assets.length(); j++) {
                        JSONObject asset = assets.getJSONObject(j);
                        if (expected.equals(asset.optString("name"))) {
                            String candidate = asset.optString("browser_download_url", "");
                            if (candidate.startsWith("https://github.com/") &&
                                    (bestVersion == null || compareVersions(version, bestVersion) > 0)) {
                                best = release;
                                bestVersion = version;
                                apkUrl = candidate;
                            }
                        }
                    }
                }
                final String foundVersion = bestVersion;
                final String foundUrl = bestVersion == null ? null : DOWNLOAD_PROXY + bestVersion + ".apk";
                activity.runOnUiThread(() -> {
                    if (foundVersion == null) {
                        info.setText("El agente está actualizado. Versión instalada: " + current);
                        button.setText("Buscar actualización");
                        button.setOnClickListener(v -> check(activity, info, button));
                    } else {
                        info.setText("Nueva versión disponible: " + foundVersion +
                                "\nVersión instalada: " + current +
                                "\nPulsa para descargar e instalar.");
                        button.setText("Actualizar a " + foundVersion);
                        button.setOnClickListener(v -> downloadAndInstall(activity, foundUrl, foundVersion, info, button));
                    }
                    button.setEnabled(true);
                });
            } catch (Exception e) {
                activity.runOnUiThread(() -> {
                    info.setText("No se pudo comprobar la actualización: " + e.getMessage());
                    button.setText("Reintentar búsqueda");
                    button.setEnabled(true);
                    button.setOnClickListener(v -> check(activity, info, button));
                });
            } finally {
                if (connection != null) connection.disconnect();
            }
        }).start();
    }

    private static void downloadAndInstall(Activity activity, String downloadUrl, String version,
                                           TextView info, Button button) {
        button.setEnabled(false);
        button.setText("Descargando…");
        info.setText("Descargando versión " + version + ". No apagues la TV.");
        new Thread(() -> {
            HttpURLConnection connection = null;
            try {
                URL url = new URL(downloadUrl);
                if (!"https".equals(url.getProtocol()) || !"jg-tv-bridge.jonagavilan06.workers.dev".equalsIgnoreCase(url.getHost()))
                    throw new Exception("La dirección de descarga no es válida.");
                connection = (HttpURLConnection) url.openConnection();
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(45000);
                connection.setInstanceFollowRedirects(true);
                int code = connection.getResponseCode();
                if (code != 200) throw new Exception("Error de descarga HTTP " + code);
                File folder = new File(activity.getCacheDir(), "tv-agent-updates");
                if (!folder.exists() && !folder.mkdirs()) throw new Exception("No se pudo crear la carpeta temporal.");
                File apk = new File(folder, "jg-tv-bridge-tvagent-" + version + ".apk");
                InputStream input = new BufferedInputStream(connection.getInputStream());
                FileOutputStream output = new FileOutputStream(apk);
                byte[] buffer = new byte[8192];
                int count;
                long total = 0;
                while ((count = input.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                    total += count;
                }
                output.flush();
                output.close();
                input.close();
                if (total < 100000) throw new Exception("El archivo descargado está incompleto.");
                java.io.FileInputStream check = new java.io.FileInputStream(apk);
                int p = check.read();
                int k = check.read();
                check.close();
                if (p != 0x50 || k != 0x4b) throw new Exception("El archivo descargado no es un APK válido.");
                Uri uri = FileProvider.getUriForFile(activity,
                        activity.getPackageName() + ".fileprovider", apk);
                Intent install = new Intent(Intent.ACTION_VIEW);
                install.setDataAndType(uri, "application/vnd.android.package-archive");
                install.setPackage("com.apkmirror.helper.prod");
                install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                if (install.resolveActivity(activity.getPackageManager()) == null) {
                    throw new Exception("APKMirror Installer no reconoce el archivo APK. Comprueba que esté instalado.");
                }
                activity.runOnUiThread(() -> {
                    info.setText("Descarga terminada. Confirma la instalación en APKMirror Installer.");
                    button.setEnabled(true);
                    button.setText("Buscar actualización");
                    button.setOnClickListener(v -> check(activity, info, button));
                    activity.startActivity(install);
                });
            } catch (Exception e) {
                activity.runOnUiThread(() -> {
                    info.setText("No se pudo instalar la actualización: " + e.getMessage());
                    button.setEnabled(true);
                    button.setText("Reintentar");
                    button.setOnClickListener(v -> check(activity, info, button));
                });
            } finally {
                if (connection != null) connection.disconnect();
            }
        }).start();
    }

    private static String readAll(InputStream stream) throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(stream, "UTF-8"));
        StringBuilder result = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) result.append(line);
        reader.close();
        return result.toString();
    }

    private static int compareVersions(String first, String second) {
        String[] a = first.split("\\.");
        String[] b = second.split("\\.");
        int count = Math.max(a.length, b.length);
        for (int i = 0; i < count; i++) {
            int x = i < a.length ? parsePart(a[i]) : 0;
            int y = i < b.length ? parsePart(b[i]) : 0;
            if (x != y) return Integer.compare(x, y);
        }
        return 0;
    }

    private static int parsePart(String value) {
        try { return Integer.parseInt(value.replaceAll("[^0-9].*$", "")); }
        catch (Exception e) { return 0; }
    }
}
