# -*- coding: utf-8 -*-
"""在 lyu323/photo-clean 上发布 v1.1.0（源码 + APK + 源码包）。"""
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
TAG = "v1.1.0"
APK = os.path.join(ROOT, "out", "PhotoClean-v1.1.0.apk")
SRCZIP = os.path.join(ROOT, "out", "PhotoClean-v1.1.0-source.zip")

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

    # 仓库已存在（v1.0.0 创建），本轮只追加新提交
    r = requests.get(API + BASE, headers=H, timeout=60)
    if r.status_code != 200:
        print("仓库不存在，请先跑 v1.0.0 发布", r.status_code)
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
        "message": "v1.1.0 图形化重做：状态栏安全区、缩略图网格、Canvas 统计、★锁定、目录筛选、可取消相似分析",
        "tree": t["sha"], "parents": [parent],
        "author": {"name": "lyu323", "email": email, "date": now},
        "committer": {"name": "lyu323", "email": email, "date": now}})
    req("PATCH", BASE + "/git/refs/heads/main", json={"sha": c["sha"]})
    print("main 已更新:", c["sha"][:10])

    body = """## 相册清理 PhotoClean v1.1.0 · 图形化重做

**同证书，可直接覆盖 v1.0.0，不用卸载。** 隐私红线一条没动：不申请 INTERNET、不上传、不落盘、不读 EXIF、只进系统回收站。

### 对着截图修的 UI
- 顶部「相册清理」被状态栏时间压住 → 加 `WindowInsets` 安全区，底部按钮也让开手势条
- 6 个 Tab 挤一行 → 改横滑 7 页 + 选中指示条
- 纯文字列表 → **本机缩略图 3 列网格**（`ContentResolver.loadThumbnail` + 内存 LruCache）
- 组标题和列表卡片脱节 → 统一成一张卡片：标题 + 占比条 + 操作 + 缩略图网格

### 新图形化
- 概览卡与统计页的**环形占比图**、**目录占用 Top 6 横条**、**近 12 个月柱状图**，全部纯 Canvas 自绘，零图表库
- 每组可释放空间的渐变占比条；待清理页也是缩略图网格 + 合计条
- 图形化目录筛选、文件名搜索、排序（最新 / 最大 / 名称）

### 防误删加强
- **★ 锁定**：长按缩略图锁定保留，批量「保留最佳」和删除都会跳过；锁定时自动取消勾选
- 相似分析**可随时取消**，并可选范围：最近 1500 张（默认）/ 全部 / >1MB / 仅截图
- 单组网格最多展开 48 张，避免上万张图渲染卡死

### 权限
`READ_MEDIA_IMAGES`、`READ_EXTERNAL_STORAGE(maxSdk=32)`。仅此两项，新增功能零权限。

### 校验
`python3 verify.py --apk out/PhotoClean-v1.1.0.apk` 静态断言全过；v2/v3 验签通过。详见 `SECURITY_AUDIT.md` 与 `PRIVACY.md`。

### 边界
**未做真机验证**。缩略图、锁定、筛选状态只在内存，退出即清空；Android 11 以下不代删；相似图是视觉近似，必须人工复核；签名 keystore 仅本机保存，不入库。
"""
    rel = req("POST", BASE + "/releases", json={
        "tag_name": TAG, "name": "相册清理 PhotoClean v1.1.0 · 图形化",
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
