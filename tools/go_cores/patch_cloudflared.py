import re
import sys
from pathlib import Path


def main():
    root = Path(sys.argv[1])
    patched_files = 0
    total_replacements = 0

    ptr_lit = re.compile(r'&net\.Resolver\{([^{}]*)\}', re.DOTALL)
    val_lit = re.compile(r'(?<!&)net\.Resolver\{([^{}]*)\}', re.DOTALL)
    new_lit = re.compile(r'\bnew\(net\.Resolver\)')

    for go_file in sorted(root.rglob("*.go")):
        if "vendor" in go_file.parts or go_file.name.endswith("_test.go") or go_file.name.startswith("android_dns_fix"):
            continue
        src = go_file.read_text(encoding="utf-8", errors="ignore")
        if "net.Resolver" not in src:
            continue

        file_count = 0

        def repl_ptr(match):
            nonlocal file_count
            body = match.group(1)
            if "Dial:" in body:
                return match.group(0)
            file_count += 1
            if body.strip() == "":
                return "net.DefaultResolver"
            if "\n" in body:
                return "&net.Resolver{\n\t\tDial: net.DefaultResolver.Dial," + body + "}"
            return "&net.Resolver{Dial: net.DefaultResolver.Dial, " + body.strip() + "}"

        def repl_val(match):
            nonlocal file_count
            body = match.group(1)
            if "Dial:" in body:
                return match.group(0)
            file_count += 1
            if body.strip() == "":
                return "(*net.DefaultResolver)"
            if "\n" in body:
                return "net.Resolver{\n\t\tDial: net.DefaultResolver.Dial," + body + "}"
            return "net.Resolver{Dial: net.DefaultResolver.Dial, " + body.strip() + "}"

        new_src = ptr_lit.sub(repl_ptr, src)
        new_src = val_lit.sub(repl_val, new_src)
        new_src, c_new = new_lit.subn("net.DefaultResolver", new_src)
        file_count += c_new

        if file_count > 0:
            go_file.write_text(new_src, encoding="utf-8")
            patched_files += 1
            total_replacements += file_count
            print(f"Patched {go_file.relative_to(root)}: {file_count} net.Resolver literal(s)")

    print(f"Cloudflared Android DNS patch complete: {patched_files} file(s), {total_replacements} replacement(s).")


if __name__ == "__main__":
    main()
