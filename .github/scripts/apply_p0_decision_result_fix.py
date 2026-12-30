from pathlib import Path
import re
import sys

project = Path(sys.argv[1]).resolve()
source = project / "app/src/main/java/com/example/engine/ApprovalControlPlane.kt"
if not source.is_file():
    raise SystemExit("P0_DECISION_RESULT_SOURCE_MISSING=" + str(source))
content = source.read_text(encoding="utf-8")
marker = "P0_DECISION_ACCEPTED_RESULT"
if marker in content:
    print("P0_DECISION_RESULT_FIX_ALREADY_APPLIED=true")
    raise SystemExit(0)

signature = re.search(r"(?m)^\s*fun\s+decide\s*\(", content)
if not signature:
    raise SystemExit("P0_DECISION_METHOD_NOT_FOUND")
open_brace = content.find("{", signature.start())
if open_brace < 0:
    raise SystemExit("P0_DECISION_BODY_NOT_FOUND")
depth = 0
end = None
for index in range(open_brace, len(content)):
    if content[index] == "{":
        depth += 1
    elif content[index] == "}":
        depth -= 1
        if depth == 0:
            end = index + 1
            break
if end is None:
    raise SystemExit("P0_DECISION_METHOD_UNBALANCED")

method = content[signature.start():end]
if not method.lstrip().startswith("fun decide(") or "approved" not in method:
    raise SystemExit("P0_DECISION_METHOD_SHAPE_UNEXPECTED")
terminal = list(re.finditer(r"(?m)^(\s*)approved\s*$", method))
if len(terminal) != 1:
    raise SystemExit("P0_DECISION_EXPECTED_SINGLE_TERMINAL_APPROVED_EXPRESSION, found=" + str(len(terminal)))
item = terminal[0]
replacement = item.group(1) + "true // " + marker + ": decision accepted; approval remains represented by approvedDigest"
method = method[:item.start()] + replacement + method[item.end():]
content = content[:signature.start()] + method + content[end:]
source.write_text(content, encoding="utf-8")

updated = source.read_text(encoding="utf-8")
verify = re.search(r"(?m)^\s*fun\s+decide\s*\(", updated)
body_start = updated.find("{", verify.start())
depth = 0
body_end = None
for index in range(body_start, len(updated)):
    if updated[index] == "{":
        depth += 1
    elif updated[index] == "}":
        depth -= 1
        if depth == 0:
            body_end = index + 1
            break
body = updated[verify.start():body_end]
if marker not in body or not re.search(r"(?m)^\s*true\s*// " + marker, body) or re.search(r"(?m)^\s*approved\s*$", body):
    raise SystemExit("P0_DECISION_POSTCHECK_FAILED")
print("P0_DECISION_RESULT_FIX_APPLIED=true")
print("P0_DECISION_ACCEPTED_RESULT=true")
