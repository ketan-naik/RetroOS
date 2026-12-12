"""Fail the build if aapt reports any requested permission except optional Usage Access and same-signature bridge."""
import re, sys
from pathlib import Path
text=Path(sys.argv[1]).read_text()
allowed={'android.permission.PACKAGE_USAGE_STATS','com.retroos.launcher.permission.GUARD_BRIDGE'}
permissions=set(re.findall(r"uses-permission(?:-sdk-\d+)?\s*:\s*name=['\"]([^'\"]+)['\"]",text))
if not allowed.issubset(permissions):
    raise SystemExit('Expected Usage Access permission not found; check aapt output format or manifest.')
if permissions-allowed:
    raise SystemExit('Unexpected requested permissions: '+', '.join(sorted(permissions-allowed)))
print('PASS | exact requested permission allowlist: '+', '.join(sorted(permissions)))
