# -*- coding: utf-8 -*-
"""在 lyu323/photo-clean 上发布 v1.2.0（源码 + APK + 源码包）。"""
import base64
import os
import sys
import time
import zipfile

import requests

ROOT = os.path.dirname(os.path.abspath(__file__))
TOKEN = open("/data/workspace/.gh_tok").read().strip()
OWNER = "lyu323"
REPO = "photo-clean"
TAG = "v1.2.0"
APK = os.path.join(ROOT, "out", "PhotoClean-v1.2.0.apk")
SRCZIP = os.path.join(ROOT, "out", "PhotoClean-v1.2.0-source.zip")

H = {"Authorization": "Bearer " + TOKEN,
     "Accept": "application/vnd.github+json",
     "User-Agent": "photoclean-publisher"}
API = "https://api.github.com"
BASE = "/repos/%s/%s" % (OWNER, REPO)


def req(method, path, **kw):
    url = path if path.startswith("http") else API + path
    r = requests.request(method, url, headers=H, timeout=120, **kw)
    if r.status_code not in (200, 201, 202, 204):
        print("HTTP FAIL", method, url, r.status_code, r.text[:400])
        sys.exit(1)
    return r.json() if r.content else {}


SKIP_DIRS = {"out", ".git", "classes", "dexout", "gen", "__pycache__"}
SKIP_FILES = {".gh_tok", ".gh_token", "res.zip", "base.apk", "work.apk",
              "aligned.apk", "clean.apk", "clean_aligned.apk",
              "sign_input.apk", "sign_A.log", "sign_B.log", "sign_C.log",
              "v2shm.log", "v2try.log"}
SKIP_EXT = {".apk", ".jks", ".keystore", ".idsig", ".pyc", ".zip", ".log"}


def collect():
    files = {}
    for dp, dn, fn in os.walk(ROOT):
        dn[:] = [d for d in dn if d not in SKIP_DIRS]
        for f in fn:
            if f in SKIP_FILES or any(f.endswith(e) for e in SKIP_EXT):
                continue
            p = os.path.join(dp, f)
            rel = os.path.relpath(p, ROOT).replace(os.sep, "/")
            try:
                files[rel] = open(p, "rb").read()
            except Exception as e:
                print("skip", rel, e)
    return files


