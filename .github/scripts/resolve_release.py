#!/usr/bin/env python3
"""Release version resolver and fail-closed APK metadata verifier for AGY Remote.

Implements ADR-006 §4 (Android Version Parity Gate) using Python 3 stdlib only:
  - Strict SemVer tag parsing: ^v(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)$
  - Monotonic versionCode lookup from .github/release-versions.json
  - Fail-closed validation of AGP output-metadata.json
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


def resolve_release(tag: str, manifest_path: Path = DEFAULT_MANIFEST) -> dict[str, object]:
    version_name = parse_release_tag(tag)
    manifest = load_version_manifest(manifest_path)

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

    if tag not in releases:
        raise ReleaseResolutionError(
            f"Release tag '{tag}' is not reserved in {manifest_path.name}. "
            "Reserve a unique monotonic versionCode in a reviewed PR before tagging."
        )

    # Ensure all reserved versionCodes are unique positive integers (prevents reuse across tags).
    seen_codes: dict[int, str] = {}
    for reserved_tag, reserved_code in releases.items():
        if isinstance(reserved_code, bool) or not isinstance(reserved_code, int) or reserved_code < 1:
            raise ReleaseResolutionError(
                f"Reserved versionCode for '{reserved_tag}' must be a positive integer."
            )
        if reserved_code in seen_codes:
            raise ReleaseResolutionError(
                f"Duplicate versionCode {reserved_code} reserved for '{seen_codes[reserved_tag]}' and '{reserved_tag}'."
            )
        seen_codes[reserved_code] = reserved_tag

    version_code = releases[tag]
    if version_code < baseline:
        raise ReleaseResolutionError(
            f"Allocated versionCode {version_code} for '{tag}' is below baselineVersionCode {baseline}."
        )
    if version_code <= last_distributed:
        raise ReleaseResolutionError(
            f"Allocated versionCode {version_code} for '{tag}' is not strictly greater than "
            f"lastDistributedVersionCode {last_distributed}."
        )
    if version_code > max_code:
        raise ReleaseResolutionError(
            f"Allocated versionCode {version_code} exceeds maxVersionCode {max_code}."
        )

    return {
        "tag": tag,
        "application_id": app_id,
        "version_name": version_name,
        "version_code": version_code,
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
        resolved = resolve_release(args.tag, args.manifest)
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
