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
match = re.search(r"(?m)^\\s*fun\\s+decide\\s*\\([^)]*\\)\\s*:\\s*Boolean\\s*\\{", content)
if not match:
    raise SystemExit("P0_DECISION_METHOD_NOT_FOUND")
start = match.start()
open_brace = content.find("{", match.start())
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
method = content[start:end]
if method.count("return approved") != 1:
    raise SystemExit("P0_DECISION_EXPECTED_SINGLE_APPROVED_RETURN, found=" + str(method.count("return approved")))
method = method.replace("return approved", "return true", 1)
method = method.rstrip() + "\\n        // " + marker + ": true means the decision was durably accepted, not that it approved the update.\\n    "
content = content[:start] + method + content[end:]
source.write_text(content, encoding="utf-8")
updated = source.read_text(encoding="utf-8")
verify = re.search(r"(?m)^\\s*fun\\s+decide\\s*\\([^)]*\\)\\s*:\\s*Boolean\\s*\\{", updated)
if not verify:
    raise SystemExit("P0_DECISION_POSTCHECK_METHOD_MISSING")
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
if "return true" not in body or "return approved" in body or marker not in body:
    raise SystemExit("P0_DECISION_POSTCHECK_FAILED")
print("P0_DECISION_RESULT_FIX_APPLIED=true")
print("P0_DECISION_ACCEPTED_RESULT=true")
