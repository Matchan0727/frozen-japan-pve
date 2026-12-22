"""Pure-Python Sponge Schematic v2 (.schem) binary NBT writer and independent reader."""
from __future__ import annotations

import gzip
import io
import struct
from pathlib import Path
from typing import Any, Dict, List, Tuple

from grid import BlockGrid

# NBT Tag IDs
TAG_END = 0
TAG_BYTE = 1
TAG_SHORT = 2
TAG_INT = 3
TAG_LONG = 4
TAG_FLOAT = 5
TAG_DOUBLE = 6
TAG_BYTE_ARRAY = 7
TAG_STRING = 8
TAG_LIST = 9
TAG_COMPOUND = 10
TAG_INT_ARRAY = 11
TAG_LONG_ARRAY = 12


def _write_str(buf: io.BytesIO, text: str) -> None:
    raw = text.encode("utf-8")
    buf.write(struct.pack(">H", len(raw)))
    buf.write(raw)


def _write_tag_header(buf: io.BytesIO, tag_type: int, name: str) -> None:
    buf.write(struct.pack(">B", tag_type))
    _write_str(buf, name)


def _encode_varint_table(n: int) -> List[bytes]:
    table: List[bytes] = []
    for i in range(n):
        v = i
        out = bytearray()
        while True:
            b = v & 0x7F
            v >>= 7
            if v:
                out.append(b | 0x80)
            else:
                out.append(b)
                break
        table.append(bytes(out))
    return table


def encode_block_data(grid: BlockGrid) -> bytes:
    """Encode Sponge BlockData VarInt byte array quickly."""
    palette_len = len(grid.id_to_block)
    if palette_len <= 128:
        # Fast path: every ID fits in 1 byte (endian-safe uint8 conversion)
        from array import array
        return array("B", grid.data).tobytes()

    vtable = _encode_varint_table(palette_len)
    data = grid.data
    total = len(data)
    # Chunked join for high speed and low peak memory
    chunks: List[bytes] = []
    step = 200_000
    for i in range(0, total, step):
        seg = data[i : i + step]
        chunks.append(b"".join(vtable[b] for b in seg))
    return b"".join(chunks)


def write_sponge_v2(
    grid: BlockGrid,
    output_path: Path | str,
    *,
    paste_origin: Tuple[int, int, int] = (0, 65, 0),
    data_version: int = 4189,
    name: str = "Frozen Japan PvE Map",
    author: str = "Antigravity Build Engine",
) -> Path:
    """Write BlockGrid to a gzipped Sponge Schematic v2 (.schem) file."""
    output_path = Path(output_path)
    output_path.parent.mkdir(parents=True, exist_ok=True)

    we_ox = grid.min_x - paste_origin[0]
    we_oy = grid.min_y - paste_origin[1]
    we_oz = grid.min_z - paste_origin[2]

    block_bytes = encode_block_data(grid)

    buf = io.BytesIO()
    # Root TAG_Compound("Schematic")
    _write_tag_header(buf, TAG_COMPOUND, "Schematic")

    # Version = 2
    _write_tag_header(buf, TAG_INT, "Version")
    buf.write(struct.pack(">i", 2))

    # DataVersion (4189 = MC 1.21.4, compatible with 1.21.x - 26.x via WorldEdit/FAWE DataFixer)
    _write_tag_header(buf, TAG_INT, "DataVersion")
    buf.write(struct.pack(">i", data_version))

    # Dimensions
    _write_tag_header(buf, TAG_SHORT, "Width")
    buf.write(struct.pack(">h", grid.width))
    _write_tag_header(buf, TAG_SHORT, "Height")
    buf.write(struct.pack(">h", grid.height))
    _write_tag_header(buf, TAG_SHORT, "Length")
    buf.write(struct.pack(">h", grid.length))

    # World Offset [min_x, min_y, min_z]
    _write_tag_header(buf, TAG_INT_ARRAY, "Offset")
    buf.write(struct.pack(">i3i", 3, grid.min_x, grid.min_y, grid.min_z))

    # Metadata compound (WorldEdit offsets & info)
    _write_tag_header(buf, TAG_COMPOUND, "Metadata")
    _write_tag_header(buf, TAG_STRING, "Name")
    _write_str(buf, name)
    _write_tag_header(buf, TAG_STRING, "Author")
    _write_str(buf, author)
    _write_tag_header(buf, TAG_INT, "WEOffsetX")
    buf.write(struct.pack(">i", we_ox))
    _write_tag_header(buf, TAG_INT, "WEOffsetY")
    buf.write(struct.pack(">i", we_oy))
    _write_tag_header(buf, TAG_INT, "WEOffsetZ")
    buf.write(struct.pack(">i", we_oz))
    buf.write(struct.pack(">B", TAG_END))

    # PaletteMax
    _write_tag_header(buf, TAG_INT, "PaletteMax")
    buf.write(struct.pack(">i", len(grid.id_to_block)))

    # Palette compound
    _write_tag_header(buf, TAG_COMPOUND, "Palette")
    for block_state, bid in grid.palette.items():
        _write_tag_header(buf, TAG_INT, block_state)
        buf.write(struct.pack(">i", bid))
    buf.write(struct.pack(">B", TAG_END))

    # BlockData
    _write_tag_header(buf, TAG_BYTE_ARRAY, "BlockData")
    buf.write(struct.pack(">i", len(block_bytes)))
    buf.write(block_bytes)

    # Empty BlockEntities list
    _write_tag_header(buf, TAG_LIST, "BlockEntities")
    buf.write(struct.pack(">Bi", TAG_COMPOUND, 0))

    # End root compound
    buf.write(struct.pack(">B", TAG_END))

    with gzip.open(output_path, "wb", compresslevel=6) as gz:
        gz.write(buf.getvalue())

    return output_path