def main():
    if not os.path.isfile(APK):
        print("缺少 APK:", APK)
        sys.exit(1)

    files = collect()
    print("待推送源码文件:", len(files))

    with zipfile.ZipFile(SRCZIP, "w", zipfile.ZIP_DEFLATED) as z:
        for rel, data in sorted(files.items()):
            z.writestr("photoclean/" + rel, data)
    print("源码包:", SRCZIP, os.path.getsize(SRCZIP), "字节")

    r = requests.get(API + BASE, headers=H, timeout=60)
    if r.status_code != 200:
        print("仓库不存在", r.status_code)
        sys.exit(1)
    print("复用仓库:", r.json()["html_url"])

    ref = req("GET", BASE + "/git/ref/heads/main")
    parent = ref["object"]["sha"]

    tree = []
    for path, data in sorted(files.items()):
        blob = req("POST", BASE + "/git/blobs", json={
            "content": base64.b64encode(data).decode("ascii"),
            "encoding": "base64"})
        tree.append({"path": path, "mode": "100644",
                     "type": "blob", "sha": blob["sha"]})
    t = req("POST", BASE + "/git/trees", json={"tree": tree})
    uid = req("GET", "/user")["id"]
    email = "%d+lyu323@users.noreply.github.com" % uid
    now = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())
    c = req("POST", BASE + "/git/commits", json={
        "message": "v1.2.0 像相册一样：时间线照片墙 + 全屏缩放预览 + 左右滑切图 + 空组修复",
        "tree": t["sha"], "parents": [parent],
        "author": {"name": "lyu323", "email": email, "date": now},
        "committer": {"name": "lyu323", "email": email, "date": now}})
    req("PATCH", BASE + "/git/refs/heads/main", json={"sha": c["sha"]})
    print("main 已更新:", c["sha"][:10])

    body = """## 相册清理 PhotoClean v1.2.0 · 像相册一样

**同证书，直接覆盖 v1.0.0 / v1.1.0，不用卸载。** 隐私红线一条没动：不申请 INTERNET、不上传、不落盘、不读 EXIF、只进系统回收站。

### 你要的「像相册一样」
- **首页改成相册时间线**：按添加时间的自然日分组（今天 / 昨天 / M月D日 周X），4 列满屏照片墙，像系统相册那样往下翻
- 默认渲染最近 8 天，点「↓ 加载更早」按 8 天追加，11304 张也不会卡
- **点缩略图 = 全屏大图预览**：双指缩放、双击放大、放大后拖动、未放大时左右滑切上一张/下一张、顶部显示文件名与 n/total
- 预览底部直接 **★ 锁定保留 / ☐ 标为待清理 / ⓘ 详情 / ‹ › 翻页**，放大确认后再决定
- 详情只显示本机 MediaStore 元数据（大小 / 时间 / 目录 / 分辨率 / 状态），不读 EXIF、GPS

### 顺手修的
- 图122 里「当前筛选下没有图片」重复空卡片 → 筛选下空组整卡跳过，只给一条汇总提示
- 顶部「共11304张·20.15GB｜已勾选5张」挤折行 → 拆成两行
- 缩略图右上角加 ✓ 快速勾选区，**点图不再是勾选而是放大预览**；长按仍是 ★ 锁定
- 8 个 Tab 索引全部显式命名映射，不会再现「插一页忘移索引」白屏

### 清理功能全保留
完全相同 / 相似图（可取消、可选范围）/ 大文件 / 老截图 / 统计图表 / 待清理，一个没删。
默认零勾选、★ 锁定跳过批量与删除、单批 200 张、二次确认 + 系统回收站。

### 权限
`READ_MEDIA_IMAGES`、`READ_EXTERNAL_STORAGE(maxSdk=32)`。仅此两项，**相册与预览零新增权限、零新增 Activity 组件**（预览是 Dialog）。

### 校验
`python3 verify.py --apk out/PhotoClean-v1.2.0.apk` 静态断言全过；v2/v3 验签通过。详见 `SECURITY_AUDIT.md` 与 `PRIVACY.md`。

### 边界
**未做真机验证**。大图切页时回收旧 Bitmap 防 OOM；缩略图、锁定、筛选状态只在内存，退出即清空；Android 11 以下不代删；相似图是视觉近似，必须人工复核；签名 keystore 仅本机保存，不入库。
"""
    rel = req("POST", BASE + "/releases", json={
        "tag_name": TAG, "name": "相册清理 PhotoClean v1.2.0 · 像相册一样",
        "body": body, "draft": False, "prerelease": False})
    print("Release:", rel["html_url"])

    upload = rel["upload_url"].split("{")[0]
    for path, ctype in [(APK, "application/vnd.android.package-archive"),
                        (SRCZIP, "application/zip")]:
        if not os.path.isfile(path):
            continue
        name = os.path.basename(path)
        hh = dict(H)
        hh["Content-Type"] = ctype
        with open(path, "rb") as f:
            rr = requests.post(upload + "?name=" + name, headers=hh,
                               data=f, timeout=600)
        if rr.status_code not in (200, 201):
            print("资产上传失败", name, rr.status_code, rr.text[:300])
            sys.exit(1)
        print("已上传:", name, rr.json()["size"], "字节")

    print("\nDONE")
    print("仓库   https://github.com/%s/%s" % (OWNER, REPO))
    print("Release " + rel["html_url"])
    print("APK直链 https://github.com/%s/%s/releases/download/%s/%s"
          % (OWNER, REPO, TAG, os.path.basename(APK)))


if __name__ == "__main__":
    main()
