package com.jg.tvbridge.mobile;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.content.Intent;
import org.json.JSONObject;

public class RemoteControlActivity extends Activity {
    private LinearLayout root;
    private TextView status;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(24, 28, 24, 24);
        root.setBackgroundColor(Color.rgb(7, 18, 38));

        TextView title = new TextView(this);
        title.setText("CONTROL REMOTO");
        title.setTextColor(Color.WHITE);
        title.setTextSize(24);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        status = new TextView(this);
        status.setText("Controles de la televisión");
        status.setTextColor(0xFF9FEFFF);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, 12, 0, 18);
        root.addView(status);

        addButton("Volumen +", () -> send("volume_up"));
        addButton("Volumen −", () -> send("volume_down"));

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        addToRoot(row);
        addButtonTo(row, "▲", () -> sendDirection("up"));

        LinearLayout middle = new LinearLayout(this);
        middle.setGravity(Gravity.CENTER);
        addToRoot(middle);
        addButtonTo(middle, "◀", () -> sendDirection("left"));
        addButtonTo(middle, "OK", () -> send("remote_ok"));
        addButtonTo(middle, "▶", () -> sendDirection("right"));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setGravity(Gravity.CENTER);
        addToRoot(bottom);
        addButtonTo(bottom, "▼", () -> sendDirection("down"));

        addButton("Usar celular como ratón", () ->
                startActivity(new Intent(this, MousePadActivity.class)));

        Button back = new Button(this);
        back.setText("Volver");
        root.addView(back);
        back.setOnClickListener(v -> finish());

        NeonUi.apply(root);
        setContentView(root);
    }

    private void addToRoot(View view) {
        root.addView(view, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    private void addButton(String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        root.addView(button);
        button.setOnClickListener(v -> action.run());
    }

    private void addButtonTo(LinearLayout parent, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        params.setMargins(5, 5, 5, 5);
        parent.addView(button, params);
        button.setOnClickListener(v -> action.run());
    }

    private void sendDirection(String direction) {
        try {
            send("remote_direction", new JSONObject().put("direction", direction));
        } catch (Exception e) {
            status.setText("No se pudo preparar el control: " + e.getMessage());
        }
    }

    private void send(String action) {
        send(action, new JSONObject());
    }

    private void send(String action, JSONObject params) {
        TvCommandClient.send(this, action, params, status);
    }
}