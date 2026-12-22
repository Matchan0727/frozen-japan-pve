"""Fast 3D voxel grid for Minecraft schematic generation (Sponge YZX layout)."""
from __future__ import annotations

from array import array
from typing import Dict, Iterable, List, Optional, Tuple


class BlockGrid:
    """Memory-efficient voxel grid storing uint16 palette IDs in Sponge (y, z, x) order."""

    def __init__(self, min_x: int, min_y: int, min_z: int, max_x: int, max_y: int, max_z: int) -> None:
        self.min_x = min_x
        self.min_y = min_y
        self.min_z = min_z
        self.max_x = max_x
        self.max_y = max_y
        self.max_z = max_z

        self.width = max_x - min_x + 1
        self.height = max_y - min_y + 1
        self.length = max_z - min_z + 1
        self.slice_size = self.width * self.length
        self.total_blocks = self.width * self.height * self.length

        self.palette: Dict[str, int] = {"minecraft:air": 0}
        self.id_to_block: List[str] = ["minecraft:air"]
        self.data = array("H", [0]) * self.total_blocks
        self.protected_tags: Dict[str, Tuple[int, int, int, int, int, int]] = {}

    def get_id(self, block_state: str) -> int:
        if not block_state.startswith("minecraft:"):
            block_state = "minecraft:" + block_state
        bid = self.palette.get(block_state)
        if bid is None:
            bid = len(self.id_to_block)
            self.palette[block_state] = bid
            self.id_to_block.append(block_state)
        return bid

    def in_bounds(self, x: int, y: int, z: int) -> bool:
        return (
            self.min_x <= x <= self.max_x
            and self.min_y <= y <= self.max_y
            and self.min_z <= z <= self.max_z
        )

    def _index(self, x: int, y: int, z: int) -> int:
        return (y - self.min_y) * self.slice_size + (z - self.min_z) * self.width + (x - self.min_x)

    def set(self, x: int, y: int, z: int, block_state: str) -> None:
        if not self.in_bounds(x, y, z):
            return
        self.data[self._index(x, y, z)] = self.get_id(block_state)

    def set_id(self, x: int, y: int, z: int, bid: int) -> None:
        if not self.in_bounds(x, y, z):
            return
        self.data[self._index(x, y, z)] = bid

    def get(self, x: int, y: int, z: int) -> str:
        if not self.in_bounds(x, y, z):
            return "minecraft:air"
        return self.id_to_block[self.data[self._index(x, y, z)]]

    def get_raw(self, x: int, y: int, z: int) -> int:
        if not self.in_bounds(x, y, z):
            return 0
        return self.data[self._index(x, y, z)]

    def fill(self, x1: int, y1: int, z1: int, x2: int, y2: int, z2: int, block_state: str) -> None:
        xa, xb = (x1, x2) if x1 <= x2 else (x2, x1)
        ya, yb = (y1, y2) if y1 <= y2 else (y2, y1)
        za, zb = (z1, z2) if z1 <= z2 else (z2, z1)

        xa = max(xa, self.min_x)
        xb = min(xb, self.max_x)
        ya = max(ya, self.min_y)
        yb = min(yb, self.max_y)
        za = max(za, self.min_z)
        zb = min(zb, self.max_z)
        if xa > xb or ya > yb or za > zb:
            return

        bid = self.get_id(block_state)
        span = xb - xa + 1
        row_arr = array("H", [bid]) * span
        width = self.width
        slice_size = self.slice_size
        data = self.data
        x_off = xa - self.min_x

        for y in range(ya - self.min_y, yb - self.min_y + 1):
            y_base = y * slice_size
            for z in range(za - self.min_z, zb - self.min_z + 1):
                start = y_base + z * width + x_off
                data[start : start + span] = row_arr

    def fill_column(self, x: int, y1: int, y2: int, z: int, block_state: str) -> None:
        if not (self.min_x <= x <= self.max_x and self.min_z <= z <= self.max_z):
            return
        ya = max(min(y1, y2), self.min_y)
        yb = min(max(y1, y2), self.max_y)
        if ya > yb:
            return
        bid = self.get_id(block_state)
        base = (z - self.min_z) * self.width + (x - self.min_x)
        slice_size = self.slice_size
        data = self.data
        for y in range(ya - self.min_y, yb - self.min_y + 1):
            data[y * slice_size + base] = bid

    def set_if_air(self, x: int, y: int, z: int, block_state: str) -> None:
        if not self.in_bounds(x, y, z):
            return
        idx = self._index(x, y, z)
        if self.data[idx] == 0:
            self.data[idx] = self.get_id(block_state)

    def clear_column_above(self, x: int, y_from: int, z: int) -> None:
        if not (self.min_x <= x <= self.max_x and self.min_z <= z <= self.max_z):
            return
        ya = max(y_from, self.min_y)
        base = (z - self.min_z) * self.width + (x - self.min_x)
        slice_size = self.slice_size
        data = self.data
        for y in range(ya - self.min_y, self.height):
            data[y * slice_size + base] = 0

    def highest_solid_y(self, x: int, z: int, ignore_ids: Optional[set[int]] = None) -> int:
        if not (self.min_x <= x <= self.max_x and self.min_z <= z <= self.max_z):
            return self.min_y
        base = (z - self.min_z) * self.width + (x - self.min_x)
        slice_size = self.slice_size
        data = self.data
        for y in range(self.height - 1, -1, -1):
            bid = data[y * slice_size + base]
            if bid != 0 and (ignore_ids is None or bid not in ignore_ids):
                return y + self.min_y
        return self.min_y

    def count_blocks(self) -> Dict[str, int]:
        counts = [0] * len(self.id_to_block)
        for bid in self.data:
            counts[bid] += 1
        return {
            self.id_to_block[i]: c
            for i, c in enumerate(counts)
            if c > 0 and i != 0
        }
