#!/usr/bin/env python3
"""Audit the engine with explicit outcomes; scanner failures are never reported as success."""
import argparse
import json
import os
import pathlib
import re
import subprocess
import tomllib

# Existing scoped exception: Tor RSA signature verification, not private-key decryption.
# No patched rsa release exists for Marvin; keep this exception visible in every report.
RSA_EXCEPTION = "RUSTSEC-2023-0071"


# Lockfile-only findings: cargo-audit scans Cargo.lock, which also lists packages of optional
# features that are never compiled. crypto-bigint 0.5.5 comes from elliptic-curve 0.13 (p256 /
# ecdsa via ssh-key-fork-arti), which needs ^0.5 so it cannot be raised. The exception is only
# applied after `cargo tree` proves the package is NOT in the build graph of any target with the
# shipped features; if it ever enters the graph the finding blocks the release again.
LOCKFILE_ONLY = {"RUSTSEC-2026-0387": ("crypto-bigint", "0.5.5")}


# Accepted, tightly scoped risk (1.7.0). RUSTSEC-2026-0459: bundled SQLite < 3.54.0 can return
# uninitialised page-cache memory when a process opens a database together with a sibling `-wal`
# file of a different page size that a less trusted party wrote. The fix is libsqlite3-sys 0.39
# (rusqlite 0.41), a semver-major step that arti's tor-dirmgr 0.46 (rusqlite ^0.39) does not
# accept, so no lockfile update can reach it. In this engine SQLite is used only by tor-dirmgr
# for Tor's directory cache, which lives in the app's private storage (AETHER_TOR_DIR under the
# app's files dir): only the app itself can write those files, so the precondition of the
# advisory cannot be met by another party. The exception is applied ONLY while the lockfile
# proves exactly that shape - this version, reached only through rusqlite and only from
# tor-dirmgr. Any other version or any other dependent blocks the release again.
ACCEPTED_RISK = {
    "RUSTSEC-2026-0459": {
        "package": ("libsqlite3-sys", "0.37.0"),
        "chain": (("libsqlite3-sys", {"rusqlite"}), ("rusqlite", {"tor-dirmgr"})),
        "reason": "SQLite only opens Tor's directory cache in app-private storage (no untrusted -wal); "
                  "fix needs rusqlite 0.41, which tor-dirmgr 0.46 does not accept",
    },
}


# Toolchain-scoped exception (1.8.0, CI run of 2026-12-10). RUSTSEC-2026-0620: the AVX-512
# backend of curve25519-dalek can compute a wrong scalar multiplication on an attacker-chosen
# point. Only that backend is affected; serial, fiat and simd (AVX2) are not. In 4.0.0-4.1.3 the
# AVX-512 backend is compiled ONLY by a nightly compiler (the advisory's own workaround for this
# range: "compile on stable"). The fix is 5.1.0, a semver-major step that x25519-dalek 2 /
# ed25519-dalek 2 (used by arti's tor-llcrypto) do not accept, so no lockfile update can reach it.
# The exception is applied ONLY while every locked curve25519-dalek is inside 4.0.0-4.1.3, the
# compiler is a stable release, RUSTC_BOOTSTRAP is unset and no rustflags select a dalek backend,
# AVX-512 target features or target-cpu=native. Anything else blocks the release again.
TOOLCHAIN_SCOPED = {
    "RUSTSEC-2026-0620": {
        "package": "curve25519-dalek",
        "affected": ((4, 0, 0), (4, 1, 3)),
        "reason": "the AVX-512 backend is nightly-only in curve25519-dalek 4.0.0-4.1.3 and the engine "
                  "is built with a stable compiler; the fix (5.1.0) is semver-major and not accepted by "
                  "x25519-dalek 2 / ed25519-dalek 2",
    },
}
RUSTFLAG_VARIABLES = ("RUSTFLAGS", "CARGO_ENCODED_RUSTFLAGS", "CARGO_BUILD_RUSTFLAGS")
RISKY_RUSTFLAGS = ("curve25519_dalek_backend", "avx512", "target-cpu=native")
# The engine sources in this repository: a rust-toolchain file there would change the compiler
# of the real build even though the early gate audits a copied lockfile in a temporary folder.
ENGINE_DIR = pathlib.Path(__file__).resolve().parent.parent / "native" / "aether" / "aether"


