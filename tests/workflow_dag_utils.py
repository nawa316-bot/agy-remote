"""Shared GitHub Actions workflow YAML subset parser and DAG validator.

Single-owner module per ADR-006 §3 (owned by DevOps, imported by QA & DevOps).
Pure Python 3 standard library — deterministic and zero third-party dependencies.

Minimum contract API (ADR-006 §3):
  - load_workflow(path) -> dict
  - job_needs(workflow, job_id) -> list[str]
  - effective_permissions(workflow, job_id) -> dict[str, str]
  - has_dependency_path(workflow, upstream, downstream) -> bool
  - validate_needs_dag(workflow) -> list[str]
"""

from __future__ import annotations

import re
from pathlib import Path
from typing import Any


class WorkflowParseError(ValueError):
    """Raised when a workflow YAML file contains unsupported or invalid constructs."""


_UNSUPPORTED_YAML_RE = re.compile(r"(^|\s)(<<\s*:|&[A-Za-z0-9_-]+|\*[A-Za-z0-9_-]+)")
_KEY_VAL_RE = re.compile(r'^("([^"]+)"|\'([^\']+)\'|([A-Za-z0-9_.-]+))\s*:(?:\s+(.*))?$')


def _strip_inline_comment(value: str) -> str:
    in_single = False
    in_double = False
    for idx, ch in enumerate(value):
        if ch == "'" and not in_double:
            in_single = not in_single
        elif ch == '"' and not in_single:
            in_double = not in_double
        elif ch == "#" and not in_single and not in_double:
            if idx == 0 or value[idx - 1].isspace():
                return value[:idx].rstrip()
    return value.rstrip()


def _parse_scalar(raw: str) -> Any:
    val = _strip_inline_comment(raw.strip())
    if not val:
        return ""
    if (val.startswith('"') and val.endswith('"')) or (val.startswith("'") and val.endswith("'")):
        return val[1:-1]
    if val.startswith("[") and val.endswith("]"):
        inner = val[1:-1].strip()
        if not inner:
            return []
        return [_parse_scalar(part) for part in inner.split(",")]
    if val.startswith("{") and val.endswith("}"):
        inner = val[1:-1].strip()
        if not inner:
            return {}
        out: dict[str, Any] = {}
        for item in inner.split(","):
            if ":" not in item:
                raise WorkflowParseError(f"Unsupported flow mapping entry: {item!r}")
            k, v = item.split(":", 1)
            out[str(_parse_scalar(k))] = _parse_scalar(v)
        return out
    low = val.lower()
    if low == "true":
        return True
    if low == "false":
        return False
    if low in ("null", "~"):
        return None
    if re.fullmatch(r"-?[0-9]+", val):
        return int(val)
    return val


def _extract_key_value(content: str, line_no: int) -> tuple[str, str | None]:
    match = _KEY_VAL_RE.match(content)
    if not match:
        raise WorkflowParseError(f"Line {line_no}: unsupported YAML mapping syntax: {content!r}")
    key = match.group(2) or match.group(3) or match.group(4)
    rest = match.group(5)
    return key, rest


def _parse_block(lines: list[tuple[int, int, str]], start: int, base_indent: int) -> tuple[Any, int]:
    if start >= len(lines):
        return {}, start

    _, first_indent, first_content = lines[start]
    if first_indent < base_indent:
        return {}, start

    if first_content.startswith("- ") or first_content == "-":
        return _parse_list(lines, start, first_indent)
    return _parse_mapping(lines, start, first_indent)


