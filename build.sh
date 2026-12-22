#!/usr/bin/env bash
# Run from the project root with JDK 17+, Android build-tools and Python 3.
set -euo pipefail
umask 077
SDK_JAR=${SDK_JAR:-${ANDROID_HOME:?Set ANDROID_HOME or SDK_JAR}/platforms/android-36/android.jar}
RES_JAR=${RES_JAR:-$SDK_JAR}
DEPS=${DEPS:-$PWD/build/deps}
KEY_DIR=${KEY_DIR:-$HOME/.colorback-key}
mkdir -p build "$DEPS" "$KEY_DIR"
out=$(mktemp -d "$PWD/build/run.XXXXXXXX")
mkdir -p "$out/classes" "$out/dex"
python3 tools/deps.py "$DEPS"
cp="$SDK_JAR:$DEPS/api.jar:$DEPS/service.jar:$DEPS/interface.jar"
javac --release 17 -encoding UTF-8 -cp "$cp" -d "$out/classes" src/local/pma120/colorback/*.java
jar --create --file "$out/module.jar" -C "$out/classes" .
if [[ -n "${R8_JAR:-}" ]]; then d8cmd=(java -cp "$R8_JAR" com.android.tools.r8.D8); else d8cmd=(d8); fi
"${d8cmd[@]}" --release --min-api 33 --lib "$SDK_JAR" --classpath "$DEPS/api.jar" \
  --output "$out/dex" "$out/module.jar" "$DEPS/service.jar" "$DEPS/interface.jar"
aapt package -M AndroidManifest.xml -S res -I "$RES_JAR" -F "$out/base.apk"
python3 - "$out" <<'PY'
import pathlib, sys, zipfile
p=pathlib.Path(sys.argv[1])
with zipfile.ZipFile(p/'base.apk','a',compression=zipfile.ZIP_DEFLATED) as z:
    z.write(p/'dex/classes.dex','classes.dex')
    for name in ['META-INF/xposed/java_init.list','META-INF/xposed/scope.list',
                 'META-INF/xposed/module.prop','assets/NOTICE.txt','assets/Apache-2.0.txt']:
        z.write(pathlib.Path('resources')/name,name)
PY
zipalign 4 "$out/base.apk" "$out/aligned.apk"
key="$KEY_DIR/colorback.p12"
if [[ ! -e "$key" && ! -e "$KEY_DIR/pass" ]]; then
  python3 -c 'import secrets;print(secrets.token_hex(24))' > "$KEY_DIR/pass"
  keytool -genkeypair -alias colorback -keystore "$key" -storetype PKCS12 \
    -storepass:file "$KEY_DIR/pass" -keyalg RSA -keysize 3072 -validity 10000 \
    -dname 'CN=ColorBack Local Release, O=PMA120'
fi
if [[ -n "${APKSIGNER_JAR:-}" ]]; then signer=(java -jar "$APKSIGNER_JAR"); else signer=(apksigner); fi
"${signer[@]}" sign --ks "$key" --ks-pass "file:$KEY_DIR/pass" --ks-key-alias colorback \
  --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
  --v4-signing-enabled false --out "$out/ColorBack.apk" "$out/aligned.apk"
"${signer[@]}" verify --verbose --print-certs "$out/ColorBack.apk"
zipalign -c 4 "$out/ColorBack.apk"
python3 tools/check_apk.py "$out/ColorBack.apk"
printf 'APK: %s/ColorBack.apk\n' "$out"
