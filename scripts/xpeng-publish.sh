#!/bin/sh
# Builds the signed xpeng APK and publishes it as a release that installed XPENG builds find.
# Usage: scripts/xpeng-publish.sh <release-notes.md>
set -eu
notes="$(cd "$(dirname "$1")" && pwd)/$(basename "$1")"
cd "$(dirname "$0")/.."

repo=aloaiza-dev/DiPlay
package=com.shihab.diplay.xpeng
# Installed apps accept only this signer (UpdateApkIdentity).
signer=869f09195d9542f5bd24f98455a7d3d55d25da5c5038c68e15fbdbf0a4ed2817
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
fail() { echo "error: $1" >&2; exit 1; }

[ -s "$notes" ] || fail "release notes are missing or empty"
[ "$(git branch --show-current)" = xpeng ] || fail "not on the xpeng branch"
[ -z "$(git status --porcelain)" ] || fail "uncommitted changes"
git fetch -q origin xpeng
commit="$(git rev-parse HEAD)"
[ "$commit" = "$(git rev-parse origin/xpeng)" ] || fail "HEAD is not pushed to origin/xpeng"
tools="$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)"

scripts/xpeng-release-build.sh
apk=mobile/build/outputs/apk/xpeng/release/mobile-xpeng-release.apk

badging="$("$tools/aapt2" dump badging "$apk" | head -1)"
field() { printf '%s\n' "$badging" | sed -n "s/.* $1='\([^']*\)'.*/\1/p"; }
[ "$(field name)" = "$package" ] || fail "wrong package: $(field name)"
code="$(field versionCode)"
name="$(field versionName)"
version="${name%.*}"
case "$version" in *-xpeng."$code") ;; *) fail "unexpected version name: $name" ;; esac
[ "${name##*.}" = "$(git rev-parse --short=8 HEAD)" ] || fail "the APK was not built from HEAD: $name"
"$tools/apksigner" verify --print-certs "$apk" | grep -q "certificate SHA-256 digest: $signer" || fail "wrong signer"
[ "$(unzip -l "$apk" | grep -c 'assets/offline-mfi/')" = 2 ] || fail "the APK is not standalone"

last="$(gh release list -R "$repo" -L 100 --json tagName -q '.[].tagName' | sed -n 's/.*-xpeng\.\([0-9]*\)$/\1/p' | sort -n | tail -1)"
[ "$code" -gt "${last:-0}" ] || fail "versionCode $code is not above the published $last"

out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
cp "$apk" "$out/DiPlay-$version.apk"
(cd "$out" && shasum -a 256 "DiPlay-$version.apk" > SHA256SUMS.txt)
gh release create "v$version" -R "$repo" --target "$commit" --title "DiPlay XPENG $version" \
    --notes-file "$notes" "$out/DiPlay-$version.apk" "$out/SHA256SUMS.txt"
