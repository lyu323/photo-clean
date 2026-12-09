package net.lyu323.photoclean;

import android.net.Uri;

/**
 * 一个媒体项（图片或视频）的本机索引元数据。
 * 不含任何像素/帧内容，勾选与保留标记只在内存，退出即销毁。
 */
public final class Photo {
    public static final int KIND_IMAGE = 0;
    public static final int KIND_VIDEO = 1;

    public final long id;
    public final Uri uri;
    public final String name;
    public final long size;
    public final long dateAdded;
    public final long dateModified;
    public final int width;
    public final int height;
    public final String bucket;
    public final int kind;
    public final long duration;      // 毫秒，仅视频
    public final String relPath;     // MediaStore RELATIVE_PATH，如 DCIM/Camera/
    public final String dataPath;    // _data 绝对路径；部分系统为 null
    public final String mime;

    public long dhash;
    public boolean dhashDone;
    public String md5;
    public boolean selected;   // 待清理，默认 false
    public boolean locked;     // 保留：批量操作与删除都跳过，仅本次会话内存态

    public Photo(long id, Uri uri, String name, long size, long dateAdded,
                 long dateModified, int width, int height, String bucket) {
        this(id, uri, name, size, dateAdded, dateModified, width, height, bucket,
                KIND_IMAGE, 0L, "", null, "");
    }

    public Photo(long id, Uri uri, String name, long size, long dateAdded,
                 long dateModified, int width, int height, String bucket,
                 int kind, long duration, String relPath, String dataPath,
                 String mime) {
        this.id = id;
        this.uri = uri;
        this.name = name;
        this.size = size;
        this.dateAdded = dateAdded;
        this.dateModified = dateModified;
        this.width = width;
        this.height = height;
        this.bucket = bucket;
        this.kind = kind;
        this.duration = duration;
        this.relPath = relPath == null ? "" : relPath;
        this.dataPath = dataPath;
        this.mime = mime == null ? "" : mime;
    }

    public boolean isVideo() {
        return kind == KIND_VIDEO;
    }

    /** 展示用路径：优先绝对路径，回退相对路径 + 文件名（长按可选中复制）。 */
    public String path() {
        if (dataPath != null && dataPath.length() > 0) return dataPath;
        if (relPath.length() > 0) return relPath + name;
        return (bucket.length() > 0 ? bucket + "/" : "") + name;
    }

    /** 一级路径，用于按目录/路径分组浏览。 */
    public String topPath() {
        String p = path();
        int i = p.indexOf('/');
        if (i > 0) {
            String first = p.substring(0, i);
            if (first.startsWith("storage") || first.equals("")) {
                String[] seg = p.split("/");
                for (int k = 0; k < seg.length; k++) {
                    if (seg[k].equals("0") || seg[k].equals("emulated")) continue;
                    if (seg[k].length() > 0 && !seg[k].startsWith("storage")) {
                        if (k + 1 < seg.length) return seg[k] + "/" + seg[k + 1];
                        return seg[k];
                    }
                }
            }
            return first;
        }
        return bucket.length() > 0 ? bucket : "其他";
    }
}