def stable_rustc(directory):
    """`rustc -vV` release of the toolchain used in `directory`, only if it is a stable release."""
    try:
        result = subprocess.run(["rustc", "-vV"], cwd=directory, capture_output=True, text=True)
    except OSError:
        return None
    if result.returncode != 0:
        return None
    for line in result.stdout.splitlines():
        if line.startswith("release:"):
            release = line.split(":", 1)[1].strip()
            return release if re.fullmatch(r"\d+\.\d+\.\d+", release) else None
    return None


def risky_build_flags():
    """Name of an environment variable that could enable the affected backend, else None."""
    if os.environ.get("RUSTC_BOOTSTRAP"):
        return "RUSTC_BOOTSTRAP"
    for key, value in os.environ.items():
        if key in RUSTFLAG_VARIABLES or (key.startswith("CARGO_TARGET_") and key.endswith("_RUSTFLAGS")):
            lowered = value.lower()
            if any(flag in lowered for flag in RISKY_RUSTFLAGS):
                return key
    return None


def toolchain_scoped_holds(packages, crate, spec):
    """(holds, detail) for a TOOLCHAIN_SCOPED entry."""
    versions = [p.get("version", "") for p in packages if p.get("name") == spec["package"]]
    if not versions:
        return False, "not in the lockfile"
    low, high = spec["affected"]
    for version in versions:
        if not re.fullmatch(r"\d+\.\d+\.\d+", version):
            return False, f"unreviewed version {version}"
        if not low <= tuple(map(int, version.split("."))) <= high:
            return False, f"version {version} is outside the reviewed range"
    directories = [crate] + ([ENGINE_DIR] if ENGINE_DIR.is_dir() and ENGINE_DIR != crate else [])
    releases = [stable_rustc(directory) for directory in directories]
    if not all(releases):
        return False, "the Rust compiler is not a stable release (or rustc is unavailable)"
    flag = risky_build_flags()
    if flag:
        return False, f"{flag} could enable the affected backend"
    return True, f"rustc {releases[0]} (stable)"


def lock_packages(crate):
    try:
        return tomllib.loads((crate / "Cargo.lock").read_text(encoding="utf-8")).get("package", [])
    except (OSError, ValueError):
        return []


def dependents_of(packages, name):
    names = set()
    for package in packages:
        for dependency in package.get("dependencies", []):
            if dependency.split()[0] == name:
                names.add(package["name"])
    return names


def accepted_risk_holds(packages, spec):
    name, version = spec["package"]
    if not any(p.get("name") == name and p.get("version") == version for p in packages):
        return False
    return all(dependents_of(packages, crate_name) == allowed for crate_name, allowed in spec["chain"])


def not_in_build_graph(crate, name, version):
    features = os.environ.get("AETHER_FEATURES", "tor")
    cmd = ["cargo", "tree", "--locked", "--target", "all", "-e", "normal,build",
           "-i", f"{name}@{version}"]
    if features:
        cmd += ["--features", features]
    result = subprocess.run(cmd, cwd=crate, capture_output=True, text=True)
    return result.stdout.strip() == ""


def emit(text):
    print(text, flush=True)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as out:
            out.write(text + "\n")


