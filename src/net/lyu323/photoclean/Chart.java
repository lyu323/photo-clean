package net.lyu323.photoclean;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import java.util.List;

/** 纯 Canvas 自绘，零第三方图表库、零图片资源、零网络。 */
public final class Chart {

    public static final class Item {
        public final String label;
        public final long value;
        public final int color;
        public Item(String l, long v, int c) { label = l; value = v; color = c; }
    }

    private Chart() {}

    private static Paint paint() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        return p;
    }

    private static int dp(Context c, int v) { return Ui.dp(c, v); }

    private static float sp(Context c, int v) {
        return v * c.getResources().getDisplayMetrics().scaledDensity;
    }

    /** 环形占比图：背景环 + 前景弧 + 中心主文案 + 副文案。 */
    public static final class Ring extends View {
        private float ratio = 0f;
        private String center = "0";
        private String sub = "";
        private int color = Ui.C_ACCENT;
        private final Paint p = paint();

        public Ring(Context c) { super(c); }

        public void set(float r, String c, String s, int col) {
            ratio = Math.max(0f, Math.min(1f, r));
            center = c;
            sub = s;
            color = col;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas cv) {
            super.onDraw(cv);
            int w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            float r = Math.min(w, h) / 2f - dp(getContext(), 10);
            if (r <= 0) return;
            RectF box = new RectF(cx - r, cy - r, cx + r, cy + r);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(getContext(), 11));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(Ui.C_EDGE);
            cv.drawArc(box, -90, 360, false, p);
            if (ratio > 0f) {
                p.setColor(color);
                cv.drawArc(box, -90, 360f * ratio, false, p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(Ui.C_TEXT);
            p.setTextSize(sp(getContext(), 19));
            p.setFakeBoldText(true);
            cv.drawText(center, cx, cy + sp(getContext(), 4), p);
            p.setFakeBoldText(false);
            p.setColor(Ui.C_SUB);
            p.setTextSize(sp(getContext(), 10));
            cv.drawText(sub, cx, cy + sp(getContext(), 22), p);
        }
    }

    /** 横向条形排行：标签 + 圆角条 + 右侧数值。 */
    public static final class Bars extends View {
        private List<Item> items;
        private final Paint p = paint();

        public Bars(Context c) { super(c); }

        public void set(List<Item> it) {
            items = it;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas cv) {
            super.onDraw(cv);
            if (items == null || items.isEmpty()) return;
            int w = getWidth();
            int row = dp(getContext(), 34);
            int labW = dp(getContext(), 78);
            int valW = dp(getContext(), 58);
            int x0 = labW;
            int bw = Math.max(dp(getContext(), 20), w - x0 - valW - dp(getContext(), 8));
            long max = 1;
            for (Item i : items) max = Math.max(max, i.value);
            int y = dp(getContext(), 8);
            for (Item i : items) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(Ui.C_SUB);
                p.setTextAlign(Paint.Align.LEFT);
                p.setTextSize(sp(getContext(), 11));
                String lab = i.label.length() > 5 ? i.label.substring(0, 5) + "…" : i.label;
                cv.drawText(lab, 0, y + row / 2f + sp(getContext(), 4), p);

                RectF bg = new RectF(x0, y + dp(getContext(), 6),
                        x0 + bw, y + row - dp(getContext(), 10));
                p.setColor(Ui.C_EDGE);
                cv.drawRoundRect(bg, dp(getContext(), 6), dp(getContext(), 6), p);
                float frac = (float) i.value / (float) max;
                RectF fg = new RectF(x0, bg.top,
                        x0 + Math.max(dp(getContext(), 4), bw * frac), bg.bottom);
                p.setColor(i.color);
                cv.drawRoundRect(fg, dp(getContext(), 6), dp(getContext(), 6), p);

                p.setColor(Ui.C_TEXT);
                p.setTextAlign(Paint.Align.RIGHT);
                p.setTextSize(sp(getContext(), 10));
                cv.drawText(Ui.size(i.value), w, y + row / 2f + sp(getContext(), 4), p);
                y += row;
            }
        }

        @Override
        protected void onMeasure(int w, int h) {
            int n = items == null ? 1 : items.size();
            setMeasuredDimension(resolveSize(dp(getContext(), 240), w),
                    dp(getContext(), 16) + n * dp(getContext(), 34));
        }
    }

    /** 近 12 个月新增张数柱状图。 */
    public static final class Months extends View {
        private long[] vals = new long[12];
        private String[] labels = new String[12];
        private final Paint p = paint();

        public Months(Context c) { super(c); }

        public void set(long[] v, String[] l) {
            vals = v == null ? new long[12] : v;
            labels = l == null ? new String[12] : l;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas cv) {
            super.onDraw(cv);
            int w = getWidth(), h = getHeight();
            long max = 1;
            for (long v : vals) max = Math.max(max, v);
            int base = h - dp(getContext(), 20);
            int top = dp(getContext(), 8);
            int slot = w / 12;
            int bw = Math.max(dp(getContext(), 4), slot - dp(getContext(), 8));
            for (int i = 0; i < 12; i++) {
                float frac = (float) vals[i] / (float) max;
                int bh = (int) ((base - top) * frac);
                float x = i * slot + (slot - bw) / 2f;
                p.setStyle(Paint.Style.FILL);
                p.setColor(i == 11 ? Ui.C_ACCENT : Ui.C_ACCENT2);
                cv.drawRoundRect(new RectF(x, base - bh, x + bw, base),
                        dp(getContext(), 3), dp(getContext(), 3), p);
                if (i % 2 == 0 || i == 11) {
                    p.setColor(Ui.C_SUB);
                    p.setTextAlign(Paint.Align.CENTER);
                    p.setTextSize(sp(getContext(), 9));
                    String t = labels[i] == null ? "" : labels[i];
                    cv.drawText(t, x + bw / 2f, h - dp(getContext(), 5), p);
                }
            }
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(resolveSize(dp(getContext(), 240), w),
                    dp(getContext(), 130));
        }
    }
}
