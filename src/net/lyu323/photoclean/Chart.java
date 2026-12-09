package net.lyu323.photoclean;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import java.util.List;

/** 纯 Canvas 自绘，浅色系统风，零第三方图表库、零图片资源、零网络。 */
public final class Chart {

    public static final class Item {
        public final String label;
        public final long value;
        public final int color;
        public Item(String l, long v, int c) { label = l; value = v; color = c; }
    }

    private Chart() {}

    private static Paint paint() {
        return new Paint(Paint.ANTI_ALIAS_FLAG);
    }

    private static int dp(Context c, int v) { return Ui.dp(c, v); }

    private static float sp(Context c, int v) {
        return v * c.getResources().getDisplayMetrics().scaledDensity;
    }

    /** 系统存储管理式分段占比条：一条圆角槽内按占比拼接不同颜色。 */
    public static final class Segment extends View {
        private List<Item> items;
        private final Paint p = paint();

        public Segment(Context c) { super(c); }

        public void set(List<Item> it) {
            items = it;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas cv) {
            super.onDraw(cv);
            int w = getWidth(), h = getHeight();
            if (items == null || items.isEmpty()) return;
            long sum = 0;
            for (Item i : items) sum += i.value;
            if (sum <= 0) return;
            RectF box = new RectF(0, dp(getContext(), 4),
                    w, h - dp(getContext(), 4));
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.C_EDGE);
            cv.drawRoundRect(box, dp(getContext(), 5), dp(getContext(), 5), p);
            float x = 0f;
            for (Item i : items) {
                float seg = w * (float) i.value / (float) sum;
                if (seg <= 0f) continue;
                p.setColor(i.color);
                cv.drawRect(x, box.top, Math.min(w, x + seg), box.bottom, p);
                x += seg;
            }
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(resolveSize(dp(getContext(), 240), w),
                    dp(getContext(), 18));
        }
    }

    /** 横向条形排行：标签 + 细圆角条 + 右侧数值。 */
    public static final class Bars extends View {
        private List<Item> items;
        private final Paint p = paint();

        public Bars(Context c) { super(c); }

        public void set(List<Item> it) { items = it; invalidate(); }

        @Override
        protected void onDraw(Canvas cv) {
            super.onDraw(cv);
            if (items == null || items.isEmpty()) return;
            int w = getWidth();
            int row = dp(getContext(), 32);
            int labW = dp(getContext(), 84);
            int valW = dp(getContext(), 62);
            int x0 = labW;
            int bw = Math.max(dp(getContext(), 20), w - x0 - valW - dp(getContext(), 8));
            long max = 1;
            for (Item i : items) max = Math.max(max, i.value);
            int y = dp(getContext(), 6);
            for (Item i : items) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(Ui.C_SUB);
                p.setTextAlign(Paint.Align.LEFT);
                p.setTextSize(sp(getContext(), 11));
                String lab = i.label.length() > 6 ? i.label.substring(0, 6) + "…" : i.label;
                cv.drawText(lab, 0, y + row / 2f + sp(getContext(), 4), p);

                RectF bg = new RectF(x0, y + dp(getContext(), 9),
                        x0 + bw, y + row - dp(getContext(), 13));
                p.setColor(Ui.C_EDGE);
                cv.drawRoundRect(bg, dp(getContext(), 4), dp(getContext(), 4), p);
                float frac = (float) i.value / (float) max;
                RectF fg = new RectF(x0, bg.top,
                        x0 + Math.max(dp(getContext(), 3), bw * frac), bg.bottom);
                p.setColor(i.color);
                cv.drawRoundRect(fg, dp(getContext(), 4), dp(getContext(), 4), p);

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
                    dp(getContext(), 12) + n * dp(getContext(), 32));
        }
    }

    /** 近 12 个月新增数量柱状图。 */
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
            int base = h - dp(getContext(), 18);
            int top = dp(getContext(), 6);
            int slot = w / 12;
            int bw = Math.max(dp(getContext(), 4), slot - dp(getContext(), 9));
            for (int i = 0; i < 12; i++) {
                float frac = (float) vals[i] / (float) max;
                int bh = (int) ((base - top) * frac);
                float x = i * slot + (slot - bw) / 2f;
                p.setStyle(Paint.Style.FILL);
                p.setColor(i == 11 ? Ui.C_ACCENT : Ui.C_ACCENT_SOFT);
                cv.drawRoundRect(new RectF(x, base - bh, x + bw, base),
                        dp(getContext(), 3), dp(getContext(), 3), p);
                if (i % 2 == 0 || i == 11) {
                    p.setColor(Ui.C_SUB);
                    p.setTextAlign(Paint.Align.CENTER);
                    p.setTextSize(sp(getContext(), 9));
                    String t = labels[i] == null ? "" : labels[i];
                    cv.drawText(t, x + bw / 2f, h - dp(getContext(), 4), p);
                }
            }
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(resolveSize(dp(getContext(), 240), w),
                    dp(getContext(), 120));
        }
    }
}
