import re
import sys
from pathlib import Path


def main():
    root = Path(sys.argv[1])
    patched_files = 0
    total_replacements = 0
    pattern = re.compile(r'&net\.Resolver\{([^{}]*)\}', re.DOTALL)

    for go_file in sorted(root.rglob("*.go")):
        if "vendor" in go_file.parts or go_file.name.endswith("_test.go") or go_file.name == "android_dns_fix.go":
            continue
        src = go_file.read_text(encoding="utf-8", errors="ignore")
        if "net.Resolver" not in src:
            continue

        file_count = [0]

        def repl(match):
            body = match.group(1)
            if "Dial:" in body:
                return match.group(0)
            file_count[0] += 1
            if body.strip() == "":
                return "net.DefaultResolver"
            if "\n" in body:
                return "&net.Resolver{\n\t\tDial: net.DefaultResolver.Dial," + body + "}"
            return "&net.Resolver{Dial: net.DefaultResolver.Dial, " + body.strip() + "}"

        new_src = pattern.sub(repl, src)
        if file_count[0] > 0:
            go_file.write_text(new_src, encoding="utf-8")
            patched_files += 1
            total_replacements += file_count[0]
            print(f"Patched {go_file.relative_to(root)}: {file_count[0]} net.Resolver literal(s)")

    print(f"Cloudflared Android DNS patch complete: {patched_files} file(s), {total_replacements} replacement(s).")


if __name__ == "__main__":
    main()
