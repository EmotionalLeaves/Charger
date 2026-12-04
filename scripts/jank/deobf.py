#!/usr/bin/env python3
"""Puts the real class and method names back into a profiler report: deobf.py mapping.txt < report > readable"""
import re
import sys


def load(path):
    cls = {}; meth = {}; cur = None
    for ln in open(path, errors="replace"):
        if ln.startswith("#"):
            continue
        m = re.match(r"^(\S+) -> (\S+):$", ln)
        if m:
            cur = m.group(1); cls[m.group(2)] = cur; continue
        m = re.match(r"^\s+(?:\d+:\d+:)?\S+ ([\w$<>]+)\(.*\)(?::\d+(?::\d+)?)? -> ([\w$<>]+)$", ln)
        if m and cur:
            meth.setdefault((cur, m.group(2)), set()).add(m.group(1))
    return cls, meth


def main():
    cls, meth = load(sys.argv[1])
    tok = re.compile(r"[A-Za-z_$][\w$]*(?:\.[A-Za-z_$<][\w$<>]*)+")

    def fix(m):
        t = m.group(0)
        if t in cls:
            return cls[t]
        c, _, f = t.rpartition(".")
        if c in cls:
            o = cls[c]; names = meth.get((o, f))
            return o + "." + ("|".join(sorted(names)) if names else f)
        return t
    for ln in sys.stdin:
        sys.stdout.write(tok.sub(fix, ln))


if __name__ == "__main__":
    main()
