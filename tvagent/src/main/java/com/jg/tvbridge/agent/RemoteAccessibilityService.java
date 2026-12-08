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
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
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


    private static volatile String lastInputDiagnostic = "Foco: desconocido | Teclado: desconocido | Texto actual: \"\"";

    public static String getInputDiagnostic() { return lastInputDiagnostic; }

    public static boolean setTextInFocusedField(final String value) {
        if (instance == null || value == null) return false;
        for (int attempt = 1; attempt <= 3; attempt++) {
            final boolean success = onMainThread(new Callable<Boolean>() {
                @Override public Boolean call() {
                    RemoteAccessibilityService service = instance;
                    if (service == null) return false;
                    AccessibilityNodeInfo root = service.getRootInActiveWindow();
                    if (root == null) {
                        lastInputDiagnostic = "Foco: false | Teclado: " + (service.isImeVisible() ? "activo" : "inactivo") + " | Texto actual: \"\"";
                        return false;
                    }
                    AccessibilityNodeInfo field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
                    if (field == null || !field.isEditable()) {
                        if (field != null) field.recycle();
                        field = findEditable(root);
                    }
                    if (field == null) {
                        lastInputDiagnostic = "Foco: false | Teclado: " + (service.isImeVisible() ? "activo" : "inactivo") + " | Texto actual: \"\"";
                        root.recycle();
                        return false;
                    }
                    try {
                        field.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                        field.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                        AccessibilityNodeInfo focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
                        boolean hasFocus = field.isFocused() || (focused != null && focused.isFocused());
                        if (focused != null) focused.recycle();
                        if (!hasFocus) {
                            lastInputDiagnostic = "Foco: false | Teclado: " + (service.isImeVisible() ? "activo" : "inactivo")
                                    + " | Texto actual: \"" + String.valueOf(field.getText()) + "\"";
                            return false;
                        }
                        Bundle args = new Bundle();
                        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value);
                        boolean action = field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
                        CharSequence current = field.getText();
                        boolean verified = action && current != null && value.contentEquals(current);
                        lastInputDiagnostic = "Foco: true | Teclado: " + (service.isImeVisible() ? "activo" : "inactivo")
                                + " | Texto actual: \"" + String.valueOf(current) + "\"";
                        return verified;
                    } finally {
                        field.recycle();
                        root.recycle();
                    }
                }
            });
            if (success) return true;
            if (attempt < 3) {
                try { Thread.sleep(500L); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
            }
        }
        return false;
    }

    private boolean isImeVisible() {
        try {
            for (AccessibilityWindowInfo window : getWindows()) {
                if (window == null) continue;
                boolean inputMethod = window.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD;
                window.recycle();
                if (inputMethod) return true;
            }
        } catch (Exception ignored) { }
        return false;
    }

    private static AccessibilityNodeInfo findEditable(AccessibilityNodeInfo node) {
        if (node.isEditable() && node.isEnabled()) return AccessibilityNodeInfo.obtain(node);
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo found = findEditable(child);
            child.recycle();
            if (found != null) return found;
        }
        return null;
    }

    private static boolean onMainThread(final Callable<Boolean> task) {
        final RemoteAccessibilityService service = instance;
        if (service == null) return false;
        if (Looper.myLooper() == Looper.getMainLooper()) {
            try { return Boolean.TRUE.equals(task.call()); } catch (Exception e) { return false; }
        }
        final AtomicBoolean result = new AtomicBoolean(false);
        final CountDownLatch latch = new CountDownLatch(1);
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override public void run() {
                try { result.set(Boolean.TRUE.equals(task.call())); }
                catch (Exception ignored) { }
                finally { latch.countDown(); }
            }
        });
        try { return latch.await(4, TimeUnit.SECONDS) && result.get(); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
    }


    public static boolean clickText(final String requested) {
        if (instance == null || requested == null) return false;
        return onMainThread(new Callable<Boolean>() {
            @Override public Boolean call() {
                AccessibilityNodeInfo root = instance.getRootInActiveWindow();
                if (root == null) return false;
                AccessibilityNodeInfo match = findText(root, requested.toLowerCase(java.util.Locale.ROOT));
                if (match == null) { root.recycle(); return false; }
                AccessibilityNodeInfo current = match;
                try {
                    while (current != null && !current.isClickable()) {
                        AccessibilityNodeInfo parent = current.getParent();
                        if (current != match) current.recycle();
                        current = parent;
                    }
                    return current != null && current.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                } finally {
                    if (current != null && current != match) current.recycle();
                    match.recycle();
                    root.recycle();
                }
            }
        });
    }

    private static AccessibilityNodeInfo findText(AccessibilityNodeInfo node, String wanted) {
        CharSequence text = node.getText();
        CharSequence description = node.getContentDescription();
        String actual = ((text == null ? "" : text.toString()) + " "
                + (description == null ? "" : description.toString())).toLowerCase(java.util.Locale.ROOT);
        if (!wanted.isEmpty() && actual.contains(wanted)) return AccessibilityNodeInfo.obtain(node);
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo found = findText(child, wanted);
            child.recycle();
            if (found != null) return found;
        }
        return null;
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