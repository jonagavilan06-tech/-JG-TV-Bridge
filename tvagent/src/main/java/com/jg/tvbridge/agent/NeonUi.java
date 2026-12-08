package com.jg.tvbridge.agent;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

public final class NeonUi {
    private static final int BG = Color.rgb(7, 12, 27);
    private static final int PANEL = Color.rgb(13, 24, 45);
    private static final int CYAN = Color.rgb(0, 229, 255);
    private static final int TEXT = Color.rgb(230, 246, 255);

    private NeonUi() {}

    public static void apply(ViewGroup root) {
        root.setBackgroundColor(BG);
        styleTree(root);
    }

    private static void styleTree(View view) {
        if (view instanceof Button) {
            Button button = (Button) view;
            String label = button.getText() == null ? "" : button.getText().toString();
            button.setAllCaps(false);
            button.setTextColor(TEXT);
            button.setTextSize(14);
            button.setPadding(dp(button, 16), dp(button, 12), dp(button, 16), dp(button, 12));
            GradientDrawable shape = new GradientDrawable();
            shape.setColor(PANEL);
            shape.setCornerRadius(dp(button, 14));
            shape.setStroke(dp(button, 1), CYAN);
            button.setBackground(focusBackground(button));
            button.setFocusable(true);
            button.setFocusableInTouchMode(false);
            button.setCompoundDrawablePadding(dp(button, 12));
            button.setCompoundDrawablesWithIntrinsicBounds(new Icon(iconFor(label)), null, null, null);
            button.setElevation(dp(button, 3));
        } else if (view instanceof EditText) {
            EditText edit = (EditText) view;
            GradientDrawable shape = new GradientDrawable();
            shape.setColor(Color.rgb(9, 19, 36));
            shape.setCornerRadius(dp(edit, 12));
            shape.setStroke(dp(edit, 1), Color.rgb(0, 151, 190));
            edit.setBackground(shape);
            edit.setPadding(dp(edit, 12), dp(edit, 10), dp(edit, 12), dp(edit, 10));
            edit.setTextColor(TEXT);
            edit.setHintTextColor(Color.rgb(126, 157, 180));
        } else if (view instanceof TextView) {
            TextView text = (TextView) view;
            String value = text.getText() == null ? "" : text.getText().toString();
            if (isHeading(value)) {
                text.setTextColor(CYAN);
                text.setLetterSpacing(0.06f);
                text.setCompoundDrawablePadding(dp(text, 9));
                text.setCompoundDrawablesWithIntrinsicBounds(new Icon(iconFor(value)), null, null, null);
            } else if (text.getTextSize() > 45f) {
                text.setTextColor(CYAN);
                text.setShadowLayer(dp(text, 10), 0, 0, Color.rgb(0, 145, 210));
            } else if (text.getCurrentTextColor() == Color.WHITE) {
                text.setTextColor(TEXT);
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) styleTree(group.getChildAt(i));
        }
    }

