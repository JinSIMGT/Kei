#!/usr/bin/env python3
"""Minimal 4-byte zipalign for APK entries (uncompressed entries must be aligned)."""
import sys, zipfile, struct

def align(data, boundary=4):
    pad = (-len(data)) % boundary
    return data + b'\0' * pad, pad

def main():
    if len(sys.argv) < 3:
        print("usage: zipalign.py in.apk out.apk"); sys.exit(2)
    src, dst = sys.argv[1], sys.argv[2]
    zin = zipfile.ZipFile(src)
    zout = zipfile.ZipFile(dst, 'w')
    for info in zin.infolist():
        data = zin.read(info.filename)
        if info.compress_type == zipfile.ZIP_STORED:
            data, _ = align(data, 4)
        zi = zipfile.ZipInfo(info.filename, date_time=info.date_time)
        zi.compress_type = info.compress_type
        zi.external_attr = info.external_attr
        zout.writestr(zi, data)
    zout.close(); zin.close()
    print("zipaligned -> %s (%d entries)" % (dst, len(zipfile.ZipFile(dst).infolist())))

if __name__ == '__main__':
    main()
