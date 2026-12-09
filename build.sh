#!/usr/bin/env bash
# 相册清理 PhotoClean —— 纯本地裸构建，无 Gradle、无第三方依赖、无网络下载。
# 说明：本沙盒的 overlay 文件系统对 apksigner 的 FileChannel 分块读取会返回
# EIO，因此签名阶段把待签 APK 放到 /dev/shm（tmpfs）完成，再把成品拷回 out/。
set -euo pipefail
cd "$(dirname "$0")"

export JH=/data/workspace/toolchain/jdk17
export BT=/data/workspace/toolchain/bt/android-15
export AJ=/data/workspace/toolchain/platform/android-35/android.jar
export LD_LIBRARY_PATH="$BT/lib64:${LD_LIBRARY_PATH:-}"
export JAVA_HOME="$JH"
export PATH="$JH/bin:$PATH"

echo "== 清理 =="
rm -rf classes dexout gen res.zip base.apk clean.apk clean_aligned.apk out/*.apk
mkdir -p classes dexout gen out

echo "== 生成图标 =="
python3 make_icon.py

echo "== aapt2 compile res =="
$BT/aapt2 compile --dir res -o res.zip

echo "== javac =="
$JH/bin/javac -encoding UTF-8 -source 8 -target 8 \
    -bootclasspath "$AJ" -cp "$AJ" -d classes \
    $(find src -name '*.java')
echo "classes: $(find classes -name '*.class' | wc -l)"

echo "== d8 =="
$JH/bin/java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 \
    --lib "$AJ" --min-api 26 --output dexout \
    $(find classes -name '*.class')
ls -lh dexout/classes.dex

echo "== aapt2 link =="
$BT/aapt2 link -o base.apk -I "$AJ" \
    --manifest AndroidManifest.xml \
    --min-sdk-version 26 --target-sdk-version 35 \
    --version-code 2 --version-name 1.1.0 \
    --java gen res.zip

echo "== 重建干净 ZIP（base.apk + classes.dex）=="
python3 - <<'PY'
import zipfile, os
zin = zipfile.ZipFile('base.apk', 'r')
z = zipfile.ZipFile('clean.apk', 'w', zipfile.ZIP_DEFLATED)
for i in zin.infolist():
    if i.filename == 'classes.dex':
        continue
    zi = zipfile.ZipInfo(i.filename, date_time=i.date_time)
    zi.compress_type = i.compress_type      # resources.arsc 保持 stored
    zi.external_attr = i.external_attr
    zi.create_system = i.create_system
    z.writestr(zi, zin.read(i.filename))
z.writestr('classes.dex', open('dexout/classes.dex', 'rb').read(),
           zipfile.ZIP_DEFLATED)
z.close(); zin.close()
print('clean.apk', os.path.getsize('clean.apk'), 'bytes')
PY

echo "== zipalign =="
$BT/zipalign -f 4 clean.apk clean_aligned.apk

echo "== 生成/复用签名（keystore 仅本地，绝不入库）=="
if [ ! -f photoclean.jks ]; then
  $JH/bin/keytool -genkeypair -alias photoclean \
      -keyalg RSA -keysize 2048 -validity 10950 \
      -keystore photoclean.jks \
      -storepass photoclean2026 -keypass photoclean2026 \
      -dname "CN=PhotoClean, OU=LocalOnly, O=lyu323, L=Guigang, ST=Guangxi, C=CN" \
      >/dev/null 2>&1
fi

echo "== apksigner（在 tmpfs 上完成 v2/v3 签名）=="
SHM=/dev/shm/photoclean-sign
mkdir -p "$SHM"
cp clean_aligned.apk "$SHM/in.apk"
rm -f "$SHM/out.apk"
$JH/bin/java -Xmx1024M -jar "$BT/lib/apksigner.jar" sign \
    --ks photoclean.jks --ks-pass pass:photoclean2026 --key-pass pass:photoclean2026 \
    --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
    --out "$SHM/out.apk" "$SHM/in.apk"
cp "$SHM/out.apk" out/PhotoClean-v1.1.0.apk
rm -rf "$SHM"

echo "== verify =="
$BT/apksigner verify --verbose out/PhotoClean-v1.1.0.apk
$BT/aapt2 dump badging out/PhotoClean-v1.1.0.apk | python3 -c "
import sys
for l in sys.stdin:
    if any(k in l for k in ('package:','launchable-activity','uses-permission','sdkVersion','targetSdkVersion','application-label')):
        print(l.rstrip())
"
ls -lh out/PhotoClean-v1.1.0.apk
echo "== 完成 =="
