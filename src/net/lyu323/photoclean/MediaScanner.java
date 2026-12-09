package net.lyu323.photoclean;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.List;

/** 只读 MediaStore 索引。不解析 EXIF、不读位置信息、不打开原图。 */
public final class MediaScanner {

    public interface Progress {
        void onProgress(int done, int total);
    }

    private MediaScanner() {}

    public static List<Photo> scan(Context ctx, Progress cb) {
        ContentResolver cr = ctx.getContentResolver();
        Uri base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        String[] proj = {
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_ADDED,
                MediaStore.MediaColumns.DATE_MODIFIED,
                "width",
                "height",
                MediaStore.Images.Media.BUCKET_DISPLAY_NAME
        };
        List<Photo> out = new ArrayList<Photo>();
        Cursor c = null;
        try {
            c = cr.query(base, proj, null, null,
                    MediaStore.MediaColumns.DATE_ADDED + " DESC");
            if (c == null) return out;

            int iId = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID);
            int iName = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME);
            int iSize = c.getColumnIndex(MediaStore.MediaColumns.SIZE);
            int iAdd = c.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED);
            int iMod = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED);
            int iW = c.getColumnIndex("width");
            int iH = c.getColumnIndex("height");
            int iBk = c.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME);

            int total = c.getCount();
            int done = 0;
            while (c.moveToNext()) {
                long id = c.getLong(iId);
                Uri uri = Uri.withAppendedPath(base, String.valueOf(id));
                String name = iName >= 0 ? c.getString(iName) : null;
                if (name == null) name = "IMG_" + id;
                long size = iSize >= 0 ? c.getLong(iSize) : 0L;
                long add = iAdd >= 0 ? c.getLong(iAdd) : 0L;
                long mod = iMod >= 0 ? c.getLong(iMod) : 0L;
                int w = iW >= 0 ? c.getInt(iW) : 0;
                int h = iH >= 0 ? c.getInt(iH) : 0;
                String bk = iBk >= 0 ? c.getString(iBk) : null;
                if (bk == null) bk = "";
                out.add(new Photo(id, uri, name, size, add, mod, w, h, bk));
                done++;
                if (cb != null && done % 200 == 0) cb.onProgress(done, total);
            }
            if (cb != null) cb.onProgress(total, total);
        } finally {
            if (c != null) {
                try { c.close(); } catch (Exception ignored) {}
            }
        }
        return out;
    }
}
