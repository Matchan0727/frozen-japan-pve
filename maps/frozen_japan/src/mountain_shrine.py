"""v3 Mountain Side (山側):
- Terrain-hugging natural stone stairway carved flush into the snowy mountain shoulder (ZERO giant gray monoliths!)
- Real oriented stone_brick_stairs + natural snow/rock slope blending right up to stair curbs
- 4 Graceful Vermilion Myojin Torii Gates framed by snowy spruce pines
- Authentic curved-roof Mountain Shrine nestled organically into the right-front peak shoulder (-84, 108, -32)."""
from __future__ import annotations

import math
from typing import Dict, List, Set, Tuple

from grid import BlockGrid
from terrain import GROUND_Y, _hash2


def build_torii_gate(grid: BlockGrid, cx: int, base_y: int, cz: int, axis: str = "x", scale: int = 1) -> None:
    """Build an authentic, sleek vermilion Japanese Myojin Torii gate seated firmly into the hillside."""
    half_span = 3 if scale <= 1 else 4
    pillar_h = 7 if scale <= 1 else 8

    for s in (-half_span, half_span):
        px, pz = (cx, cz + s) if axis == "x" else (cx + s, cz)
        # Anchor firmly down into the hillside with natural stone footing
        grid.fill_column(px, base_y - 6, base_y, pz, "minecraft:cobblestone")
        grid.set(px, base_y + 1, pz, "minecraft:polished_deepslate")
        grid.fill_column(px, base_y + 2, base_y + pillar_h, pz, "minecraft:red_concrete")

    # Lower tie beam (nuki) extending 1-2 blocks past pillars
    nuki_y = base_y + pillar_h - 1
    for s in range(-half_span - 2, half_span + 3):
        bx, bz = (cx, cz + s) if axis == "x" else (cx + s, cz)
        grid.set(bx, nuki_y, bz, "minecraft:red_concrete")

    # Central plaque (gaku)
    grid.set(cx, nuki_y + 1, cz, "minecraft:dark_oak_planks")

    # Upper curved lintel (kasagi) with upturned dark slate cap & delicate snow
    kasagi_y = base_y + pillar_h + 1
    for s in range(-half_span - 3, half_span + 4):
        bx, bz = (cx, cz + s) if axis == "x" else (cx + s, cz)
        extra_y = 1 if abs(s) >= half_span + 2 else 0
        grid.set(bx, kasagi_y + extra_y, bz, "minecraft:red_concrete")
        if abs(s) == half_span + 3:
            grid.set(bx, kasagi_y + extra_y + 1, bz, "minecraft:deepslate_tile_slab[type=bottom]")
        else:
            grid.set(bx, kasagi_y + extra_y + 1, bz, "minecraft:deepslate_tiles")
            if abs(s) <= half_span + 1:
                grid.set(bx, kasagi_y + extra_y + 2, bz, "minecraft:snow[layers=1]")


def _place_stone_lantern(grid: BlockGrid, x: int, y: int, z: int) -> None:
    """Place a warm traditional Japanese stone lantern (石灯籠)."""
    grid.fill_column(x, y - 3, y, z, "minecraft:cobblestone")
    grid.set(x, y + 1, z, "minecraft:cobblestone_wall")
    grid.set(x, y + 2, z, "minecraft:ochre_froglight")
    grid.set(x, y + 3, z, "minecraft:stone_brick_slab[type=bottom]")


