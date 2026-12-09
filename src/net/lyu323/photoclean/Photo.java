package net.lyu323.photoclean;

import android.net.Uri;

/** 相册中一张图片的元数据。不含任何图片像素内容，退出即销毁。 */
public final class Photo {
    public final long id;
    public final Uri uri;
    public final String name;
    public final long size;
    public final long dateAdded;
    public final long dateModified;
    public final int width;
    public final int height;
    public final String bucket;

    public long dhash;         // 0 = 未计算 / 解码失败
    public boolean dhashDone;
    public String md5;         // null = 未计算
    public boolean selected;   // 待清理勾选，默认 false
    public boolean locked;     // ★ 保留锁定：批量操作与删除都跳过，仅本次会话内存态

    public Photo(long id, Uri uri, String name, long size, long dateAdded,
                 long dateModified, int width, int height, String bucket) {
        this.id = id;
        this.uri = uri;
        this.name = name;
        this.size = size;
        this.dateAdded = dateAdded;
        this.dateModified = dateModified;
        this.width = width;
        this.height = height;
        this.bucket = bucket;
    }
}
