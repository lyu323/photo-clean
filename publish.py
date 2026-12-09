# -*- coding: utf-8 -*-
"""创建全新公开仓库、用 Git Data API 推送源码、发 v1.0.0 Release（含 APK）。"""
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
TAG = "v1.0.0"
APK = os.path.join(ROOT, "out", "PhotoClean-v1.0.0.apk")
SRCZIP = os.path.join(ROOT, "out", "PhotoClean-v1.0.0-source.zip")

H = {"Authorization": "Bearer " + TOKEN,
     "Accept": "application/vnd.github+json",
     "User-Agent": "photoclean-publisher"}
API = "https://api.github.com"
BASE = "/repos/%s/%s" % (OWNER, REPO)


def req(method, path, allow=(), **kw):
    url = path if path.startswith("http") else API + path
    r = requests.request(method, url, headers=H, timeout=120, **kw)
    ok = (200, 201, 202, 204) + tuple(allow)
    if r.status_code not in ok:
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


def ensure_main():
    """全新空仓库需要先有一个 commit，Git Data API 的 blobs 才可用。"""
    r = requests.get(API + BASE + "/git/ref/heads/main", headers=H, timeout=60)
    if r.status_code != 200:
        init = requests.put(API + BASE + "/contents/.gitkeep", headers=H,
                            timeout=60, json={
                                "message": "init: create main branch",
                                "content": base64.b64encode(b"\n").decode("ascii"),
                                "branch": "main"})
        if init.status_code not in (200, 201):
            print("初始化失败", init.status_code, init.text[:300])
            sys.exit(1)
        print("空仓库已初始化 main 分支")
        r = requests.get(API + BASE + "/git/ref/heads/main", headers=H, timeout=60)
        if r.status_code != 200:
            print("仍拿不到 main ref", r.status_code, r.text[:300])
            sys.exit(1)
    return r.json()["object"]["sha"]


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

    # 1. 创建新仓库（已存在则复用）
    r = requests.post(API + "/user/repos", headers=H, timeout=60, json={
        "name": REPO,
        "description": "相册清理 PhotoClean — 纯本地、零联网、零上传、不误删的 Android 相册清理工具",
        "homepage": "https://github.com/lyu323/photo-clean",
        "private": False,
        "has_issues": True,
        "has_projects": False,
        "has_wiki": False,
        "auto_init": False,
    })
    if r.status_code == 201:
        print("仓库已创建:", r.json()["html_url"])
    elif r.status_code == 422:
        print("仓库已存在，复用:", OWNER + "/" + REPO)
    else:
        print("建仓失败", r.status_code, r.text[:300])
        sys.exit(1)

    parent = ensure_main()

    # 2. Git Data API 一次性推送完整源码树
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
        "message": "v1.0.0 相册清理 PhotoClean：纯本地、零联网、零上传、系统回收站删除",
        "tree": t["sha"], "parents": [parent],
        "author": {"name": "lyu323", "email": email, "date": now},
        "committer": {"name": "lyu323", "email": email, "date": now}})
    req("PATCH", BASE + "/git/refs/heads/main", json={"sha": c["sha"]})
    print("main 已指向源码提交:", c["sha"][:10])

    # 3. Release
    body = """## 相册清理 PhotoClean v1.0.0

纯本地 Android 相册清理工具：**不申请 INTERNET 权限、不上传任何照片、不读 EXIF 位置、不写磁盘、不后台运行**。

### 不误删链路
默认一张都不勾选 → 逐组复核 → 本地大图预览 → 二次确认 → `MediaStore.createDeleteRequest()` 进系统回收站（30 天可恢复）。Android 11 以下不代删。

### 功能
- 完全相同：size 分桶 + 逐字节 MD5
- 相似图：9x8 dHash + 4 段 LSH 分桶 + 可调阈值，采样解码防 OOM
- 大文件 Top 40 / 30 天前截图 / 待清理清单
- 单批最多 200 张

### 权限
`READ_MEDIA_IMAGES`、`READ_EXTERNAL_STORAGE(maxSdk=32)`。仅此两项。

### 校验
`python3 verify.py --apk out/PhotoClean-v1.0.0.apk` 静态断言 **49/49** 全过；v2/v3 验签通过（minSdk 26 下 apksigner 自动省略 v1，Android 11+ 要求 v2 已满足）。详见仓库内 `SECURITY_AUDIT.md` 与 `PRIVACY.md`。

### 边界
**未做真机验证**。Android 11 以下不提供删除；相似图是视觉近似，必须人工复核；签名 keystore 仅本机保存，不入库。

独立新包名 `net.lyu323.photoclean`，与任何已有 App 不冲突。
"""
    rel = req("POST", BASE + "/releases", json={
        "tag_name": TAG, "name": "相册清理 PhotoClean v1.0.0",
        "body": body, "draft": False, "prerelease": False})
    print("Release:", rel["html_url"])

    # 4. 上传资产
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
