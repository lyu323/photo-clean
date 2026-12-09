package net.lyu323.photoclean;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class Ui {
    public static final int C_BG = Color.parseColor("#0B1220");
    public static final int C_CARD = Color.parseColor("#152036");
    public static final int C_CARD2 = Color.parseColor("#1A2740");
    public static final int C_EDGE = Color.parseColor("#22354F");
    public static final int C_SEL = Color.parseColor("#123B3B");
    public static final int C_TEXT = Color.parseColor("#E8F1F8");
    public static final int C_SUB = Color.parseColor("#93A6BB");
    public static final int C_ACCENT = Color.parseColor("#5CE1C6");
    public static final int C_ACCENT2 = Color.parseColor("#8AA8FF");
    public static final int C_DANGER = Color.parseColor("#FF7B72");
    public static final int C_WARN = Color.parseColor("#FFC46B");
    public static final int C_LOCK = Color.parseColor("#FFD479");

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

    public static GradientDrawable gradient(Context c, int c1, int c2, int radiusDp) {
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, new int[]{c1, c2});
        g.setCornerRadius(dp(c, radiusDp));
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
        b.setPadding(dp(c, 6), dp(c, 11), dp(c, 6), dp(c, 11));
        b.setTextColor(fill == C_CARD ? C_SUB : C_BG);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setBackground(fill == C_CARD
                ? round(c, C_CARD, C_EDGE, 11)
                : gradient(c, fill, shade(fill), 11));
        b.setOnClickListener(l);
        return b;
    }

    private static int shade(int c) {
        int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
        return Color.rgb((int) (r * 0.78f), (int) (g * 0.78f), (int) (b * 0.78f));
    }

    public static Button small(Context c, String label, View.OnClickListener l) {
        return chip(c, label, false, l);
    }

    public static Button chip(Context c, String label, boolean on,
                              View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(label);
        b.setTextSize(11);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setPadding(dp(c, 10), dp(c, 7), dp(c, 10), dp(c, 7));
        b.setTextColor(on ? C_ACCENT : C_SUB);
        b.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        b.setBackground(round(c, on ? C_SEL : C_CARD2, on ? C_ACCENT : C_EDGE, 9));
        b.setOnClickListener(l);
        return b;
    }

    /** 图形化占比条：底槽 + 前景，纯 View 权重，无图片资源。 */
    public static View bar(Context c, float ratio, int color) {
        LinearLayout wrap = new LinearLayout(c);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setBackground(round(c, C_EDGE, C_EDGE, 6));
        wrap.setMinimumHeight(dp(c, 7));
        float r = Math.max(0f, Math.min(1f, ratio));
        View fg = new View(c);
        fg.setBackground(round(c, color, color, 6));
        wrap.addView(fg, new LinearLayout.LayoutParams(0,
                dp(c, 7), Math.max(0.001f, r)));
        if (r < 0.999f) {
            View rest = new View(c);
            wrap.addView(rest, new LinearLayout.LayoutParams(0,
                    dp(c, 7), 1f - r));
        }
        return wrap;
    }

    /** 缩略图容器：固定尺寸圆角框，内含 ImageView。 */
    public static FrameLayout thumbBox(Context c, int px, ImageView iv) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(round(c, C_EDGE, C_EDGE, 9));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(px, px);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        f.addView(iv, p);
        return f;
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

    /**
     * 修状态栏 / 手势条压内容：先按系统 dimen 兜底，再让 WindowInsets 覆盖。
     * 不用 fitsSystemWindows，避免与自绘背景冲突。
     */
    public static void safeInsets(final Activity a, final View root,
                                  final View bottom, final int l, final int t,
                                  final int r, final int b) {
        int sb = 0;
        int id = a.getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (id > 0) sb = a.getResources().getDimensionPixelSize(id);
        root.setPadding(l, t + sb, r, b);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets ins) {
                int top = ins.getSystemWindowInsetTop();
                int bot = ins.getSystemWindowInsetBottom();
                v.setPadding(l, t + top, r, b);
                if (bottom != null) bottom.setPadding(0, 0, 0, bot);
                return ins;
            }
        });
    }
}
