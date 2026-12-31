#!/usr/bin/env python3
"""Report what a baseline profile covers, and how it differs from the committed one.

The profile is generated against the minified `benchmark` variant, so most of its
rules name R8-obfuscated classes (`K2.c`), not app classes. With the R8 mapping
file from the same build, this translates every rule back to the name the code
has in the repository, which is the only way "how much of the app is covered" can
be answered for a minified app. Without a mapping it still reports rule counts and
the packages it can see.

The exit status is only ever non-zero with --require-app-rules, when no rule
resolves to com.forgeandfable: that means the collector observed dependency
profiles alone and profiled nothing of this app.
"""

import argparse
import os
import re
import sys


def read_profile_rules(path):
    """Return [(flags, descriptor, method)] for every baseline-profile rule."""
    rules = []
    with open(path, "r", encoding="utf-8", errors="replace") as handle:
        for line in handle:
            line = line.strip()
            if not line.startswith("H"):
                continue
            # Flags are H(ot), S(tartup), P(ost-startup); the descriptor follows.
            body = re.sub(r"^[HSP]+", "", line)
            descriptor, _, method = body.partition("->")
            rules.append((line[: len(line) - len(body)], descriptor, method))
    return rules


def descriptor_to_class(descriptor):
    """`Lcom/example/Foo;` -> `com.example.Foo`."""
    if descriptor.endswith(";"):
        descriptor = descriptor[:-1]
    if descriptor.startswith("L"):
        descriptor = descriptor[1:]
    return descriptor.replace("/", ".")


def read_mapping(path):
    """Return {obfuscated class: original class} from an R8 mapping file."""
    obfuscated = {}
    with open(path, "r", encoding="utf-8", errors="replace") as handle:
        for line in handle:
            if not line.strip() or line[0].isspace() or line.startswith("#"):
                continue
            match = re.match(r"^(\S+) -> (\S+):$", line.strip())
            if match:
                obfuscated[match.group(2)] = match.group(1)
    return obfuscated


def summarize(label, path, mapping):
    if not os.path.exists(path):
        print(f"{label}: {path} — absent")
        return None
    rules = read_profile_rules(path)
    app_classes = set()
    app_rules = 0
    packages = {}
    for _flags, descriptor, _method in rules:
        original = mapping.get(descriptor_to_class(descriptor), descriptor_to_class(descriptor))
        if original.startswith("com.forgeandfable."):
            app_rules += 1
            app_classes.add(original)
        parts = original.split(".")
        key = ".".join(parts[:3]) if len(parts) >= 3 else original
        packages[key] = packages.get(key, 0) + 1
    print(
        f"{label}: {path} — {len(rules)} rules, {app_rules} resolving to "
        f"com.forgeandfable across {len(app_classes)} app classes"
    )
    return {"rules": len(rules), "app_rules": app_rules, "app_classes": app_classes, "packages": packages}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("generated", nargs="?",
                        default="app/build/baseline-profile/generated-baseline-prof.txt")
    parser.add_argument("--committed", default="app/src/main/baseline-prof.txt")
    parser.add_argument("--mapping", default=None,
                        help="R8 mapping.txt from the build the profile was collected against")
    parser.add_argument("--require-app-rules", action="store_true")
    args = parser.parse_args()

    if args.mapping is None:
        for candidate in ("app/build/outputs/mapping/benchmark/mapping.txt",
                          "app/build/outputs/mapping/release/mapping.txt"):
            if os.path.exists(candidate):
                args.mapping = candidate
                break

    mapping = {}
    if args.mapping and os.path.exists(args.mapping):
        mapping = read_mapping(args.mapping)
        print(f"R8 mapping: {args.mapping} ({len(mapping)} renamed classes)")
    else:
        print("R8 mapping: none found, so rules are reported under their post-R8 names and")
        print("app coverage cannot be read from this output. Build the benchmark variant to")
        print("produce app/build/outputs/mapping/benchmark/mapping.txt.")

    committed = summarize("Committed", args.committed, mapping)
    generated = summarize("Generated", args.generated, mapping)

    if generated and mapping:
        app_classes_declared = sum(1 for original in mapping.values()
                                   if original.startswith("com.forgeandfable."))
        covered = len(generated["app_classes"])
        print()
        print(f"App coverage: {covered} of {app_classes_declared} R8-retained app classes "
              f"have at least one rule ({covered * 100 // max(app_classes_declared, 1)}%).")

    if generated:
        print()
        print("Most-represented packages in the generated profile:")
        for name, count in sorted(generated["packages"].items(), key=lambda kv: -kv[1])[:12]:
            print(f"  {count:5d}  {name}")

    if committed and generated:
        with open(args.committed, "rb") as left, open(args.generated, "rb") as right:
            same = left.read() == right.read()
        print()
        if same:
            print("Committed profile and this run's profile are identical.")
        else:
            print("Committed profile and this run's profile differ. That is expected while")
            print("app code moves; regenerating and committing the new file is a reviewed")
            print("change, and this lane never commits it on its own.")

    if args.require_app_rules and (not generated or generated["app_rules"] == 0):
        print(file=sys.stderr)
        print("No rule resolves to com.forgeandfable, so this run profiled only merged")
        print("dependency profiles and nothing of the app itself.", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
