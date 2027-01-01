#!/usr/bin/env python3
"""Release version resolver and fail-closed APK metadata verifier for AGY Remote.

Implements ADR-006 §4 (Android Version Parity Gate) and ADR-006 Addendum A
(deterministic versionCode allocation) using Python 3 stdlib only:
  - Strict SemVer tag parsing: ^v(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)$
  - Monotonic versionCode lookup from .github/release-versions.json
  - Optional deterministic allocation (--auto-allocate) when a tag is not reserved yet
  - Fail-closed validation of AGP output-metadata.json

CLI INVARIANT (flag parity, ADR-006 Addendum A R-A6): every invocation of this
script inside .github/workflows/*.yml MUST pass the identical flag set
(--tag ... --auto-allocate). Reserved entries always win over allocation.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
from pathlib import Path

SEMVER_TAG_RE = re.compile(r"^v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$")
MAX_PLAY_VERSION_CODE = 2_100_000_000
DEFAULT_MANIFEST = Path(__file__).resolve().parent.parent / "release-versions.json"

VERSION_CODE_SOURCE_RESERVED = "reserved"
VERSION_CODE_SOURCE_ALLOCATED = "auto-allocated"


class ReleaseResolutionError(ValueError):
    """Raised when release tag, version floor, or APK metadata fails validation."""


def parse_release_tag(tag: str) -> str:
    cleaned = (tag or "").strip()
    match = SEMVER_TAG_RE.match(cleaned)
    if not match:
        raise ReleaseResolutionError(
            f"Invalid release tag '{tag}': must match strict SemVer vMAJOR.MINOR.PATCH "
            "(no leading zeros, prerelease, or build metadata)."
        )
    return cleaned[1:]


def load_version_manifest(manifest_path: Path) -> dict:
    if not manifest_path.is_file():
        raise ReleaseResolutionError(f"Version manifest not found: {manifest_path}")
    try:
        data = json.loads(manifest_path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        raise ReleaseResolutionError(f"Failed to parse version manifest {manifest_path}: {exc}") from exc
    if not isinstance(data, dict):
        raise ReleaseResolutionError("Version manifest root must be a JSON object.")
    return data


def _validate_manifest(manifest: dict) -> dict:
    app_id = manifest.get("applicationId")
    if not isinstance(app_id, str) or not app_id.strip():
        raise ReleaseResolutionError("Manifest missing non-empty 'applicationId'.")

    baseline = manifest.get("baselineVersionCode")
    last_distributed = manifest.get("lastDistributedVersionCode")
    max_code = manifest.get("maxVersionCode", MAX_PLAY_VERSION_CODE)
    releases = manifest.get("releases")

    for field_name, val in (
        ("baselineVersionCode", baseline),
        ("lastDistributedVersionCode", last_distributed),
        ("maxVersionCode", max_code),
    ):
        if isinstance(val, bool) or not isinstance(val, int):
            raise ReleaseResolutionError(f"Manifest field '{field_name}' must be an integer.")

    if baseline < 1 or max_code > MAX_PLAY_VERSION_CODE or baseline > max_code:
        raise ReleaseResolutionError(
            f"Invalid versionCode bounds: baseline={baseline}, max={max_code}."
        )
    if last_distributed < 0:
        raise ReleaseResolutionError("lastDistributedVersionCode must be >= 0.")
    if not isinstance(releases, dict):
        raise ReleaseResolutionError("Manifest 'releases' must be a JSON object mapping tag -> versionCode.")

    seen_codes: dict[int, str] = {}
    for reserved_tag, reserved_code in releases.items():
        if isinstance(reserved_code, bool) or not isinstance(reserved_code, int) or reserved_code < 1:
            raise ReleaseResolutionError(
                f"Reserved versionCode for '{reserved_tag}' must be a positive integer."
            )
        if reserved_code in seen_codes:
            raise ReleaseResolutionError(
                f"Duplicate versionCode {reserved_code} reserved for "
                f"'{seen_codes[reserved_code]}' and '{reserved_tag}'."
            )
        seen_codes[reserved_code] = reserved_tag

    return {
        "applicationId": app_id,
        "baselineVersionCode": baseline,
        "lastDistributedVersionCode": last_distributed,
        "maxVersionCode": max_code,
        "releases": releases,
    }


def allocate_version_code(manifest: dict) -> int:
    """Deterministically allocate the next free versionCode.

    Rule: max(lastDistributedVersionCode, every reserved versionCode) + 1.
    Fail-closed when the result leaves the [baseline, maxVersionCode] window.
    """
    normalized = _validate_manifest(manifest)
    highest = max(
        [normalized["lastDistributedVersionCode"]] + list(normalized["releases"].values())
    )
    candidate = highest + 1
    if candidate < normalized["baselineVersionCode"]:
        candidate = normalized["baselineVersionCode"]
    if candidate > normalized["maxVersionCode"]:
        raise ReleaseResolutionError(
            f"Cannot allocate versionCode: next candidate {candidate} exceeds "
            f"maxVersionCode {normalized['maxVersionCode']}."
        )
    if candidate in normalized["releases"].values():
        raise ReleaseResolutionError(
            f"Allocation collision: versionCode {candidate} is already reserved."
        )
    return candidate


def resolve_release(
    tag: str,
    manifest_path: Path = DEFAULT_MANIFEST,
    auto_allocate: bool = False,
) -> dict[str, object]:
    version_name = parse_release_tag(tag)
    manifest = _validate_manifest(load_version_manifest(manifest_path))

    if tag in manifest["releases"]:
        version_code = manifest["releases"][tag]
        source = VERSION_CODE_SOURCE_RESERVED
    elif auto_allocate:
        version_code = allocate_version_code(manifest)
        source = VERSION_CODE_SOURCE_ALLOCATED
    else:
        raise ReleaseResolutionError(
            f"Release tag '{tag}' is not reserved in {manifest_path.name}. "
            "Reserve a unique monotonic versionCode in a reviewed PR before tagging, "
            "or re-run with --auto-allocate."
        )

    if version_code < manifest["baselineVersionCode"]:
        raise ReleaseResolutionError(
            f"Allocated versionCode {version_code} for '{tag}' is below "
            f"baselineVersionCode {manifest['baselineVersionCode']}."
        )
    if version_code <= manifest["lastDistributedVersionCode"]:
        raise ReleaseResolutionError(
            f"Allocated versionCode {version_code} for '{tag}' is not strictly greater than "
            f"lastDistributedVersionCode {manifest['lastDistributedVersionCode']}."
        )
    if version_code > manifest["maxVersionCode"]:
        raise ReleaseResolutionError(
            f"Allocated versionCode {version_code} exceeds maxVersionCode {manifest['maxVersionCode']}."
        )

    return {
        "tag": tag,
        "application_id": manifest["applicationId"],
        "version_name": version_name,
        "version_code": version_code,
        "version_code_source": source,
    }


def verify_output_metadata(
    metadata_path: Path,
    expected_app_id: str,
    expected_version_name: str,
    expected_version_code: int,
) -> dict[str, object]:
    if not metadata_path.is_file():
        raise ReleaseResolutionError(
            f"Fail-closed: output-metadata.json not found at '{metadata_path}'."
        )
    try:
        raw = metadata_path.read_text(encoding="utf-8")
        data = json.loads(raw)
    except (OSError, json.JSONDecodeError) as exc:
        raise ReleaseResolutionError(f"Fail-closed: invalid output-metadata.json: {exc}") from exc

    if not isinstance(data, dict):
        raise ReleaseResolutionError("Fail-closed: output-metadata.json root must be an object.")

    actual_app_id = data.get("applicationId")
    if actual_app_id != expected_app_id:
        raise ReleaseResolutionError(
            f"applicationId mismatch: expected '{expected_app_id}', got '{actual_app_id}'."
        )

    elements = data.get("elements")
    if not isinstance(elements, list) or len(elements) != 1:
        raise ReleaseResolutionError(
            f"Fail-closed: expected exactly 1 APK element in output-metadata.json, found {elements!r}."
        )

    elem = elements[0]
    if not isinstance(elem, dict):
        raise ReleaseResolutionError("Fail-closed: APK element entry must be an object.")

    actual_version_name = elem.get("versionName")
    actual_version_code = elem.get("versionCode")
    output_file = elem.get("outputFile")

    if actual_version_name != expected_version_name:
        raise ReleaseResolutionError(
            f"versionName mismatch: expected '{expected_version_name}', got '{actual_version_name}'."
        )
    if isinstance(actual_version_code, bool) or actual_version_code != expected_version_code:
        raise ReleaseResolutionError(
            f"versionCode mismatch: expected {expected_version_code}, got {actual_version_code!r}."
        )
    if not isinstance(output_file, str) or not output_file.strip():
        raise ReleaseResolutionError("Fail-closed: outputFile missing in output-metadata.json.")

    return {
        "application_id": actual_app_id,
        "version_name": actual_version_name,
        "version_code": actual_version_code,
        "output_file": output_file,
    }


def write_github_output(outputs: dict[str, object], github_output_path: str | None) -> None:
    if not github_output_path:
        return
    with Path(github_output_path).open("a", encoding="utf-8") as fh:
        for key, value in outputs.items():
            fh.write(f"{key}={value}\n")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="AGY Remote release version & metadata gate")
    parser.add_argument("--tag", required=True, help="Git release tag (e.g., v1.0.0)")
    parser.add_argument(
        "--manifest",
        type=Path,
        default=DEFAULT_MANIFEST,
        help="Path to release-versions.json",
    )
    parser.add_argument(
        "--auto-allocate",
        action="store_true",
        help="Allocate the next free versionCode when the tag is not reserved yet "
             "(reserved entries always take priority).",
    )
    parser.add_argument(
        "--verify-metadata",
        type=Path,
        default=None,
        help="Optional path to AGP output-metadata.json for fail-closed verification",
    )
    parser.add_argument(
        "--github-output",
        default=os.environ.get("GITHUB_OUTPUT"),
        help="Optional GITHUB_OUTPUT file path",
    )
    args = parser.parse_args(argv)

    try:
        resolved = resolve_release(args.tag, args.manifest, auto_allocate=args.auto_allocate)
        if args.verify_metadata is not None:
            verified = verify_output_metadata(
                args.verify_metadata,
                expected_app_id=str(resolved["application_id"]),
                expected_version_name=str(resolved["version_name"]),
                expected_version_code=int(resolved["version_code"]),
            )
            print(json.dumps({"resolved": resolved, "verified_metadata": verified}, indent=2))
        else:
            write_github_output(resolved, args.github_output)
            print(json.dumps(resolved, indent=2))
        return 0
    except ReleaseResolutionError as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
