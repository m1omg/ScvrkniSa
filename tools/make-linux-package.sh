#!/bin/sh
# Builds a Linux package from the app folder that `./gradlew :desktop:jpackage`
# makes (desktop/build/jpackage/out/Shrink):
#
#   tools/make-linux-package.sh deb  desktop/build/jpackage/out/Shrink shrink.deb
#   tools/make-linux-package.sh rpm  desktop/build/jpackage/out/Shrink shrink.rpm
#   tools/make-linux-package.sh arch desktop/build/jpackage/out/Shrink shrink.pkg.tar.zst
#
# All of them install the same files: the app in /opt/shrink, the command
# /usr/bin/shrink, the menu entry, the icons and the AppStream metadata. They
# run no scripts while installing (the system updates its menus and icon caches
# by itself), so they install even where the desktop has no menu folders.
# deb needs dpkg-deb, rpm needs rpmbuild; arch uses makepkg when it is installed
# and otherwise runs it in the official Arch Linux container with Docker.
set -eu

if [ $# -ne 3 ]; then
    echo "usage: $0 <deb|rpm|arch> <app folder> <output file>" >&2
    exit 2
fi
format=$1
app=$2
out=$3
root=$(cd "$(dirname "$0")/.." && pwd)
id=io.github.m1omg.shrink
files="$root/desktop/packaging/linux/files"
icon="$root/desktop/build/icons/shrink.png"
svg="$root/desktop/src/main/resources/io/github/m1omg/shrink/desktop/icons/logo.svg"
version=$(sed -n 's/^shrink\.version=//p' "$root/gradle.properties")
url=https://github.com/m1omg/ScvrkniSa
summary="Compress, convert and edit videos"
description="Shrink! makes videos smaller, converts them to other formats and does
quick edits: trim, rotate, mute, extract the sound, change the resolution or
the frame rate. It brings its own Java runtime and FFmpeg."
[ -x "$app/bin/Shrink" ] || { echo "$app/bin/Shrink not found; run ./gradlew :desktop:jpackage first" >&2; exit 1; }
[ -f "$icon" ] || { echo "$icon not found; run ./gradlew :desktop:generateIcons first" >&2; exit 1; }

# The app folder holds a Java runtime for the computer it was built on.
case "$(uname -m)" in
    x86_64) cpu=x86_64; debian_cpu=amd64 ;;
    aarch64) cpu=aarch64; debian_cpu=arm64 ;;
    *) echo "unsupported architecture: $(uname -m)" >&2; exit 1 ;;
esac

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

# The files every package installs, under the folder $1.
stage() {
    mkdir -p "$1/opt" "$1/usr/bin"
    cp -a "$app" "$1/opt/shrink"
    ln -s /opt/shrink/bin/Shrink "$1/usr/bin/shrink"
    install -Dm644 "$files/$id.desktop" "$1/usr/share/applications/$id.desktop"
    install -Dm644 "$files/$id.metainfo.xml" "$1/usr/share/metainfo/$id.metainfo.xml"
    install -Dm644 "$icon" "$1/usr/share/icons/hicolor/512x512/apps/$id.png"
    install -Dm644 "$svg" "$1/usr/share/icons/hicolor/scalable/apps/$id.svg"
}

# The system libraries Shrink! uses: the Java runtime needs X11, sound and
# fontconfig (to find the fonts); the bundled FFmpeg needs sound (ALSA and
# PulseAudio), xcb and the C++ library. Every desktop distribution has them.
# xdg-utils opens results and links when Java cannot. Debian 13 and Ubuntu 24.04
# call the ALSA library libasound2t64; there, libasound2 is only a name that an
# OSS emulation also provides, so the real one is named first.

build_deb() {
    dir="$work/deb"
    stage "$dir"
    mkdir "$dir/DEBIAN"
    (cd "$dir" && find opt usr -type f -exec md5sum {} +) > "$dir/DEBIAN/md5sums"
    cat > "$dir/DEBIAN/control" <<EOF
Package: shrink
Version: $version
Architecture: $debian_cpu
Maintainer: m1omg <noreply@github.com>
Installed-Size: $(du -sk "$dir" | cut -f1)
Depends: libc6 (>= 2.29), libgcc-s1, libstdc++6, libasound2t64 | libasound2, libpulse0, libxcb1, libxcb-shm0, libx11-6, libxext6, libxi6, libxrender1, libxtst6, libfontconfig1, xdg-utils
Section: video
Priority: optional
Homepage: $url
Description: $summary
$(echo "$description" | sed 's/^/ /')
EOF
    # xz, because older dpkg versions cannot read zstd.
    dpkg-deb --root-owner-group -Zxz --build "$dir" "$out"
}

