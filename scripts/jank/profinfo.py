#!/usr/bin/env python3
"""Counts what an APK's baseline profile (assets/dexopt/baseline.prof, format 010) asks ART to compile ahead of time."""
import struct
import sys
import zipfile
import zlib


def main(apk):
    d = zipfile.ZipFile(apk).read("assets/dexopt/baseline.prof")
    if d[:4] != b"pro\0" or d[4:8] != b"010\0":
        print("unknown profile format", d[:8]); return
    n = d[8]
    _usz, csz = struct.unpack("<II", d[9:17])
    body = zlib.decompress(d[17:17 + csz])
    off = 0; hdrs = []
    for _ in range(n):
        ksz, ntypes, hotsz, _cks, nmeth = struct.unpack("<HHIII", body[off:off + 16]); off += 16
        key = body[off:off + ksz].decode(); off += ksz
        hdrs.append((key, ntypes, hotsz, nmeth))
    for key, ntypes, hotsz, nmeth in hdrs:
        end = off + hotsz; hot = 0
        while off < end:
            off += 2
            ic = struct.unpack("<H", body[off:off + 2])[0]; off += 2
            hot += 1
            if ic:
                print("(inline caches present: hot count approximate)"); break
        off = end + 2 * ntypes
        bm = (2 * nmeth + 7) // 8
        print("%s: %d classes, %d hot methods of %d" % (key, ntypes, hot, nmeth))
        off += bm


if __name__ == "__main__":
    main(sys.argv[1])
