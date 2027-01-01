#!/bin/sh
# Собирает dist/Wavelauncher.jar и dist/Wavelauncher.exe.
# Нужны JDK 21, Gradle, Go и windres из mingw-w64. Работает на Linux и macOS.
set -e
cd "$(dirname "$0")"
# Номер версии записан в трёх местах и должен совпадать
version=$(sed -n "s/^version = '\(.*\)'/\1/p" build.gradle)
if ! grep -q "\"ProductVersion\", \"$version\"" windows/app.rc || ! grep -q "^PRODUCTVERSION $(echo "$version" | tr . ,),0" windows/app.rc ||
    ! grep -q "name=\"Wavelauncher\" version=\"$version.0\"" windows/app.manifest; then
    echo "Версия $version из build.gradle не совпадает с windows/app.rc или windows/app.manifest" >&2
    exit 1
fi
gradle --console=plain "$@" assemble
mkdir -p dist
cp build/libs/Wavelauncher.jar dist/
cp build/libs/Wavelauncher.jar windows/
cd windows
x86_64-w64-mingw32-windres -O coff -i app.rc -o app_windows_amd64.syso
CGO_ENABLED=0 GOOS=windows GOARCH=amd64 go build -trimpath -buildvcs=false -ldflags "-s -w -H windowsgui -X main.version=$version" -o ../dist/Wavelauncher.exe .
rm -f Wavelauncher.jar app_windows_amd64.syso
echo "Готово: dist/"
