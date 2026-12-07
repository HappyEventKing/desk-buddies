#!/usr/bin/env python3
"""Package multi-agent setup guidance, adapters, and examples without credentials."""
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

root = Path(__file__).resolve().parent.parent
output = root / "dist/desk-buddies-ai-setup.zip"
output.parent.mkdir(exist_ok=True)
files = {
    "AI-SETUP-PROMPT.md": root / "docs/AI-SETUP-PROMPT.md",
    "AGENT-HOOKS.md": root / "docs/AGENT-HOOKS.md",
    "CODEX.md": root / "docs/CODEX.md",
    "HTTP-API.md": root / "docs/HTTP-API.md",
    "agent-hook.py": root / "scripts/agent-hook.py",
}
files.update({"examples/" + path.name: path for path in (root / "examples").iterdir() if path.is_file()})
with ZipFile(output, "w", ZIP_DEFLATED) as package:
    for target, source in sorted(files.items()):
        package.write(source, target)
print(output)
