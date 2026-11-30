#!/bin/bash
# 一炮涨停 APK 构建脚本（不依赖 Gradle）
set -e

export JAVA_HOME=/home/user/build/jdk17
export PATH=$JAVA_HOME/bin:$PATH
SDK=/home/user/build/sdk
BT=$SDK/build-tools/34.0.0
AJAR=$SDK/platforms/android-34/android.jar
APP=/home/user/build/app
OUT=/home/user/build/out

cd $APP
rm -rf build && mkdir -p build/res build/classes build/dex build/gen $OUT

echo "[1/7] aapt2 compile"
find res -type f | while read f; do
  $BT/aapt2 compile -o build/res "$f"
done
echo "      $(ls build/res | wc -l) 个资源已编译"

echo "[2/7] aapt2 link"
$BT/aapt2 link \
  -o build/base.apk \
  -I "$AJAR" \
  --manifest AndroidManifest.xml \
  -A assets \
  --java build/gen \
  --min-sdk-version 21 \
  --target-sdk-version 30 \
  --version-code 1 --version-name 1.0.0 \
  build/res/*.flat

echo "[3/7] javac"
javac -nowarn -source 8 -target 8 -encoding UTF-8 \
  -bootclasspath "$AJAR" -classpath "$AJAR" \
  -d build/classes \
  $(find src -name "*.java")

echo "[4/7] d8"
$BT/d8 --release --min-api 21 --lib "$AJAR" --output build/dex \
  $(find build/classes -name "*.class")

echo "[5/7] 打包 dex"
python3 - <<'PY'
import zipfile, shutil, os
shutil.copy('build/base.apk', 'build/unsigned.apk')
with zipfile.ZipFile('build/unsigned.apk','a',zipfile.ZIP_DEFLATED) as z:
    z.write('build/dex/classes.dex','classes.dex')
print('      dex 已写入')
PY

echo "[6/7] zipalign"
$BT/zipalign -f 4 build/unsigned.apk build/aligned.apk

echo "[7/7] 签名"
if [ ! -f /home/user/build/ypzt.keystore ]; then
  keytool -genkeypair -v -keystore /home/user/build/ypzt.keystore \
    -alias ypzt -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass ypzt2026 -keypass ypzt2026 \
    -dname "CN=YiPaoZhangTing, OU=TV, O=YPZT, L=Hangzhou, ST=Zhejiang, C=CN" >/dev/null 2>&1
  echo "      已生成签名证书"
fi
$BT/apksigner sign --ks /home/user/build/ypzt.keystore \
  --ks-pass pass:ypzt2026 --key-pass pass:ypzt2026 \
  --ks-key-alias ypzt \
  --out "$OUT/yipaozhangting.apk" build/aligned.apk

$BT/apksigner verify --print-certs "$OUT/yipaozhangting.apk" | head -4
ls -lh "$OUT/yipaozhangting.apk"
echo "BUILD OK"