def _parse_list(lines: list[tuple[int, int, str]], start: int, list_indent: int) -> tuple[list[Any], int]:
    items: list[Any] = []
    idx = start
    while idx < len(lines):
        line_no, indent, content = lines[idx]
        if indent < list_indent:
            break
        if indent > list_indent:
            raise WorkflowParseError(f"Line {line_no}: unexpected indentation inside list.")
        if not (content.startswith("- ") or content == "-"):
            break

        item_rest = content[2:].strip() if content.startswith("- ") else ""
        if not item_rest:
            idx += 1
            if idx < len(lines) and lines[idx][1] > list_indent:
                child, idx = _parse_block(lines, idx, lines[idx][1])
                items.append(child)
            else:
                items.append(None)
            continue

        # Check if list item starts an inline mapping like `- name: Foo`
        if _KEY_VAL_RE.match(item_rest) and not item_rest.startswith(('"', "'")):
            item_indent = list_indent + 2
            synthetic_lines = [(line_no, item_indent, item_rest)]
            idx += 1
            while idx < len(lines) and lines[idx][1] >= item_indent:
                synthetic_lines.append(lines[idx])
                idx += 1
            mapping, _ = _parse_mapping(synthetic_lines, 0, item_indent)
            items.append(mapping)
        else:
            items.append(_parse_scalar(item_rest))
            idx += 1
    return items, idx


def _parse_mapping(lines: list[tuple[int, int, str]], start: int, map_indent: int) -> tuple[dict[str, Any], int]:
    result: dict[str, Any] = {}
    idx = start
    while idx < len(lines):
        line_no, indent, content = lines[idx]
        if indent < map_indent:
            break
        if indent > map_indent:
            raise WorkflowParseError(f"Line {line_no}: unexpected indentation {indent} > {map_indent}.")
        if content.startswith("- ") or content == "-":
            break

        key, rest = _extract_key_value(content, line_no)
        idx += 1

        if rest is None or rest.strip() == "" or rest.strip().startswith("#"):
            if idx < len(lines) and lines[idx][1] > map_indent:
                child, idx = _parse_block(lines, idx, lines[idx][1])
                result[key] = child
            else:
                result[key] = None
        else:
            stripped = _strip_inline_comment(rest.strip())
            if stripped in ("|", "|-", "|+", ">", ">-", ">+"):
                block_lines: list[str] = []
                while idx < len(lines) and lines[idx][1] > map_indent:
                    block_lines.append(lines[idx][2])
                    idx += 1
                result[key] = "\n".join(block_lines)
            else:
                result[key] = _parse_scalar(stripped)
    return result, idx


def parse_workflow_text(text: str) -> dict[str, Any]:
    """Parse a GitHub Actions workflow YAML subset string into a nested dict."""
    raw_lines = text.splitlines()
    parsed_lines: list[tuple[int, int, str]] = []
    in_block_scalar = False
    block_parent_indent = -1

    for line_no, raw in enumerate(raw_lines, start=1):
        if "\t" in raw[: len(raw) - len(raw.lstrip(" \t"))]:
            raise WorkflowParseError(f"Line {line_no}: tab indentation is not supported.")

        stripped = raw.strip()
        if not stripped:
            continue

        indent = len(raw) - len(raw.lstrip(" "))
        if in_block_scalar:
            if indent > block_parent_indent:
                parsed_lines.append((line_no, indent, raw[block_parent_indent + 2 :] if len(raw) > block_parent_indent + 2 else stripped))
                continue
            in_block_scalar = False
            block_parent_indent = -1

        if stripped.startswith("#"):
            continue

        if _UNSUPPORTED_YAML_RE.search(stripped):
            raise WorkflowParseError(
                f"Line {line_no}: unsupported YAML feature (anchor/alias/merge key): {stripped!r}"
            )

        parsed_lines.append((line_no, indent, stripped))
        if re.search(r":\s*[|>][+-]?\s*(#.*)?$", stripped):
            in_block_scalar = True
            block_parent_indent = indent

    if not parsed_lines:
        raise WorkflowParseError("Workflow YAML is empty.")

    data, next_idx = _parse_mapping(parsed_lines, 0, parsed_lines[0][1])
    if next_idx != len(parsed_lines):
        raise WorkflowParseError(f"Unparsed trailing YAML content at line {parsed_lines[next_idx][0]}.")
    if not isinstance(data, dict):
        raise WorkflowParseError("Workflow root must be a YAML mapping.")
    return data


