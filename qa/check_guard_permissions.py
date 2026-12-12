import re, sys
from pathlib import Path
text=Path(sys.argv[1]).read_text()
permissions=set(re.findall(r"uses-permission(?:-sdk-\d+)?\s*:\s*name=['\"]([^'\"]+)['\"]",text))
assert permissions=={'com.retroos.launcher.permission.GUARD_BRIDGE'}, permissions
print('PASS | Guard requested only signature bridge permission')
