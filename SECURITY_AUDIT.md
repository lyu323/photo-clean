# 代码安全审计报告 · 相册清理 PhotoClean v1.0.0

本报告由 `verify.py` 自动生成，逐项断言均可复跑。

## 结论

**静态断言 49/49 全过。** 本项目为从零编写的纯 Java Android App，
零第三方依赖、零网络权限、零数据外发、零本地持久化、零动态加载。

## 权限清单（Manifest + APK 实际）

- `READ_MEDIA_IMAGES`（Android 13+）
- `READ_EXTERNAL_STORAGE`（`maxSdkVersion=32`）
- 无 `INTERNET` / `ACCESS_NETWORK_STATE` / 写存储 / 所有文件访问 / 位置 / 相机 / 录音 / 通讯录 / 自启 / 前台服务

## 源码静态扫描（6 个 .java，1256 行）

以下模式在源码中**全部 0 命中**：

- java.net 包
- HttpURLConnection
- OkHttp / Retrofit
- WebView
- 动态加载
- 执行外部命令
- Firebase / Analytics
- 硬编码 URL
- 外部写文件
- 本地持久化
- 剪贴板 / 电话 / 位置
- 反射调用
- 直接 delete 媒体
- 日志外发

## 删除链路（不误删的核心）

1. `Photo.selected` 默认 `false`，扫描后一张都不勾选。
2. 用户逐组手动勾选，或显式点「保留最佳·标其余」。
3. 点行文字可本地采样放大预览，确认是哪一张。
4. 「待清理」页集中复核，可逐张取消。
5. 单批上限 200 张，防手滑全选。
6. 本 App 弹二次确认 → `MediaStore.createDeleteRequest()` → 系统再弹一次 → 进系统回收站（30 天可恢复）。
7. Android 11 以下直接拒绝代删，引导到系统相册。

## 数据与隐私

- 图片元数据、哈希、勾选状态只在进程内存，退出即清空。
- `allowBackup=false`，不写文件、不建数据库、不写日志、不读 EXIF/GPS、不读剪贴板、不读设备标识。
- 无 Service / Receiver / Provider / 开机自启 / 后台任务。
- 删除由系统执行，本 App 不调用 `ContentResolver.delete()` 删除他人媒体。

## 供应链

- 未复制任何第三方源码；只借鉴公开的 dHash 分桶与「待删除复核」设计思路。
- 构建产物只有 Android 框架类与本项目类，无 `.so`、无 jar、无 Gradle 插件。
- 签名 keystore 仅存本机，已列入 `.gitignore`，不入库、不上传 Release。

## 如实边界

- 未在真机验证；编译、签名、静态断言全部通过，但请先在设备上只勾选 1 张试一次回收站流程。
- 相似图是感知哈希的视觉近似，阈值调松可能误分组，因此强制人工复核。
- Android 14+ 若用户只授予「部分照片」，扫描范围会变小；请在系统弹窗选「允许全部」。

## 复跑

```bash
python3 verify.py --apk out/PhotoClean-v1.0.0.apk
```
