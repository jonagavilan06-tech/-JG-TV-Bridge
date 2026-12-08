package com.jg.tvbridge.agent;

import android.app.Service;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

/**
 * Displays the remote pointer above other applications when the TV firmware
 * grants SYSTEM_ALERT_WINDOW. This service does not simulate clicks.
 */
public class PointerOverlayService extends Service {
    private static volatile PointerOverlayService instance;
    private WindowManager windowManager;
    private PointerView pointerView;
    private volatile float pointerX = 0.5f;
    private volatile float pointerY = 0.5f;

    public static boolean isAvailable() {
        PointerOverlayService service = instance;
        return service != null && service.pointerView != null;
    }

    public static int[] getPointerPosition() {
        PointerOverlayService service = instance;
        if (service == null || service.pointerView == null) return null;
        int width = service.pointerView.getWidth();
        int height = service.pointerView.getHeight();
        if (width <= 0 || height <= 0) return null;
        int x = Math.max(0, Math.min(width - 1, Math.round(service.pointerX * (width - 1))));
        int y = Math.max(0, Math.min(height - 1, Math.round(service.pointerY * (height - 1))));
        return new int[]{x, y};
    }

    public static boolean movePointer(float x, float y) {
        PointerOverlayService service = instance;
        if (service == null || service.pointerView == null) return false;
        service.pointerX = Math.max(0f, Math.min(1f, x));
        service.pointerY = Math.max(0f, Math.min(1f, y));
        service.pointerView.postInvalidate();
        return true;
    }

    @Override public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            stopSelf();
            return;
        }

        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        pointerView = new PointerView();

        int windowType = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_SYSTEM_ALERT;

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.LEFT;

        try {
            windowManager.addView(pointerView, params);
            instance = this;
        } catch (Exception error) {
            pointerView = null;
            stopSelf();
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override public void onDestroy() {
        instance = null;
        if (pointerView != null && windowManager != null) {
            try { windowManager.removeView(pointerView); }
            catch (Exception ignored) { }
        }
        pointerView = null;
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    private class PointerView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        PointerView() {
            super(PointerOverlayService.this);
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float x = pointerX * getWidth();
            float y = pointerY * getHeight();

            Path arrow = new Path();
            arrow.moveTo(x, y);
            arrow.lineTo(x, y + 42);
            arrow.lineTo(x + 12, y + 30);
            arrow.lineTo(x + 24, y + 53);
            arrow.lineTo(x + 35, y + 47);
            arrow.lineTo(x + 23, y + 24);
            arrow.lineTo(x + 43, y + 24);
            arrow.close();

            paint.setColor(0xAA00E5FF);
            paint.setShadowLayer(14, 0, 0, 0xFF00E5FF);
            canvas.drawPath(arrow, paint);
            paint.clearShadowLayer();

            paint.setColor(Color.WHITE);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.5f);
            canvas.drawPath(arrow, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }
}
