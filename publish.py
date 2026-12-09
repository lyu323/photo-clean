# -*- coding: utf-8 -*-
"""在 lyu323/photo-clean 上发布 v1.3.0（源码 + APK + 源码包）。"""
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
TAG = "v1.3.0"
APK = os.path.join(ROOT, "out", "PhotoClean-v1.3.0.apk")
SRCZIP = os.path.join(ROOT, "out", "PhotoClean-v1.3.0-source.zip")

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
        "message": "v1.3.0 浅色系统风重做：批量标记、视频清理、路径浏览、存储页",
        "tree": t["sha"], "parents": [parent],
        "author": {"name": "lyu323", "email": email, "date": now},
        "committer": {"name": "lyu323", "email": email, "date": now}})
    req("PATCH", BASE + "/git/refs/heads/main", json={"sha": c["sha"]})
    print("main 已更新:", c["sha"][:10])

    body = """## 相册清理 PhotoClean v1.3.0

**同证书，直接覆盖 v1.0.0 / v1.1.0 / v1.2.0，不用卸载。** 仍然零联网、零上传、零落盘、不读位置信息、只进系统回收站。

### 一、UI 重做：去掉仪表盘 / AI 味
- 深色渐变卡片、彩色 chip、环形仪表盘、各种符号（星/闪电/几何图标）**全部删掉**
- 换成白底、浅灰背景、细分割线、单一强调蓝、系统圆角控件；9 个**纯文字**横滑 Tab
- 标题下的营销式口号移到「关于」页，首屏只留「项数 / 占用 / 已选 / 保留」两行系统式统计
- 缩略图按屏幕实算列宽铺满整列，修掉上一版缩略图右边那块空色块
- 统计页改成系统存储管理那种**分段占比条**，不再是环形图

### 二、不用一组一组点了
- 底部新增「**批量标记**」：一键智能标记（重复组/相似组的非最佳项 + 30 天前截图 + 30 天前大视频）
- 按**时间 / 最小体积 / 类型 / 路径**组合规则批量加入或移出待清理，作用范围是当前筛选结果
- 相册页每天头部「选整天」、路径页每组「选整组」、待清理页「全选当前 / 反选 / 清空全部」
- 所有批量操作都跳过「保留」项；**只改清单，绝不直接删除**
- 大文件和大视频不自动标记，避免误伤珍贵原件

### 三、视频清理
- 扫描 `MediaStore.Video`，视频缩略图、时长、分辨率、大小、路径全部纳入
- 「视频」页：重复视频（逐字节校验）、体积最大 20 个、30 天前视频
- 全屏预览对视频直接播放，对图片仍是双指缩放 / 双击放大 / 左右滑切
- 类型分段「全部 / 图片 / 视频」；重复校验、批量规则、回收站删除都支持视频
- 相似分析明确只对图片做 dHash，不会把视频当图片解码

### 四、路径
- 读取 `RELATIVE_PATH` 与 `DATA`，详情显示本机完整路径，**长按可选中复制**（未调用剪贴板 API）
- 新增「路径」页：按一级路径分组，显示每组文件数/占用，可「选整组」，路径文字可直接复制
- 搜索框同时匹配文件名和路径；筛选 chip 可分别按相册目录、路径过滤
- 排序新增「路径」「时长（视频）」

### 五、其他
- 「存储」页：图片/视频分段条、按路径占用 Top 6、近 12 个月新增
- 「关于」页：权限、隐私承诺、使用边界

### 权限变化（如实说明）
新增 `READ_MEDIA_VIDEO`（Android 13+）——清理视频必须能读到视频。目前共 3 项，全是读媒体：
`READ_MEDIA_IMAGES`、`READ_MEDIA_VIDEO`、`READ_EXTERNAL_STORAGE(maxSdk=32)`。
**仍然没有 INTERNET，也没有任何写/定位/后台权限；预览仍是 Dialog，未新增 Activity 组件。**

### 校验
`python3 verify.py --apk out/PhotoClean-v1.3.0.apk` 静态断言全过；v2/v3 验签通过。详见 `SECURITY_AUDIT.md` 与 `PRIVACY.md`。

### 边界
**未做真机验证**。部分系统只提供相对路径；Android 11 以下不代删；单批上限 200 项；相册页默认 8 天、单组上限 48 项；标记/筛选/缩略图退出即清空；相似图是视觉近似，必须放大复核；签名 keystore 仅本机保存，不入库。
"""
    rel = req("POST", BASE + "/releases", json={
        "tag_name": TAG, "name": "相册清理 PhotoClean v1.3.0 · 批量与视频",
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
