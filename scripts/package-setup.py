#!/usr/bin/env python3
"""Package self-contained AI setup instructions and the Python hook; no credentials."""
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

root = Path(__file__).resolve().parent.parent
instructions = (root / "docs/AI-SETUP-PROMPT.md").read_text(encoding="utf-8")
hook = (root / "scripts/codex-hook.py").read_text(encoding="utf-8")
if "```python\n" + hook + "```" not in instructions:
    raise SystemExit("Embedded hook is out of date; update docs/AI-SETUP-PROMPT.md first")
output = root / "dist/desk-buddies-ai-setup.zip"
output.parent.mkdir(exist_ok=True)
with ZipFile(output, "w", ZIP_DEFLATED) as package:
    package.writestr("AI-SETUP-PROMPT.md", instructions)
    package.writestr("codex-hook.py", hook)
    package.write(root / "docs/HTTP-API.md", "HTTP-API.md")
print(output)
