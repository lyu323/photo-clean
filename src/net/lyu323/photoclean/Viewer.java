package net.lyu323.photoclean;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.PointF;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.util.List;

/**
 * 像系统相册一样的全屏大图预览。
 * 双指缩放 / 双击放大 / 放大后拖动 / 未放大时左右滑切图 / ★锁定 / 勾选待清理 / 详情。
 * 全部只读本机 Uri，Bitmap 用完即回收，零落盘、零联网、零新权限。
 */
public final class Viewer {

    public interface Host {
        void onChanged();   // 预览内改了勾选/锁定，轻量刷新计数
        void onClosed();    // 预览关闭，重绘背后的网格
    }

    private Viewer() {}

    public static void show(final Activity a, final List<Photo> list,
                            final int index, final Host host) {
        if (list == null || list.isEmpty() || index < 0 || index >= list.size()) return;

        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.parseColor("#050A14")));

        final FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(Color.parseColor("#050A14"));

        final ZoomImage z = new ZoomImage(a);
        root.addView(z, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // 顶部条：文件名 + 计数 + 关闭
        final LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(Color.parseColor("#B30B1220"));
        top.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12));
        final TextView title = Ui.tv(a, "", 12, Ui.C_TEXT, true);
        title.setSingleLine(true);
        top.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView pos = Ui.tv(a, "", 11, Ui.C_SUB, false);
        top.addView(pos);
        TextView close = Ui.tv(a, "  ✕ ", 18, Ui.C_ACCENT, true);
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); }
        });
        top.addView(close);
        root.addView(top, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        // 底部操作条
        final LinearLayout bot = new LinearLayout(a);
        bot.setOrientation(LinearLayout.HORIZONTAL);
        bot.setGravity(Gravity.CENTER_VERTICAL);
        bot.setBackgroundColor(Color.parseColor("#D90B1220"));
        bot.setPadding(Ui.dp(a, 8), Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 10));

        final TextView lockBtn = Ui.tv(a, "", 12, Ui.C_LOCK, true);
        final TextView selBtn = Ui.tv(a, "", 12, Ui.C_ACCENT, true);

        TextView prev = Ui.tv(a, " ‹ 上一张 ", 12, Ui.C_TEXT, true);
        TextView info = Ui.tv(a, " ⓘ 详情 ", 12, Ui.C_TEXT, true);
        TextView next = Ui.tv(a, " 下一张 › ", 12, Ui.C_TEXT, true);
        for (TextView t : new TextView[]{prev, lockBtn, selBtn, info, next}) {
            t.setBackground(Ui.round(a, Ui.C_CARD2, Ui.C_EDGE, 9));
            t.setPadding(Ui.dp(a, 8), Ui.dp(a, 9), Ui.dp(a, 8), Ui.dp(a, 9));
            bot.addView(t, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        root.addView(bot, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        d.setContentView(root);
        d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);

        final int[] cur = {index};
        final Bitmap[] hold = {null};

        final Runnable[] load = new Runnable[1];
        load[0] = new Runnable() {
            public void run() {
                Photo p = list.get(cur[0]);
                title.setText((p.locked ? "★ " : "") + p.name);
                pos.setText(" " + (cur[0] + 1) + " / " + list.size() + " ");
                lockBtn.setText(p.locked ? " ★ 已锁定 " : " ☆ 锁定保留 ");
                selBtn.setText(p.selected ? " ✓ 待清理 " : " ☐ 标为待清理 ");
                Bitmap bm = decode(a.getContentResolver(), p.uri, 1600);
                if (hold[0] != null && !hold[0].isRecycled()) {
                    z.setImageBitmap(null);
                    hold[0].recycle();
                }
                hold[0] = bm;
                z.set(bm);
            }
        };
        load[0].run();

        prev.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (cur[0] > 0) { cur[0]--; load[0].run(); }
            }
        });
        next.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (cur[0] < list.size() - 1) { cur[0]++; load[0].run(); }
            }
        });
        lockBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Photo p = list.get(cur[0]);
                p.locked = !p.locked;
                if (p.locked) p.selected = false;
                load[0].run();
                if (host != null) host.onChanged();
            }
        });
        selBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Photo p = list.get(cur[0]);
                if (p.locked) { Ui.toast(a, "★ 已锁定，先解锁"); return; }
                p.selected = !p.selected;
                load[0].run();
                if (host != null) host.onChanged();
            }
        });
        info.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Photo p = list.get(cur[0]);
                new AlertDialog.Builder(a)
                        .setTitle(p.name)
                        .setMessage("大小 " + Ui.size(p.size)
                                + "\n时间 " + Ui.date(p.dateAdded)
                                + "\n目录 " + p.bucket
                                + "\n分辨率 " + (p.width > 0
                                    ? p.width + " × " + p.height : "未知")
                                + "\n状态 " + (p.locked ? "★ 已锁定保留"
                                    : (p.selected ? "✓ 待清理" : "未勾选"))
                                + "\n\n本页信息只来自本机 MediaStore 索引，不读 EXIF / GPS。")
                        .setPositiveButton("关闭", null)
                        .show();
            }
        });

        // 左右滑切图（仅未放大时）
        z.setSwipe(new ZoomImage.Swipe() {
            public void prev() {
                if (cur[0] > 0) { cur[0]--; load[0].run(); }
            }
            public void next() {
                if (cur[0] < list.size() - 1) { cur[0]++; load[0].run(); }
            }
        });

        d.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            public void onDismiss(android.content.DialogInterface di) {
                z.setImageBitmap(null);
                if (hold[0] != null && !hold[0].isRecycled()) hold[0].recycle();
                hold[0] = null;
                if (host != null) host.onClosed();
            }
        });
        d.show();
    }

    private static Bitmap decode(ContentResolver cr, Uri uri, int target) {
        try {
            BitmapFactory.Options p = new BitmapFactory.Options();
            p.inJustDecodeBounds = true;
            InputStream a = cr.openInputStream(uri);
            if (a == null) return null;
            BitmapFactory.decodeStream(a, null, p);
            a.close();
            int mx = Math.max(p.outWidth, p.outHeight);
            int s = 1;
            while (mx / (s * 2) > target && s < 32) s *= 2;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = s;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            InputStream b = cr.openInputStream(uri);
            if (b == null) return null;
            Bitmap bm = BitmapFactory.decodeStream(b, null, o);
            b.close();
            return bm;
        } catch (Exception e) {
            return null;
        }
    }

    /** 支持 Matrix 缩放 / 拖动 / 双击 / 横滑切图的 ImageView。 */
    public static final class ZoomImage extends ImageView {
        public interface Swipe {
            void prev();
            void next();
        }

        private final Matrix m = new Matrix();
        private final float[] v = new float[9];
        private Bitmap bm;
        private float base = 1f, scale = 1f;
        private final PointF last = new PointF();
        private float downX = 0, downY = 0;
        private boolean dragging = false, moved = false;
        private Swipe swipe;
        private ScaleGestureDetector det;

        public ZoomImage(Activity a) {
            super(a);
            setScaleType(ScaleType.MATRIX);
            setBackgroundColor(Color.parseColor("#050A14"));
            det = new ScaleGestureDetector(a, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(ScaleGestureDetector d) {
                    float f = d.getScaleFactor();
                    float want = clamp(scale * f, base, base * 6f);
                    float real = want / scale;
                    m.postScale(real, real, d.getFocusX(), d.getFocusY());
                    scale = want;
                    fix();
                    apply();
                    return true;
                }
            });
        }

        public void setSwipe(Swipe s) { swipe = s; }

        public void set(Bitmap b) {
            bm = b;
            if (b == null) { setImageBitmap(null); return; }
            setImageBitmap(b);
            reset();
        }

        private void reset() {
            if (bm == null || getWidth() == 0) return;
            float iw = bm.getWidth(), ih = bm.getHeight();
            float vw = getWidth(), vh = getHeight();
            base = Math.min(vw / iw, vh / ih);
            scale = base;
            m.setScale(base, base);
            float dx = (vw - iw * base) / 2f;
            float dy = (vh - ih * base) / 2f;
            m.postTranslate(dx, dy);
            apply();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            reset();
        }

        private void apply() {
            setImageMatrix(m);
            invalidate();
        }

        private static float clamp(float x, float lo, float hi) {
            return x < lo ? lo : (x > hi ? hi : x);
        }

        /** 放大后限制图片不要拖出边界太多。 */
        private void fix() {
            if (bm == null) return;
            m.getValues(v);
            float s = v[Matrix.MSCALE_X];
            float tx = v[Matrix.MTRANS_X], ty = v[Matrix.MTRANS_Y];
            float iw = bm.getWidth() * s, ih = bm.getHeight() * s;
            float vw = getWidth(), vh = getHeight();
            float minX, maxX, minY, maxY;
            if (iw <= vw) { minX = maxX = (vw - iw) / 2f; }
            else { minX = vw - iw; maxX = 0f; }
            if (ih <= vh) { minY = maxY = (vh - ih) / 2f; }
            else { minY = vh - ih; maxY = 0f; }
            float nx = clamp(tx, minX, maxX);
            float ny = clamp(ty, minY, maxY);
            if (nx != tx || ny != ty) m.postTranslate(nx - tx, ny - ty);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            det.onTouchEvent(e);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getX(); downY = e.getY();
                    last.set(e.getX(), e.getY());
                    dragging = true; moved = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (e.getPointerCount() == 1 && scale > base * 1.02f) {
                        float dx = e.getX() - last.x, dy = e.getY() - last.y;
                        m.postTranslate(dx, dy);
                        fix();
                        apply();
                        moved = true;
                    } else if (Math.abs(e.getX() - downX) > 12
                            || Math.abs(e.getY() - downY) > 12) {
                        moved = true;
                    }
                    last.set(e.getX(), e.getY());
                    return true;
                case MotionEvent.ACTION_UP:
                    dragging = false;
                    float dx2 = e.getX() - downX, dy2 = e.getY() - downY;
                    if (!moved && Math.abs(dx2) < 10 && Math.abs(dy2) < 10) {
                        // 双击由外部 GestureDetector 不方便叠加，这里用时间差简易判定
                        long now = android.os.SystemClock.uptimeMillis();
                        if (now - lastTap < 300) {
                            float want = (scale > base * 1.2f) ? base : base * 2.5f;
                            float real = want / scale;
                            m.postScale(real, real, e.getX(), e.getY());
                            scale = want;
                            fix(); apply();
                            lastTap = 0;
                        } else {
                            lastTap = now;
                        }
                    }
                    if (scale <= base * 1.05f && Math.abs(dx2) > Ui.dp(getContext(), 60)
                            && Math.abs(dx2) > Math.abs(dy2) * 1.4f
                            && swipe != null) {
                        if (dx2 < 0) swipe.next(); else swipe.prev();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    return true;
            }
            return super.onTouchEvent(e);
        }

        private long lastTap = 0L;
    }
}
