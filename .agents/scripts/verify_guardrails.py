#!/usr/bin/env python3
"""BoviniShell fast workspace guardrail check for Antigravity Stop hook (<50ms).

Validates static architectural redlines (matching ArchitectureComplianceTest),
sanitized JSON templates, and i18n 1:1 bundle + I18nKeys.java synchronization.
"""
import json
import re
import sys
from pathlib import Path


def parse_prop_keys(path: Path) -> set[str]:
    keys: set[str] = set()
    if not path.is_file():
        return keys
    for raw in path.read_text(encoding="utf-8", errors="ignore").splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        keys.add(line.split("=", 1)[0].strip())
    return keys


def run_checks(repo_root: Path) -> list[str]:
    violations: list[str] = []
    main_java = repo_root / "src/main/java/com/jgl/bovinishell"
    if not main_java.is_dir():
        return violations

    # 1. Forbidden legacy classes & split util package
    forbidden = [
        main_java / "util",
        main_java / "config/AppConfigManager.java",
        main_java / "config/SessionManager.java",
        main_java / "config/HistoryManager.java",
        main_java / "config/ProjectManager.java",
        main_java / "config/ScriptManager.java",
        main_java / "ui/TerminalWallpaperRenderer.java",
        main_java / "ui/dialog/KeyManagerDialog.java",
        repo_root / ".master.key",
        repo_root / "src/main/resources/json/.master.key",
    ]
    for f in forbidden:
        if f.exists():
            violations.append(f"Forbidden path exists: {f.relative_to(repo_root)}")

    # 2. Static source hygiene & UI weak EventBus rule
    ui_root = main_java / "ui"
    for java_file in main_java.rglob("*.java"):
        rel = java_file.relative_to(repo_root)
        in_ui = ui_root in java_file.parents
        lines = java_file.read_text(encoding="utf-8", errors="ignore").splitlines()
        for idx, raw in enumerate(lines, start=1):
            trimmed = raw.strip()
            if not trimmed.startswith(("*", "/*")):
                if ".printStackTrace()" in trimmed:
                    violations.append(f"{rel}:{idx} uses forbidden .printStackTrace()")
                if "System.out.print" in trimmed or "System.err.print" in trimmed:
                    violations.append(f"{rel}:{idx} uses forbidden System.out/err.print*")
                if "// TODO" in trimmed or "// FIXME" in trimmed:
                    violations.append(f"{rel}:{idx} leaves unresolved TODO/FIXME")
            if in_ui and not trimmed.startswith(("//", "*")) and "EventBusManager.subscribe(" in trimmed:
                violations.append(f"{rel}:{idx} UI class must use EventBusManager.subscribeWeak(...)")
            if len(violations) >= 10:
                return violations

    # 3. i18n 1:1 parity & I18nKeys.java sync
    en_path = repo_root / "src/main/resources/messages.properties"
    zh_path = repo_root / "src/main/resources/messages_zh_CN.properties"
    keys_java = main_java / "config/I18nKeys.java"
    en_keys = parse_prop_keys(en_path)
    zh_keys = parse_prop_keys(zh_path)
    only_en = sorted(en_keys - zh_keys)
    only_zh = sorted(zh_keys - en_keys)
    if only_en:
        violations.append(f"Keys missing in messages_zh_CN.properties: {', '.join(only_en[:5])}")
    if only_zh:
        violations.append(f"Keys missing in messages.properties: {', '.join(only_zh[:5])}")
    if keys_java.is_file() and en_keys:
        java_vals = set(re.findall(r'^\s*String\s+[A-Z0-9_]+\s*=\s*"([^"]+)";', keys_java.read_text(encoding="utf-8"), re.M))
        if java_vals != en_keys:
            diff = sorted((en_keys - java_vals) | (java_vals - en_keys))
            violations.append(
                f"I18nKeys.java out of sync with messages.properties ({len(diff)} key(s), e.g. {', '.join(diff[:4])}); run 'sh sh/generate_i18n_keys.sh'"
            )

    # 4. Sanitized JSON templates check
    json_tpl_dir = repo_root / "src/main/resources/json"
    for empty_tpl in ["notifications.json", "sessions.json", "key_management.json"]:
        p = json_tpl_dir / empty_tpl
        if p.is_file() and p.read_text(encoding="utf-8", errors="ignore").strip() != "[]":
            violations.append(f"src/main/resources/json/{empty_tpl} must remain an empty array []")

    return violations


def main() -> None:
    try:
        raw_input = sys.stdin.read().strip()
        payload = json.loads(raw_input) if raw_input else {}
        if payload.get("continuationActive") or payload.get("terminationReason", "NO_TOOL_CALL") != "NO_TOOL_CALL":
            print(json.dumps({"decision": "allow"}))
            return

        repo_root = Path(__file__).resolve().parents[2]
        violations = run_checks(repo_root)
        if violations:
            msg = "BoviniShell workspace guardrail check detected issue(s); please resolve before completing:\n- " + "\n- ".join(violations[:8])
            print(json.dumps({"decision": "continue", "reason": msg}))
        else:
            print(json.dumps({"decision": "allow"}))
    except Exception:
        # Fail open so hook issues never block the user
        print(json.dumps({"decision": "allow"}))


if __name__ == "__main__":
    main()
