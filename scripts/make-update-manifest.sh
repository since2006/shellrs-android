#!/usr/bin/env bash
# Write the signed update manifest of one Android release for one channel:
# what the copy from shellrs.com (the direct distribution) reads from
# https://dl.shellrs.com/update/android/v1/<channel>.json.
#
#   scripts/make-update-manifest.sh <version> <channel> <notes.md> <apk> <out.json>
#
# <apk> is the release's direct build, signed with the release key:
#   ./gradlew :app:assembleDirectRelease -Pshellrs.versionName=<version> -Pshellrs.versionCode=<n>
# published as ShellRS-<version>-android.apk under
# https://dl.shellrs.com/releases/android/<version>/ before the manifest is
# replaced. The manifest's format and signing are the desktop's
# (shell-rs's packaging/make-manifest.sh): MINISIGN_KEY_FILE is the secret
# key, MINISIGN_PASSWORD its password if it has one; SHELLRS_MIRROR_BASE
# (the GitHub release's download address) adds a second address for the
# package. The signature's trusted comment is
# `shellrs-android-manifest <channel> <version>`, which the app checks
# (shell-rs's crates/shellrs-mobile/src/update.rs). SHELLRS_ANDROID_BASE
# replaces the main address, to try updating against a server of one's own.
set -euo pipefail

version=$1
channel=$2
notes=$3
apk=$4
out=$5

name="ShellRS-$version-android.apk"
base=${SHELLRS_ANDROID_BASE:-"https://dl.shellrs.com/releases/android/$version"}
mirror=${SHELLRS_MIRROR_BASE:-}

sha256() {
    if command -v sha256sum >/dev/null; then
        sha256sum "$1" | cut -d' ' -f1
    else
        shasum -a 256 "$1" | cut -d' ' -f1
    fi
}

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

jq -n -j \
    --arg version "$version" \
    --arg channel "$channel" \
    --arg published "$(date -u +%Y-%m-%dT%H:%M:%SZ)" \
    --rawfile notes "$notes" \
    --arg notes_url "https://shellrs.com/changelog#android-$version" \
    --arg url "$base/$name" \
    --arg mirror "${mirror:+$mirror/$name}" \
    --argjson size "$(wc -c <"$apk" | tr -d ' ')" \
    --arg sha256 "$(sha256 "$apk")" \
    '{
        schema: 1,
        channel: $channel,
        version: $version,
        published_at: $published,
        minimum_version: null,
        rollout: 1.0,
        notes: $notes,
        notes_url: $notes_url,
        assets: {
            android: {
                urls: ([$url] + (if $mirror == "" then [] else [$mirror] end)),
                size: $size,
                sha256: $sha256
            }
        }
    }' >"$work/manifest.json"

printf '%s\n' "${MINISIGN_PASSWORD:-}" | minisign -S \
    -s "$MINISIGN_KEY_FILE" \
    -m "$work/manifest.json" \
    -x "$work/manifest.json.minisig" \
    -t "shellrs-android-manifest $channel $version"

jq -n \
    --rawfile manifest "$work/manifest.json" \
    --rawfile signature "$work/manifest.json.minisig" \
    '{manifest: $manifest, signature: $signature}' >"$out"
echo "$out"
