#!/bin/sh
# Builds an AppImage, a single file that runs on any Linux distribution, from
# the app folder that `./gradlew :desktop:jpackage` makes:
#
#   tools/make-appimage.sh desktop/build/jpackage/out/Shrink x86_64 Shrink.AppImage
#
# The architecture (x86_64 or aarch64) must be that of the computer it runs on.
# It downloads appimagetool, a fixed version whose checksum is checked below,
# unless APPIMAGETOOL names one. appimagetool needs desktop-file-validate (from
# desktop-file-utils) and downloads the small AppImage start-up program itself.
set -eu

if [ $# -ne 3 ]; then
    echo "usage: $0 <app folder> <x86_64|aarch64> <output file>" >&2
    exit 2
fi
app=$1
arch=$2
out=$3
root=$(cd "$(dirname "$0")/.." && pwd)
id=io.github.m1omg.shrink
files="$root/desktop/packaging/linux/files"
icon="$root/desktop/build/icons/shrink.png"
svg="$root/desktop/src/main/resources/io/github/m1omg/shrink/desktop/icons/logo.svg"
version=$(sed -n 's/^shrink\.version=//p' "$root/gradle.properties")

case "$arch" in
    x86_64) sum=ed4ce84f0d9caff66f50bcca6ff6f35aae54ce8135408b3fa33abfc3cb384eb0 ;;
    aarch64) sum=f0837e7448a0c1e4e650a93bb3e85802546e60654ef287576f46c71c126a9158 ;;
    *) echo "unknown architecture: $arch (use x86_64 or aarch64)" >&2; exit 2 ;;
esac
[ -x "$app/bin/Shrink" ] || { echo "$app/bin/Shrink not found; run ./gradlew :desktop:jpackage first" >&2; exit 1; }
[ -f "$icon" ] || { echo "$icon not found; run ./gradlew :desktop:generateIcons first" >&2; exit 1; }

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
dir="$work/Shrink.AppDir"

# The AppDir: the app in usr/lib/shrink plus the files a Linux desktop needs.
mkdir -p "$dir/usr/lib" "$dir/usr/bin"
cp -a "$app" "$dir/usr/lib/shrink"
ln -s ../lib/shrink/bin/Shrink "$dir/usr/bin/shrink"
install -Dm644 "$files/$id.desktop" "$dir/usr/share/applications/$id.desktop"
install -Dm644 "$files/$id.metainfo.xml" "$dir/usr/share/metainfo/$id.metainfo.xml"
install -Dm644 "$icon" "$dir/usr/share/icons/hicolor/512x512/apps/$id.png"
install -Dm644 "$svg" "$dir/usr/share/icons/hicolor/scalable/apps/$id.svg"
cp "$files/$id.desktop" "$dir/$id.desktop"
cp "$icon" "$dir/$id.png"
ln -s "$id.png" "$dir/.DirIcon"
cat > "$dir/AppRun" <<'EOF'
#!/bin/sh
# The AppImage runtime sets APPDIR to the folder where the image is mounted.
here=${APPDIR:-$(dirname "$(readlink -f "$0")")}
exec "$here/usr/lib/shrink/bin/Shrink" "$@"
EOF
chmod 755 "$dir/AppRun"

# With SHRINK_APPDIR_ONLY=1 the output is the AppDir folder, for testing.
if [ "${SHRINK_APPDIR_ONLY:-}" = 1 ]; then
    rm -rf "$out"
    cp -a "$dir" "$out"
    exit 0
fi

tool=${APPIMAGETOOL:-}
if [ -z "$tool" ]; then
    tool="$work/appimagetool"
    curl -fsSL --retry 4 -o "$tool" \
        "https://github.com/AppImage/appimagetool/releases/download/1.9.1/appimagetool-$arch.AppImage"
    echo "$sum  $tool" | sha256sum -c -
    chmod 755 "$tool"
fi
# APPIMAGE_EXTRACT_AND_RUN: appimagetool is itself an AppImage; this lets it run
# without FUSE, which build machines and containers often lack.
ARCH=$arch VERSION=$version APPIMAGE_EXTRACT_AND_RUN=1 "$tool" --no-appstream "$dir" "$out"