    private static StateListDrawable focusBackground(View view) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, focusShape(view, 0xFFFF3030, 3));
        states.addState(new int[]{android.R.attr.state_selected}, focusShape(view, 0xFFFF3030, 3));
        states.addState(new int[]{android.R.attr.state_pressed}, focusShape(view, 0xFFFF3030, 3));
        states.addState(new int[0], focusShape(view, CYAN, 1));
        return states;
    }

    private static GradientDrawable focusShape(View view, int strokeColor, int strokeWidthDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(PANEL);
        shape.setCornerRadius(dp(view, 14));
        shape.setStroke(dp(view, strokeWidthDp), strokeColor);
        return shape;
    }

    private static boolean isHeading(String s) {
        String v = s.toUpperCase(java.util.Locale.ROOT);
        return v.contains("CONTROL") || v.contains("OPERA") || v.contains("CHATGPT")
                || v.contains("DIAGNÓSTICO") || v.contains("DIAGNOSTICO")
                || v.contains("APLICACION") || v.contains("CONEXIÓN");
    }

    private static String iconFor(String s) {
        String v = s.toLowerCase(java.util.Locale.ROOT);
        if (v.contains("qr") || v.contains("vincul")) return "qr";
        if (v.contains("conectar") || v.contains("relay") || v.contains("chatgpt")) return "signal";
        if (v.contains("volumen")) return "volume";
        if (v.contains("youtube") || v.contains("netflix") || v.contains("prime") || v.contains("disney")) return "play";
        if (v.contains("aplicacion") || v.contains("apps") || v.contains("detectar")) return "apps";
        if (v.contains("opera") || v.contains("buscar")) return "browser";
        if (v.contains("diagnóstico") || v.contains("diagnostico") || v.contains("copiar")) return "diagnostic";
        if (v.contains("actualiz")) return "update";
        if (v.contains("config") || v.contains("guardar")) return "settings";
        if (v.contains("inicio") || v.contains("bridge")) return "home";
        return "tv";
    }

    private static int dp(View v, int n) {
        return (int) (n * v.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static final class Icon extends Drawable {
        private final String type;
        private final Paint p = new Paint(3);
        Icon(String type) { this.type = type; }
        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            canvas.save();
            canvas.translate(b.left, b.top);
            canvas.scale(b.width() / 24f, b.height() / 24f);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.8f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(CYAN);
            p.setShadowLayer(4, 0, 0, Color.rgb(0, 185, 255));
            Path path = new Path();
            switch (type) {
                case "home":
                    path.moveTo(3,11); path.lineTo(12,3); path.lineTo(21,11);
                    path.moveTo(5,10); path.lineTo(5,21); path.lineTo(19,21); path.lineTo(19,10);
                    path.moveTo(10,21); path.lineTo(10,14); path.lineTo(14,14); path.lineTo(14,21); break;
                case "apps":
                    canvas.drawRoundRect(3,3,10,10,1,1,p); canvas.drawRoundRect(14,3,21,10,1,1,p);
                    canvas.drawRoundRect(3,14,10,21,1,1,p); canvas.drawRoundRect(14,14,21,21,1,1,p); break;
                case "signal":
                    path.moveTo(3,9); path.lineTo(3,18); path.lineTo(21,18); path.lineTo(21,9);
                    path.moveTo(7,6); path.lineTo(17,6); path.moveTo(9,3); path.lineTo(15,3);
                    path.moveTo(8,13); path.lineTo(11,15); path.lineTo(16,11); break;
                case "volume":
                    path.moveTo(3,9); path.lineTo(7,9); path.lineTo(12,5); path.lineTo(12,19); path.lineTo(7,15); path.lineTo(3,15); path.close();
                    path.moveTo(16,9); path.quadTo(20,12,16,15); path.moveTo(18,5); path.quadTo(24,12,18,19); break;
                case "play":
                    canvas.drawRoundRect(2,5,22,19,3,3,p); path.moveTo(10,8); path.lineTo(16,12); path.lineTo(10,16); path.close(); break;
                case "browser":
                    canvas.drawRoundRect(2,3,22,21,3,3,p); path.moveTo(2,8); path.lineTo(22,8);
                    canvas.drawCircle(5,5.5f,0.6f,p); canvas.drawCircle(8,5.5f,0.6f,p);
                    path.moveTo(7,15); path.lineTo(11,11); path.lineTo(15,15); path.lineTo(18,12); break;
                case "diagnostic":
                    path.moveTo(3,19); path.lineTo(3,5); path.moveTo(3,19); path.lineTo(21,19);
                    path.moveTo(5,15); path.lineTo(9,11); path.lineTo(12,14); path.lineTo(18,7); path.lineTo(21,9); break;
                case "update":
                    path.moveTo(20,8); path.lineTo(20,3); path.lineTo(15,3);
                    path.moveTo(20,3); path.lineTo(15,8); path.moveTo(4,16); path.lineTo(4,21); path.lineTo(9,21);
                    path.moveTo(4,21); path.lineTo(9,16); canvas.drawArc(4,4,20,20,-55,105,false,p); canvas.drawArc(4,4,20,20,125,105,false,p); break;
                case "settings":
                    canvas.drawCircle(12,12,4,p); canvas.drawCircle(12,12,8,p);
                    for(int i=0;i<8;i++){ double a=i*Math.PI/4; float x=(float)(12+9*Math.cos(a)), y=(float)(12+9*Math.sin(a)); path.moveTo((float)(12+7*Math.cos(a)),(float)(12+7*Math.sin(a))); path.lineTo(x,y); } break;
                case "qr":
                    canvas.drawRect(3,3,9,9,p); canvas.drawRect(15,3,21,9,p); canvas.drawRect(3,15,9,21,p);
                    path.moveTo(15,15); path.lineTo(18,15); path.lineTo(18,18); path.lineTo(21,18); path.lineTo(21,21); path.moveTo(14,21); path.lineTo(14,18); break;
                default:
                    canvas.drawRoundRect(2,5,22,19,2,2,p); path.moveTo(9,5); path.lineTo(12,2); path.lineTo(15,5);
                    path.moveTo(7,19); path.lineTo(7,22); path.lineTo(17,22); path.lineTo(17,19); break;
            }
            canvas.drawPath(path,p);
            p.clearShadowLayer();
            canvas.restore();
        }
        @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) { p.setColorFilter(filter); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        @Override public int getIntrinsicWidth() { return 24; }
        @Override public int getIntrinsicHeight() { return 24; }
    }
}
