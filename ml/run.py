"""Uso: python ml/run.py [url|messages]"""
import runpy, sys
from pathlib import Path
src = Path(__file__).parent / "src"
sys.path.insert(0, str(src))
names = sys.argv[1:] or ["url", "messages"]
sys.argv = sys.argv[:1]
for name in names:
    runpy.run_path(str(src / f"train_{name}.py"), run_name="__main__")
