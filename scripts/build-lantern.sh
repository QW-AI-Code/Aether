#!/usr/bin/env bash
# ---------------------------------------------------------------------------
# build-lantern.sh — Lantern (radiance core) for Aether Mobile, as liblantern.so
#
# Lantern's open-source client core (github.com/getlantern/radiance, GPL-3.0)
# is built from a PINNED commit with the `novpn` tag: no TUN, no root, just one
# mixed SOCKS5/HTTP listener on loopback. Aether's small launcher
# (native/lantern/aetherlantern/main.go) is copied into radiance's tree as
# cmd/aetherlantern so radiance's own go.mod and replace directives apply.
#
# Like libpsiphon.so it is a static GOOS=linux ELF (CGO_ENABLED=0), installed
# as lib*.so because only those land on Android's executable native-library
# path. If that build fails it retries once as GOOS=android with the NDK's
# clang (CGO on). If BOTH fail it SKIPS with a warning and exits 0: Lantern is
# optional, the release must never depend on it. The app then reports
# "this build has no Lantern core" when a Lantern mode is chosen.
#
# -checklinkname=0: sing-box's libbox reaches os.checkPidfdOnce through
# go:linkname, which Go >= 1.23 rejects by default ("invalid reference to
# os.checkPidfdOnce"); sing-box's own release builds pass the same flag.
#
# Usage: bash scripts/build-lantern.sh            (needs Go; NDK for the fallback)
# Env:   LANTERN_RADIANCE_COMMIT   pin override
#        LANTERN_REQUIRED=1        fail instead of skipping
# ---------------------------------------------------------------------------
set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
JNI_DIR="${PROJECT_DIR}/app/src/main/jniLibs"
WORK="${PROJECT_DIR}/.native/radiance"
REPO="https://github.com/getlantern/radiance.git"
COMMIT="${LANTERN_RADIANCE_COMMIT:-3b8106bd4142326a3202a7a4ff510d7435eab9fd}"
LAUNCHER="${PROJECT_DIR}/native/lantern/aetherlantern/main.go"
TAGS="novpn,with_gvisor,with_quic,with_wireguard,with_utls"
API="${ANDROID_API:-26}"

