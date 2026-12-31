"""Reports how the native code in an APK is aligned, for devices with 16 KB memory pages.

A 64-bit library or program whose loadable segments are aligned to less than 16 KB may not load on such a device.
This only reads the files; it is not a test on a 16 KB device. It warns and never fails the build.
"""
import struct
import sys
import zipfile

PAGE = 16384


def alignment(data):
    """The smallest alignment of the loadable segments of a 64-bit ELF file, or None for anything else."""
    if data[:4] != b"\x7fELF" or data[4] != 2:
        return None
    order = "<" if data[5] == 1 else ">"
    offset, = struct.unpack_from(order + "Q", data, 32)
    size, count = struct.unpack_from(order + "HH", data, 54)
    found = []
    for n in range(count):
        kind, = struct.unpack_from(order + "I", data, offset + n * size)
        if kind == 1:  # PT_LOAD
            found.append(struct.unpack_from(order + "Q", data, offset + n * size + 48)[0])
    return min(found) if found else None


def main(path):
    low = []
    with zipfile.ZipFile(path) as apk:
        for name in sorted(apk.namelist()):
            if not (name.startswith("lib/") or name.startswith("assets/")):
                continue
            with apk.open(name) as f:
                if f.read(4) != b"\x7fELF":
                    continue
            found = alignment(apk.read(name))
            if found is None:
                continue
            print(f"{'ok ' if found >= PAGE else 'LOW'} {found:>6}  {name}")
            if found < PAGE:
                low.append(name)
    if low:
        print(f"::warning::Aligned below 16 KB: {', '.join(low)}")
    else:
        print("All 64-bit native files found are aligned for 16 KB pages.")


if __name__ == "__main__":
    main(sys.argv[1])
