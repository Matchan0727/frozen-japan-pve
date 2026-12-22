"""Schematic round-trip, blockstate, support, lighting, and walkability validator."""
from __future__ import annotations

import re
from collections import deque
from pathlib import Path
from typing import Dict, List, Set, Tuple

from grid import BlockGrid
from nbt_schem import decode_varints, read_sponge_v2

_BLOCK_ID_RE = re.compile(r"^minecraft:[a-z0-9_]+(\[[a-z0-9_]+=[a-z0-9_]+(,[a-z0-9_]+=[a-z0-9_]+)*\])?$")

NON_SOLID_PASSABLE: Set[str] = {
    "minecraft:air",
    "minecraft:snow",
    "minecraft:torch",
    "minecraft:wall_torch",
    "minecraft:soul_torch",
    "minecraft:lantern",
    "minecraft:soul_lantern",
    "minecraft:cobweb",
    "minecraft:spruce_sign",
    "minecraft:spruce_wall_sign",
    "minecraft:oak_sign",
    "minecraft:rail",
    "minecraft:powered_rail",
    "minecraft:red_carpet",
    "minecraft:white_carpet",
    "minecraft:gray_carpet",
    "minecraft:brown_carpet",
    "minecraft:yellow_carpet",
    "minecraft:sweet_berry_bush",
    "minecraft:fern",
    "minecraft:short_grass",
    "minecraft:flower_pot",
    "minecraft:chain",
    "minecraft:iron_bars",
}

LIGHT_SOURCES: Set[str] = {
    "minecraft:lantern",
    "minecraft:soul_lantern",
    "minecraft:campfire",
    "minecraft:soul_campfire",
    "minecraft:torch",
    "minecraft:wall_torch",
    "minecraft:ochre_froglight",
    "minecraft:pearlescent_froglight",
    "minecraft:verdant_froglight",
    "minecraft:glowstone",
    "minecraft:shroomlight",
    "minecraft:sea_lantern",
    "minecraft:jack_o_lantern",
    "minecraft:magma_block",
    "minecraft:fire",
    "minecraft:redstone_lamp",
}

UNWALKABLE_FLOOR: Set[str] = {
    "minecraft:air",
    "minecraft:water",
    "minecraft:lava",
    "minecraft:fire",
    "minecraft:campfire",
    "minecraft:soul_campfire",
    "minecraft:cobweb",
    "minecraft:lantern",
    "minecraft:soul_lantern",
    "minecraft:torch",
    "minecraft:chain",
}


def base_block(state: str) -> str:
    idx = state.find("[")
    return state if idx == -1 else state[:idx]


def is_passable(state: str) -> bool:
    b = base_block(state)
    if b in NON_SOLID_PASSABLE:
        if b == "minecraft:snow":
            # snow layers 1..3 are easily walkable
            return "layers=8" not in state and "layers=7" not in state and "layers=6" not in state
        if b == "minecraft:iron_bars":
            return False
        return True
    if b.endswith("_door") and "open=true" in state:
        return True
    if b.endswith("_fence_gate") and "open=true" in state:
        return True
    if b.endswith("_carpet") or b.endswith("_banner") or b.endswith("_button") or b.endswith("_pressure_plate"):
        return True
    return False


def is_standable(state: str) -> bool:
    b = base_block(state)
    if b in UNWALKABLE_FLOOR:
        return False
    if b in NON_SOLID_PASSABLE:
        return False
    if b.endswith("_fence") or b.endswith("_wall") or b.endswith("_pane") or b == "minecraft:iron_bars":
        return False
    if b.endswith("_leaves"):
        return False
    return True


def is_full_solid_for_snow(state: str) -> bool:
    b = base_block(state)
    if b in NON_SOLID_PASSABLE or b in UNWALKABLE_FLOOR:
        return False
    for suffix in ("_stairs", "_slab", "_fence", "_wall", "_pane", "_door", "_trapdoor", "_gate", "_carpet", "_bars", "chain"):
        if b.endswith(suffix):
            return False
    if "glass" in b and "stained_glass" not in b:
        return False
    return True


