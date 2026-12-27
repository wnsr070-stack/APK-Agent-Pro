from pathlib import Path
import shutil
import sys

repo = Path(__file__).resolve().parents[2]
source_root = Path(sys.argv[1]).resolve()
pairs = [
    (repo / "patch-planner/AdaptivePatchStrategySelector.kt",
     source_root / "app/src/main/java/com/example/engine/AdaptivePatchStrategySelector.kt"),
    (repo / "patch-planner/AdaptivePatchStrategySelectorTest.kt",
     source_root / "app/src/test/java/com/example/engine/AdaptivePatchStrategySelectorTest.kt"),
]
for origin, target in pairs:
    if not origin.is_file():
        raise SystemExit("P1_ADAPTIVE_PATCH_SOURCE_MISSING: " + str(origin))
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(origin, target)
print("P1_ADAPTIVE_PATCH_STRATEGY_SELECTOR_APPLIED=true")
