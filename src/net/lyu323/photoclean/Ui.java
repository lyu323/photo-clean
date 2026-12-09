package net.lyu323.photoclean;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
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

/**
 * 克制的浅色系统风：白底、细分割线、单一强调色、无渐变、无装饰符号。
 * 所有控件均由代码构建，无 XML 布局、无第三方控件库。
 */
public final class Ui {
    public static final int C_BG = Color.parseColor("#F4F5F7");
    public static final int C_CARD = Color.parseColor("#FFFFFF");
    public static final int C_CARD2 = Color.parseColor("#F7F8FA");
    public static final int C_EDGE = Color.parseColor("#E3E6EB");
    public static final int C_SEL = Color.parseColor("#EAF1FE");
    public static final int C_TEXT = Color.parseColor("#1B2027");
    public static final int C_SUB = Color.parseColor("#8A919B");
    public static final int C_ACCENT = Color.parseColor("#2F6BED");
    public static final int C_ACCENT_SOFT = Color.parseColor("#DCE8FF");
    public static final int C_DANGER = Color.parseColor("#D24B4B");
    public static final int C_DANGER_SOFT = Color.parseColor("#FCEDED");
    public static final int C_WARN = Color.parseColor("#A2701C");
    public static final int C_LOCK = Color.parseColor("#A2701C");
    public static final int C_LOCK_SOFT = Color.parseColor("#FBF2DE");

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

    /** 白卡片：细边、小圆角、常规内边距。 */
    public static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(c, 14);
        l.setPadding(pad, pad, pad, pad);
        l.setBackground(round(c, C_CARD, C_EDGE, 10));
        return l;
    }

    /** 浅灰细分割线。 */
    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(C_EDGE);
        return v;
    }

    public static TextView tv(Context c, String s, int sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    /** 次要按钮：白底细边深字；主按钮：蓝底白字；危险按钮：红底白字。 */
    public static Button action(Context c, String label, int fill,
                                View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(label);
        b.setTextSize(13);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setPadding(dp(c, 6), dp(c, 12), dp(c, 6), dp(c, 12));
        boolean primary = (fill == C_ACCENT || fill == C_DANGER);
        b.setTextColor(primary ? Color.WHITE : C_TEXT);
        b.setTypeface(Typeface.DEFAULT, primary ? Typeface.BOLD : Typeface.NORMAL);
        b.setBackground(round(c, primary ? fill : C_CARD,
                primary ? fill : C_EDGE, 9));
        b.setOnClickListener(l);
        return b;
    }

    public static Button small(Context c, String label, View.OnClickListener l) {
        return chip(c, label, false, l);
    }

    /** 筛选 chip：默认白底细边，选中淡蓝底细蓝边。 */
    public static Button chip(Context c, String label, boolean on,
                              View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(label);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setPadding(dp(c, 12), dp(c, 9), dp(c, 12), dp(c, 9));
        b.setTextColor(on ? C_ACCENT : C_SUB);
        b.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        b.setBackground(round(c, on ? C_SEL : C_CARD,
                on ? C_ACCENT : C_EDGE, 8));
        b.setOnClickListener(l);
        return b;
    }

    /** 纯文字 Tab 按钮（下方细指示线由调用方管理）。 */
    public static Button tab(Context c, String label, boolean on,
                             View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(label);
        b.setTextSize(13);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 9));
        b.setTextColor(on ? C_ACCENT : C_SUB);
        b.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        b.setBackground(round(c, on ? C_SEL : Color.TRANSPARENT,
                on ? C_SEL : Color.TRANSPARENT, 0));
        b.setOnClickListener(l);
        return b;
    }

    /** 细占比条：底槽浅灰，前景单色，无渐变。 */
    public static View bar(Context c, float ratio, int color) {
        LinearLayout wrap = new LinearLayout(c);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setBackground(round(c, C_EDGE, C_EDGE, 4));
        wrap.setMinimumHeight(dp(c, 5));
        float r = Math.max(0f, Math.min(1f, ratio));
        View fg = new View(c);
        fg.setBackground(round(c, color, color, 4));
        wrap.addView(fg, new LinearLayout.LayoutParams(0,
                dp(c, 5), Math.max(0.001f, r)));
        if (r < 0.999f) {
            View rest = new View(c);
            wrap.addView(rest, new LinearLayout.LayoutParams(0,
                    dp(c, 5), 1f - r));
        }
        return wrap;
    }

    /** 缩略图容器：宽度由外部 LayoutParams 决定，内部 ImageView 铺满，避免右侧留空块。 */
    public static FrameLayout thumbBox(Context c, int heightPx, ImageView iv) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(round(c, C_CARD2, C_EDGE, 6));
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        f.addView(iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, heightPx));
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

    public static String duration(long ms) {
        if (ms <= 0) return "";
        long s = ms / 1000L;
        long h = s / 3600L;
        long m = (s % 3600L) / 60L;
        long ss = s % 60L;
        if (h > 0) return String.format(Locale.CHINA, "%d:%02d:%02d", h, m, ss);
        return String.format(Locale.CHINA, "%d:%02d", m, ss);
    }

    public static void toast(Context c, String s) {
        Toast.makeText(c, s, Toast.LENGTH_SHORT).show();
    }

    /** 状态栏 / 手势条安全区避让。 */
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
