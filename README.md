# 相册清理 · PhotoClean

一个**只能围绕手机相册/图片清理**的 Android App。纯本地运行，零联网、零上传、零第三方 SDK、零后台服务。

> 本项目是**自主从零实现**的，没有复制任何第三方源码。设计阶段参考了 GitHub 上同类开源项目的公开思路（见文末「参考」），只借鉴算法与权限模型，未引入一行外部代码、未引入任何依赖库。

## 为什么可以放心用

| 约束 | 实现方式 |
| --- | --- |
| 不联网 | Manifest **不声明 `INTERNET`**；源码无任何网络 API、无 WebView、无 HTTP 客户端 |
| 不上传 | 没有写外部存储、没有 `ContentResolver.insert/update`、没有文件上传路径 |
| 不泄露隐私 | 不读 EXIF/GPS、不读剪贴板、不读通讯录/设备 ID、不收集崩溃或统计 |
| 不留痕 | 不开 `allowBackup`，不写任何文件到磁盘，图片元数据只在内存里，退出即清空 |
| 不能误删 | 默认**一张都不勾选** → 逐组复核 → 本地大图预览 → 二次确认 → **系统回收站** |
| 不永久删 | 只调 `MediaStore.createDeleteRequest()`，30 天内可在系统相册恢复 |
| 不自动跑 | 无 Service、无广播、无 WorkManager、无闹钟、无开机自启 |

权限只有两个，且都是「读图片」：

- `READ_MEDIA_IMAGES`（Android 13+）
- `READ_EXTERNAL_STORAGE`（`maxSdkVersion=32`，仅旧系统）

## 功能

1. **索引扫描**：只读 MediaStore 元数据（名字、大小、时间、宽高、目录），不解码原图、不读 EXIF。
2. **完全相同**：先按文件大小分桶，只有同大小才逐字节 MD5 校验，内容一致才成组。避免 O(n²) 全量比对。
3. **相似图**：9×8 灰度 dHash（64 位）+ 4 段 16bit LSH 分桶索引 + 汉明距离阈值（0–12 可调）。解码走 `inSampleSize` 采样，固定 2–4 线程池，避免 OOM。
4. **大文件**：体积 Top 40，优先释放空间。
5. **老截图**：30 天前、目录名含 screenshot/截屏 的图片，仅按元数据筛选。
6. **待清理清单**：所有候选集中复核，可逐张取消勾选；点文字可本地采样放大预览。
7. **删除**：每批最多 200 张；本 App 二次确认 + 系统再次确认 + 进系统回收站。

## 高效在哪

- 扫描阶段零解码，几千张图只是一次 Cursor 遍历。
- 精确重复：`size` 分桶后只对同桶读字节，异大小直接跳过。
- 相似图：4 段 LSH 把候选对从 O(n²) 降到近似 O(n)；超大桶（纯色图）直接跳过。
- 列表默认每组只渲染 6 条，可展开；预览图按目标尺寸采样解码，不加载原尺寸位图。

## 构建（纯本地，无 Gradle、无网络下载）

```bash
cd photoclean
./build.sh
# 产物：out/PhotoClean-v1.0.0.apk
```

构建链：`aapt2` → `javac` → `d8` → `zipalign` → `apksigner`（v2/v3 验签通过；minSdk 26 下 apksigner 自动省略 v1，Android 11+ 要求 v2 已满足）。
签名 keystore 只留在本机，**不入库、不上传 Release**。

校验：

```bash
python3 verify.py --apk out/PhotoClean-v1.0.0.apk
```

## 边界（如实说明）

- **Android 11 (API 30) 以下不提供删除**：系统没有 `createDeleteRequest`，本 App 会提示到系统相册手动处理，绝不自己 `delete()` 别人的媒体文件。
- 只处理 `MediaStore.Images` 收录的图片；不处理视频、不处理应用私有目录、不做「所有文件访问」。
- 相似图是感知哈希的**视觉近似**，不是语义判断；阈值调太松可能把不同照片归到一组，所以永远要人工复核。
- 不内置任何 AI 模型、不下载任何二进制、不申请「所有文件访问」权限。
- **未在真机验证**：编译、签名、静态断言全部通过，但请自行在设备上先只勾选 1 张试一次回收站流程。

## 参考（只借鉴思路，未复制源码）

- Fossify Gallery — 不申请 INTERNET 权限的本地图库隐私模型 https://www.fossify.org/apps/gallery/
- ShadowSleuth / 双影密探 — dHash + 分桶索引 + 并发控制的重复图思路
- CleanSweep / PickPic — 「待删除复核队列 + 不立即删除」的交互模型
- Android `MediaStore.createDeleteRequest()` — 系统回收站式删除（Android 11+）
- Czkawka / imagededup — 感知哈希去重的通用算法背景

## 许可证

MIT。见 `LICENSE`。
