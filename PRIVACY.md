# 隐私说明

**一句话：这个 App 没有把数据送出去的能力，也没有把数据留下来的能力。**

## 权限

| 权限 | 用途 | 版本 |
| --- | --- | --- |
| `READ_MEDIA_IMAGES` | 读取相册图片索引、缩略图、大图预览、计算哈希 | Android 13+ |
| `READ_EXTERNAL_STORAGE` (`maxSdkVersion=32`) | 同上，仅旧系统 | Android 8–12 |

**没有** `INTERNET`、`ACCESS_NETWORK_STATE`、`WRITE_EXTERNAL_STORAGE`、`MANAGE_EXTERNAL_STORAGE`、`ACCESS_MEDIA_LOCATION`、`CAMERA`、`RECORD_AUDIO`、`READ_CONTACTS`、任何后台/自启权限。

v1.2.0 的「相册时间线 + 全屏放大预览」**没有新增任何权限，也没有新增任何 Activity 组件**（预览是主界面内的 Dialog）。

## 数据流向

```
MediaStore（本机）
   → 进程内存（元数据 + 64 位哈希 + 缩略图/大图 Bitmap + 勾选/锁定/筛选状态）
   → 界面显示 / Canvas 绘制 / Matrix 缩放
   → [用户主动确认] 系统回收站 Intent
```

- 不产生网络请求：源码中无 `java.net.*`、`HttpURLConnection`、OkHttp/Retrofit、WebView、Firebase/Analytics。
- 不写磁盘：无 `SharedPreferences`、无 `openFileOutput`、无数据库、无日志文件、无缓存文件、无缩略图落盘。
- 缩略图：走系统 `ContentResolver.loadThumbnail()`（低版本为 `openInputStream` 采样解码），只进 `LruCache` **内存**。
- 大图预览：`openInputStream` + `inSampleSize` 采样，切到上一张/下一张时回收旧 `Bitmap`；不生成任何预览缓存文件。
- 相册时间线：只按 `dateAdded` 用本机 `Calendar` 分自然日，**不读 EXIF 拍摄时间、不读 GPS、不联网对时**。
- 详情弹窗：只显示名字 / 大小 / 时间 / 目录 / 分辨率 / 状态，全部来自 MediaStore 索引。
- 不读敏感信息：不读 EXIF/GPS、不读剪贴板、不读通讯录、不读设备标识符、不读账号。
- 不跨进程共享：`allowBackup=false`，`exported` 只用于启动 Activity，无 ContentProvider、无 Service。
- 统计图：只聚合内存里的「目录名 / 文件大小 / 添加时间」。
- 退出即清空：所有图片信息、缩略图、大图、勾选、★ 锁定、搜索词、筛选条件都只在内存对象里。
- 删除不是本 App 执行的：本 App 只构造一个「移入回收站」的系统请求，由系统弹窗、系统执行、系统提供 30 天恢复。

## 我能删掉什么

只有你**主动勾选**、且经过两次确认的照片，而且进的是系统回收站。★ 锁定的照片在批量操作和删除前都会被跳过。本 App 从不永久删除、从不后台删除、从不自动清理。

## 第三方

零第三方库、零 SDK、零广告、零统计、零崩溃上报。构建产物里只有 Android 框架类与本项目自己的类，无 `.so`、无 jar。