def load_workflow(path: str | Path) -> dict[str, Any]:
    """Load and parse a GitHub Actions workflow file."""
    wf_path = Path(path)
    if not wf_path.is_file():
        raise WorkflowParseError(f"Workflow file not found: {wf_path}")
    return parse_workflow_text(wf_path.read_text(encoding="utf-8"))


def validate_main_only_triggers(workflow: dict[str, Any]) -> bool:
    """Validate the finalized AC-CI-03/04 trigger contract for build.yml.

    Required:
      - on.push.branches == ["main"]
      - on.pull_request.branches == ["main"]
      - on.pull_request.types == ["opened", "synchronize", "reopened"]
      - no pull_request_target
      - no legacy branch names
    """
    def _as_list(value):
        if value is None:
            return []
        if isinstance(value, (list, tuple)):
            return [str(v).strip() for v in value]
        return [p.strip() for p in str(value).strip("[]").split(",") if p.strip()]

    triggers = workflow.get("on")
    if not isinstance(triggers, dict):
        raise AssertionError("on: harus berupa mapping")
    if "push" not in triggers:
        raise AssertionError("on.push wajib ada")
    if "pull_request" not in triggers:
        raise AssertionError("on.pull_request wajib ada")
    if "pull_request_target" in triggers:
        raise AssertionError("pull_request_target dilarang")

    push_cfg = triggers.get("push")
    if not isinstance(push_cfg, dict):
        raise AssertionError("on.push harus berupa mapping")
    push_branches = _as_list(push_cfg.get("branches"))
    if push_branches != ["main"]:
        raise AssertionError(f"on.push.branches harus tepat ['main'], dapat {push_branches}")

    pr_cfg = triggers.get("pull_request")
    if not isinstance(pr_cfg, dict):
        raise AssertionError("on.pull_request harus berupa mapping")
    pr_branches = _as_list(pr_cfg.get("branches"))
    if pr_branches != ["main"]:
        raise AssertionError(f"on.pull_request.branches harus tepat ['main'], dapat {pr_branches}")

    pr_types = _as_list(pr_cfg.get("types"))
    expected_types = ["opened", "synchronize", "reopened"]
    if pr_types != expected_types:
        raise AssertionError(f"on.pull_request.types harus tepat {expected_types}, dapat {pr_types}")
    if "closed" in pr_types:
        raise AssertionError("closed tidak boleh dipakai; merge tercakup oleh push main")

    for forbidden in ("develop", "feat", "fix", "master"):
        for branch in push_branches + pr_branches:
            if forbidden in branch:
                raise AssertionError(f"branch terlarang terdaftar di trigger: {forbidden}")
    return True


def job_needs(workflow: dict[str, Any], job_id: str) -> list[str]:
    """Return normalized list of direct upstream job IDs for `job_id`."""
    jobs = workflow.get("jobs")
    if not isinstance(jobs, dict) or job_id not in jobs:
        raise KeyError(f"Job '{job_id}' not found in workflow.")
    job = jobs[job_id]
    if not isinstance(job, dict):
        raise WorkflowParseError(f"Job '{job_id}' must be a mapping.")
    raw_needs = job.get("needs")
    if raw_needs is None:
        return []
    if isinstance(raw_needs, str):
        return [raw_needs]
    if isinstance(raw_needs, list):
        if not all(isinstance(item, str) for item in raw_needs):
            raise WorkflowParseError(f"Job '{job_id}' needs must contain strings only.")
        return list(raw_needs)
    raise WorkflowParseError(f"Job '{job_id}' has unsupported 'needs' type: {type(raw_needs).__name__}")


