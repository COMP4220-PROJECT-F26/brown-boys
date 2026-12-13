#!/usr/bin/env python3
"""Optional local Gemini configuration; never sends the key or verifies billing remotely."""
import getpass, hashlib, os
from pathlib import Path

def main():
    config=Path(os.environ.get('STUDY_PLANNER_CONFIG_DIR',Path.home()/'.config'/'study-planner'))
    print('Use a Gemini key from a Google project with BILLING DISABLED.')
    print('Keys: https://aistudio.google.com/api-keys')
    print('This records your confirmation; it cannot verify billing with an API key.')
    print('Free-tier submissions may be used to improve Google products.')
    if input('Type FREE to confirm that the project has billing disabled: ').strip()!='FREE':
        raise SystemExit('Stopped. No key or confirmation was saved.')
    key=getpass.getpass('Gemini API key (Return to keep the saved key): ').strip()
    if not key:
        if not (config/'gemini.key').is_file():raise SystemExit('No saved key found. Run this setup again and paste a Gemini key.')
        key=(config/'gemini.key').read_text().strip()
    if not key or any(ord(c)<33 or ord(c)>126 for c in key) or key.startswith(('"',"'",'sk-or-')):
        raise SystemExit('Paste only a valid Gemini key, without quotes or spaces. Nothing was saved.')
    config.mkdir(parents=True,exist_ok=True);config.chmod(0o700)
    for name,value in [('gemini.key',key),('gemini.free-project',hashlib.sha256(key.encode()).hexdigest())]:
        p=config/name;fd=os.open(p,os.O_WRONLY|os.O_CREAT|os.O_TRUNC,0o600)
        with os.fdopen(fd,'w') as stream:stream.write(value+'\n')
        p.chmod(0o600)
    print('Gemini key saved outside the repository. Restart the server.')
if __name__=='__main__':
    try:main()
    except (EOFError,KeyboardInterrupt):raise SystemExit('Stopped. Run setup again when ready.')
