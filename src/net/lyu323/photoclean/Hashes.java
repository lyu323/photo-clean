package net.lyu323.photoclean;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import java.io.InputStream;
import java.security.MessageDigest;

/** 全部在本机内存/本机文件描述符上计算，不产生任何网络流量。 */
public final class Hashes {
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private Hashes() {}

    /** 分块读取内容做 MD5，64KB 缓冲，避免大图整块进内存。 */
    public static String md5(ContentResolver cr, Uri uri) {
        MessageDigest md;
        try {
            md = MessageDigest.getInstance("MD5");
        } catch (Exception e) {
            return null;
        }
        InputStream in = null;
        try {
            in = cr.openInputStream(uri);
            if (in == null) return null;
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            byte[] d = md.digest();
            StringBuilder sb = new StringBuilder(32);
            for (byte b : d) {
                sb.append(HEX[(b >> 4) & 15]);
                sb.append(HEX[b & 15]);
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) {
                try { in.close(); } catch (Exception ignored) {}
            }
        }
    }

    /**
     * 9x8 灰度差分哈希（64 位）。
     * 先 justDecodeBounds 取尺寸，再按 inSampleSize 采样解码，最后缩到 9x8，
     * 逐行比较相邻像素亮度。全程不加载原图全尺寸位图，避免 OOM。
     */
    public static long dHash(ContentResolver cr, Uri uri) {
        Bitmap src = null;
        Bitmap small = null;
        try {
            BitmapFactory.Options probe = new BitmapFactory.Options();
            probe.inJustDecodeBounds = true;
            InputStream p = cr.openInputStream(uri);
            if (p == null) return 0L;
            BitmapFactory.decodeStream(p, null, probe);
            p.close();
            if (probe.outWidth <= 0 || probe.outHeight <= 0) return 0L;

            int max = Math.max(probe.outWidth, probe.outHeight);
            int sample = 1;
            while (max / (sample * 2) > 64 && sample < 64) sample *= 2;

            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            InputStream in = cr.openInputStream(uri);
            if (in == null) return 0L;
            src = BitmapFactory.decodeStream(in, null, o);
            in.close();
            if (src == null) return 0L;

            small = Bitmap.createScaledBitmap(src, 9, 8, true);
            int[] px = new int[72];
            small.getPixels(px, 0, 9, 0, 0, 9, 8);
            long h = 0L;
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) {
                    int a = gray(px[y * 9 + x]);
                    int b = gray(px[y * 9 + x + 1]);
                    h = (h << 1) | (a < b ? 1L : 0L);
                }
            }
            return h;
        } catch (Exception e) {
            return 0L;
        } finally {
            if (small != null && small != src) small.recycle();
            if (src != null) src.recycle();
        }
    }

    private static int gray(int c) {
        int r = (c >> 16) & 0xff;
        int g = (c >> 8) & 0xff;
        int b = c & 0xff;
        return (r * 299 + g * 587 + b * 114) / 1000;
    }

    public static int hamming(long a, long b) {
        return Long.bitCount(a ^ b);
    }
}
