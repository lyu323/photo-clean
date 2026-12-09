package net.lyu323.photoclean;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.Size;
import android.widget.ImageView;

import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 本机缩略图加载：只走 ContentResolver 读本机 Uri，结果只进内存 LruCache。
 * 不写磁盘、不联网、不缓存到文件、退出即清空。
 */
public final class Thumbs {
    private final ContentResolver cr;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService es = Executors.newFixedThreadPool(3);
    private final LruCache<Long, Bitmap> cache;
    private volatile boolean dead = false;

    public Thumbs(ContentResolver cr) {
        this.cr = cr;
        int kb = (int) (Runtime.getRuntime().maxMemory() / 1024L / 8L);
        cache = new LruCache<Long, Bitmap>(Math.max(2048, kb)) {
            @Override
            protected int sizeOf(Long k, Bitmap v) {
                return v.getByteCount() / 1024;
            }
        };
    }

    /** 绑定一个 ImageView；用 tag 防止异步回来贴错格子。 */
    public void attach(final Photo p, final ImageView iv, final int px) {
        final Long tag = Long.valueOf(p.id);
        iv.setTag(tag);
        Bitmap hit = cache.get(tag);
        if (hit != null) {
            iv.setImageBitmap(hit);
            return;
        }
        iv.setImageDrawable(new ColorDrawable(Color.parseColor("#1B2A42")));
        es.execute(new Runnable() {
            public void run() {
                if (dead) return;
                final Bitmap bm = decode(p.uri, px);
                if (bm == null || dead) return;
                cache.put(tag, bm);
                ui.post(new Runnable() {
                    public void run() {
                        if (dead) return;
                        Object t = iv.getTag();
                        if (t != null && t.equals(tag)) iv.setImageBitmap(bm);
                    }
                });
            }
        });
    }

    private Bitmap decode(Uri uri, int px) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                return cr.loadThumbnail(uri, new Size(px, px), null);
            }
            BitmapFactory.Options pr = new BitmapFactory.Options();
            pr.inJustDecodeBounds = true;
            InputStream a = cr.openInputStream(uri);
            if (a == null) return null;
            BitmapFactory.decodeStream(a, null, pr);
            a.close();
            int mx = Math.max(pr.outWidth, pr.outHeight);
            int s = 1;
            while (mx / (s * 2) > px && s < 32) s *= 2;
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

    public void clear() {
        cache.evictAll();
    }

    public void close() {
        dead = true;
        es.shutdownNow();
        cache.evictAll();
    }
}