build_rpm() {
    stage "$work/root"
    lib="()(64bit)"
    cat > "$work/shrink.spec" <<EOF
Name: shrink
Version: $version
Release: 1
Summary: $summary
License: GPL-3.0-only
URL: $url
# The app brings its own libraries; rpm must not offer them to other packages.
AutoReqProv: no
Requires: libasound.so.2$lib, libpulse.so.0$lib, libxcb.so.1$lib, libxcb-shm.so.0$lib
Requires: libstdc++.so.6$lib, libgcc_s.so.1$lib, libfontconfig.so.1$lib
Requires: libX11.so.6$lib, libXext.so.6$lib, libXi.so.6$lib, libXrender.so.1$lib, libXtst.so.6$lib
Requires: xdg-utils
# No stripping or other changes: the Java runtime is used exactly as it is.
%define __os_install_post %{nil}
%define debug_package %{nil}
%define _build_id_links none

%description
$description

%install
mkdir -p "%{buildroot}"
cp -a "$work/root/." "%{buildroot}/"

%files
%defattr(-,root,root,-)
/opt/shrink
/usr/bin/shrink
/usr/share/applications/$id.desktop
/usr/share/metainfo/$id.metainfo.xml
/usr/share/icons/hicolor/512x512/apps/$id.png
/usr/share/icons/hicolor/scalable/apps/$id.svg
EOF
    # xz, which every rpm version reads.
    rpmbuild -bb --quiet --target "$cpu" --define "_topdir $work/rpmbuild" \
        --define "_binary_payload w6.xzdio" "$work/shrink.spec"
    mv "$work"/rpmbuild/RPMS/*/*.rpm "$out"
}

build_arch() {
    dir="$work/arch"
    stage "$dir/root"
    cat > "$dir/PKGBUILD" <<EOF
pkgname=shrink
pkgver=$version
pkgrel=1
pkgdesc='$summary'
arch=('x86_64' 'aarch64')
url='$url'
license=('GPL-3.0-only')
# ttf-font is any font package; every desktop has one.
depends=('glibc' 'gcc-libs' 'alsa-lib' 'libpulse' 'libxcb' 'libx11' 'libxext' 'libxi'
         'libxrender' 'libxtst' 'fontconfig' 'ttf-font' 'hicolor-icon-theme' 'xdg-utils')
# The Java runtime is used exactly as it is: no stripping.
options=('!strip' '!debug')

package() {
    cp -a "\$startdir/root/." "\$pkgdir/"
}
EOF
    # makepkg's fakeroot can fail quietly ("libfakeroot internal error"); then the
    # files would belong to the user who built the package. The listing must show
    # root as the owner and group of every file.
    not_root='^[^ ]+ +[^ ]+ +root +root '
    if command -v makepkg > /dev/null 2>&1; then
        mkdir "$dir/out"
        (cd "$dir" && PKGDEST="$dir/out" PKGEXT=.pkg.tar.zst makepkg --nodeps --force)
        if bsdtar -tvf "$dir"/out/*.pkg.tar.zst | grep -v -E "$not_root" >&2; then
            echo "the files above are not owned by root" >&2
            exit 1
        fi
        mv "$dir"/out/*.pkg.tar.zst "$out"
    else
        # makepkg refuses to run as root, so the container builds as a new user
        # and hands the finished package back through standard output.
        tar -C "$dir" -cf - . | docker run --rm -i -e not_root="$not_root" \
            "${ARCH_IMAGE:-archlinux:base-devel}" sh -c '
            set -e
            useradd -m builder
            mkdir /build
            tar -C /build -xf -
            mkdir /build/out
            chown -R builder /build
            runuser -u builder -- sh -c "cd /build && PKGDEST=/build/out PKGEXT=.pkg.tar.zst makepkg --nodeps" >&2
            if bsdtar -tvf /build/out/*.pkg.tar.zst | grep -v -E "$not_root" >&2; then
                echo "the files above are not owned by root" >&2
                exit 1
            fi
            cat /build/out/*.pkg.tar.zst' > "$out.part" || { rm -f "$out.part"; exit 1; }
        mv "$out.part" "$out"
    fi
}

case "$format" in
    deb) build_deb ;;
    rpm) build_rpm ;;
    arch) build_arch ;;
    *) echo "unknown package format: $format (use deb, rpm or arch)" >&2; exit 2 ;;
esac
echo "Built $out"
