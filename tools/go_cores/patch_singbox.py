import re
import sys
from pathlib import Path

p = Path(sys.argv[1])
src = p.read_text(encoding="utf-8")
new_src, n1 = re.subn(
    r'\br\.networkMonitor\.Start\(\)',
    '(func() error { if os.Getenv("MOVPN_ANDROID_NO_NETLINK") == "1" { return nil }; return r.networkMonitor.Start() })()',
    src
)
new_src, n2 = re.subn(
    r'\br\.interfaceMonitor\.Start\(\)',
    '(func() error { if os.Getenv("MOVPN_ANDROID_NO_NETLINK") == "1" { return nil }; return r.interfaceMonitor.Start() })()',
    new_src
)
if (n1 + n2) > 0:
    if '"os"' not in new_src:
        new_src = new_src.replace('import (\n', 'import (\n\t"os"\n', 1)
    p.write_text(new_src, encoding="utf-8")
    print(f"Patched sing-box route/router.go safely (networkMonitor={n1}, interfaceMonitor={n2}).")
else:
    print("No Start() hook found in route/router.go; leaving untouched.")
