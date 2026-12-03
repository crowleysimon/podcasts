#!/usr/bin/env python3
import struct
import sys


def synchsafe(value):
    return bytes([(value >> 21) & 0x7F, (value >> 14) & 0x7F, (value >> 7) & 0x7F, value & 0x7F])


def text_frame(frame_id, text):
    payload = b"\x03" + text.encode("utf-8")
    return frame_id.encode("ascii") + struct.pack(">I", len(payload)) + b"\x00\x00" + payload


def chap_frame(element_id, start_ms, end_ms, title):
    payload = (
        element_id.encode("ascii")
        + b"\x00"
        + struct.pack(">II", start_ms, end_ms)
        + struct.pack(">II", 0xFFFFFFFF, 0xFFFFFFFF)
        + text_frame("TIT2", title)
    )
    return b"CHAP" + struct.pack(">I", len(payload)) + b"\x00\x00" + payload


def ctoc_frame(element_id, children, title):
    payload = (
        element_id.encode("ascii")
        + b"\x00"
        + b"\x03"
        + bytes([len(children)])
        + b"".join(child.encode("ascii") + b"\x00" for child in children)
        + text_frame("TIT2", title)
    )
    return b"CTOC" + struct.pack(">I", len(payload)) + b"\x00\x00" + payload


def main():
    if len(sys.argv) != 3:
        raise SystemExit("usage: make-id3-chapters.py <input.mp3> <output.mp3>")
    source, target = sys.argv[1], sys.argv[2]
    frames = (
        text_frame("TIT2", "Spike P1 chapters")
        + chap_frame("chp1", 0, 5000, "Chapter one")
        + chap_frame("chp2", 5000, 10000, "Chapter two")
        + ctoc_frame("toc", ["chp1", "chp2"], "Table of contents")
    )
    tag = b"ID3" + b"\x03\x00" + b"\x00" + synchsafe(len(frames)) + frames
    with open(source, "rb") as handle:
        audio = handle.read()
    with open(target, "wb") as handle:
        handle.write(tag)
        handle.write(audio)
    print(f"wrote {target} ({len(tag)} tag bytes + {len(audio)} audio bytes)")


if __name__ == "__main__":
    main()
