#!/usr/bin/env bash
# Genera el .zip portable de Windows x64 DESDE macOS o Linux (sin Windows):
#   1) jar con los binarios nativos de JavaFX para Windows (-Djavafx.platform=win)
#   2) runtime de Java para Windows con jlink, usando los jmods de un JDK de Windows de la MISMA versión que tu JDK
#   3) lanzador .bat, script de acceso directo con icono (assets/desktop/app.ico), LÉEME y licencia
# Para el instalador .msi nativo usa GitHub Actions (.github/workflows/release.yml) o package.sh en Windows.
# Uso: packaging/package-windows-portable.sh
set -euo pipefail
cd "$(dirname "$0")/.."

VERSION="$(mvn -q -B help:evaluate -Dexpression=project.version -DforceStdout)"
JDK_VERSION="$(java -XshowSettings:properties -version 2>&1 | awk -F'= ' '/java.version =/{print $2}')"   # p. ej. 21.0.6
WORK=target/win-portable
NAME="OCI-Bucket-Explorer-${VERSION}-windows-x64"
OUT="$WORK/$NAME"
DEST="${DEST:-dist}"

# JDK de Windows (Temurin) con el mismo número de versión: jlink lo exige.
JDK_TAG="${WIN_JDK_TAG:?Indica WIN_JDK_TAG, p. ej. WIN_JDK_TAG='jdk-21.0.6+7' (debe coincidir con tu JDK ${JDK_VERSION})}"
FILE_VER="$(echo "${JDK_TAG#jdk-}" | tr '+' '_')"
URL="https://github.com/adoptium/temurin21-binaries/releases/download/${JDK_TAG//+/%2B}/OpenJDK21U-jdk_x64_windows_hotspot_${FILE_VER}.zip"

mkdir -p "$WORK/jdk"
if [[ ! -d "$WORK/jdk/$JDK_TAG/jmods" ]]; then
  curl -fsSL "$URL" -o "$WORK/jdk/jdk.zip"
  curl -fsSL "$URL.sha256.txt" -o "$WORK/jdk/jdk.sha256.txt"
  (cd "$WORK/jdk" && [[ "$(shasum -a 256 jdk.zip | awk '{print $1}')" == "$(awk '{print $1}' jdk.sha256.txt)" ]]) \
    || { echo "Checksum del JDK de Windows no coincide" >&2; exit 1; }
  (cd "$WORK/jdk" && unzip -q -o jdk.zip "$JDK_TAG/jmods/*" "$JDK_TAG/release")
fi

mvn -q -B -DskipTests -Djavafx.platform=win package
rm -rf "$OUT" && mkdir -p "$OUT/app" "$OUT/tools" "$DEST"
cp target/oci-bucket-explorer.jar "$OUT/app/oci-bucket-explorer.jar"

MODS=java.base,java.desktop,java.instrument,java.management,java.naming,java.security.jgss,java.sql,jdk.attach,jdk.jdi,jdk.jfr,jdk.unsupported,java.logging,java.net.http,java.xml,java.scripting,java.prefs,jdk.crypto.ec,jdk.crypto.cryptoki,jdk.localedata,jdk.charsets,jdk.zipfs,jdk.net,jdk.management
jlink --module-path "$WORK/jdk/$JDK_TAG/jmods" --add-modules "$MODS" --include-locales=es,en \
  --strip-debug --no-header-files --no-man-pages --compress=zip-6 --output "$OUT/runtime"

cp assets/desktop/app.ico "$OUT/app.ico"
cp LICENSE "$OUT/LICENSE.txt"
cp packaging/windows/*.bat packaging/windows/LEEME.txt "$OUT/"
cp packaging/windows/crear-acceso-directo.ps1 "$OUT/tools/"
sed -i.bak "s/@VERSION@/${VERSION}/" "$OUT/LEEME.txt" && rm -f "$OUT/LEEME.txt.bak"

(cd "$WORK" && rm -f "$NAME.zip" && zip -qrX "$NAME.zip" "$NAME" -x '*.DS_Store')
cp "$WORK/$NAME.zip" "$DEST/"

# Deja target/ con el jar de la plataforma actual
mvn -q -B -DskipTests package
echo "Listo: $DEST/$NAME.zip"
