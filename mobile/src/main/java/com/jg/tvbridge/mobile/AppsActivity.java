package com.jg.tvbridge.mobile;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.BitmapFactory;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.ImageView;
import android.widget.Button;
import android.graphics.Color;
import android.content.SharedPreferences;
import org.json.JSONObject;
import org.json.JSONArray;
import java.io.*;
import java.net.*;
import android.util.Base64;

public class AppsActivity extends Activity {
    private LinearLayout list;
    private TextView status;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(20, 20, 20, 16);
        root.setBackgroundColor(Color.rgb(8, 18, 38));

        TextView title = new TextView(this);
        title.setText("TODAS LAS APLICACIONES");
        title.setTextColor(Color.WHITE);
        title.setTextSize(22);
        root.addView(title);

        status = new TextView(this);
        status.setText("Consultando las aplicaciones instaladas en la TV…");
        status.setTextColor(0xFF9FEFFF);
        root.addView(status);

        ScrollView scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        Button back = new Button(this);
        back.setText("Volver");
        root.addView(back);
        back.setOnClickListener(v -> finish());

        NeonUi.apply(root);
        setContentView(root);
        loadApps();
    }

    private void loadApps() {
        SharedPreferences prefs = getSharedPreferences("paired_tv", MODE_PRIVATE);
        String host = prefs.getString("host", "");
        String token = prefs.getString("token", "");
        int port = prefs.getInt("port", 8765);
        if (host.isEmpty() || token.isEmpty()) {
            status.setText("Primero vincula la TV mediante QR.");
            return;
        }
        new Thread(() -> {
            HttpURLConnection c = null;
            try {
                URL url = new URL("http://" + host + ":" + port + "/command");
                c = (HttpURLConnection) url.openConnection();
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setConnectTimeout(6000);
                c.setReadTimeout(15000);
                c.setRequestProperty("X-JG-Token", token);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                byte[] bytes = new JSONObject().put("action", "list_apps")
                        .put("parameters", new JSONObject()).toString().getBytes("UTF-8");
                c.setFixedLengthStreamingMode(bytes.length);
                OutputStream out = c.getOutputStream();
                out.write(bytes); out.close();
                int code = c.getResponseCode();
                InputStream in = code == 200 ? c.getInputStream() : c.getErrorStream();
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, "UTF-8"));
                StringBuilder body = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) body.append(line);
                reader.close();
                JSONObject response = new JSONObject(body.toString());
                if (code != 200 || !response.optBoolean("ok", false))
                    throw new IOException(response.optString("error", "No se pudo obtener la lista."));
                JSONObject result = response.getJSONObject("result");
                JSONArray apps = result.getJSONArray("apps");
                runOnUiThread(() -> renderApps(apps, result.optInt("count", apps.length())));
            } catch (Exception e) {
                runOnUiThread(() -> status.setText("Error al consultar la TV: " + e.getMessage()));
            } finally {
                if (c != null) c.disconnect();
            }
        }).start();
    }

    private void renderApps(JSONArray apps, int count) {
        list.removeAllViews();
        status.setText(count + " aplicaciones detectadas");
        for (int i = 0; i < apps.length(); i++) {
            JSONObject app = apps.optJSONObject(i);
            if (app == null) continue;
            String name = app.optString("name", "Aplicación sin nombre");
            String packageName = app.optString("package", "");
            boolean launchable = app.optBoolean("launchable", false);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(10, 10, 10, 10);
            row.setBackgroundColor(0xFF102B45);

            ImageView icon = new ImageView(this);
            String encoded = app.optString("icon", "");
            if (!encoded.isEmpty()) {
                try {
                    byte[] raw = Base64.decode(encoded, Base64.DEFAULT);
                    Bitmap bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.length);
                    if (bitmap != null) icon.setImageBitmap(bitmap);
                } catch (Exception ignored) { }
            }
            if (icon.getDrawable() == null) icon.setImageResource(android.R.drawable.sym_def_app_icon);
            row.addView(icon, new LinearLayout.LayoutParams(52, 52));

            LinearLayout labels = new LinearLayout(this);
            labels.setOrientation(LinearLayout.VERTICAL);
            labels.setPadding(12, 0, 0, 0);
            TextView appName = new TextView(this);
            appName.setText(name);
            appName.setTextColor(Color.WHITE);
            appName.setTextSize(16);
            labels.addView(appName);
            TextView detail = new TextView(this);
            detail.setText(packageName + (launchable ? "" : " • No se puede abrir directamente"));
            detail.setTextColor(0xFF9CBACB);
            detail.setTextSize(10);
            labels.addView(detail);
            row.addView(labels, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.setAlpha(launchable ? 1f : 0.55f);
            if (launchable) row.setOnClickListener(v -> openApp(packageName));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, 4, 0, 4);
            list.addView(row, params);
        }
        NeonUi.apply(list);
    }

    private void openApp(String packageName) {
        try {
            TvCommandClient.send(this, "open_app",
                    new JSONObject().put("package", packageName), status);
        } catch (Exception e) {
            status.setText("No se pudo abrir la aplicación: " + e.getMessage());
        }
    }
}