#!/usr/bin/env bash
# Empaqueta la app como aplicación nativa con jpackage (JDK 21+), usando los iconos de assets/desktop.
#   macOS  → .app/.dmg con assets/desktop/app.icns
#   Windows→ .exe/.msi con assets/desktop/app.ico (ejecutar en Git Bash/WSL con jpackage de Windows)
#   Linux  → .deb/.rpm/app-image con assets/icons/app-512.png
# Uso: packaging/package.sh [tipo]   (por defecto: app-image; salida en dist/)
set -euo pipefail
cd "$(dirname "$0")/.."

TYPE="${1:-app-image}"
VERSION="$(mvn -q -B help:evaluate -Dexpression=project.version -DforceStdout 2>/dev/null || echo 0.1.0)"
mvn -q -B -DskipTests package

# OS_NAME y JPACKAGE se pueden sobrescribir para probar el script (p. ej. JPACKAGE=echo OS_NAME=MINGW64)
OS_NAME="${OS_NAME:-$(uname -s)}"
JPACKAGE="${JPACKAGE:-jpackage}"
EXTRA=()
case "$OS_NAME" in
  Darwin) ICON=assets/desktop/app.icns; EXTRA=(--mac-package-name "Bucket Explorer") ;;
  MINGW*|MSYS*|CYGWIN*) ICON=assets/desktop/app.ico
    # Opciones de instalador: jpackage las rechaza con --type app-image (el zip portable)
    if [[ "$TYPE" == msi || "$TYPE" == exe ]]; then
      EXTRA=(--win-menu --win-shortcut --win-dir-chooser --win-per-user-install --win-menu-group "OCI Bucket Explorer"
             --win-upgrade-uuid 709e2c66-01e6-42c6-b773-cd5231a05f74)
    fi ;;
  *) ICON=assets/icons/app-512.png ;;
esac

APP_VERSION="${APP_VERSION:-${VERSION%%-*}}"
# macOS exige que la versión empiece por 1 o más: 0.x.y se publica como 1.x.y salvo que se indique APP_VERSION.
if [[ "$OS_NAME" == Darwin && "$APP_VERSION" == 0.* ]]; then APP_VERSION="1.${APP_VERSION#0.}"; fi

DEST="${DEST:-dist}"
rm -rf target/jpackage-input && mkdir -p "$DEST" target/jpackage-input
cp target/oci-bucket-explorer.jar target/jpackage-input/

"$JPACKAGE" \
  --type "$TYPE" \
  --name "OCI Bucket Explorer" \
  --app-version "$APP_VERSION" \
  --vendor "edronald7" \
  --description "Explorador de OCI Object Storage para datalakes" \
  --input target/jpackage-input \
  --main-jar oci-bucket-explorer.jar \
  --main-class io.github.edronald7.ocibe.Launcher \
  --icon "$ICON" \
  --java-options "-Xmx2g" \
  --dest "$DEST" \
  ${EXTRA[@]+"${EXTRA[@]}"}

echo "Listo en $DEST/:"; ls -lh "$DEST"
