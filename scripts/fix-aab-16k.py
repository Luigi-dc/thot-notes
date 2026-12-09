#!/usr/bin/env python3
"""Mark a Thot app bundle as 16 KB page-aligned for Google Play.

The Android project that GluonFX generates builds with AGP 7.3 (bundletool
1.9), whose BundleConfig.pb says only `uncompressNativeLibraries { enabled }`.
Without an alignment Play makes APKs whose native libraries sit on 4 KB
boundaries and reports the release as not supporting 16 KB memory pages, even
though the libraries themselves are linked for 16 KB. This sets the field that
AGP 8.5.1+ writes (`alignment: PAGE_ALIGNMENT_16K`) and leaves every other
byte of the config as it was.

The old signature no longer matches, so META-INF signature files are dropped:
sign the bundle again afterwards (package-android.sh does, with jarsigner).

Usage: fix-aab-16k.py BUNDLE.aab
"""
import os
import sys
import tempfile
import zipfile

CONFIG = "BundleConfig.pb"
OPTIMIZATIONS = 2                 # BundleConfig.optimizations
UNCOMPRESS_NATIVE_LIBRARIES = 2   # Optimizations.uncompress_native_libraries
ENABLED = 1                       # UncompressNativeLibraries.enabled
ALIGNMENT = 2                     # UncompressNativeLibraries.alignment
PAGE_ALIGNMENT_16K = 2


def read_varint(data, pos):
    value = shift = 0
    while True:
        byte = data[pos]
        pos += 1
        value |= (byte & 0x7F) << shift
        if not byte & 0x80:
            return value, pos
        shift += 7


def varint(value):
    out = bytearray()
    while True:
        byte = value & 0x7F
        value >>= 7
        if value:
            out.append(byte | 0x80)
        else:
            out.append(byte)
            return bytes(out)


def fields(data):
    """Yields (number, wire type, value, raw bytes) for each field of a message."""
    pos = 0
    while pos < len(data):
        start = pos
        key, pos = read_varint(data, pos)
        number, wire = key >> 3, key & 7
        if wire == 0:
            value, pos = read_varint(data, pos)
        elif wire == 1:
            value, pos = data[pos:pos + 8], pos + 8
        elif wire == 2:
            length, pos = read_varint(data, pos)
            value, pos = data[pos:pos + length], pos + length
        elif wire == 5:
            value, pos = data[pos:pos + 4], pos + 4
        else:
            raise ValueError(f"unsupported protobuf wire type {wire}")
        yield number, wire, value, data[start:pos]


def message_field(number, payload):
    return varint(number << 3 | 2) + varint(len(payload)) + payload


def varint_field(number, value):
    return varint(number << 3) + varint(value)


def with_submessage(data, number, change):
    """Replaces the message field `number` with change(old payload), adding it if absent."""
    out, found = bytearray(), False
    for field, wire, value, raw in fields(data):
        if field == number and wire == 2 and not found:
            out += message_field(number, change(value))
            found = True
        else:
            out += raw
    if not found:
        out += message_field(number, change(b""))
    return bytes(out)


def aligned_16k(native):
    out = bytearray()
    for field, wire, value, raw in fields(native):
        if field not in (ENABLED, ALIGNMENT):
            out += raw
    return varint_field(ENABLED, 1) + varint_field(ALIGNMENT, PAGE_ALIGNMENT_16K) + bytes(out)


def already_aligned(config):
    for field, wire, value, _ in fields(config):
        if field == OPTIMIZATIONS and wire == 2:
            for f2, w2, v2, _ in fields(value):
                if f2 == UNCOMPRESS_NATIVE_LIBRARIES and w2 == 2:
                    found = {f3: v3 for f3, w3, v3, _ in fields(v2) if w3 == 0}
                    return found.get(ENABLED) == 1 and found.get(ALIGNMENT) == PAGE_ALIGNMENT_16K
    return False


def is_signature(name):
    upper = name.upper()
    return upper.startswith("META-INF/") and upper.endswith((".SF", ".RSA", ".DSA", ".EC", ".MF"))


def main(path):
    with zipfile.ZipFile(path) as bundle:
        config = bundle.read(CONFIG)
    if already_aligned(config):
        print(f"{path}: native libraries already 16 KB aligned")
        return
    config = with_submessage(
        config, OPTIMIZATIONS,
        lambda opt: with_submessage(opt, UNCOMPRESS_NATIVE_LIBRARIES, aligned_16k))
    assert already_aligned(config)

    fd, temporary = tempfile.mkstemp(suffix=".aab", dir=os.path.dirname(os.path.abspath(path)))
    os.close(fd)
    try:
        with zipfile.ZipFile(path) as src, zipfile.ZipFile(temporary, "w") as dst:
            for info in src.infolist():
                if is_signature(info.filename):
                    continue
                data = config if info.filename == CONFIG else src.read(info)
                dst.writestr(info, data, compress_type=info.compress_type)
        os.replace(temporary, path)
    finally:
        if os.path.exists(temporary):
            os.remove(temporary)
    print(f"{path}: native libraries set to 16 KB alignment (sign the bundle again)")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(sys.argv[1])
