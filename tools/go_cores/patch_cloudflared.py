import re
import sys
from pathlib import Path

root = Path(sys.argv[1])
patched_files = 0
total_repls = 0

for go_file in sorted(root.rglob("*.go")):
    if go_file.name.endswith("_test.go"):
        continue
    src = go_file.read_text(encoding="utf-8", errors="replace")
    orig = src

    # 1. Replace empty &net.Resolver{} with net.DefaultResolver (which uses our Android 1.1.1.1 / 8.8.8.8 Dialer)
    src, n1 = re.subn(r'&net\.Resolver\{\s*\}', 'net.DefaultResolver', src)
    total_repls += n1

    # 2. Replace &net.Resolver{PreferGo: true} (without Dial) with net.DefaultResolver
    src, n2 = re.subn(r'&net\.Resolver\{\s*PreferGo:\s*(?:true|false)\s*,?\s*\}', 'net.DefaultResolver', src)
    total_repls += n2

    # 3. Replace var r net.Resolver / net.Resolver{} value literals
    src, n3 = re.subn(r'(?<!&)net\.Resolver\{\s*\}', '(*net.DefaultResolver)', src)
    total_repls += n3

    if src != orig:
        go_file.write_text(src, encoding="utf-8")
        patched_files += 1
        print(f"Patched DNS resolver in: {go_file.relative_to(root)} ({n1+n2+n3} replacements)")

print(f"Cloudflared Android DNS patch complete: {patched_files} file(s), {total_repls} replacement(s).")