skip() {
  echo "::warning::[lantern] $1 - SKIPPING Lantern. The APK is built without liblantern.so; every other mode is unaffected." >&2
  rm -f "${JNI_DIR}"/*/liblantern.so
  if [ "${LANTERN_REQUIRED:-0}" = "1" ]; then exit 1; fi
  exit 0
}

command -v go  >/dev/null 2>&1 || skip "no Go toolchain"
command -v git >/dev/null 2>&1 || skip "no git"
[ -f "${LAUNCHER}" ] || skip "launcher source ${LAUNCHER} is missing"

# radiance's go.mod asks for a newer Go than the runner may have; let the go
# command fetch that exact toolchain (Go >= 1.21 does this by itself).
export GOTOOLCHAIN=auto
export GOFLAGS="${GOFLAGS:-} -mod=mod"

echo "==> [lantern] radiance ${COMMIT:0:12}"
if [ ! -d "${WORK}/.git" ]; then
  rm -rf "${WORK}"
  mkdir -p "${WORK}"
  git -C "${WORK}" init -q || skip "git init failed"
  git -C "${WORK}" remote add origin "${REPO}" || skip "git remote failed"
fi
ok=0
for i in 1 2 3; do
  if git -C "${WORK}" fetch -q --depth 1 origin "${COMMIT}"; then ok=1; break; fi
  echo "    fetch attempt ${i} failed, retrying..." >&2
  sleep $((i * 10))
done
[ "${ok}" = "1" ] || skip "could not fetch radiance ${COMMIT}"
git -C "${WORK}" checkout -q --force FETCH_HEAD || skip "checkout failed"
mkdir -p "${WORK}/cmd/aetherlantern"
cp "${LAUNCHER}" "${WORK}/cmd/aetherlantern/main.go"

# ---------------------------------------------------------------------------
# 1.8.0-r2: two source fixes the first CI run needed (both applied to the
# temporary checkout only; nothing upstream is vendored into this repository).
#
# 1) golang.getoutline.org/sdk/x/smart defines lookupCNAME in cname_unix.go
#    (cgo + getaddrinfo) and cname.go (!unix). A CGO_ENABLED=0 linux build has
#    NEITHER, hence "undefined: lookupCNAME". A local copy of that module gets a
#    third file for exactly that case (unix && !cgo) using Go's own resolver,
#    which the launcher points at real servers with -dns.
# 2) radiance sets AutoDetectInterface in its sing-box options. In a plain linux
#    binary on Android that needs netlink route monitoring, which Android 11+
#    refuses to apps (EACCES), so the box would not start. Aether excludes its
#    own uid from the VPN (like Psiphon and Xray), so Lantern needs no interface
#    binding at all; the option is switched off for this build.
# ---------------------------------------------------------------------------
patch_outline_cname() {
  # Every module the build needs anyway; afterwards `go list -m` knows the
  # on-disk directory of the (replaced) outline-sdk x module.
  ( cd "${WORK}" && go mod download ) || return 1
  local xdir
  xdir="$(cd "${WORK}" && go list -m -f '{{with .Replace}}{{.Dir}}{{else}}{{.Dir}}{{end}}' golang.getoutline.org/sdk/x)" || return 1
  [ -n "${xdir}" ] && [ -f "${xdir}/smart/dns.go" ] || { echo "    outline-sdk x not found (${xdir:-empty})" >&2; return 1; }
  rm -rf "${WORK}/aether_outlinex"
  cp -R "${xdir}" "${WORK}/aether_outlinex"
  chmod -R u+w "${WORK}/aether_outlinex"
  cat > "${WORK}/aether_outlinex/smart/cname_aether_nocgo.go" <<'EOF'
//go:build unix && !cgo

// Added by Aether's build-lantern.sh: cname_unix.go needs cgo, cname.go is
// !unix, so a CGO_ENABLED=0 linux build had no lookupCNAME at all.
package smart

import (
	"context"
	"net"
)

func lookupCNAME(ctx context.Context, domain string) (string, error) {
	return net.DefaultResolver.LookupCNAME(ctx, domain)
}
EOF
  ( cd "${WORK}" && go mod edit -replace golang.getoutline.org/sdk/x=./aether_outlinex ) || return 1
  echo "    outline-sdk x: lookupCNAME added for static (no-cgo) builds"
}
patch_autodetect() {
  local f="${WORK}/vpn/boxoptions.go" n
  [ -f "${f}" ] || return 1
  n="$(grep -c 'AutoDetectInterface: true,' "${f}" || true)"
  [ "${n}" = "1" ] || { echo "    AutoDetectInterface line not found exactly once (${n})" >&2; return 1; }
  sed -i 's/AutoDetectInterface: true,/AutoDetectInterface: aetherAutoDetectInterface,/' "${f}"
  cat > "${WORK}/vpn/zz_aether_autodetect.go" <<'EOF'
package vpn

// Added by Aether's build-lantern.sh: Aether Mobile excludes its own uid from
// the VPN, so Lantern needs no interface binding (and Android refuses the
// netlink monitoring it would require).
var aetherAutoDetectInterface = false
EOF
  echo "    sing-box auto_detect_interface: off for this build"
}
# ---------------------------------------------------------------------------
# 1.8.0-r3: THE reason Lantern never connected on the phone (field log):
#
#   RETRY failed to connect VPN: connecting tunnel: starting libbox service:
#         subscribe netlink groups: permission denied
#
# sing-box's NetworkManager creates sing-tun's network-update monitor whenever
# no platform interface is given. sing-tun only checks whether netlink is
# usable when runtime.GOOS == "android"; liblantern.so is a static GOOS=linux
# binary, so the check is skipped, the monitor is created, and its Start() -
# bind(NETLINK_ROUTE) with RTMGRP_* groups - is refused by Android's SELinux
# policy for apps. That error aborts the whole box. Windows never had it.
#
# Fix (temporary checkout only): a local copy of the replaced sing-tun module
# makes NewNetworkUpdateMonitor run the SAME probe on linux, with the SAME
# groups Start() asks for. On Android it now returns ErrNetlinkBanned at
# creation, and sing-box - with auto_detect_interface off (patch_autodetect) -
# runs without a monitor, exactly as it does on Android itself. On a normal
# Linux host the probe succeeds and nothing changes.
# ---------------------------------------------------------------------------
patch_singtun_netlink() {
  local sdir dst f
  ( cd "${WORK}" && go mod download github.com/sagernet/sing-tun ) || return 1
  sdir="$(cd "${WORK}" && go list -m -f '{{with .Replace}}{{.Dir}}{{else}}{{.Dir}}{{end}}' github.com/sagernet/sing-tun)" || return 1
  [ -n "${sdir}" ] && [ -f "${sdir}/monitor_linux.go" ] || { echo "    sing-tun not found (${sdir:-empty})" >&2; return 1; }
  dst="${WORK}/aether_singtun"
  rm -rf "${dst}"
  cp -R "${sdir}" "${dst}"
  chmod -R u+w "${dst}"
  f="${dst}/monitor_linux.go"
  python3 - "${f}" <<'PY' || return 1
import sys
p = sys.argv[1]
s = open(p, encoding='utf-8').read()
old_if = 'if runtime.GOOS == "android" {'
old_bind = '\t\terr = unix.Bind(netlinkSocket, &unix.SockaddrNetlink{\n\t\t\tFamily: unix.AF_NETLINK,\n\t\t})\n\t\tunix.Close(netlinkSocket)'
new_bind = '\t\terr = unix.Bind(netlinkSocket, &unix.SockaddrNetlink{\n\t\t\tFamily: unix.AF_NETLINK,\n\t\t\tGroups: netlinkGroups, // Aether: probe exactly what Start() asks for\n\t\t})\n\t\tunix.Close(netlinkSocket)'
if s.count(old_if) != 1 or s.count(old_bind) != 1:
    sys.exit('monitor_linux.go does not match the expected sing-tun source')
s = s.replace(old_if, 'if runtime.GOOS == "android" || runtime.GOOS == "linux" { // Aether: a linux binary on Android', 1)
s = s.replace(old_bind, new_bind, 1)
open(p, 'w', encoding='utf-8').write(s)
PY
  grep -q 'Groups: netlinkGroups, // Aether' "${f}" || return 1
  ( cd "${WORK}" && go mod edit -replace github.com/sagernet/sing-tun=./aether_singtun ) || return 1
  echo "    sing-tun: netlink is probed on linux too - no network monitor where Android bans it"
}

patch_outline_cname || echo "::warning::[lantern] could not patch outline-sdk lookupCNAME - the static build may fail; the cgo fallback still runs" >&2
# Both of these are REQUIRED: without them the box cannot start on Android
# (see the r3 note above), so a Lantern core that cannot work is never shipped.
patch_autodetect      || skip "could not switch off AutoDetectInterface in radiance"
patch_singtun_netlink || skip "could not patch sing-tun's netlink monitor"
go version || true

ndk_bin() {
  local host
  for host in linux-x86_64 darwin-x86_64 windows-x86_64; do
    if [ -d "${ANDROID_NDK_HOME:-/nonexistent}/toolchains/llvm/prebuilt/${host}/bin" ]; then
      echo "${ANDROID_NDK_HOME}/toolchains/llvm/prebuilt/${host}/bin"; return 0
    fi
  done
  return 1
}

build_abi() {
  local abi="$1" goarch="$2" goarm="$3" ccprefix="$4" out
  out="${JNI_DIR}/${abi}/liblantern.so"
  mkdir -p "${JNI_DIR}/${abi}"
  echo "==> [lantern] ${abi}: static linux/${goarch}${goarm:+ v${goarm}}"
  if ( cd "${WORK}" && CGO_ENABLED=0 GOOS=linux GOARCH="${goarch}" GOARM="${goarm}" \
         go build -trimpath -tags "${TAGS}" -ldflags "-s -w -buildid= -checklinkname=0" -o "${out}" ./cmd/aetherlantern ); then
    chmod 755 "${out}"; echo "    installed liblantern.so for ${abi} (static)"; return 0
  fi
  local bin cc
  bin="$(ndk_bin)" || { echo "    no NDK for the cgo fallback" >&2; return 1; }
  cc="${bin}/${ccprefix}${API}-clang"
  [ -x "${cc}" ] || { echo "    no NDK compiler ${cc}" >&2; return 1; }
  echo "==> [lantern] ${abi}: retry as android/${goarch} with cgo"
  if ( cd "${WORK}" && CGO_ENABLED=1 GOOS=android GOARCH="${goarch}" GOARM="${goarm}" CC="${cc}" \
         go build -trimpath -buildmode=pie -tags "${TAGS}" -ldflags "-s -w -buildid= -checklinkname=0" -o "${out}" ./cmd/aetherlantern ); then
    chmod 755 "${out}"; echo "    installed liblantern.so for ${abi} (cgo)"; return 0
  fi
  return 1
}

build_abi "arm64-v8a"   "arm64" ""  "aarch64-linux-android"    || skip "the arm64-v8a build failed"
build_abi "armeabi-v7a" "arm"   "7" "armv7a-linux-androideabi" || skip "the armeabi-v7a build failed"
build_abi "x86_64"      "amd64" ""  "x86_64-linux-android"     || skip "the x86_64 build failed"

# The Go module cache and build cache are large; the next steps need the disk.
go clean -cache >/dev/null 2>&1 || true
if [ "${CI:-}" = "true" ]; then go clean -modcache >/dev/null 2>&1 || true; fi
rm -rf "${WORK}"
echo "==> [lantern] liblantern.so installed for all ABIs"
