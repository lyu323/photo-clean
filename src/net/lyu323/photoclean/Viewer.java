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
import android.graphics.Typeface;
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
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.VideoView;

import java.io.InputStream;
import java.util.List;

/**
 * 全屏媒体预览：图片双指缩放 / 双击放大 / 拖动 / 左右滑切；视频直接播放。
 * 详情显示本机路径（长按可选中复制）、时长、尺寸。
 * 全部只读本机 Uri，Bitmap 切页即回收，零落盘、零联网、零新增权限/组件。
 */
public final class Viewer {

    public interface Host {
        void onChanged();
        void onClosed();
    }

    private static final int BG = Color.parseColor("#111418");
    private static final int BAR = Color.parseColor("#CC15181D");
    private static final int WHITE = Color.parseColor("#FFFFFF");
    private static final int GREY = Color.parseColor("#AEB4BD");

    private Viewer() {}

    public static void show(final Activity a, final List<Photo> list,
                            final int index, final Host host) {
        if (list == null || list.isEmpty() || index < 0 || index >= list.size()) return;

        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.getWindow().setBackgroundDrawable(new ColorDrawable(BG));

        final FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(BG);

        final ZoomImage z = new ZoomImage(a);
        root.addView(z, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        final VideoView vv = new VideoView(a);
        vv.setBackgroundColor(BG);
        MediaController mc = new MediaController(a);
        mc.setAnchorView(vv);
        vv.setMediaController(mc);
        vv.setVisibility(View.GONE);
        root.addView(vv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));

        final LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(BAR);
        top.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 14));
        final TextView title = text(a, "", 13, WHITE, true);
        title.setSingleLine(true);
        top.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView pos = text(a, "", 12, GREY, false);
        top.addView(pos);
        TextView close = text(a, "  关闭 ", 13, WHITE, true);
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); }
        });
        top.addView(close);
        root.addView(top, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        final LinearLayout bot = new LinearLayout(a);
        bot.setOrientation(LinearLayout.HORIZONTAL);
        bot.setGravity(Gravity.CENTER_VERTICAL);
        bot.setBackgroundColor(BAR);
        bot.setPadding(Ui.dp(a, 6), Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 10));

        final TextView prev = barBtn(a, "上一项");
        final TextView lockBtn = barBtn(a, "保留");
        final TextView selBtn = barBtn(a, "待清理");
        final TextView info = barBtn(a, "详情");
        final TextView next = barBtn(a, "下一项");
        for (TextView t : new TextView[]{prev, lockBtn, selBtn, info, next}) {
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
                final Photo p = list.get(cur[0]);
                title.setText(p.name);
                pos.setText("  " + (cur[0] + 1) + " / " + list.size() + "  ");
                lockBtn.setText(p.locked ? "已保留" : "保留");
                lockBtn.setTextColor(p.locked ? Color.parseColor("#E8C477") : WHITE);
                selBtn.setText(p.selected ? "移出待清理" : "标为待清理");
                selBtn.setTextColor(p.selected ? Color.parseColor("#8FB6FF") : WHITE);

                vv.stopPlayback();
                if (p.isVideo()) {
                    z.setVisibility(View.GONE);
                    vv.setVisibility(View.VISIBLE);
                    vv.setVideoURI(p.uri);
                    vv.setOnPreparedListener(new android.media.MediaPlayer.OnPreparedListener() {
                        public void onPrepared(android.media.MediaPlayer mp) {
                            vv.start();
                        }
                    });
                } else {
                    vv.setVisibility(View.GONE);
                    z.setVisibility(View.VISIBLE);
                    Bitmap bm = decode(a.getContentResolver(), p.uri, 1600);
                    if (hold[0] != null && !hold[0].isRecycled()) {
                        z.setImageBitmap(null);
                        hold[0].recycle();
                    }
                    hold[0] = bm;
                    z.set(bm);
                }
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
                if (p.locked) { Ui.toast(a, "已设为保留，先取消保留"); return; }
                p.selected = !p.selected;
                load[0].run();
                if (host != null) host.onChanged();
            }
        });
        info.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                final Photo p = list.get(cur[0]);
                LinearLayout box = new LinearLayout(a);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setPadding(Ui.dp(a, 20), Ui.dp(a, 12),
                        Ui.dp(a, 20), Ui.dp(a, 4));
                box.addView(line(a, "名称", p.name));
                box.addView(line(a, "类型", p.isVideo() ? "视频" : "图片"));
                box.addView(line(a, "大小", Ui.size(p.size)));
                box.addView(line(a, "时间", Ui.date(p.dateAdded)));
                if (p.isVideo()) box.addView(line(a, "时长", Ui.duration(p.duration)));
                box.addView(line(a, "分辨率", p.width > 0
                        ? p.width + " × " + p.height : "未知"));
                box.addView(line(a, "格式", p.mime.length() > 0 ? p.mime : "未知"));
                box.addView(line(a, "相册", p.bucket.length() > 0 ? p.bucket : "—"));
                TextView pl = Ui.tv(a, "路径", 11, Ui.C_SUB, false);
                pl.setPadding(0, Ui.dp(a, 8), 0, 0);
                box.addView(pl);
                TextView path = Ui.tv(a, p.path(), 12, Ui.C_TEXT, false);
                path.setTextIsSelectable(true);   // 长按系统自带复制，无需剪贴板 API
                path.setPadding(0, Ui.dp(a, 2), 0, 0);
                box.addView(path);
                TextView tip = Ui.tv(a, "长按路径可选中复制。信息只来自本机索引，不读位置信息。",
                        10, Ui.C_SUB, false);
                tip.setPadding(0, Ui.dp(a, 8), 0, 0);
                box.addView(tip);
                new AlertDialog.Builder(a)
                        .setTitle("文件详情")
                        .setView(box)
                        .setPositiveButton("关闭", null)
                        .show();
            }
        });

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
                vv.stopPlayback();
                z.setImageBitmap(null);
                if (hold[0] != null && !hold[0].isRecycled()) hold[0].recycle();
                hold[0] = null;
                if (host != null) host.onClosed();
            }
        });
        d.show();
    }

    private static TextView text(Activity a, String s, int sp, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private static TextView barBtn(Activity a, String s) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(11);
        t.setTextColor(WHITE);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.round(a, Color.parseColor("#33FFFFFF"),
                Color.parseColor("#55FFFFFF"), 7));
        t.setPadding(Ui.dp(a, 4), Ui.dp(a, 9), Ui.dp(a, 4), Ui.dp(a, 9));
        return t;
    }

    private static View line(Activity a, String k, String v) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setPadding(0, Ui.dp(a, 6), 0, 0);
        TextView a1 = Ui.tv(a, k, 12, Ui.C_SUB, false);
        a1.setWidth(Ui.dp(a, 58));
        l.addView(a1);
        TextView a2 = Ui.tv(a, v, 12, Ui.C_TEXT, false);
        a2.setTextIsSelectable(true);
        l.addView(a2, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return l;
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

    /** 支持 Matrix 缩放 / 拖动 / 双击 / 横滑切项的 ImageView。 */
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
        private boolean moved = false;
        private Swipe swipe;
        private ScaleGestureDetector det;
        private long lastTap = 0L;

        public ZoomImage(Activity a) {
            super(a);
            setScaleType(ScaleType.MATRIX);
            setBackgroundColor(BG);
            det = new ScaleGestureDetector(a,
                    new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                        @Override
                        public boolean onScale(ScaleGestureDetector d) {
                            float want = clamp(scale * d.getScaleFactor(), base, base * 6f);
                            float real = want / scale;
                            m.postScale(real, real, d.getFocusX(), d.getFocusY());
                            scale = want;
                            fix();
                            setImageMatrix(m);
                            invalidate();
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
            m.postTranslate((vw - iw * base) / 2f, (vh - ih * base) / 2f);
            setImageMatrix(m);
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            reset();
        }

        private static float clamp(float x, float lo, float hi) {
            return x < lo ? lo : (x > hi ? hi : x);
        }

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
                    moved = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (e.getPointerCount() == 1 && scale > base * 1.02f) {
                        m.postTranslate(e.getX() - last.x, e.getY() - last.y);
                        fix();
                        setImageMatrix(m);
                        invalidate();
                        moved = true;
                    } else if (Math.abs(e.getX() - downX) > 12
                            || Math.abs(e.getY() - downY) > 12) {
                        moved = true;
                    }
                    last.set(e.getX(), e.getY());
                    return true;
                case MotionEvent.ACTION_UP:
                    float dx2 = e.getX() - downX, dy2 = e.getY() - downY;
                    if (!moved && Math.abs(dx2) < 10 && Math.abs(dy2) < 10) {
                        long now = android.os.SystemClock.uptimeMillis();
                        if (now - lastTap < 300) {
                            float want = (scale > base * 1.2f) ? base : base * 2.5f;
                            float real = want / scale;
                            m.postScale(real, real, e.getX(), e.getY());
                            scale = want;
                            fix();
                            setImageMatrix(m);
                            invalidate();
                            lastTap = 0L;
                        } else {
                            lastTap = now;
                        }
                    }
                    if (scale <= base * 1.05f
                            && Math.abs(dx2) > Ui.dp(getContext(), 60)
                            && Math.abs(dx2) > Math.abs(dy2) * 1.4f
                            && swipe != null) {
                        if (dx2 < 0) swipe.next(); else swipe.prev();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    return true;
            }
            return super.onTouchEvent(e);
        }
    }
}
