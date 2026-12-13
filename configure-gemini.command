#!/bin/bash
set -euo pipefail
CONFIG_DIR="${STUDY_PLANNER_CONFIG_DIR:-$HOME/.config/study-planner}"
command -v python3 >/dev/null || { echo "Install Python 3 first: brew install python"; exit 1; }
echo "Use a Gemini key from a Google project with BILLING DISABLED."
echo "View/create keys: https://aistudio.google.com/api-keys"
echo "Google has no per-request free-only switch. Verify the key's project is unbilled."
echo "This records your confirmation; it cannot verify billing with an API key."
echo "Free-tier submissions may be used to improve Google products."
IFS= read -r -p 'Type FREE to confirm that the project has billing disabled: ' CONFIRMATION
[[ "$CONFIRMATION" == FREE ]] || { echo "Stopped. No key or confirmation was saved."; exit 1; }
IFS= read -r -s -p 'Gemini API key (Return to keep the saved key): ' PLANNER_KEY
echo
if [[ -z "$PLANNER_KEY" ]]; then
  [[ -f "$CONFIG_DIR/gemini.key" ]] || { echo "No saved key found. Run this command again and paste a Gemini key."; exit 1; }
  PLANNER_KEY="$(cat "$CONFIG_DIR/gemini.key")"
fi
printf '%s' "$PLANNER_KEY" | python3 -c '
import sys,os,hashlib
from pathlib import Path
key=sys.stdin.read().strip()
if not key or any(ord(c)<33 or ord(c)>126 for c in key) or key.startswith((chr(34),chr(39),"sk-or-")):
    raise SystemExit("Paste only a valid Gemini key, without quotes or spaces. Nothing was saved.")
directory=Path(sys.argv[1]);directory.mkdir(parents=True,exist_ok=True);directory.chmod(0o700)
for name,value in (("gemini.key",key),("gemini.free-project",hashlib.sha256(key.encode()).hexdigest())):
    path=directory/name
    fd=os.open(path,os.O_WRONLY|os.O_CREAT|os.O_TRUNC,0o600)
    os.fchmod(fd,0o600)
    with os.fdopen(fd,"w") as stream: stream.write(value+"\n")
print("Gemini key saved privately and free-project confirmation recorded. Restart the server.")
' "$CONFIG_DIR"
unset PLANNER_KEY