def _normalize_permissions(raw_perms: Any, scope_label: str) -> dict[str, str]:
    if raw_perms is None:
        return {}
    if isinstance(raw_perms, str):
        low = raw_perms.strip().lower()
        if low in ("read-all", "write-all"):
            return {low: low}
        raise WorkflowParseError(f"Unsupported permissions shorthand in {scope_label}: {raw_perms!r}")
    if isinstance(raw_perms, dict):
        out: dict[str, str] = {}
        for k, v in raw_perms.items():
            if not isinstance(k, str) or not isinstance(v, str):
                raise WorkflowParseError(f"Invalid permission entry in {scope_label}: {k!r}: {v!r}")
            out[k] = v
        return out
    raise WorkflowParseError(f"Unsupported permissions structure in {scope_label}: {type(raw_perms).__name__}")


def effective_permissions(workflow: dict[str, Any], job_id: str) -> dict[str, str]:
    """Compute effective GitHub Actions permissions for `job_id`.

    Per GitHub Actions semantics (and ADR-006 §3), a job-level `permissions`
    declaration replaces the workflow-level default rather than merging with it.
    """
    jobs = workflow.get("jobs")
    if not isinstance(jobs, dict) or job_id not in jobs:
        raise KeyError(f"Job '{job_id}' not found in workflow.")
    job = jobs[job_id]
    if not isinstance(job, dict):
        raise WorkflowParseError(f"Job '{job_id}' must be a mapping.")

    if "permissions" in job:
        return _normalize_permissions(job["permissions"], f"job '{job_id}'")
    return _normalize_permissions(workflow.get("permissions"), "workflow")


def validate_needs_dag(workflow: dict[str, Any]) -> list[str]:
    """Validate that `jobs.*.needs` forms an acyclic DAG referencing existing jobs.

    Returns a deterministic topological order of job IDs, or raises WorkflowParseError.
    """
    jobs = workflow.get("jobs")
    if not isinstance(jobs, dict) or not jobs:
        raise WorkflowParseError("Workflow must define at least one job under 'jobs'.")

    deps: dict[str, list[str]] = {}
    for jid in jobs:
        needs = job_needs(workflow, jid)
        for upstream in needs:
            if upstream not in jobs:
                raise WorkflowParseError(
                    f"Job '{jid}' depends on unknown job '{upstream}'."
                )
            if upstream == jid:
                raise WorkflowParseError(f"Job '{jid}' cannot depend on itself.")
        deps[jid] = needs

    # Kahn's algorithm for cycle detection & topological ordering
    in_degree = {jid: len(deps[jid]) for jid in jobs}
    dependents: dict[str, list[str]] = {jid: [] for jid in jobs}
    for jid, needs in deps.items():
        for upstream in needs:
            dependents[upstream].append(jid)

    ready = sorted(jid for jid, deg in in_degree.items() if deg == 0)
    order: list[str] = []
    while ready:
        current = ready.pop(0)
        order.append(current)
        for nxt in dependents[current]:
            in_degree[nxt] -= 1
            if in_degree[nxt] == 0:
                ready.append(nxt)
        ready.sort()

    if len(order) != len(jobs):
        cyclic = sorted(jid for jid, deg in in_degree.items() if deg > 0)
        raise WorkflowParseError(f"Cycle detected in workflow jobs DAG: {cyclic}")
    return order


def has_dependency_path(workflow: dict[str, Any], upstream: str, downstream: str) -> bool:
    """Return True iff `downstream` transitively depends on `upstream` via `needs`."""
    validate_needs_dag(workflow)
    jobs = workflow.get("jobs", {})
    if upstream not in jobs:
        raise KeyError(f"Job '{upstream}' not found in workflow.")
    if downstream not in jobs:
        raise KeyError(f"Job '{downstream}' not found in workflow.")
    if upstream == downstream:
        return False

    visited: set[str] = set()
    stack = list(job_needs(workflow, downstream))
    while stack:
        node = stack.pop()
        if node == upstream:
            return True
        if node not in visited:
            visited.add(node)
            stack.extend(job_needs(workflow, node))
    return False