def audit(crate, report, strict):
    if not (crate / "Cargo.lock").is_file():
        raise RuntimeError(f"Missing engine Cargo.lock: {crate}")
    report.parent.mkdir(parents=True, exist_ok=True)
    ignores = [RSA_EXCEPTION]
    for advisory_id, (name, version) in LOCKFILE_ONLY.items():
        if not_in_build_graph(crate, name, version):
            ignores.append(advisory_id)
            emit(f"Lockfile-only exception verified: {name} {version} is not in the build graph ({advisory_id}).")
        else:
            emit(f"::warning::{name} {version} is in the build graph; {advisory_id} is NOT excepted.")
    packages = lock_packages(crate)
    for advisory_id, spec in ACCEPTED_RISK.items():
        name, version = spec["package"]
        if accepted_risk_holds(packages, spec):
            ignores.append(advisory_id)
            emit(f"Scoped accepted risk verified: {name} {version} ({advisory_id}) - {spec['reason']}.")
        elif any(p.get("name") == name for p in packages):
            emit(f"::warning::{name} is present but not in the reviewed shape; {advisory_id} is NOT excepted.")
    for advisory_id, spec in TOOLCHAIN_SCOPED.items():
        holds, detail = toolchain_scoped_holds(packages, crate, spec)
        versions = ", ".join(p.get("version", "?") for p in packages if p.get("name") == spec["package"])
        if holds:
            ignores.append(advisory_id)
            emit(f"Toolchain-scoped exception verified: {spec['package']} {versions} ({advisory_id}) - "
                 f"{spec['reason']}; {detail}.")
        elif versions:
            emit(f"::warning::{spec['package']} {versions} is not in the reviewed shape ({detail}); "
                 f"{advisory_id} is NOT excepted.")
    ignore_args = [arg for advisory_id in ignores for arg in ("--ignore", advisory_id)]
    result = subprocess.run(["cargo", "audit", "--json", *ignore_args],
                            cwd=crate, capture_output=True, text=True)
    report.write_text(result.stdout, encoding="utf-8")
    report.with_suffix(".stderr.log").write_text(result.stderr, encoding="utf-8")
    if result.returncode not in (0, 1):
        raise RuntimeError(f"cargo audit scanner failed (exit {result.returncode}); see {report.with_suffix('.stderr.log')}")
    try:
        data = json.loads(result.stdout)
        vulnerabilities = data["vulnerabilities"]["list"]
        warnings = data["warnings"]
        if not isinstance(vulnerabilities, list) or not isinstance(warnings, dict):
            raise ValueError("Invalid report collections")
        if data["vulnerabilities"]["count"] != len(vulnerabilities):
            raise ValueError("Inconsistent vulnerability count")
        if data["vulnerabilities"]["found"] != bool(vulnerabilities):
            raise ValueError("Inconsistent vulnerability status")
        if "database" not in data or "lockfile" not in data:
            raise ValueError("Incomplete scanner report")
        if result.returncode == 1 and not vulnerabilities:
            raise ValueError("Scanner exit 1 without vulnerability findings")
    except (ValueError, KeyError, TypeError) as error:
        raise RuntimeError(f"Unusable cargo audit JSON: {error}") from error
    emit("### Rust dependency audit")
    emit(f"Vulnerabilities: **{len(vulnerabilities)}**; informational warnings: **{sum(len(v) for v in warnings.values())}**.")
    emit(f"Existing scoped exception: `{RSA_EXCEPTION}` (Tor signature-verification use; not private-key decryption).")
    for kind, items in [("vulnerability", vulnerabilities), *warnings.items()]:
        for item in items:
            package = item["package"]
            advisory = item.get("advisory") or {}
            text = (f"{kind}: {package['name']} {package['version']} — "
                    f"{advisory.get('id', 'no advisory ID')}: {advisory.get('title', kind)}")
            emit("- " + text)
            # Visible warnings, never blanket --ignore or pretend maintenance warnings vanished.
            escaped = text.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
            print(f"::warning::{escaped}", flush=True)
    emit(f"Scanner completed (exit {result.returncode}). JSON report: `{report.name}`.")
    if vulnerabilities:
        emit("Unresolved vulnerabilities block release." if strict else "Advisory-only policy: findings are reported, not a build failure.")
    return 1 if vulnerabilities and strict else 0


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--crate", type=pathlib.Path, default=pathlib.Path("native/aether/aether"))
    parser.add_argument("--report", type=pathlib.Path, required=True)
    parser.add_argument("--strict", action="store_true", help="Fail on unresolved vulnerabilities, not maintenance warnings")
    args = parser.parse_args()
    try:
        code = audit(args.crate.resolve(), args.report.resolve(), args.strict)
    except (OSError, RuntimeError, KeyError, TypeError) as error:
        emit(f"::error::Rust audit did not complete: {error}")
        code = 2
    raise SystemExit(code)
