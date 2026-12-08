package com.jg.tvbridge.agent;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PointF;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

public class RemoteAccessibilityService extends AccessibilityService {
    private static volatile RemoteAccessibilityService instance;
    private WindowManager windowManager;
    private PointerView pointerView;
    private float pointerX = 0.5f;
    private float pointerY = 0.5f;

    public static boolean isEnabled() { return instance != null; }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        pointerView = new PointerView();
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.LEFT;
        try { windowManager.addView(pointerView, params); }
        catch (Exception ignored) { pointerView = null; }
    }

    public static void setPointerVisible(boolean visible) {
        RemoteAccessibilityService service = instance;
        if (service != null && service.pointerView != null) {
            service.pointerView.setAlpha(visible ? 1f : 0f);
        }
    }

    public static boolean movePointer(float x, float y) {
        RemoteAccessibilityService s = instance;
        if (s == null) return false;
        s.pointerX = Math.max(0f, Math.min(1f, x));
        s.pointerY = Math.max(0f, Math.min(1f, y));
        if (s.pointerView != null) s.pointerView.postInvalidate();
        return true;
    }

    public static boolean clickPointer(float x, float y) {
        RemoteAccessibilityService s = instance;
        if (s == null) return false;
        s.pointerX = Math.max(0f, Math.min(1f, x));
        s.pointerY = Math.max(0f, Math.min(1f, y));
        if (s.pointerView != null) s.pointerView.postInvalidate();
        return s.tap(s.pointerX, s.pointerY);
    }

    public static boolean direction(String direction) {
        RemoteAccessibilityService s = instance;
        return s != null && s.swipe(direction);
    }

    public static boolean ok() {
        RemoteAccessibilityService s = instance;
        return s != null && s.tap(s.pointerX, s.pointerY);
    }

    private boolean tap(float nx, float ny) {
        if (Build.VERSION.SDK_INT < 24) return false;
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        float x = nx * dm.widthPixels;
        float y = ny * dm.heightPixels;
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, 90);
        return dispatchGesture(new GestureDescription.Builder().addStroke(stroke).build(), null, null);
    }

    private boolean swipe(String direction) {
        if (Build.VERSION.SDK_INT < 24) return false;
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        float cx = dm.widthPixels * 0.5f;
        float cy = dm.heightPixels * 0.5f;
        float distance = Math.min(dm.widthPixels, dm.heightPixels) * 0.18f;
        float sx = cx, sy = cy, ex = cx, ey = cy;
        if ("up".equals(direction)) { sy += distance * 0.5f; ey -= distance * 0.5f; }
        else if ("down".equals(direction)) { sy -= distance * 0.5f; ey += distance * 0.5f; }
        else if ("left".equals(direction)) { sx += distance * 0.5f; ex -= distance * 0.5f; }
        else if ("right".equals(direction)) { sx -= distance * 0.5f; ex += distance * 0.5f; }
        else return false;
        Path path = new Path();
        path.moveTo(sx, sy);
        path.lineTo(ex, ey);
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, 180);
        return dispatchGesture(new GestureDescription.Builder().addStroke(stroke).build(), null, null);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }
    @Override public void onInterrupt() { }

    @Override public void onDestroy() {
        if (pointerView != null && windowManager != null) {
            try { windowManager.removeView(pointerView); } catch (Exception ignored) { }
        }
        pointerView = null;
        instance = null;
        super.onDestroy();
    }

    private class PointerView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        PointerView() { super(RemoteAccessibilityService.this); setLayerType(View.LAYER_TYPE_SOFTWARE, null); }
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