package com.jg.tvbridge.mobile;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Button;
import org.json.JSONObject;

public class MousePadActivity extends Activity {
    private TextView status;
    private MouseSurface surface;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(16, 22, 16, 16);
        root.setBackgroundColor(Color.rgb(0, 37, 55));

        TextView title = new TextView(this);
        title.setText("JG NEON MOUSE");
        title.setTextColor(0xFFBFFFFF);
        title.setTextSize(21);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        TextView hint = new TextView(this);
        hint.setText("Desliza el dedo para mover el puntero de la TV. Toca para hacer clic.");
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(14);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(8, 12, 8, 12);
        root.addView(hint);

        surface = new MouseSurface();
        root.addView(surface, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        status = new TextView(this);
        status.setText("Panel táctil listo");
        status.setTextColor(0xFF9FFFFF);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, 10, 0, 8);
        root.addView(status);

        Button select = new Button(this);
        select.setText("OK / SELECCIONAR EN TV");
        root.addView(select);
        select.setOnClickListener(v -> TvCommandClient.send(this, "mouse_select", new JSONObject(), status));

        Button hide = new Button(this);
        hide.setText("OCULTAR FLECHA");
        root.addView(hide);
        hide.setOnClickListener(v -> TvCommandClient.send(this, "pointer_hide", new JSONObject(), status));

        Button show = new Button(this);
        show.setText("MOSTRAR FLECHA");
        root.addView(show);
        show.setOnClickListener(v -> TvCommandClient.send(this, "pointer_show", new JSONObject(), status));

        Button back = new Button(this);
        back.setText("Volver al control remoto");
        root.addView(back);
        back.setOnClickListener(v -> finish());

        setContentView(root);
    }

    private class MouseSurface extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float x = 0.5f, y = 0.5f;
        private float lastX, lastY;
        private boolean moved;

        MouseSurface() { super(MousePadActivity.this); setLayerType(View.LAYER_TYPE_SOFTWARE, null); }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.drawColor(0xFF003B50);
            paint.setColor(0xFF00E5FF);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3);
            canvas.drawRoundRect(8, 8, getWidth()-8, getHeight()-8, 28, 28, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x5500E5FF);
            canvas.drawCircle(x * getWidth(), y * getHeight(), 48, paint);
            paint.setColor(Color.WHITE);
            Path arrow = new Path();
            float px = x * getWidth(), py = y * getHeight();
            arrow.moveTo(px - 18, py - 35);
            arrow.lineTo(px - 18, py + 34);
            arrow.lineTo(px + 1, py + 18);
            arrow.lineTo(px + 17, py + 43);
            arrow.lineTo(px + 29, py + 36);
            arrow.lineTo(px + 13, py + 11);
            arrow.lineTo(px + 38, py + 9);
            arrow.close();
            canvas.drawPath(arrow, paint);
            paint.setColor(0xFF00E5FF);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2);
            canvas.drawPath(arrow, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            float nx = Math.max(0f, Math.min(1f, event.getX() / Math.max(1, getWidth())));
            float ny = Math.max(0f, Math.min(1f, event.getY() / Math.max(1, getHeight())));
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                lastX = event.getX(); lastY = event.getY(); moved = false;
                x = nx; y = ny; invalidate();
                sendMove(nx, ny);
                return true;
            }
            if (event.getAction() == MotionEvent.ACTION_MOVE) {
                if (Math.abs(event.getX()-lastX) + Math.abs(event.getY()-lastY) > 8) moved = true;
                lastX = event.getX(); lastY = event.getY();
                x = nx; y = ny; invalidate();
                sendMove(nx, ny);
                return true;
            }
            if (event.getAction() == MotionEvent.ACTION_UP) {
                if (!moved) sendClick(nx, ny);
                performClick();
                return true;
            }
            return true;
        }

        @Override public boolean performClick() {
            super.performClick();
            return true;
        }
    }

    private void sendMove(float x, float y) {
        try {
            TvCommandClient.send(this, "mouse_move",
                    new JSONObject().put("x", x).put("y", y), status);
        } catch (Exception e) { status.setText("Error al mover el puntero: " + e.getMessage()); }
    }

    private void sendClick(float x, float y) {
        try {
            TvCommandClient.send(this, "mouse_click",
                    new JSONObject().put("x", x).put("y", y), status);
        } catch (Exception e) { status.setText("Error al hacer clic: " + e.getMessage()); }
    }
}