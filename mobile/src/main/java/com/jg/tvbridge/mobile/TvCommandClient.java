package com.jg.tvbridge.mobile;

import android.app.Activity;

import android.content.Context;
import android.content.SharedPreferences;
import android.widget.TextView;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public final class TvCommandClient {
    private TvCommandClient() {}

    public static void send(Context context, String action, JSONObject parameters, TextView status) {
        SharedPreferences prefs = context.getSharedPreferences("paired_tv", Context.MODE_PRIVATE);
        String host = prefs.getString("host", "");
        String token = prefs.getString("token", "");
        int port = prefs.getInt("port", 8765);
        if (host.isEmpty() || token.isEmpty()) {
            if (status != null) status.setText("Primero vincula la TV mediante QR.");
            return;
        }
        new Thread(() -> {
            HttpURLConnection connection = null;
            String message;
            try {
                URL url = new URL("http://" + host + ":" + port + "/command");
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setConnectTimeout(2500);
                connection.setReadTimeout(3500);
                connection.setRequestProperty("X-JG-Token", token);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                byte[] bytes = new JSONObject().put("action", action)
                        .put("parameters", parameters == null ? new JSONObject() : parameters)
                        .toString().getBytes("UTF-8");
                connection.setFixedLengthStreamingMode(bytes.length);
                OutputStream output = connection.getOutputStream();
                output.write(bytes);
                output.close();
                int code = connection.getResponseCode();
                InputStream input = code >= 200 && code < 300
                        ? connection.getInputStream() : connection.getErrorStream();
                BufferedReader reader = new BufferedReader(new InputStreamReader(input, "UTF-8"));
                StringBuilder body = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) body.append(line);
                reader.close();
                JSONObject result = new JSONObject(body.toString());
                if (code == 200 && result.optBoolean("ok", false)) {
                    message = "TV: " + action + " ejecutado";
                } else {
                    message = "La TV no pudo ejecutar " + action + ": "
                            + result.optString("error", "error_desconocido");
                }
            } catch (Exception e) {
                message = "No se pudo comunicar con la TV: " + e.getMessage();
            } finally {
                if (connection != null) connection.disconnect();
            }
            final String outputMessage = message;
            if (status != null && context instanceof Activity) {
                ((Activity) context).runOnUiThread(() -> status.setText(outputMessage));
            }
        }).start();
    }
}