# --- Independent NBT Reader for round-trip verification ---

class _NBTReader:
    def __init__(self, raw: bytes) -> None:
        self.raw = raw
        self.pos = 0

    def read(self, n: int) -> bytes:
        chunk = self.raw[self.pos : self.pos + n]
        if len(chunk) != n:
            raise EOFError("Unexpected EOF in NBT stream")
        self.pos += n
        return chunk

    def read_str(self) -> str:
        (ln,) = struct.unpack(">H", self.read(2))
        return self.read(ln).decode("utf-8")

    def read_payload(self, tag_type: int) -> Any:
        if tag_type == TAG_BYTE:
            return struct.unpack(">b", self.read(1))[0]
        if tag_type == TAG_SHORT:
            return struct.unpack(">h", self.read(2))[0]
        if tag_type == TAG_INT:
            return struct.unpack(">i", self.read(4))[0]
        if tag_type == TAG_LONG:
            return struct.unpack(">q", self.read(8))[0]
        if tag_type == TAG_FLOAT:
            return struct.unpack(">f", self.read(4))[0]
        if tag_type == TAG_DOUBLE:
            return struct.unpack(">d", self.read(8))[0]
        if tag_type == TAG_BYTE_ARRAY:
            (ln,) = struct.unpack(">i", self.read(4))
            return self.read(ln)
        if tag_type == TAG_STRING:
            return self.read_str()
        if tag_type == TAG_LIST:
            elem_type, ln = struct.unpack(">Bi", self.read(5))
            return [self.read_payload(elem_type) for _ in range(ln)]
        if tag_type == TAG_COMPOUND:
            out: Dict[str, Any] = {}
            while True:
                (t,) = struct.unpack(">B", self.read(1))
                if t == TAG_END:
                    break
                name = self.read_str()
                out[name] = self.read_payload(t)
            return out
        if tag_type == TAG_INT_ARRAY:
            (ln,) = struct.unpack(">i", self.read(4))
            return list(struct.unpack(f">{ln}i", self.read(4 * ln)))
        if tag_type == TAG_LONG_ARRAY:
            (ln,) = struct.unpack(">i", self.read(4))
            return list(struct.unpack(f">{ln}q", self.read(8 * ln)))
        raise ValueError(f"Unknown NBT tag type: {tag_type}")


def read_sponge_v2(path: Path | str) -> Tuple[str, Dict[str, Any]]:
    """Independently read and decode a Sponge v2 .schem file."""
    with gzip.open(path, "rb") as gz:
        raw = gz.read()
    r = _NBTReader(raw)
    (root_type,) = struct.unpack(">B", r.read(1))
    if root_type != TAG_COMPOUND:
        raise ValueError(f"Expected root TAG_Compound, got {root_type}")
    root_name = r.read_str()
    root_val = r.read_payload(TAG_COMPOUND)
    if r.pos != len(raw):
        raise ValueError(f"Trailing bytes in NBT: {len(raw) - r.pos}")
    return root_name, root_val


def decode_varints(raw: bytes, expected_count: int) -> List[int]:
    out: List[int] = []
    pos = 0
    ln = len(raw)
    while pos < ln:
        val = 0
        shift = 0
        while True:
            b = raw[pos]
            pos += 1
            val |= (b & 0x7F) << shift
            if not (b & 0x80):
                break
            shift += 7
        out.append(val)
    if len(out) != expected_count:
        raise ValueError(f"Decoded {len(out)} blocks, expected {expected_count}")
    return out