def build_mountain_shrine(grid: BlockGrid, hmap: Dict[Tuple[int, int], int]) -> Set[Tuple[int, int]]:
    """Build the terrain-hugging winding stone stairway, 4 Red Torii Gates, natural Mountain Shrine (-84, 108, -32),
    and snowy forest logging trail — blending organically into the snowy mountain slope!"""
    excluded: Set[Tuple[int, int]] = set()

    def mark_excl(x: int, z: int, r: int = 3) -> None:
        for dz in range(-r, r + 1):
            for dx in range(-r, r + 1):
                excluded.add((x + dx, z + dz))

    # --- 1. Natural Forested Snowy Shrine Ledge (-92..-76, -40..-24, Y=108) ---
    tx1, tx2, tz1, tz2 = -92, -76, -40, -24
    ty = 108

    # Softly blend natural snowy hillside around the shrine ledge (NO sheer gray stone bunker!)
    for x in range(tx1 - 7, tx2 + 8):
        for z in range(tz1 - 7, tz2 + 8):
            if tx1 <= x <= tx2 and tz1 <= z <= tz2:
                continue
            d_edge = max(tx1 - x, x - tx2, tz1 - z, z - tz2)
            # Gentle stepped natural mountain slope descending away from the shrine ledge
            target_h = ty - int(d_edge * 2.1 + (_hash2(x, z, 321) * 1.8))
            cur_h = hmap.get((x, z), GROUND_Y)
            if target_h > cur_h and not (x > tx2 and -36 <= z <= -28):
                for y in range(cur_h, target_h):
                    grid.set(x, y, z, "minecraft:andesite" if (y + x) % 3 != 0 else "minecraft:coarse_dirt")
                grid.set(x, target_h, z, "minecraft:snow_block")
                if target_h + 1 <= grid.max_y:
                    grid.set(x, target_h + 1, z, "minecraft:snow[layers=1]")
                hmap[(x, z)] = target_h

    for x in range(tx1, tx2 + 1):
        for z in range(tz1, tz2 + 1):
            mark_excl(x, z, r=3)
            # Only 2 blocks of dressed stone below ledge; natural mountain rock underneath!
            grid.fill_column(x, ty - 6, ty - 3, z, "minecraft:andesite")
            grid.fill_column(x, ty - 2, ty - 1, z, "minecraft:cobblestone")
            in_court = (tx1 + 2 <= x <= tx2 - 2 and tz1 + 2 <= z <= tz2 - 2)
            grid.set(x, ty, z, "minecraft:polished_andesite" if in_court else "minecraft:stone_bricks")
            grid.clear_column_above(x, ty + 1, z)

    # Low rustic stone terrace curb (open on +X entrance Z=-35..-29)
    for x in range(tx1, tx2 + 1):
        grid.set(x, ty + 1, tz1, "minecraft:cobblestone_wall")
        grid.set(x, ty + 1, tz2, "minecraft:cobblestone_wall")
    for z in range(tz1, tz2 + 1):
        grid.set(tx1, ty + 1, z, "minecraft:cobblestone_wall")
        if not (-35 <= z <= -29):
            grid.set(tx2, ty + 1, z, "minecraft:cobblestone_wall")

    for lx, lz in [(tx1 + 2, tz1 + 2), (tx2 - 2, tz1 + 2), (tx1 + 2, tz2 - 2), (tx2 - 2, tz2 - 2)]:
        _place_stone_lantern(grid, lx, ty, lz)

    # Authentic Curved-Roof Vermilion Mountain Shrine (本殿, X=-89..-81, Z=-37..-27, facing +X!)
    sx1, sx2, sz1, sz2 = -89, -81, -37, -27
    grid.fill(sx1, ty + 1, sz1, sx2, ty + 1, sz2, "minecraft:polished_deepslate")
    for fz in range(-34, -29):
        grid.set(sx2 + 1, ty + 1, fz, "minecraft:stone_brick_stairs[facing=west,half=bottom]")

    for y in range(ty + 2, ty + 6):
        for x in range(sx1, sx2 + 1):
            for z in range(sz1, sz2 + 1):
                on_x = (x == sx1 or x == sx2)
                on_z = (z == sz1 or z == sz2)
                if not (on_x or on_z):
                    continue
                if on_x and on_z:
                    grid.set(x, y, z, "minecraft:red_concrete")
                elif x == sx2 and -34 <= z <= -30 and y in (ty + 2, ty + 3):
                    grid.set(x, y, z, "minecraft:air")
                elif y == ty + 5:
                    grid.set(x, y, z, "minecraft:mangrove_planks")
                elif y == ty + 3 and (x + z) % 2 == 0:
                    grid.set(x, y, z, "minecraft:ochre_froglight")
                else:
                    grid.set(x, y, z, "minecraft:white_terracotta" if y == ty + 4 else "minecraft:red_terracotta")

    grid.set(-85, ty + 2, -32, "minecraft:gold_block")
    grid.set(-85, ty + 3, -32, "minecraft:ochre_froglight")
    grid.set(sx2 + 1, ty + 4, -32, "minecraft:dark_oak_slab[type=top]")
    grid.set(sx2 + 1, ty + 3, -32, "minecraft:lantern[hanging=true]")

    # Graceful Curved Japanese Irimoya Shrine Roof using real deepslate_tile_stairs + smooth snow cap!
    for step in range(6):
        ry = ty + 6 + step
        lx = sx1 - 2 + min(step, 3)
        rx = sx2 + 2 - min(step, 3)
        lz = sz1 - 2 + step
        rz = sz2 + 2 - step
        if lz > rz:
            break
        for x in range(lx, rx + 1):
            is_end = (x == lx or x == rx)
            if lz == rz:
                grid.set(x, ry, lz, "minecraft:deepslate_tiles")
                grid.set(x, ry + 1, lz, "minecraft:gold_block" if is_end else "minecraft:deepslate_tile_slab[type=bottom]")
            else:
                if is_end:
                    grid.set(x, ry, lz, "minecraft:deepslate_tile_stairs[facing=south,half=bottom]")
                    grid.set(x, ry, rz, "minecraft:deepslate_tile_stairs[facing=north,half=bottom]")
                else:
                    # Smooth dark tile under-eave at step=0, snow-blanketed inner roof above!
                    if step == 0:
                        grid.set(x, ry, lz, "minecraft:deepslate_tile_stairs[facing=south,half=bottom]")
                        grid.set(x, ry, rz, "minecraft:deepslate_tile_stairs[facing=north,half=bottom]")
                    else:
                        grid.set(x, ry, lz, "minecraft:snow_block" if step < 4 else "minecraft:deepslate_tiles")
                        grid.set(x, ry, rz, "minecraft:snow_block" if step < 4 else "minecraft:deepslate_tiles")
                        if step >= 4:
                            grid.set(x, ry + 1, lz, "minecraft:snow[layers=1]")
                            grid.set(x, ry + 1, rz, "minecraft:snow[layers=1]")
                # Gable triangle walls
                if x == sx1 or x == sx2:
                    for fz in range(lz + 1, rz):
                        grid.set(x, ry, fz, "minecraft:white_terracotta" if (fz + ry) % 2 == 0 else "minecraft:mangrove_planks")

    # --- 2. Terrain-Hugging Winding Stone Stairway (hugging natural snow mountain slope!) ---
    # Cleanly separated switchbacks: Base Town West Gate (-37, 64, -18) -> Torii #1 -> Torii #2 (beside Waterfall!)
    # -> Torii #3 (right ridge) -> Torii #4 -> Shrine Ledge (-76, 108, -32)!
    waypoints: List[Tuple[int, int, int]] = [
        (-37, -18, 64),   # Right outside West Shrine Gate
        (-48, -22, 68),   # Torii #1: Lower snowy foot of stairs behind Main Hall!
        (-58, -36, 78),   # Torii #2: Left switchback right beside the Frozen Waterfall!
        (-60, -18, 90),   # Ascend southward hugging natural snow slope!
        (-68, -18, 97),   # Torii #3: Right cliff switchback!
        (-70, -32, 105),  # Ascend northward hugging natural snow slope!
        (-76, -32, 108),  # Torii #4: Seamless arrival onto Shrine Ledge!
    ]

    path_pts: List[Tuple[int, int, int]] = []
    for i in range(len(waypoints) - 1):
        x0, z0, y0 = waypoints[i]
        x1, z1, y1 = waypoints[i + 1]
        steps = max(abs(x1 - x0), abs(z1 - z0), abs(y1 - y0))
        cx, cz = x0, z0
        prev_y = y0
        for s in range(steps + 1):
            t = s / float(max(1, steps))
            nx = int(round(x0 + (x1 - x0) * t))
            nz = int(round(z0 + (z1 - z0) * t))
            ny = int(round(y0 + (y1 - y0) * t))
            if ny > prev_y + 1:
                ny = prev_y + 1
            elif ny < prev_y - 1:
                ny = prev_y - 1
            if path_pts and nx != cx and nz != cz:
                path_pts.append((nx, cz, prev_y))
            path_pts.append((nx, nz, ny))
            cx, cz, prev_y = nx, nz, ny

    # Build relaxed 5-wide stair heightmap (guarantees |dy| <= 1 EVERYWHERE!)
    stair_h: Dict[Tuple[int, int], int] = {}
    stair_edge: Set[Tuple[int, int]] = set()
    for px, pz, py in path_pts:
        mark_excl(px, pz, r=3)
        for dx in range(-2, 3):
            for dz in range(-2, 3):
                tx, tz = px + dx, pz + dz
                if tx < -76:
                    continue
                if (tx, tz) not in stair_h or py > stair_h[(tx, tz)]:
                    stair_h[(tx, tz)] = py
                if abs(dx) == 2 or abs(dz) == 2:
                    stair_edge.add((tx, tz))
                else:
                    stair_edge.discard((tx, tz))

    for z in range(-20, -15):
        stair_h[(-37, z)] = GROUND_Y
    for z in range(-34, -29):
        stair_h[(-76, z)] = ty

    for _ in range(28):
        changed = False
        for (tx, tz), cur_y in list(stair_h.items()):
            for ddx, ddz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                nb = (tx + ddx, tz + ddz)
                ny = stair_h.get(nb)
                if ny is not None and ny > cur_y + 1:
                    if tx > -38:
                        continue
                    stair_h[(tx, tz)] = ny - 1
                    cur_y = ny - 1
                    changed = True
        if not changed:
            break

    # FIRST: Gently build natural SNOWY MOUNTAINSIDE SKIRT around stair edges (so stairs nestle into snow, NOT a gray wall!)
    skirt: Dict[Tuple[int, int], int] = {}
    for (tx, tz), py in stair_h.items():
        for ddx in range(-5, 6):
            for ddz in range(-5, 6):
                nx, nz = tx + ddx, tz + ddz
                if (nx, nz) in stair_h or (tx1 <= nx <= tx2 and tz1 <= nz <= tz2):
                    continue
                if nx > -39:
                    continue
                dist = math.hypot(ddx, ddz)
                if dist <= 5.5:
                    sh = py - int(dist * 1.45)
                    if sh > skirt.get((nx, nz), 0):
                        skirt[(nx, nz)] = sh

    for (nx, nz), sy in skirt.items():
        cur = hmap.get((nx, nz), GROUND_Y)
        if sy > cur:
            for y in range(cur, sy):
                grid.set(nx, y, nz, "minecraft:coarse_dirt" if ((y // 3) % 2 == 0) else "minecraft:andesite")
            grid.set(nx, sy, nz, "minecraft:snow_block")
            if sy + 1 <= grid.max_y and _hash2(nx, nz, 731) > 0.45:
                grid.set(nx, sy + 1, nz, "minecraft:snow[layers=1]")
            hmap[(nx, nz)] = sy

    # SECOND: Carve & lay actual oriented stone_brick_stairs & stone_bricks flush on the mountain slope!
    for (tx, tz), py in stair_h.items():
        # Only 2 blocks of stone directly under the step; natural earth/andesite below!
        grid.fill_column(tx, py - 5, py - 3, tz, "minecraft:andesite")
        grid.fill_column(tx, py - 2, py - 1, tz, "minecraft:cobblestone")
        is_edge = (tx, tz) in stair_edge

        # Detect uphill direction for real oriented stone_brick_stairs!
        stair_blk = None
        if not is_edge:
            if stair_h.get((tx - 1, tz)) == py + 1:
                stair_blk = "minecraft:stone_brick_stairs[facing=west,half=bottom]"
            elif stair_h.get((tx + 1, tz)) == py + 1:
                stair_blk = "minecraft:stone_brick_stairs[facing=east,half=bottom]"
            elif stair_h.get((tx, tz - 1)) == py + 1:
                stair_blk = "minecraft:stone_brick_stairs[facing=north,half=bottom]"
            elif stair_h.get((tx, tz + 1)) == py + 1:
                stair_blk = "minecraft:stone_brick_stairs[facing=south,half=bottom]"

        if stair_blk is not None:
            grid.set(tx, py, tz, stair_blk)
        elif is_edge:
            grid.set(tx, py, tz, "minecraft:cobblestone" if (tx + tz) % 2 == 0 else "minecraft:mossy_cobblestone")
        else:
            grid.set(tx, py, tz, "minecraft:stone_bricks" if (tx + tz) % 3 != 0 else "minecraft:cracked_stone_bricks")

        for cy in range(py + 1, py + 10):
            grid.set(tx, cy, tz, "minecraft:air")

    # Warm glowing stone lanterns placed neatly along stair turns
    for idx, (px, pz, _) in enumerate(path_pts):
        if idx > 4 and idx % 13 == 0 and idx < len(path_pts) - 6:
            lx, lz = px + 3, pz
            if (lx, lz) not in stair_h and lx < -39:
                ly = stair_h.get((px, pz), GROUND_Y)
                _place_stone_lantern(grid, lx, ly, lz)

    # --- 3. Four Iconic Vermilion Red Torii Gates ---
    build_torii_gate(grid, -48, stair_h.get((-48, -22), 68), -22, axis="x", scale=2)
    build_torii_gate(grid, -58, stair_h.get((-58, -36), 78), -36, axis="z", scale=2)
    build_torii_gate(grid, -67, stair_h.get((-67, -18), 96), -18, axis="x", scale=1)
    build_torii_gate(grid, -76, ty, -32, axis="x", scale=1)

    # --- 4. Forest Logging Trail (林道) from North Gate (0, 64, -37) winding into snowy northern woods ---
    for z in range(-37, -88, -1):
        cx = int(round(9.0 * math.sin((z + 37) / 16.0)))
        mark_excl(cx, z, r=3)
        for dx in range(-2, 3):
            tx = cx + dx
            sy = grid.highest_solid_y(tx, z)
            sy = max(GROUND_Y, min(74, sy))
            grid.set(tx, sy, z, "minecraft:coarse_dirt" if abs(dx) <= 1 else "minecraft:gravel")
            grid.clear_column_above(tx, sy + 1, z)
        if z % 13 == 0:
            sy = grid.highest_solid_y(cx + 3, z)
            grid.fill_column(cx + 3, sy + 1, sy + 3, z, "minecraft:spruce_fence")
            grid.set(cx + 3, sy + 4, z, "minecraft:lantern[hanging=false]")

    return excluded
