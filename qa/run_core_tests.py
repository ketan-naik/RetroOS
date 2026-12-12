from pathlib import Path
import subprocess, tempfile, sys
root=Path(sys.argv[1] if len(sys.argv)>1 else Path(__file__).resolve().parent.parent)
with tempfile.TemporaryDirectory() as d:
    jar=Path(d)/'core.jar'
    subprocess.run(['kotlinc',str(root/'app/src/main/java/com/retroos/launcher/OfflineCore.kt'),str(root/'qa/OfflineCoreTest.kt'),'-include-runtime','-d',str(jar)],check=True)
    subprocess.run(['java','-jar',str(jar)],check=True)
