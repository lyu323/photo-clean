package net.lyu323.photoclean;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class Ui {
    public static final int C_BG = Color.parseColor("#0B1220");
    public static final int C_CARD = Color.parseColor("#152036");
    public static final int C_EDGE = Color.parseColor("#22354F");
    public static final int C_SEL = Color.parseColor("#123B3B");
    public static final int C_TEXT = Color.parseColor("#E8F1F8");
    public static final int C_SUB = Color.parseColor("#93A6BB");
    public static final int C_ACCENT = Color.parseColor("#5CE1C6");
    public static final int C_ACCENT2 = Color.parseColor("#8AA8FF");
    public static final int C_DANGER = Color.parseColor("#FF7B72");
    public static final int C_WARN = Color.parseColor("#FFC46B");

    private Ui() {}

    public static int dp(Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static GradientDrawable round(Context c, int fill, int stroke, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        g.setStroke(Math.max(1, dp(c, 1)), stroke);
        return g;
    }

    public static LinearLayout.LayoutParams lp(Context c, int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(c, topDp);
        return p;
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(c, 12);
        l.setPadding(pad, pad, pad, pad);
        l.setBackground(round(c, C_CARD, C_EDGE, 14));
        return l;
    }

    public static TextView tv(Context c, String s, int sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    public static Button action(Context c, String label, int fill,
                                View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(label);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setPadding(dp(c, 6), dp(c, 10), dp(c, 6), dp(c, 10));
        b.setTextColor(C_BG);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setBackground(round(c, fill, fill, 10));
        b.setOnClickListener(l);
        return b;
    }

    public static Button small(Context c, String label, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(label);
        b.setTextSize(11);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setPadding(dp(c, 10), dp(c, 6), dp(c, 10), dp(c, 6));
        b.setTextColor(C_ACCENT);
        b.setBackground(round(c, C_CARD, C_EDGE, 8));
        b.setOnClickListener(l);
        return b;
    }

    public static String size(long b) {
        if (b < 1024L) return b + " B";
        if (b < 1048576L) return String.format(Locale.CHINA, "%.1f KB", b / 1024.0);
        if (b < 1073741824L) return String.format(Locale.CHINA, "%.1f MB", b / 1048576.0);
        return String.format(Locale.CHINA, "%.2f GB", b / 1073741824.0);
    }

    public static String date(long sec) {
        if (sec <= 0) return "未知时间";
        return new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
                .format(new Date(sec * 1000L));
    }

    public static void toast(Context c, String s) {
        Toast.makeText(c, s, Toast.LENGTH_SHORT).show();
    }
}
