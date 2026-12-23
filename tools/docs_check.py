#!/usr/bin/env python3
"""Development-doc consistency check for Fly Me to the Mcoo.

Checks (fails with non-zero exit so it can gate commits / `gradle check`):
  0. Local-only internal docs (PLAN/REQUIREMENTS/GUI mapping/HiOrE preview/archive/evidence)
     are checked when present and skipped gracefully in a clean clone.
  1. gradle.properties mod_version follows <year>.<features>.<fixes>+<mc> and matches PLAN.md
     (when PLAN.md exists locally).
  2. No un-marked stale terms (Velocity / D12 / G7 / 跨服) or overturned facts
     (REPAIRING / 切子服 / 会同步 scoreboard tags) in active docs.
  3. D12 must not read "已确认" alongside "Velocity".
  4. REQUIREMENTS.md header carries a well-formed version (vX.Y); history lives in git log.
  5. Historical docs stay archived in docs/archive/ (not duplicated in root) and G1..G5 evidence exists.
  6. Table rows contain no accidental " || " concatenation.
  7. README.md does not reference internal development documents.
  8. Local .md file references in active docs resolve on disk (excluding planned/external docs).
  9. AGENTS.md §2 module boundary covers every module included by settings.gradle.
  10. V5 model-format upper bound matches FlyMeToTheMcoo.MAX_MODEL_FORMAT (no stale 4.10 cap).
  11. Every registered v4/<name> channel in VehicleProtocol.java / VehicleNetworking.java is
      listed in VEHICLE_PACK_SPEC.md §6.2 Payload 总表.
  12. VEHICLE_PACK_SPEC.md header/footer vX.Y（YYYY-MM-DD）markers agree.
  13. VehicleStore NBT keys/SCHEMA_VERSION match VEHICLE_PACK_SPEC.md §7.
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
ACTIVE_DOCS = [
    "AGENTS.md",
    "PLAN.md",
    "REQUIREMENTS.md",
    "HIORE_MODEL_PREVIEW.md",
    "GUI_DESIGN_MAPPING.md",
    "VEHICLE_PACK_SPEC.md",
]
# Internal docs are gitignored and kept locally: check them when present, skip in a clean clone.
LOCAL_INTERNAL_DOCS = {
    "PLAN.md",
    "REQUIREMENTS.md",
    "HIORE_MODEL_PREVIEW.md",
    "GUI_DESIGN_MAPPING.md",
}
# References to these paths may be dangling in a clean clone without being broken links.
LOCAL_INTERNAL_REF_RE = re.compile(
    r"^(?:PLAN\.md|REQUIREMENTS\.md|GUI_DESIGN_MAPPING\.md|HIORE_MODEL_PREVIEW\.md|GEMINI\.md)$"
    r"|^docs/(?:archive|evidence)/"
)
ARCHIVED_DOCS = [
    "FEASIBILITY.md",
    "HIORE_3D_PREVIEW_REQUIREMENTS.md",
]
PLANNED_OR_EXTERNAL_MD = {
    "ARCHITECTURE_INDEX.md",
    "DESIGN_SYSTEM.md",
}
PLANNED_EVIDENCE_RE = re.compile(r"^docs/evidence/(T\d+|Phase\d+).*\.md$")
errors = []
skipped_local_docs = []


def read(rel_path: str) -> str:
    return (ROOT / rel_path).read_text(encoding="utf-8")


def read_optional(rel_path: str) -> str | None:
    path = ROOT / rel_path
    return path.read_text(encoding="utf-8") if path.is_file() else None


def load_active_docs() -> dict[str, str]:
    """Load active docs. Missing local internal docs are skipped; public docs must exist."""
    texts = {}
    for fn in ACTIVE_DOCS:
        text = read_optional(fn)
        if text is not None:
            texts[fn] = text
        elif fn in LOCAL_INTERNAL_DOCS:
            skipped_local_docs.append(fn)
        else:
            errors.append(f"{fn}: 仓库公开文档缺失")
    return texts


ACTIVE_DOC_TEXTS = load_active_docs()


# 1) version format & single-source consistency (gradle.properties -> PLAN.md)
version = None
m = re.search(r"^mod_version=(.+)$", read("gradle.properties"), re.M)
if m:
    version = m.group(1).strip()
    if not re.match(r"^\d+\.\d+\.\d+\+.+$", version):
        errors.append(f"gradle.properties: mod_version '{version}' 不符合 <year>.<features>.<fixes>+<mc>")
else:
    errors.append("gradle.properties: 缺少 mod_version")

plan_text = ACTIVE_DOC_TEXTS.get("PLAN.md")
if plan_text is not None:
    plan_ver_line = next((l for l in plan_text.splitlines() if "当前版本" in l), "")
    if version and version not in plan_ver_line:
        errors.append(f"PLAN.md 的“当前版本”未包含 gradle.properties 中的 {version}")

# 2) stale terms & overturned technical facts across all active docs (skip dated history rows)
ALLOW_CROSS_SERVER = ["作废", "取消", "不做跨服", "单一生存服", "仅保留历史", "历史", "不跨服"]
STALE_CROSS_SERVER = re.compile(r"Velocity|D12|G7|跨服")
OVERTURNED_FACTS = re.compile(r"\bREPAIRING\b|切子服|会同步\s*scoreboard\s*tags")

for fn, text in ACTIVE_DOC_TEXTS.items():
    for i, line in enumerate(text.splitlines(), 1):
        s = line.strip()
        if s.startswith("| 2026-"):
            continue
        if STALE_CROSS_SERVER.search(line) and not any(a in line for a in ALLOW_CROSS_SERVER):
            errors.append(f"{fn}:{i}: 过时词未标注作废 -> {s[:80]}")
        if OVERTURNED_FACTS.search(line):
            errors.append(f"{fn}:{i}: 包含已推翻旧结论 -> {s[:80]}")

# 3) D12 contradiction
for fn, text in ACTIVE_DOC_TEXTS.items():
    for i, line in enumerate(text.splitlines(), 1):
        if "Velocity" in line and "已确认" in line and "D12" in line:
            errors.append(f"{fn}:{i}: D12 仍写“已确认 Velocity”")

# 4) REQUIREMENTS.md header version is well formed (changelog now lives in git log)
req_text = ACTIVE_DOC_TEXTS.get("REQUIREMENTS.md")
if req_text is not None:
    req_ver_match = re.search(r"状态：\*\*v(\d+\.\d+)", req_text)
    if not req_ver_match:
        errors.append("REQUIREMENTS.md: 顶部缺少 '状态：**vX.Y' 版本标注")

# 5) archive cleanliness & G1..G5 evidence presence (local internal docs: skip if absent)
archive_dir = ROOT / "docs" / "archive"
if archive_dir.is_dir():
    for archived in ARCHIVED_DOCS:
        if (ROOT / archived).exists():
            errors.append(f"{archived} 应保留在 docs/archive/，不应留在根目录")
        if not (archive_dir / archived).is_file():
            errors.append(f"docs/archive/{archived} 缺失")
else:
    skipped_local_docs.append("docs/archive/")

ev = ROOT / "docs" / "evidence"
if ev.is_dir():
    names = [p.name.lower() for p in ev.glob("*")]
    gate_tokens = {
        "G1": ["g1"],
        "G2": ["g2"],
        "G3": ["g3"],
        "G4": ["g4-g5", "g4"],
        "G5": ["g4-g5", "g5"],
    }
    for gate, toks in gate_tokens.items():
        if not any(any(t in n for t in toks) for n in names):
            errors.append(f"docs/evidence 缺少 {gate} 的证据文件")
else:
    skipped_local_docs.append("docs/evidence/")

# 6) table " || " concatenation (only on Markdown table rows, not Java boolean expressions)
for fn, text in ACTIVE_DOC_TEXTS.items():
    for i, line in enumerate(text.splitlines(), 1):
        if line.lstrip().startswith("|") and " || " in line:
            errors.append(f"{fn}:{i}: 表格出现 ' || ' 拼接")

# 7) README.md must not reference internal dev docs
readme_text = read("README.md")
INTERNAL_REFS = re.compile(
    r"AGENTS\.md|PLAN\.md|REQUIREMENTS\.md|FEASIBILITY\.md|HIORE_MODEL_PREVIEW\.md|"
    r"HIORE_3D_PREVIEW_REQUIREMENTS\.md|HIORE_GUI_EXTENSION_REQUIREMENTS\.md|"
    r"VEHICLE_PACK_SPEC\.md|GUI_DESIGN_MAPPING\.md|Phase\s*\d"
)
for i, line in enumerate(readme_text.splitlines(), 1):
    if INTERNAL_REFS.search(line):
        errors.append(f"README.md:{i}: 用户文档不得引用内部开发文档或 Phase -> {line.strip()[:80]}")

# 8) backticked local .md references in active docs exist on disk (skip dated history rows)
MD_REF = re.compile(r"`([A-Za-z0-9_./-]+\.md)`")
for fn, text in ACTIVE_DOC_TEXTS.items():
    for i, line in enumerate(text.splitlines(), 1):
        if line.strip().startswith("| 2026-"):
            continue
        for ref in MD_REF.findall(line):
            if ref in PLANNED_OR_EXTERNAL_MD or PLANNED_EVIDENCE_RE.match(ref):
                continue
            if not (ROOT / ref).is_file():
                if LOCAL_INTERNAL_REF_RE.match(ref):
                    continue
                errors.append(f"{fn}:{i}: 引用了不存在的本地文档 `{ref}`")

# 9) AGENTS.md §2 module boundary must cover every settings.gradle include
settings_text = read("settings.gradle")
included_modules = sorted(set(re.findall(r"include\s+['\"]([^'\"]+)['\"]", settings_text)))
agents_text = ACTIVE_DOC_TEXTS.get("AGENTS.md", "")
if "## 2. 模块边界" not in agents_text:
    errors.append("AGENTS.md: 缺少 '## 2. 模块边界' 章节")
else:
    module_section = agents_text.split("## 2. 模块边界", 1)[1].split("\n---", 1)[0]
    for module in included_modules:
        if module not in module_section:
            errors.append(
                f"AGENTS.md §2 模块表缺少 settings.gradle include 的模块: {module}")

# 10) V5 model-format upper bound must match the code constant
flyme_text = read("flymetothemcoo-core/src/main/java/dev/flymetothemcoo/core/FlyMeToTheMcoo.java")
max_model_match = re.search(r'MAX_MODEL_FORMAT\s*=\s*"([^"]+)"', flyme_text)
max_model = max_model_match.group(1) if max_model_match else "unknown"
spec_text = read("VEHICLE_PACK_SPEC.md")
if not max_model_match:
    errors.append("FlyMeToTheMcoo.java: 缺少 MAX_MODEL_FORMAT 常量")
else:
    spec_lines = spec_text.splitlines()
    for i, line in enumerate(spec_lines, 1):
        if "4.10" in line and ("不支持" in line
                               or "4.0–4.10" in line or "4.0-4.10" in line):
            errors.append(
                f"VEHICLE_PACK_SPEC.md:{i}: 残留过期模型上限表述 -> {line.strip()[:80]}")
    v5_line = next((line for line in spec_lines if line.startswith("| V5 |")), "")
    if max_model not in v5_line:
        errors.append(
            f"VEHICLE_PACK_SPEC.md: V5 行未声明 MAX_MODEL_FORMAT={max_model}")

# 11) every registered v4 channel must be documented in §6.2 Payload 总表
payload_sources = [
    "flymetothemcoo-adapter-262/src/main/java/dev/flymetothemcoo/adapter262/net/VehicleProtocol.java",
    "flymetothemcoo-adapter-262/src/main/java/dev/flymetothemcoo/adapter262/VehicleNetworking.java",
    "flymetothemcoo-adapter-262/src/main/java/dev/flymetothemcoo/adapter262/PilotWheelFeedback.java",
]
registered_channels = set()
for source in payload_sources:
    registered_channels.update(re.findall(r'v4\("([a-z0-9_]+)"\)', read(source)))
payload_section = spec_text.split("### 6.2 Payload 总表", 1)
if len(payload_section) != 2:
    errors.append("VEHICLE_PACK_SPEC.md: 缺少 '### 6.2 Payload 总表'")
else:
    payload_table = payload_section[1].split("### 6.3", 1)[0]
    for channel in sorted(registered_channels):
        if f"`v4/{channel}`" not in payload_table:
            errors.append(
                f"VEHICLE_PACK_SPEC.md §6.2: 缺少已注册通道 v4/{channel}")

# 12) spec header/footer version markers must agree
version_markers = re.findall(r"v(\d+\.\d+)（(\d{4}-\d{2}-\d{2})）", spec_text)
if len(version_markers) >= 2 and version_markers[0] != version_markers[-1]:
    errors.append(
        "VEHICLE_PACK_SPEC.md: 页眉/页脚版本日期不一致 "
        f"{version_markers[0]} vs {version_markers[-1]}")

# 13) VehicleStore NBT keys and schema version must match §7
store_text = read(
    "flymetothemcoo-adapter-262/src/main/java/dev/flymetothemcoo/adapter262/store/VehicleStore.java")
store_constants = dict(re.findall(r'(KEY_[A-Z0-9_]+)\s*=\s*"([^"]+)"', store_text))
section7 = spec_text.split("## 7. ", 1)
if len(section7) != 2:
    errors.append("VEHICLE_PACK_SPEC.md: 缺少 '## 7. 持久化数据模型'")
else:
    section7_text = section7[1].split("## 8.", 1)[0]
    for name, value in sorted(store_constants.items()):
        if value not in section7_text:
            errors.append(
                f"VEHICLE_PACK_SPEC.md §7: 未声明 VehicleStore.{name}='{value}'")
    schema_match = re.search(r'SCHEMA_VERSION\s*=\s*(\d+)', store_text)
    if schema_match and f"schema_version : int = {schema_match.group(1)}" not in section7_text:
        errors.append(
            "VEHICLE_PACK_SPEC.md §7: schema_version 与 VehicleStore.SCHEMA_VERSION 不一致")

if errors:
    print("docsCheck FAILED:")
    for e in errors:
        print("  -", e)
    sys.exit(1)

skipped_note = ""
if skipped_local_docs:
    skipped = sorted(set(skipped_local_docs))
    skipped_note = f", local_docs_skipped={len(skipped)} [{', '.join(skipped)}]"

print(f"docsCheck OK (version={version}, active_docs={len(ACTIVE_DOC_TEXTS)}, "
      f"payload_channels={len(registered_channels)}, max_model_format={max_model}{skipped_note})")
