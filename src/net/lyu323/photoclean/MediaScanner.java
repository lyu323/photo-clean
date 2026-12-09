package net.lyu323.photoclean;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.List;

/**
 * 只读 MediaStore 索引：图片 + 视频两个 collection。
 * 不解析 EXIF、不读位置信息、不打开原图/原视频内容。
 * 部分授权或 OEM 差异导致单个 collection 查询失败时自动跳过，不影响另一类。
 */
public final class MediaScanner {

    public interface Progress {
        void onProgress(int done, int total);
    }

    private MediaScanner() {}

    private static final String[] PROJ = {
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.MIME_TYPE,
            "width",
            "height",
            "duration",
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME
    };

    public static List<Photo> scan(Context ctx, Progress cb) {
        List<Photo> out = new ArrayList<Photo>();
        int[] done = {0};
        int total = 0;
        try { total += count(ctx, MediaStore.Images.Media.EXTERNAL_CONTENT_URI); }
        catch (Exception ignored) {}
        try { total += count(ctx, MediaStore.Video.Media.EXTERNAL_CONTENT_URI); }
        catch (Exception ignored) {}

        read(ctx, MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                Photo.KIND_IMAGE, out, cb, done, total);
        read(ctx, MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                Photo.KIND_VIDEO, out, cb, done, total);
        if (cb != null) cb.onProgress(done[0], Math.max(done[0], total));
        return out;
    }

    private static int count(Context ctx, Uri base) {
        Cursor c = ctx.getContentResolver().query(base,
                new String[]{MediaStore.MediaColumns._ID}, null, null, null);
        if (c == null) return 0;
        int n = c.getCount();
        c.close();
        return n;
    }

    private static void read(Context ctx, Uri base, int kind, List<Photo> out,
                             Progress cb, int[] done, int total) {
        ContentResolver cr = ctx.getContentResolver();
        Cursor c = null;
        try {
            c = cr.query(base, PROJ, null, null,
                    MediaStore.MediaColumns.DATE_ADDED + " DESC");
        } catch (Exception e) {
            return;
        }
        if (c == null) return;
        try {
            int iId = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID);
            int iName = col(c, MediaStore.MediaColumns.DISPLAY_NAME);
            int iSize = col(c, MediaStore.MediaColumns.SIZE);
            int iAdd = col(c, MediaStore.MediaColumns.DATE_ADDED);
            int iMod = col(c, MediaStore.MediaColumns.DATE_MODIFIED);
            int iRel = col(c, MediaStore.MediaColumns.RELATIVE_PATH);
            int iData = col(c, MediaStore.MediaColumns.DATA);
            int iMime = col(c, MediaStore.MediaColumns.MIME_TYPE);
            int iW = col(c, "width");
            int iH = col(c, "height");
            int iDur = col(c, "duration");
            int iBk = col(c, MediaStore.MediaColumns.BUCKET_DISPLAY_NAME);

            while (c.moveToNext()) {
                long id;
                try { id = c.getLong(iId); } catch (Exception e) { continue; }
                Uri uri = Uri.withAppendedPath(base, String.valueOf(id));
                String name = str(c, iName);
                if (name == null) name = (kind == Photo.KIND_VIDEO ? "VID_" : "IMG_") + id;
                long size = lng(c, iSize);
                long add = lng(c, iAdd);
                long mod = lng(c, iMod);
                int w = integer(c, iW);
                int h = integer(c, iH);
                long dur = kind == Photo.KIND_VIDEO ? lng(c, iDur) : 0L;
                String rel = str(c, iRel);
                String data = str(c, iData);
                String mime = str(c, iMime);
                String bk = str(c, iBk);
                if (bk == null) bk = "";
                long uid = id + (kind == Photo.KIND_VIDEO ? 1_000_000_000L : 0L);
                out.add(new Photo(uid, uri, name, size, add, mod, w, h, bk,
                        kind, dur, rel == null ? "" : rel, data,
                        mime == null ? "" : mime));
                done[0]++;
                if (cb != null && done[0] % 200 == 0) cb.onProgress(done[0], total);
            }
        } finally {
            try { c.close(); } catch (Exception ignored) {}
        }
    }

    private static int col(Cursor c, String n) {
        try { return c.getColumnIndex(n); } catch (Exception e) { return -1; }
    }

    private static String str(Cursor c, int i) {
        if (i < 0) return null;
        try { return c.getString(i); } catch (Exception e) { return null; }
    }

    private static long lng(Cursor c, int i) {
        if (i < 0) return 0L;
        try { return c.getLong(i); } catch (Exception e) { return 0L; }
    }

    private static int integer(Cursor c, int i) {
        if (i < 0) return 0;
        try { return c.getInt(i); } catch (Exception e) { return 0; }
    }
}