def validate_schematic(
    grid: BlockGrid,
    schem_path: Path,
    walk_start: Tuple[int, int, int],
    walk_targets: Dict[str, Tuple[int, int, int, int]],  # name -> (x, y, z, radius)
) -> Dict[str, object]:
    errors: List[str] = []
    warnings: List[str] = []

    # 1. Round-trip decode check
    root_name, root = read_sponge_v2(schem_path)
    if root_name != "Schematic":
        errors.append(f"Root tag name is '{root_name}', expected 'Schematic'")
    if root.get("Version") != 2:
        errors.append(f"Schematic Version is {root.get('Version')}, expected 2")
    if (root.get("Width"), root.get("Height"), root.get("Length")) != (grid.width, grid.height, grid.length):
        errors.append("Decoded dimensions mismatch grid dimensions")

    palette_raw: Dict[str, int] = root["Palette"]
    if len(palette_raw) != len(grid.id_to_block):
        errors.append(f"Palette size mismatch: {len(palette_raw)} vs {len(grid.id_to_block)}")

    # 1. Round-trip decode check (fast C-speed path when palette <= 128!)
    if len(grid.id_to_block) <= 128:
        from array import array
        expected_bytes = array("B", grid.data).tobytes()
        if root["BlockData"] != expected_bytes:
            errors.append("Round-trip BlockData byte mismatch detected!")
    else:
        decoded = decode_varints(root["BlockData"], grid.total_blocks)
        mismatches = 0
        for a, b in zip(decoded, grid.data):
            if a != b:
                mismatches += 1
                if mismatches >= 5:
                    break
        if mismatches > 0:
            errors.append(f"Round-trip block mismatch detected ({mismatches}+ blocks differ)")

    # 2. Block state syntax validation
    for state in grid.id_to_block:
        if not _BLOCK_ID_RE.match(state):
            errors.append(f"Invalid block state syntax: {state}")

    # 3. Support checks (lanterns, snow layers, campfires)
    unsupported_lanterns = 0
    unsupported_snow = 0
    unsupported_campfires = 0

    lantern_ids = {i for i, s in enumerate(grid.id_to_block) if base_block(s) in ("minecraft:lantern", "minecraft:soul_lantern")}
    snow_layer_ids = {i for i, s in enumerate(grid.id_to_block) if base_block(s) == "minecraft:snow"}
    campfire_ids = {i for i, s in enumerate(grid.id_to_block) if base_block(s) in ("minecraft:campfire", "minecraft:soul_campfire")}
    light_ids = {i for i, s in enumerate(grid.id_to_block) if base_block(s) in LIGHT_SOURCES}

    width = grid.width
    length = grid.length
    slice_size = grid.slice_size
    data = grid.data
    id_to_block = grid.id_to_block

    light_positions_base: List[Tuple[int, int, int]] = []
    light_positions_bridge: List[Tuple[int, int, int]] = []

    for y_idx in range(grid.height):
        y = y_idx + grid.min_y
        y_off = y_idx * slice_size
        for z_idx in range(length):
            z = z_idx + grid.min_z
            row_off = y_off + z_idx * width
            for x_idx in range(width):
                bid = data[row_off + x_idx]
                if bid == 0:
                    continue
                if bid in lantern_ids:
                    state = id_to_block[bid]
                    if "hanging=true" in state:
                        above = data[(y_idx + 1) * slice_size + z_idx * width + x_idx] if y_idx + 1 < grid.height else 0
                        if above == 0:
                            unsupported_lanterns += 1
                    else:
                        below = data[(y_idx - 1) * slice_size + z_idx * width + x_idx] if y_idx > 0 else 0
                        if below == 0:
                            unsupported_lanterns += 1
                elif bid in snow_layer_ids:
                    below = data[(y_idx - 1) * slice_size + z_idx * width + x_idx] if y_idx > 0 else 0
                    if below == 0 or not is_full_solid_for_snow(id_to_block[below]):
                        unsupported_snow += 1
                elif bid in campfire_ids:
                    below = data[(y_idx - 1) * slice_size + z_idx * width + x_idx] if y_idx > 0 else 0
                    if below == 0:
                        unsupported_campfires += 1

                if bid in light_ids:
                    x = x_idx + grid.min_x
                    if -38 <= x <= 38 and -36 <= z <= 64:
                        light_positions_base.append((x, y, z))
                    elif -8 <= x <= 8 and 65 <= z <= 157:
                        light_positions_bridge.append((x, y, z))

    if unsupported_lanterns > 0:
        errors.append(f"Unsupported floating lanterns: {unsupported_lanterns}")
    if unsupported_snow > 0:
        errors.append(f"Snow layers on non-full/air blocks: {unsupported_snow}")
    if unsupported_campfires > 0:
        errors.append(f"Unsupported campfires: {unsupported_campfires}")

    # 4. Walkability BFS from walk_start
    passable_lut = [is_passable(s) for s in id_to_block]
    standable_lut = [is_standable(s) for s in id_to_block]

    def can_stand_at(x: int, y: int, z: int) -> bool:
        if not (grid.min_x <= x <= grid.max_x and grid.min_z <= z <= grid.max_z):
            return False
        if not (grid.min_y + 1 <= y <= grid.max_y - 1):
            return False
        below = grid.get_raw(x, y - 1, z)
        feet = grid.get_raw(x, y, z)
        head = grid.get_raw(x, y + 1, z)
        return standable_lut[below] and passable_lut[feet] and passable_lut[head]

    sx, sy, sz = walk_start
    if not can_stand_at(sx, sy, sz):
        # find nearest valid start within radius 3
        found = None
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                for dy in range(-1, 2):
                    if can_stand_at(sx + dx, sy + dy, sz + dz):
                        found = (sx + dx, sy + dy, sz + dz)
                        break
                if found:
                    break
            if found:
                break
        if found:
            sx, sy, sz = found
        else:
            errors.append(f"Walk start {walk_start} is not standable!")

    visited: Set[Tuple[int, int, int]] = set()
    q: deque[Tuple[int, int, int]] = deque()
    if can_stand_at(sx, sy, sz):
        visited.add((sx, sy, sz))
        q.append((sx, sy, sz))

    while q:
        cx, cy, cz = q.popleft()
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nx, nz = cx + dx, cz + dz
            for dy in (0, 1, -1, -2):
                ny = cy + dy
                nxt = (nx, ny, nz)
                if nxt in visited:
                    continue
                if dy == 1:
                    # Need head clearance at current pos + 2 to jump up 1 block
                    if cy + 2 <= grid.max_y and not passable_lut[grid.get_raw(cx, cy + 2, cz)]:
                        continue
                if can_stand_at(nx, ny, nz):
                    visited.add(nxt)
                    q.append(nxt)
                    break

    walk_results: Dict[str, bool] = {}
    for name, (tx, ty, tz, rad) in walk_targets.items():
        reached = False
        for vx, vy, vz in visited:
            if abs(vx - tx) <= rad and abs(vz - tz) <= rad and abs(vy - ty) <= max(3, rad):
                reached = True
                break
        walk_results[name] = reached
        if not reached:
            errors.append(f"Walk target unreachable: {name} at ({tx}, {ty}, {tz}) r={rad}")

    non_air = sum(1 for b in data if b != 0)
    return {
        "passed": len(errors) == 0,
        "errors": errors,
        "warnings": warnings,
        "dimensions": (grid.width, grid.height, grid.length),
        "total_volume": grid.total_blocks,
        "non_air_blocks": non_air,
        "palette_size": len(grid.id_to_block),
        "schem_size_bytes": schem_path.stat().st_size,
        "base_town_lights": len(light_positions_base),
        "bridge_lights": len(light_positions_bridge),
        "walkable_tiles_reached": len(visited),
        "walk_results": walk_results,
    }
