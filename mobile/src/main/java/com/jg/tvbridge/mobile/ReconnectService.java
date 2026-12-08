package com.jg.tvbridge.mobile;

import android.app.*;
import android.content.*;
import android.os.*;
import android.content.pm.ServiceInfo;
import org.json.JSONObject;
import okhttp3.*;
import java.io.*;
import java.net.*;
import java.util.concurrent.TimeUnit;

public class ReconnectService extends Service {
    private static final String CHANNEL = "jg_bridge_connection";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private volatile boolean active;
    private Runnable poller;
    private OkHttpClient relayClient;
    private WebSocket relaySocket;
    private boolean relayConnecting;
    private String lastNotificationText = "";
    private int reconnectAttempts;
    private Runnable reconnectTask;

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(7, notification("Esperando la TV vinculada"),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        } else {
            startForeground(7, notification("Esperando la TV vinculada"));
        }
        active = true;

        relayClient = new OkHttpClient.Builder()
                .pingInterval(25, TimeUnit.SECONDS)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .retryOnConnectionFailure(true)
                .build();

        poller = new Runnable() {
            @Override public void run() {
                if (!active) return;
                new Thread(() -> checkTv()).start();
                connectRelayIfConfigured();
                handler.postDelayed(this, 20000);
            }
        };
        handler.post(poller);
        connectRelayIfConfigured();
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        // The service may already be running when the user saves relay settings.
        // Re-read the saved URL/token and start the WebSocket connection on every start request.
        connectRelayIfConfigured();
        return START_STICKY;
    }

    private void connectRelayIfConfigured() {
        if (!active || relayConnecting || relaySocket != null) return;

        SharedPreferences p = getSharedPreferences("paired_tv", MODE_PRIVATE);
        String base = p.getString("relay_url", "").trim();
        String token = p.getString("relay_token", "").trim();
        if (base.isEmpty() || token.isEmpty()) return;

        if (!base.regionMatches(true, 0, "wss://", 0, 6)) {
            saveRelayDiagnostic("ERROR: Dirección inválida. Debe comenzar con wss://\nURL configurada: " + base + "\nFecha: " + diagnosticTime());
            update("Dirección del relay inválida. Debe usar wss://");
            return;
        }

        // Request.Builder.url(String) in OkHttp 4 converts wss:// to https://
        // for the WebSocket handshake. HttpUrl.parse() rejects the wss scheme.
        Request request;
        try {
            request = new Request.Builder().url(base)
                    .header("Authorization", "Bearer " + token).build();
        } catch (IllegalArgumentException e) {
            saveRelayDiagnostic("ERROR AL INTERPRETAR LA URL\nTipo: " + e.getClass().getSimpleName()
                    + "\nDetalle: " + safeDiagnostic(e.getMessage())
                    + "\nURL configurada: " + base + "\nFecha: " + diagnosticTime());
            update("Dirección del relay inválida. Revisa la URL guardada.");
            return;
        }
        relayConnecting = true;
        if (reconnectAttempts == 0 && lastNotificationText.isEmpty()) {
            update("Conectando con el relay seguro…");
        }

        relaySocket = relayClient.newWebSocket(request, new WebSocketListener() {
            @Override public void onOpen(WebSocket webSocket, Response response) {
                relayConnecting = false;
                reconnectAttempts = 0;
                if (reconnectTask != null) {
                    handler.removeCallbacks(reconnectTask);
                    reconnectTask = null;
                }
                saveRelayDiagnostic("CONEXIÓN CORRECTA\nEstado: WebSocket conectado al relay"
                        + "\nURL: " + base + "\nFecha: " + diagnosticTime());
                update("Relay conectado. Esperando solicitudes de ChatGPT.");
            }

            @Override public void onMessage(WebSocket webSocket, String text) {
                handleRelayMessage(webSocket, text);
            }

            @Override public void onClosing(WebSocket webSocket, int code, String reason) {
                webSocket.close(code, reason);
            }

            @Override public void onClosed(WebSocket webSocket, int code, String reason) {
                relaySocket = null;
                relayConnecting = false;
                if (active) {
                    saveRelayDiagnostic("RELAY CERRÓ LA CONEXIÓN\nCódigo WebSocket: " + code
                            + "\nMotivo: " + safeDiagnostic(reason) + "\nURL: " + base
                            + "\nFecha: " + diagnosticTime());
                    update("Relay desconectado (WebSocket " + code + "). Reintentando…");
                }
                scheduleRelayReconnect();
            }

            @Override public void onFailure(WebSocket webSocket, Throwable error, Response response) {
                relaySocket = null;
                relayConnecting = false;
                String detail;
                StringBuilder diagnostic = new StringBuilder("ERROR DE CONEXIÓN CON EL RELAY");
                if (response != null) {
                    detail = "HTTP " + response.code();
                    diagnostic.append("\nCódigo HTTP: ").append(response.code())
                            .append("\nMensaje HTTP: ").append(safeDiagnostic(response.message()));
                    try {
                        if (response.body() != null) {
                            String responseText = response.peekBody(4096).string();
                            if (!responseText.isEmpty()) diagnostic.append("\nRespuesta del servidor: ")
                                    .append(safeDiagnostic(responseText));
                        }
                    } catch (Exception ignored) { }
                } else if (error != null) {
                    detail = error.getClass().getSimpleName() + ": " + safeDiagnostic(error.getMessage());
                    diagnostic.append("\nTipo de error: ").append(error.getClass().getName())
                            .append("\nDetalle: ").append(safeDiagnostic(error.getMessage()));
                } else {
                    detail = "sin respuesta del servidor";
                    diagnostic.append("\nDetalle: No se recibió respuesta del servidor.");
                }
                diagnostic.append("\nURL: ").append(base).append("\nFecha: ").append(diagnosticTime());
                saveRelayDiagnostic(diagnostic.toString());
                if (detail.length() > 65) detail = detail.substring(0, 65);
                update("Relay desconectado (" + detail + "). Reintentando…");
                scheduleRelayReconnect();
            }
        });
    }


    private void saveRelayDiagnostic(String value) {
        getSharedPreferences("paired_tv", MODE_PRIVATE).edit()
                .putString("relay_diagnostic", value).apply();
    }

    private String safeDiagnostic(String value) {
        if (value == null || value.trim().isEmpty()) return "No especificado";
        String clean = value.replaceAll("(?i)(Bearer\\s+)[^\\s]+", "$1[OCULTO]")
                .replaceAll("[\\r\\n]+", " ").trim();
        return clean.length() > 1200 ? clean.substring(0, 1200) : clean;
    }

    private String diagnosticTime() {
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z",
                java.util.Locale.getDefault()).format(new java.util.Date());
    }

    private void scheduleRelayReconnect() {
        if (!active) return;

        // Backoff: 8, 16, 32 y luego 60 segundos para evitar avisos y reintentos constantes.
        long delay = Math.min(60000L, 8000L * (1L << Math.min(reconnectAttempts, 3)));
        reconnectAttempts++;

        if (reconnectTask != null) handler.removeCallbacks(reconnectTask);
        reconnectTask = () -> {
            reconnectTask = null;
            connectRelayIfConfigured();
        };
        handler.postDelayed(reconnectTask, delay);
    }

    private void handleRelayMessage(WebSocket socket, String raw) {
        try {
            JSONObject message = new JSONObject(raw);
            if (!"command".equals(message.optString("type"))) return;

            String id = message.optString("id", "");
            String action = message.optString("action", "");
            JSONObject parameters = message.optJSONObject("parameters");
            if (parameters == null) parameters = new JSONObject();
            if (id.isEmpty()) return;

            JSONObject result;
            if ("tv_status".equals(action)) {
                JSONObject tv = readTvStatus();
                if (tv == null) {
                    sendCommandResult(socket, id, false, null, "tv_unavailable");
                    return;
                }
                result = new JSONObject().put("connected", true).put("tv", tv);
            } else if ("volume_get".equals(action) || "volume_up".equals(action)
                    || "volume_down".equals(action) || "volume_set".equals(action)
                    || "open_app".equals(action)) {
                result = sendTvCommand(action, parameters);
                if (result == null) {
                    sendCommandResult(socket, id, false, null, "tv_unavailable");
                    return;
                }
                if (!result.optBoolean("ok", false)) {
                    sendCommandResult(socket, id, false, null,
                            result.optString("error", "tv_command_failed"));
                    return;
                }
                result = result.optJSONObject("result");
            } else {
                sendCommandResult(socket, id, false, null, "unsupported_action");
                return;
            }

            sendCommandResult(socket, id, true, result, null);
        } catch (Exception e) {
            android.util.Log.e("JGTVBridge", "Error procesando solicitud del relay", e);
        }
    }

    private void sendCommandResult(WebSocket socket, String id, boolean ok,
                                   JSONObject result, String error) throws Exception {
        JSONObject response = new JSONObject()
                .put("type", "result")
                .put("id", id)
                .put("ok", ok);
        if (ok) response.put("result", result == null ? JSONObject.NULL : result);
        else response.put("error", error == null ? "tv_command_failed" : error);
        socket.send(response.toString());
    }

    private JSONObject sendTvCommand(String action, JSONObject parameters) {
        SharedPreferences p = getSharedPreferences("paired_tv", MODE_PRIVATE);
        String host = p.getString("host", "");
        String token = p.getString("token", "");
        int port = p.getInt("port", 8765);
        if (host.isEmpty() || token.isEmpty()) return null;

        HttpURLConnection c = null;
        try {
            URL url = new URL("http://" + host + ":" + port + "/command");
            c = (HttpURLConnection) url.openConnection();
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setConnectTimeout(5000);
            c.setReadTimeout(8000);
            c.setRequestProperty("X-JG-Token", token);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");

            JSONObject body = new JSONObject()
                    .put("action", action)
                    .put("parameters", parameters);
            byte[] bytes = body.toString().getBytes("UTF-8");
            c.setFixedLengthStreamingMode(bytes.length);
            OutputStream out = c.getOutputStream();
            out.write(bytes);
            out.close();

            int code = c.getResponseCode();
            InputStream input = code >= 200 && code < 300
                    ? c.getInputStream() : c.getErrorStream();
            if (input == null) return new JSONObject().put("ok", false).put("error", "empty_tv_response");
            BufferedReader reader = new BufferedReader(new InputStreamReader(input, "UTF-8"));
            StringBuilder response = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) response.append(line);
            reader.close();
            JSONObject parsed = new JSONObject(response.toString());
            if (code != 200 && parsed.optBoolean("ok", false))
                return new JSONObject().put("ok", false).put("error", "tv_http_" + code);
            return parsed;
        } catch (Exception e) {
            android.util.Log.w("JGTVBridge", "No se pudo ejecutar comando en TV", e);
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private JSONObject readTvStatus() {
        SharedPreferences p = getSharedPreferences("paired_tv", MODE_PRIVATE);
        String host = p.getString("host", "");
        String token = p.getString("token", "");
        int port = p.getInt("port", 8765);
        if (host.isEmpty() || token.isEmpty()) return null;

        HttpURLConnection c = null;
        try {
            URL u = new URL("http://" + host + ":" + port + "/status");
            c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            c.setRequestProperty("X-JG-Token", token);
            int code = c.getResponseCode();
            if (code != 200) return null;

            BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            return new JSONObject(sb.toString());
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private void checkTv() {
        SharedPreferences p = getSharedPreferences("paired_tv", MODE_PRIVATE);
        String host = p.getString("host", "");
        String token = p.getString("token", "");
        int port = p.getInt("port", 8765);

        if (host.isEmpty() || token.isEmpty()) {
            update("Vincula una TV para activar la reconexión");
            return;
        }

        HttpURLConnection c = null;
        try {
            URL request = new URL("http://" + host + ":" + port + "/connect-request");
            c = (HttpURLConnection) request.openConnection();
            c.setConnectTimeout(4000);
            c.setReadTimeout(4000);
            c.setRequestProperty("X-JG-Token", token);
            int rc = c.getResponseCode();
            boolean requested = false;

            if (rc == 200) {
                BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                StringBuilder b = new StringBuilder();
                String l;
                while ((l = r.readLine()) != null) b.append(l);
                r.close();
                requested = new JSONObject(b.toString()).optBoolean("connect", false);
            }

            c.disconnect();
            c = null;

            URL status = new URL("http://" + host + ":" + port + "/status");
            c = (HttpURLConnection) status.openConnection();
            c.setConnectTimeout(4000);
            c.setReadTimeout(4000);
            c.setRequestProperty("X-JG-Token", token);
            int code = c.getResponseCode();

            if (code == 200) {
                if (p.getString("relay_url", "").isEmpty())
                    update("Conectada con " + p.getString("tv_name", "la TV"));
                if (requested) sendConnected(host, port, token);
            } else {
                update("TV encontrada; verificando vinculación");
            }
        } catch (Exception e) {
            if (p.getString("relay_url", "").isEmpty()) update("Buscando TV vinculada…");
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private void sendConnected(String h, int p, String token) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("http://" + h + ":" + p + "/connected").openConnection();
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setConnectTimeout(3000);
            c.setReadTimeout(3000);
            c.setRequestProperty("X-JG-Token", token);
            c.setFixedLengthStreamingMode(0);
            c.getOutputStream().close();
            c.getResponseCode();
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL, "JG TV Bridge", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Estado de conexión con el televisor y el relay");
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
        }
    }

    private Notification notification(String s) {
        if (Build.VERSION.SDK_INT >= 26) {
            return new Notification.Builder(this, CHANNEL)
                    .setContentTitle("JG TV Bridge")
                    .setContentText(s)
                    .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                    .setOngoing(true).build();
        }
        return new Notification.Builder(this)
                .setContentTitle("JG TV Bridge")
                .setContentText(s)
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setOngoing(true).build();
    }

    private void update(String s) {
        handler.post(() -> {
            if (!active || s.equals(lastNotificationText)) return;
            lastNotificationText = s;
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE))
                    .notify(7, notification(s));
        });
    }

    @Override public void onDestroy() {
        active = false;
        handler.removeCallbacksAndMessages(null);
        if (relaySocket != null) relaySocket.close(1000, "service stopped");
        if (relayClient != null) {
            relayClient.dispatcher().cancelAll();
            relayClient.connectionPool().evictAll();
            relayClient.dispatcher().executorService().shutdown();
        }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) {
        return null;
    }
}
