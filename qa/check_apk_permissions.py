"""Fail the build if aapt reports any requested permission except optional Usage Access."""
import re, sys
from pathlib import Path
text=Path(sys.argv[1]).read_text()
allowed={'android.permission.PACKAGE_USAGE_STATS'}
permissions=set(re.findall(r"uses-permission(?:-sdk-\d+)?\s*:\s*name=['\"]([^'\"]+)['\"]",text))
if 'android.permission.PACKAGE_USAGE_STATS' not in permissions:
    raise SystemExit('Expected Usage Access permission not found; check aapt output format or manifest.')
if permissions-allowed:
    raise SystemExit('Unexpected requested permissions: '+', '.join(sorted(permissions-allowed)))
print('PASS | exact requested permission allowlist: '+', '.join(sorted(permissions)))
