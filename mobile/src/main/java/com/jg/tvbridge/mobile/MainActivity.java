// Release rebuild for JG TV Bridge remote/apps/mouse update.
package com.jg.tvbridge.mobile;

import android.app.Activity;
import android.os.Bundle;
import android.os.Build;
import androidx.core.content.ContextCompat;
import androidx.core.app.ActivityCompat;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.*;
import android.content.*;
import android.net.Uri;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;
import org.json.JSONObject;
import java.io.*;
import java.net.*;

public class MainActivity extends Activity {
    private TextView status, device;
    private EditText relayUrl, relayToken;
    private SharedPreferences prefs;
    private TextView updateInfo;
    private TextView relayDiagnosticText;
    private Button updateButton;
    private String updateApkUrl;
    private static final int CAMERA_PERMISSION_REQUEST = 741;
    private static final int NOTIFICATION_PERMISSION_REQUEST = 742;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("paired_tv", MODE_PRIVATE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(1);
        root.setPadding(28, 28, 28, 28);
        root.setGravity(Gravity.TOP);
        root.setBackgroundColor(Color.rgb(15, 23, 42));

        TextView title = new TextView(this);
        title.setText("JG TV Bridge");
        title.setTextSize(27);
        title.setTextColor(Color.WHITE);
        root.addView(title);

        updateInfo = new TextView(this);
        updateInfo.setTextColor(Color.WHITE);
        updateInfo.setTextSize(16);
        updateInfo.setPadding(0, 14, 0, 4);
        updateInfo.setVisibility(ViewGroup.GONE);
        root.addView(updateInfo);

        updateButton = new Button(this);
        updateButton.setText("Actualizar ahora");
        updateButton.setVisibility(ViewGroup.GONE);
        root.addView(updateButton);
        updateButton.setOnClickListener(v -> installAvailableUpdate());

        device = new TextView(this);
        device.setTextColor(Color.WHITE);
        device.setTextSize(17);
        device.setPadding(0, 16, 0, 8);
        root.addView(device);

        Button scan = new Button(this);
        scan.setText("Vincular TV mediante QR");
        root.addView(scan);

        Button reconnect = new Button(this);
        reconnect.setText("Conectar con TV guardada");
        root.addView(reconnect);

        TextView controlTitle = new TextView(this);
        controlTitle.setText("CENTRO DE CONTROL");
        controlTitle.setTextColor(Color.WHITE);
        controlTitle.setTextSize(18);
        controlTitle.setPadding(0, 22, 0, 8);
        root.addView(controlTitle);

        Button remoteSection = new Button(this);
        remoteSection.setText("Control remoto");
        root.addView(remoteSection);

        Button appsSection = new Button(this);
        appsSection.setText("Todas las aplicaciones");
        root.addView(appsSection);

        TextView operaTitle = new TextView(this);
        operaTitle.setText("PRUEBA DE INSTRUCCIONES PARA OPERA");
        operaTitle.setTextColor(Color.WHITE);
        operaTitle.setTextSize(18);
        operaTitle.setPadding(0, 24, 0, 8);
        root.addView(operaTitle);

        TextView operaDescription = new TextView(this);
        operaDescription.setText("Escribe qué quieres hacer en Opera. Ejemplo: Abre Opera y busca YouTube.com");
        operaDescription.setTextColor(Color.LTGRAY);
        operaDescription.setTextSize(14);
        root.addView(operaDescription);

        EditText operaCommandInput = new EditText(this);
        operaCommandInput.setTextColor(Color.WHITE);
        operaCommandInput.setHintTextColor(Color.LTGRAY);
        operaCommandInput.setHint("Escribe una instrucción para Opera…");
        operaCommandInput.setMinLines(2);
        operaCommandInput.setMaxLines(4);
        operaCommandInput.setGravity(Gravity.TOP | Gravity.START);
        root.addView(operaCommandInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button executeOperaCommand = new Button(this);
        executeOperaCommand.setText("Ejecutar en Opera");
        root.addView(executeOperaCommand);

        TextView relayTitle = new TextView(this);
        relayTitle.setText("CONEXIÓN CON CHATGPT");
        relayTitle.setTextColor(Color.WHITE);
        relayTitle.setTextSize(18);
        relayTitle.setPadding(0, 24, 0, 8);
        root.addView(relayTitle);

        relayUrl = new EditText(this);
        relayUrl.setSingleLine(true);
        relayUrl.setTextColor(Color.WHITE);
        relayUrl.setHintTextColor(Color.LTGRAY);
        relayUrl.setHint("wss://tu-worker.workers.dev");
        relayUrl.setText(prefs.getString("relay_url", ""));
        root.addView(relayUrl, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        relayToken = new EditText(this);
        relayToken.setSingleLine(true);
        relayToken.setTextColor(Color.WHITE);
        relayToken.setHintTextColor(Color.LTGRAY);
        relayToken.setHint("Token del dispositivo (Cloudflare)");
        relayToken.setInputType(129);
        relayToken.setText(prefs.getString("relay_token", ""));
        root.addView(relayToken, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button saveRelay = new Button(this);
        saveRelay.setText("Guardar y conectar con el relay");
        root.addView(saveRelay);

        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextIsSelectable(true);
        status.setPadding(0, 18, 0, 0);
        root.addView(status);

        TextView diagnosticTitle = new TextView(this);
        diagnosticTitle.setText("DIAGNÓSTICO DEL RELAY");
        diagnosticTitle.setTextColor(Color.WHITE);
        diagnosticTitle.setTextSize(18);
        diagnosticTitle.setPadding(0, 22, 0, 6);
        root.addView(diagnosticTitle);

        relayDiagnosticText = new TextView(this);
        relayDiagnosticText.setTextColor(Color.LTGRAY);
        relayDiagnosticText.setTextSize(13);
        relayDiagnosticText.setTextIsSelectable(true);
        relayDiagnosticText.setPadding(0, 6, 0, 8);
        root.addView(relayDiagnosticText);

        Button copyDiagnostic = new Button(this);
        copyDiagnostic.setText("Copiar diagnóstico");
        root.addView(copyDiagnostic);
        copyDiagnostic.setOnClickListener(v -> copyRelayDiagnostic());

        NeonUi.apply(root);

        ScrollView scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);
        scrollView.setBackgroundColor(Color.rgb(15, 23, 42));
        scrollView.addView(root);
        setContentView(scrollView);
        requestNotificationPermission();
        scan.setOnClickListener(v -> scanQr());
        reconnect.setOnClickListener(v -> reconnectSaved());
        remoteSection.setOnClickListener(v ->
                startActivity(new Intent(this, RemoteControlActivity.class)));
        appsSection.setOnClickListener(v ->
                startActivity(new Intent(this, AppsActivity.class)));
        executeOperaCommand.setOnClickListener(v ->
                executeOperaInstruction(operaCommandInput.getText().toString()));
        saveRelay.setOnClickListener(v -> saveRelaySettings());

        updateDevice();
        refreshRelayDiagnostic();
        checkForUpdates();
        if (hasPairing()) {
            startBridgeService();
            reconnectSaved();
        }
    }



    private void refreshRelayDiagnostic() {
        if (relayDiagnosticText == null || prefs == null) return;
        String diagnostic = prefs.getString("relay_diagnostic", "");
        relayDiagnosticText.setText(diagnostic.isEmpty()
                ? "Todavía no hay un diagnóstico. Guarda la dirección y el token del relay para iniciar la prueba."
                : diagnostic);
    }

    private void copyRelayDiagnostic() {
        String diagnostic = prefs.getString("relay_diagnostic", "");
        if (diagnostic.isEmpty()) {
            status.setText("Todavía no hay un diagnóstico para copiar.");
            return;
        }
        android.content.ClipboardManager clipboard =
                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("Diagnóstico JG TV Bridge", diagnostic));
        status.setText("Diagnóstico copiado. Ya puedes pegarlo aquí.");
    }

    @Override protected void onResume() {
        super.onResume();
        refreshRelayDiagnostic();
    }

    private void checkForUpdates() {
        updateInfo.setVisibility(ViewGroup.VISIBLE);
        updateInfo.setText("Buscando actualizaciones de JG TV Bridge Mobile…");
        updateButton.setVisibility(ViewGroup.GONE);
        new Thread(() -> {
            HttpURLConnection c = null;
            try {
                // Las versiones móviles usan etiquetas vX.Y.Z. Se excluyen expresamente
                // las publicaciones tvagent-vX.Y.Z del agente instalado en el televisor.
                URL url = new URL("https://api.github.com/repos/jonagavilan06-tech/-JG-TV-Bridge/releases?per_page=100");
                c = (HttpURLConnection) url.openConnection();
                c.setConnectTimeout(12000);
                c.setReadTimeout(12000);
                c.setRequestProperty("Accept", "application/vnd.github+json");
                c.setRequestProperty("User-Agent", "JG-TV-Bridge-Mobile-Updater");
                int code = c.getResponseCode();
                if (code != 200) throw new IOException("GitHub respondió HTTP " + code);
                BufferedReader reader = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                StringBuilder body = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) body.append(line);
                reader.close();

                org.json.JSONArray releases = new org.json.JSONArray(body.toString());
                String current;
                try {
                    current = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
                } catch (Exception e) {
                    current = "0.0.0";
                }

                String bestVersion = null;
                String bestApkUrl = null;
                for (int i = 0; i < releases.length(); i++) {
                    JSONObject release = releases.getJSONObject(i);
                    if (release.optBoolean("draft", false) || release.optBoolean("prerelease", false)) continue;
                    String tag = release.optString("tag_name", "");
                    // Solo etiquetas móviles vX.Y.Z; nunca tvagent-vX.Y.Z.
                    if (!tag.matches("v[0-9]+\\.[0-9]+\\.[0-9]+")) continue;
                    String version = tag.substring(1);
                    if (compareVersions(version, current) <= 0) continue;

                    org.json.JSONArray assets = release.optJSONArray("assets");
                    if (assets == null) continue;
                    for (int j = 0; j < assets.length(); j++) {
                        JSONObject asset = assets.getJSONObject(j);
                        if ("mobile-release.apk".equals(asset.optString("name"))) {
                            String candidate = asset.optString("browser_download_url", "");
                            if (candidate.startsWith("https://github.com/") &&
                                    (bestVersion == null || compareVersions(version, bestVersion) > 0)) {
                                bestVersion = version;
                                bestApkUrl = candidate;
                            }
                        }
                    }
                }

                final String installedVersion = current;
                final String foundVersion = bestVersion;
                final String downloadUrl = bestApkUrl;
                runOnUiThread(() -> {
                    if (foundVersion != null && downloadUrl != null) {
                        updateApkUrl = downloadUrl;
                        updateInfo.setText("Nueva versión disponible: " + foundVersion +
                                "\\nVersión instalada: " + installedVersion);
                        updateButton.setText("Actualizar ahora");
                        updateInfo.setVisibility(ViewGroup.VISIBLE);
                        updateButton.setVisibility(ViewGroup.VISIBLE);
                    } else {
                        updateApkUrl = null;
                        updateInfo.setText("JG TV Bridge Mobile está actualizado. Versión instalada: " + installedVersion);
                        updateInfo.setVisibility(ViewGroup.VISIBLE);
                        updateButton.setVisibility(ViewGroup.GONE);
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    updateInfo.setText("No se pudo comprobar la actualización. Comprueba tu conexión y vuelve a abrir la aplicación. (" + e.getMessage() + ")");
                    updateInfo.setVisibility(ViewGroup.VISIBLE);
                    updateButton.setVisibility(ViewGroup.GONE);
                });
                android.util.Log.w("JGTVBridge", "No se pudo comprobar actualizaciones móviles", e);
            } finally {
                if (c != null) c.disconnect();
            }
        }).start();
    }

    private int compareVersions(String first, String second) {
        String[] a = first.split("\\.");
        String[] b = second.split("\\.");
        int count = Math.max(a.length, b.length);
        for (int i = 0; i < count; i++) {
            int x = i < a.length ? parseVersionPart(a[i]) : 0;
            int y = i < b.length ? parseVersionPart(b[i]) : 0;
            if (x != y) return Integer.compare(x, y);
        }
        return 0;
    }

    private int parseVersionPart(String value) {
        String digits = value.replaceAll("[^0-9].*$", "");
        try { return Integer.parseInt(digits); }
        catch (Exception e) { return 0; }
    }

    private void installAvailableUpdate() {
        if (updateApkUrl == null || updateApkUrl.isEmpty()) {
            checkForUpdates();
            return;
        }
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            Intent permission = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName()));
            startActivity(permission);
            status.setText("Autoriza a JG TV Bridge a instalar actualizaciones y vuelve a pulsar Actualizar ahora.");
            return;
        }

        updateButton.setEnabled(false);
        updateButton.setText("Descargando actualización…");
        final String downloadUrl = updateApkUrl;
        new Thread(() -> {
            HttpURLConnection c = null;
            try {
                File folder = new File(getCacheDir(), "updates");
                if (!folder.exists() && !folder.mkdirs()) throw new IOException("No se pudo crear la carpeta de actualización.");
                File apk = new File(folder, "mobile-release.apk");
                c = (HttpURLConnection) new URL(downloadUrl).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                c.setInstanceFollowRedirects(true);
                int code = c.getResponseCode();
                if (code != 200) throw new IOException("Descarga fallida (HTTP " + code + ").");
                InputStream in = c.getInputStream();
                FileOutputStream out = new FileOutputStream(apk);
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
                out.flush();
                out.close();
                in.close();

                Uri apkUri = FileProvider.getUriForFile(this,
                        getPackageName() + ".fileprovider", apk);
                Intent install = new Intent(Intent.ACTION_VIEW);
                install.setDataAndType(apkUri, "application/vnd.android.package-archive");
                install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                runOnUiThread(() -> {
                    updateButton.setEnabled(true);
                    updateButton.setText("Actualizar ahora");
                    startActivity(install);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    updateButton.setEnabled(true);
                    updateButton.setText("Reintentar actualización");
                    status.setText("No se pudo instalar la actualización: " + e.getMessage());
                });
            } finally {
                if (c != null) c.disconnect();
            }
        }).start();
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[]{"android.permission.POST_NOTIFICATIONS"},
                    NOTIFICATION_PERMISSION_REQUEST);
        }
    }

    private void startBridgeService() {
        try {
            Intent service = new Intent(this, ReconnectService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(this, service);
            } else {
                startService(service);
            }
        } catch (RuntimeException e) {
            if (status != null) status.setText("No se pudo iniciar el servicio: " + e.getMessage());
            android.util.Log.e("JGTVBridge", "Error al iniciar el servicio", e);
        }
    }

    private boolean hasPairing() {
        return !prefs.getString("token", "").isEmpty()
                && !prefs.getString("host", "").isEmpty();
    }

    private void updateDevice() {
        device.setText(hasPairing()
                ? "TV vinculada: " + prefs.getString("tv_name", "JG TV") + "\n"
                    + prefs.getString("host", "") + ":" + prefs.getInt("port", 8765)
                : "No hay una TV vinculada todavía.");
    }

    private void saveRelaySettings() {
        String url = relayUrl.getText().toString().trim();
        String token = relayToken.getText().toString().trim();

        if (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        if (!url.startsWith("wss://")) {
            status.setText("La dirección debe comenzar con wss://");
            return;
        }
        if (token.isEmpty()) {
            status.setText("Falta el token del dispositivo.");
            return;
        }
        if (!hasPairing()) {
            status.setText("Primero vincula la TV mediante el código QR.");
            return;
        }

        prefs.edit().putString("relay_url", url).putString("relay_token", token).apply();
        startBridgeService();
        status.setText("Datos del relay guardados. Iniciando conexión persistente…");
    }

    private void openTvApp(String app) {
        try {
            sendTvCommand("open_app", new JSONObject().put("app", app));
        } catch (Exception e) {
            status.setText("No se pudo preparar la orden: " + e.getMessage());
        }
    }

    private void executeOperaInstruction(String instruction) {
        String text = instruction == null ? "" : instruction.trim();
        if (text.isEmpty()) {
            status.setText("Escribe una instrucción para Opera.");
            return;
        }

        String lower = text.toLowerCase(java.util.Locale.ROOT);
        String query = null;

        int searchMarker = lower.indexOf("y busca");
        if (searchMarker >= 0) {
            query = text.substring(searchMarker + "y busca".length()).trim();
        } else if (lower.startsWith("busca ")) {
            query = text.substring("busca ".length()).trim();
            String lowerQuery = query.toLowerCase(java.util.Locale.ROOT);
            int operaSuffix = lowerQuery.lastIndexOf(" en opera");
            if (operaSuffix >= 0) query = query.substring(0, operaSuffix).trim();
        } else if (lower.startsWith("abre opera") || lower.startsWith("abrir opera")) {
            query = null;
        } else {
            query = text;
        }

        if (query != null) {
            query = query.replaceAll("^[\\\"']+|[\\\"']+$", "").trim();
            if (query.isEmpty()) {
                status.setText("Indica qué quieres buscar o qué página quieres abrir.");
                return;
            }
        }

        try {
            JSONObject parameters = new JSONObject();
            if (query != null) {
                String url;
                if (query.matches("(?i)^(https?://)?([a-z0-9-]+\\.)+[a-z]{2,}(:[0-9]+)?(/.*)?$")) {
                    url = query.matches("(?i)^https?://.*")
                            ? query : "https://" + query;
                } else {
                    url = "https://www.google.com/search?q="
                            + java.net.URLEncoder.encode(query, "UTF-8");
                }
                parameters.put("url", url);
            }
            sendTvCommand("open_opera", parameters);
        } catch (Exception e) {
            status.setText("No se pudo preparar la instrucción para Opera: " + e.getMessage());
        }
    }

    private void sendTvCommand(String action, JSONObject parameters) {
        if (!hasPairing()) {
            status.setText("Primero vincula la TV mediante QR.");
            return;
        }
        status.setText("Enviando orden a la TV: " + action + "…");
        new Thread(() -> {
            HttpURLConnection connection = null;
            String message;
            try {
                String host = prefs.getString("host", "");
                int port = prefs.getInt("port", 8765);
                String token = prefs.getString("token", "");
                URL url = new URL("http://" + host + ":" + port + "/command");
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(8000);
                connection.setRequestProperty("X-JG-Token", token);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                JSONObject body = new JSONObject()
                        .put("action", action)
                        .put("parameters", parameters);
                byte[] bytes = body.toString().getBytes("UTF-8");
                connection.setFixedLengthStreamingMode(bytes.length);
                OutputStream output = connection.getOutputStream();
                output.write(bytes);
                output.close();

                int code = connection.getResponseCode();
                InputStream input = code >= 200 && code < 300
                        ? connection.getInputStream() : connection.getErrorStream();
                BufferedReader reader = new BufferedReader(new InputStreamReader(input, "UTF-8"));
                StringBuilder response = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) response.append(line);
                reader.close();
                JSONObject result = new JSONObject(response.toString());
                if (code == 200 && result.optBoolean("ok", false)) {
                    JSONObject data = result.optJSONObject("result");
                    if ("list_apps".equals(action) && data != null) {
                        message = formatInstalledApps(data);
                    } else {
                        message = "Orden ejecutada.\n" + (data == null ? result.toString(2) : data.toString(2));
                    }
                } else {
                    message = "La TV no pudo ejecutar la orden.\n" + result.toString(2);
                }
            } catch (Exception e) {
                message = "No se pudo comunicar con la TV: " + e.getMessage();
            } finally {
                if (connection != null) connection.disconnect();
            }
            final String outputMessage = message;
            runOnUiThread(() -> status.setText(outputMessage));
        }).start();
    }

    private String formatInstalledApps(JSONObject data) {
        org.json.JSONArray apps = data.optJSONArray("apps");
        if (apps == null) return "La TV respondió, pero no envió la lista de aplicaciones.";
        StringBuilder output = new StringBuilder();
        output.append("APLICACIONES DETECTADAS EN LA TV: ")
                .append(data.optInt("count", apps.length())).append("\n\n");
        for (int i = 0; i < apps.length(); i++) {
            JSONObject app = apps.optJSONObject(i);
            if (app == null) continue;
            output.append(i + 1).append(". ")
                    .append(app.optString("name", "Sin nombre")).append("\n")
                    .append("Paquete: ").append(app.optString("package", "desconocido")).append("\n")
                    .append("Tipo: ").append("system".equals(app.optString("type")) ? "Sistema" : "Usuario")
                    .append(" | ").append(app.optBoolean("launchable") ? "Se puede abrir" : "Sin acceso de inicio")
                    .append(app.optBoolean("enabled", true) ? "" : " | Deshabilitada")
                    .append("\n\n");
        }
        output.append("La lista incluye aplicaciones que Android no permite abrir directamente.");
        return output.toString();
    }

    private void scanQr() {
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{android.Manifest.permission.CAMERA},
                    CAMERA_PERMISSION_REQUEST);
            return;
        }
        launchQrScanner();
    }

    private void launchQrScanner() {
        try {
            IntentIntegrator i = new IntentIntegrator(this);
            i.setDesiredBarcodeFormats(IntentIntegrator.QR_CODE);
            i.setPrompt("Escanea el QR que aparece en tu televisor");
            i.setBeepEnabled(false);
            i.setOrientationLocked(false);
            i.setCaptureActivity(com.journeyapps.barcodescanner.CaptureActivity.class);
            i.initiateScan();
        } catch (Exception e) {
            status.setText("No se pudo abrir el lector QR: " + e.getMessage());
            android.util.Log.e("JGTVBridge", "Error al iniciar lector QR", e);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == CAMERA_PERMISSION_REQUEST) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                launchQrScanner();
            } else {
                status.setText("Permiso de cámara denegado. Autoriza la cámara para escanear el QR.");
            }
        }
        if (requestCode == NOTIFICATION_PERMISSION_REQUEST) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                if (hasPairing()) startBridgeService();
                if (status != null) status.setText("Notificaciones activadas.");
            } else if (status != null) {
                status.setText("Las notificaciones están desactivadas. Actívalas en Ajustes > Aplicaciones > JG TV Bridge > Notificaciones.");
            }
        }
    }

    @Override protected void onActivityResult(int r, int c, Intent d) {
        IntentResult result = IntentIntegrator.parseActivityResult(r, c, d);
        if (result != null) {
            if (result.getContents() != null) pairFromQr(result.getContents());
            else status.setText("Escaneo cancelado.");
            return;
        }
        super.onActivityResult(r, c, d);
    }

    private void pairFromQr(String raw) {
        try {
            JSONObject j = new JSONObject(raw);
            if (!"JGTVBRIDGE_PAIR".equals(j.optString("type")) || j.optInt("v") != 1)
                throw new Exception("Este QR no pertenece a JG TV Bridge.");

            String h = j.getString("host");
            String secret = j.getString("pairSecret");
            int p = j.getInt("port");
            status.setText("Vinculando con " + h + "...");

            new Thread(() -> {
                HttpURLConnection c = null;
                String msg;
                try {
                    URL u = new URL("http://" + h + ":" + p + "/pair");
                    c = (HttpURLConnection) u.openConnection();
                    c.setRequestMethod("POST");
                    c.setDoOutput(true);
                    c.setConnectTimeout(7000);
                    c.setReadTimeout(7000);
                    c.setRequestProperty("Content-Type", "application/json; charset=utf-8");

                    JSONObject body = new JSONObject()
                            .put("pairSecret", secret)
                            .put("deviceName", Build.MODEL);
                    byte[] bytes = body.toString().getBytes("UTF-8");
                    c.setFixedLengthStreamingMode(bytes.length);
                    OutputStream o = c.getOutputStream();
                    o.write(bytes);
                    o.close();

                    int code = c.getResponseCode();
                    InputStream in = code == 200 ? c.getInputStream() : c.getErrorStream();
                    BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                    br.close();

                    if (code != 200)
                        throw new Exception("La TV rechazó el QR (HTTP " + code + "). Genera otro QR.");

                    JSONObject response = new JSONObject(sb.toString());
                    prefs.edit()
                            .putString("host", h)
                            .putInt("port", p)
                            .putString("token", response.getString("token"))
                            .putString("device_id", j.optString("deviceId"))
                            .putString("tv_name", j.optString("deviceName", "JG TV"))
                            .apply();

                    runOnUiThread(this::startBridgeService);
                    msg = "TV vinculada correctamente. Credenciales guardadas.";
                } catch (Exception e) {
                    msg = "No se pudo vincular: " + e.getMessage();
                } finally {
                    if (c != null) c.disconnect();
                }

                final String m = msg;
                runOnUiThread(() -> {
                    status.setText(m);
                    updateDevice();
                    if (hasPairing()) reconnectSaved();
                });
            }).start();
        } catch (Exception e) {
            status.setText(e.getMessage());
        }
    }

    private void reconnectSaved() {
        if (!hasPairing()) {
            status.setText("Primero vincula la TV mediante QR.");
            return;
        }

        String h = prefs.getString("host", "");
        String t = prefs.getString("token", "");
        int p = prefs.getInt("port", 8765);
        status.setText("Buscando TV vinculada...");

        new Thread(() -> {
            HttpURLConnection c = null;
            String msg;
            try {
                URL u = new URL("http://" + h + ":" + p + "/status");
                c = (HttpURLConnection) u.openConnection();
                c.setConnectTimeout(5000);
                c.setReadTimeout(5000);
                c.setRequestProperty("X-JG-Token", t);
                int code = c.getResponseCode();
                InputStream in = code == 200 ? c.getInputStream() : c.getErrorStream();
                BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();

                if (code == 200)
                    msg = "Conectada y verificada.\n" + new JSONObject(sb.toString()).toString(2);
                else msg = "La TV respondió HTTP " + code + ". Comprueba la vinculación.";
            } catch (Exception e) {
                msg = "TV no disponible ahora. Se conservaron los datos; intenta cuando esté encendida y en la misma Wi-Fi. (" + e.getMessage() + ")";
            } finally {
                if (c != null) c.disconnect();
            }

            final String m = msg;
            runOnUiThread(() -> status.setText(m));
        }).start();
    }
}
