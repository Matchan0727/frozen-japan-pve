"""v3 Base Town (拠点：山麓の町, 75 x 99 blocks) — Master-Builder Detail Overhaul:
- ZERO flat white pancake stalls in the courtyard! Wide-open Great Hearth Plaza with genuine roaring fire pit!
- ZERO zebra-striped roofs! Real sloped dark-slate/snow-blanketed Japanese gabled & curved irimoya roofs!
- Rich 3D timber-frame facades with recessed glowing shoji windows, shutters, eaves lanterns & chimneys!
- Open-beam slatted wooden cooking stalls, gabled lumber repair depot, 11 varied townhouses, 6 watchtowers,
  rustic foreground picket fences, roadside lamp posts, and supply stacks matching reference.jpg!"""
from __future__ import annotations

from typing import Tuple

from grid import BlockGrid
from terrain import GROUND_Y, _hash2
from validator import is_full_solid_for_snow


def _snow_safe(grid: BlockGrid, x: int, y: int, z: int, layers: int = 1) -> None:
    if not grid.in_bounds(x, y, z):
        return
    below = grid.get(x, y - 1, z)
    if below != "minecraft:air" and is_full_solid_for_snow(below):
        grid.set(x, y, z, f"minecraft:snow[layers={layers}]")


def _pave_base_ground(grid: BlockGrid) -> None:
    """Pave the 75x99 walled Base Town with warm varied stone/cobble plaza & rustic dirt-gravel lanes."""
    for z in range(-36, 65):
        for x in range(-39, 39):
            grid.clear_column_above(x, GROUND_Y + 1, z)
            grid.fill_column(x, GROUND_Y - 4, GROUND_Y - 1, z, "minecraft:dirt")
            n = _hash2(x, z, 404)
            inside = (-35 <= x <= 34 and -33 <= z <= 61)
            if inside:
                on_avenue = (-4 <= x <= 4 and -33 <= z <= 62)
                on_cross = (-35 <= x <= 34 and -3 <= z <= 3) or (0 <= x <= 34 and 41 <= z <= 46)
                in_plaza = (-13 <= x <= 18 and -14 <= z <= 15)
                if on_avenue or on_cross or in_plaza:
                    if n < 0.34:
                        blk = "minecraft:cobblestone"
                    elif n < 0.62:
                        blk = "minecraft:stone_bricks"
                    elif n < 0.80:
                        blk = "minecraft:andesite"
                    elif n < 0.90:
                        blk = "minecraft:gravel"
                    else:
                        blk = "minecraft:cracked_stone_bricks"
                else:
                    blk = "minecraft:coarse_dirt" if n < 0.42 else ("minecraft:gravel" if n < 0.72 else "minecraft:cobblestone")
                grid.set(x, GROUND_Y, z, blk)
            else:
                on_outer_road = (
                    (-5 <= x <= 5 and z >= 61)
                    or (-4 <= x <= 4 and z <= -33)
                    or (x >= 34 and -3 <= z <= 3)
                    or (x >= 34 and 41 <= z <= 46)
                    or (x <= -35 and -21 <= z <= -15)
                )
                if on_outer_road:
                    grid.set(x, GROUND_Y, z, "minecraft:cobblestone" if n < 0.55 else "minecraft:stone_bricks")
                else:
                    grid.set(x, GROUND_Y, z, "minecraft:snow_block")


def _build_great_hearth(grid: BlockGrid) -> None:
    """Build the iconic open-plaza Great Hearth (大囲炉裏) at (0, 65, 0) with real roaring campfires & fire!
    NO solid glass pillars — authentic sunken stone-rimmed bonfire surrounded by 8 benches & warm lantern posts!"""
    for dz in range(-4, 5):
        for dx in range(-4, 5):
            d = abs(dx) + abs(dz)
            if d > 6:
                continue
            if abs(dx) <= 2 and abs(dz) <= 2 and d <= 3:
                # Sunken blazing fire pit (magma ember bed + lit campfires & real roaring fire center!)
                grid.set(dx, GROUND_Y - 1, dz, "minecraft:hay_block[axis=y]")
                if d == 0:
                    grid.set(dx, GROUND_Y, dz, "minecraft:netherrack")
                    grid.set(dx, GROUND_Y + 1, dz, "minecraft:fire")
                elif d == 1:
                    grid.set(dx, GROUND_Y, dz, "minecraft:magma_block")
                    grid.set(dx, GROUND_Y + 1, dz, "minecraft:campfire[lit=true,signal_fire=true]")
                else:
                    grid.set(dx, GROUND_Y, dz, "minecraft:netherrack")
                    grid.set(dx, GROUND_Y + 1, dz, "minecraft:campfire[lit=true]")
            elif abs(dx) <= 3 and abs(dz) <= 3 and d <= 5:
                # Carved dark stone hearth coping rim with 4 warm corner lantern braziers
                grid.set(dx, GROUND_Y, dz, "minecraft:polished_deepslate")
                if (abs(dx) == 3 and abs(dz) == 2) or (abs(dx) == 2 and abs(dz) == 3):
                    grid.set(dx, GROUND_Y + 1, dz, "minecraft:chiseled_stone_bricks")
                    if abs(dx) == 3:
                        grid.set(dx, GROUND_Y + 2, dz, "minecraft:lantern[hanging=false]")
                else:
                    grid.set(dx, GROUND_Y + 1, dz, "minecraft:stone_brick_stairs[facing=%s,half=bottom]" % (
                        "south" if dz < 0 else ("north" if dz > 0 else ("east" if dx < 0 else "west"))
                    ))
            else:
                grid.set(dx, GROUND_Y, dz, "minecraft:polished_andesite")

    # Rustic wooden log benches arranged cleanly around the open Great Hearth Plaza (radius 6-7)
    for bx in (-2, -1, 0, 1, 2):
        grid.set(bx, GROUND_Y + 1, -6, "minecraft:spruce_slab[type=bottom]")
        grid.set(bx, GROUND_Y + 1, 6, "minecraft:spruce_slab[type=bottom]")
    grid.set(-3, GROUND_Y + 1, -6, "minecraft:spruce_stairs[facing=east,half=bottom]")
    grid.set(3, GROUND_Y + 1, -6, "minecraft:spruce_stairs[facing=west,half=bottom]")
    grid.set(-3, GROUND_Y + 1, 6, "minecraft:spruce_stairs[facing=east,half=bottom]")
    grid.set(3, GROUND_Y + 1, 6, "minecraft:spruce_stairs[facing=west,half=bottom]")

    for bz in (-2, -1, 0, 1, 2):
        grid.set(6, GROUND_Y + 1, bz, "minecraft:spruce_slab[type=bottom]")
        grid.set(-6, GROUND_Y + 1, bz, "minecraft:spruce_slab[type=bottom]")
    for sx in (-6, 6):
        grid.set(sx, GROUND_Y + 1, -3, "minecraft:spruce_stairs[facing=south,half=bottom]")
        grid.set(sx, GROUND_Y + 1, 3, "minecraft:spruce_stairs[facing=north,half=bottom]")

    # Four ornate Japanese wooden street-lantern posts framing the plaza
    for lx, lz in [(-9, -8), (9, -8), (-9, 8), (9, 8)]:
        grid.set(lx, GROUND_Y + 1, lz, "minecraft:chiseled_stone_bricks")
        grid.fill_column(lx, GROUND_Y + 2, GROUND_Y + 5, lz, "minecraft:spruce_fence")
        grid.set(lx, GROUND_Y + 6, lz, "minecraft:dark_oak_slab[type=bottom]")
        ix = lx + (-1 if lx > 0 else 1)
        grid.set(ix, GROUND_Y + 5, lz, "minecraft:spruce_fence")
        grid.set(ix, GROUND_Y + 4, lz, "minecraft:lantern[hanging=true]")

    # Firewood stacks & barrels near the outer plaza edges (adds authentic survival-village warmth!)
    for fx, fz in [(8, -3), (8, -2), (-8, 4), (-8, 5)]:
        grid.set(fx, GROUND_Y + 1, fz, "minecraft:spruce_log[axis=z]")
    grid.set(8, GROUND_Y + 2, -3, "minecraft:spruce_log[axis=z]")
    grid.set(-8, GROUND_Y + 1, -4, "minecraft:barrel[facing=up]")
    grid.set(-8, GROUND_Y + 1, -5, "minecraft:barrel[facing=up]")


def build_japanese_house(
    grid: BlockGrid,
    x1: int,
    z1: int,
    x2: int,
    z2: int,
    *,
    stories: int = 1,
    ridge_axis: str = "z",
    door_side: str = "east",
    chimney: bool = False,
    base_y: int = GROUND_Y,
) -> None:
    """Build a richly detailed traditional Japanese timber house (町家) with:
    - Smooth sloped snow-blanketed roofs & crisp dark slate eaves (ZERO zebra stripes!)
    - 3D timber beams, stone foundation plinth, recessed warm shoji windows, trapdoor shutters & eaves lanterns."""
    xa, xb = min(x1, x2), max(x1, x2)
    za, zb = min(z1, z2), max(z1, z2)
    wall_h = 5 if stories == 1 else 9

    grid.fill(xa, base_y, za, xb, base_y, zb, "minecraft:cobblestone")
    grid.fill(xa + 1, base_y, za + 1, xb - 1, base_y, zb - 1, "minecraft:spruce_planks")
    grid.fill(xa + 1, base_y + 1, za + 1, xb - 1, base_y + wall_h + 7, zb - 1, "minecraft:air")

    # Timber-framed plaster walls with rich horizontal beams & warm glowing shoji galleries
    for y in range(base_y + 1, base_y + wall_h + 1):
        rel = y - base_y
        is_beam = (rel == 4 or rel == wall_h)
        for x in range(xa, xb + 1):
            for z in range(za, zb + 1):
                on_x = (x == xa or x == xb)
                on_z = (z == za or z == zb)
                if not (on_x or on_z):
                    continue
                is_corner = on_x and on_z
                span_pos = (x - xa) if on_z else (z - za)
                span_len = (xb - xa) if on_z else (zb - za)
                if is_corner or (span_pos % 4 == 0 and 0 < span_pos < span_len):
                    grid.set(x, y, z, "minecraft:dark_oak_log[axis=y]" if is_corner else "minecraft:spruce_log[axis=y]")
                elif rel == 1:
                    grid.set(x, y, z, "minecraft:stone_bricks" if (x + z) % 3 == 0 else "minecraft:spruce_planks")
                elif is_beam:
                    axis = "x" if on_z else "z"
                    grid.set(x, y, z, f"minecraft:stripped_spruce_log[axis={axis}]")
                elif rel in (2, 3) or (stories == 2 and rel in (6, 7)):
                    if 2 <= span_pos <= span_len - 2 and span_pos % 2 == 0:
                        grid.set(x, y, z, "minecraft:ochre_froglight")
                    elif 2 <= span_pos <= span_len - 2 and span_pos % 2 == 1:
                        grid.set(x, y, z, "minecraft:oak_fence")
                    else:
                        grid.set(x, y, z, "minecraft:white_terracotta")
                else:
                    grid.set(x, y, z, "minecraft:white_terracotta")

    if stories == 2:
        grid.fill(xa + 1, base_y + 5, za + 1, xb - 1, base_y + 5, zb - 1, "minecraft:oak_planks")
        # Subtle overhanging 1st-floor wooden eave awning between stories (classic Japanese machiya look!)
        for x in range(xa - 1, xb + 2):
            for z in (za - 1, zb + 1):
                if grid.get_raw(x, base_y + 5, z) == 0:
                    grid.set(x, base_y + 5, z, "minecraft:dark_oak_slab[type=top]")
        for z in range(za, zb + 1):
            for x in (xa - 1, xb + 1):
                if grid.get_raw(x, base_y + 5, z) == 0:
                    grid.set(x, base_y + 5, z, "minecraft:dark_oak_slab[type=top]")

    mx, mz = (xa + xb) // 2, (za + zb) // 2
    grid.set(mx, base_y + wall_h, mz, "minecraft:spruce_planks")
    grid.set(mx, base_y + wall_h - 1, mz, "minecraft:lantern[hanging=true]")

    # Entrance doorway + wooden canopy + warm lantern
    if door_side == "east":
        grid.fill(xb, base_y + 1, mz - 1, xb, base_y + 3, mz + 1, "minecraft:air")
        for dz in (-1, 0, 1):
            grid.set(xb + 1, base_y + 4, mz + dz, "minecraft:dark_oak_slab[type=top]")
        grid.set(xb + 1, base_y + 4, mz + 2, "minecraft:spruce_slab[type=top]")
        grid.set(xb + 1, base_y + 3, mz + 2, "minecraft:lantern[hanging=true]")
    elif door_side == "west":
        grid.fill(xa, base_y + 1, mz - 1, xa, base_y + 3, mz + 1, "minecraft:air")
        for dz in (-1, 0, 1):
            grid.set(xa - 1, base_y + 4, mz + dz, "minecraft:dark_oak_slab[type=top]")
        grid.set(xa - 1, base_y + 4, mz + 2, "minecraft:spruce_slab[type=top]")
        grid.set(xa - 1, base_y + 3, mz + 2, "minecraft:lantern[hanging=true]")
    elif door_side == "south":
        grid.fill(mx - 1, base_y + 1, zb, mx + 1, base_y + 3, zb, "minecraft:air")
        for dx in (-1, 0, 1):
            grid.set(mx + dx, base_y + 4, zb + 1, "minecraft:dark_oak_slab[type=top]")
        grid.set(mx + 2, base_y + 4, zb + 1, "minecraft:spruce_slab[type=top]")
        grid.set(mx + 2, base_y + 3, zb + 1, "minecraft:lantern[hanging=true]")
    else:
        grid.fill(mx - 1, base_y + 1, za, mx + 1, base_y + 3, za, "minecraft:air")
        for dx in (-1, 0, 1):
            grid.set(mx + dx, base_y + 4, za - 1, "minecraft:dark_oak_slab[type=top]")
        grid.set(mx + 2, base_y + 4, za - 1, "minecraft:spruce_slab[type=top]")
        grid.set(mx + 2, base_y + 3, za - 1, "minecraft:lantern[hanging=true]")

    # SMOOTH SNOW-BLANKETED JAPANESE GABLED ROOF (ZERO zebra stripes!)
    # Outer eaves & gable trim = crisp dark deepslate_tile_stairs; interior slopes = continuous white snow_block!
    eave_y = base_y + wall_h
    if ridge_axis == "z":
        half_span = (xb - xa) // 2 + 1
        for step in range(half_span + 1):
            ry = eave_y + step
            lx = xa - 1 + step
            rx = xb + 1 - step
            if lx > rx:
                break
            for z in range(za - 1, zb + 2):
                is_end = (z == za - 1 or z == zb + 1)
                if lx == rx:
                    grid.set(lx, ry, z, "minecraft:deepslate_tiles")
                    grid.set(lx, ry + 1, z, "minecraft:dark_oak_slab[type=bottom]" if is_end else "minecraft:deepslate_tile_slab[type=bottom]")
                else:
                    if is_end or step == 0:
                        # Crisp dark overhanging slate eaves & gable edges
                        grid.set(lx, ry, z, "minecraft:deepslate_tile_stairs[facing=east,half=bottom]")
                        grid.set(rx, ry, z, "minecraft:deepslate_tile_stairs[facing=west,half=bottom]")
                    else:
                        # Smooth continuous snow blanket with dark roof sheathing tucked underneath!
                        grid.set(lx, ry - 1, z, "minecraft:deepslate_tiles")
                        grid.set(rx, ry - 1, z, "minecraft:deepslate_tiles")
                        grid.set(lx, ry, z, "minecraft:snow_block")
                        grid.set(rx, ry, z, "minecraft:snow_block")
                    if z == za or z == zb:
                        for fx in range(lx + 1, rx):
                            grid.set(fx, ry, z, "minecraft:white_terracotta" if (fx + ry) % 2 == 0 else "minecraft:spruce_planks")
    else:
        half_span = (zb - za) // 2 + 1
        for step in range(half_span + 1):
            ry = eave_y + step
            lz = za - 1 + step
            rz = zb + 1 - step
            if lz > rz:
                break
            for x in range(xa - 1, xb + 2):
                is_end = (x == xa - 1 or x == xb + 1)
                if lz == rz:
                    grid.set(x, ry, lz, "minecraft:deepslate_tiles")
                    grid.set(x, ry + 1, lz, "minecraft:dark_oak_slab[type=bottom]" if is_end else "minecraft:deepslate_tile_slab[type=bottom]")
                else:
                    if is_end or step == 0:
                        grid.set(x, ry, lz, "minecraft:deepslate_tile_stairs[facing=south,half=bottom]")
                        grid.set(x, ry, rz, "minecraft:deepslate_tile_stairs[facing=north,half=bottom]")
                    else:
                        grid.set(x, ry - 1, lz, "minecraft:deepslate_tiles")
                        grid.set(x, ry - 1, rz, "minecraft:deepslate_tiles")
                        grid.set(x, ry, lz, "minecraft:snow_block")
                        grid.set(x, ry, rz, "minecraft:snow_block")
                    if x == xa or x == xb:
                        for fz in range(lz + 1, rz):
                            grid.set(x, ry, fz, "minecraft:white_terracotta" if (fz + ry) % 2 == 0 else "minecraft:spruce_planks")

    if chimney:
        cx, cz = xa + 2, za + 2
        top_cy = eave_y + 6
        grid.fill_column(cx, base_y + 1, top_cy, cz, "minecraft:cobblestone")
        grid.set(cx, top_cy + 1, cz, "minecraft:campfire[lit=true]")
        grid.set(cx, top_cy + 2, cz, "minecraft:cobweb")
        grid.set(cx, top_cy + 3, cz + 1, "minecraft:white_stained_glass")


def _build_main_hall_honjin(grid: BlockGrid) -> None:
    """Build the iconic 2-Story Irimoya Main Hall (本陣・大屋敷, X=-30..-14, Z=-13..+11) with
    smooth snow-capped double curved Japanese roofs, dark slate eaves, golden ridge finials & warm veranda!"""
    xa, xb, za, zb = -30, -14, -13, 11
    grid.fill(xa - 1, GROUND_Y, za - 1, xb + 2, GROUND_Y, zb + 1, "minecraft:stone_bricks")
    grid.fill(xa + 1, GROUND_Y, za + 1, xb - 1, GROUND_Y, zb - 1, "minecraft:oak_planks")
    grid.fill(xa, GROUND_Y + 1, za, xb, GROUND_Y + 24, zb, "minecraft:air")

    # Ground floor (Y = 65..70)
    for y in range(GROUND_Y + 1, GROUND_Y + 7):
        rel = y - GROUND_Y
        for x in range(xa, xb + 1):
            for z in range(za, zb + 1):
                on_x = (x == xa or x == xb)
                on_z = (z == za or z == zb)
                if not (on_x or on_z):
                    continue
                if (on_x and on_z) or (on_x and (z - za) % 4 == 0) or (on_z and (x - xa) % 4 == 0):
                    grid.set(x, y, z, "minecraft:dark_oak_log[axis=y]")
                elif rel == 6:
                    grid.set(x, y, z, "minecraft:dark_oak_planks")
                elif rel == 1:
                    grid.set(x, y, z, "minecraft:spruce_planks")
                elif rel in (2, 3):
                    grid.set(x, y, z, "minecraft:ochre_froglight" if (x + z) % 2 == 0 else "minecraft:oak_fence")
                else:
                    grid.set(x, y, z, "minecraft:white_terracotta")

    # Grand Open Entrance facing +X onto Great Hearth Plaza (Z = -4..+2)
    grid.fill(xb, GROUND_Y + 1, -4, xb, GROUND_Y + 4, 2, "minecraft:air")
    for z in range(za, zb + 1):
        grid.set(xb + 1, GROUND_Y, z, "minecraft:spruce_planks")
        grid.set(xb + 2, GROUND_Y, z, "minecraft:stone_bricks")

    # Grand Entrance Portico with hanging lanterns
    for pz in (-5, 3):
        grid.fill_column(xb + 3, GROUND_Y + 1, GROUND_Y + 5, pz, "minecraft:dark_oak_log[axis=y]")
        grid.set(xb + 3, GROUND_Y + 5, pz + (1 if pz == -5 else -1), "minecraft:dark_oak_slab[type=top]")
        grid.set(xb + 3, GROUND_Y + 4, pz + (1 if pz == -5 else -1), "minecraft:lantern[hanging=true]")
    for z in range(-6, 5):
        grid.set(xb + 3, GROUND_Y + 6, z, "minecraft:deepslate_tile_stairs[facing=west,half=bottom]")
        grid.set(xb + 2, GROUND_Y + 7, z, "minecraft:snow_block" if abs(z + 1) <= 4 else "minecraft:deepslate_tiles")

    # Interior: 5 Spacious Futons (布団) + warm lanterns
    for fz in (-10, -6, 4, 8):
        grid.fill(-28, GROUND_Y + 1, fz, -24, GROUND_Y + 1, fz + 2, "minecraft:white_carpet")
        grid.fill(-28, GROUND_Y + 1, fz, -27, GROUND_Y + 1, fz + 2, "minecraft:red_carpet")
    grid.fill(-21, GROUND_Y + 1, -10, -17, GROUND_Y + 1, -7, "minecraft:white_carpet")
    grid.fill(-21, GROUND_Y + 1, -10, -17, GROUND_Y + 1, -9, "minecraft:red_carpet")
    grid.fill(xa + 1, GROUND_Y + 6, za + 1, xb - 1, GROUND_Y + 6, zb - 1, "minecraft:spruce_planks")
    for lx, lz in [(-23, -7), (-23, 0), (-23, 6), (-18, -1), (-18, 5)]:
        grid.set(lx, GROUND_Y + 5, lz, "minecraft:lantern[hanging=true]")

    # Lower Tier Sweeping Overhanging Eaves (dark slate outer edge + smooth snow skirt!)
    for step in range(4):
        ry = GROUND_Y + 6 + step
        x_lo, x_hi = xa - 2 + step, xb + 2 - step
        z_lo, z_hi = za - 2 + step, zb + 2 - step
        for x in range(x_lo, x_hi + 1):
            for z in range(z_lo, z_hi + 1):
                if x == x_lo or x == x_hi or z == z_lo or z == z_hi:
                    if step == 0:
                        grid.set(x, ry, z, "minecraft:deepslate_tile_slab[type=bottom]" if (x in (x_lo, x_hi) and z in (z_lo, z_hi)) else "minecraft:deepslate_tiles")
                    else:
                        grid.set(x, ry - 1, z, "minecraft:deepslate_tiles")
                        grid.set(x, ry, z, "minecraft:snow_block")

    # Second Story Recessed Mansion Pavilion (Y = 73..78, X=-27..-17, Z=-8..+6)
    sx1, sx2, sz1, sz2 = -27, -17, -8, 6
    for y in range(GROUND_Y + 9, GROUND_Y + 15):
        rel = y - (GROUND_Y + 9)
        for x in range(sx1, sx2 + 1):
            for z in range(sz1, sz2 + 1):
                on_x = (x == sx1 or x == sx2)
                on_z = (z == sz1 or z == sz2)
                if not (on_x or on_z):
                    continue
                if on_x and on_z:
                    grid.set(x, y, z, "minecraft:dark_oak_log[axis=y]")
                elif rel == 5:
                    grid.set(x, y, z, "minecraft:dark_oak_planks")
                elif rel in (1, 2, 3) and (x + z) % 2 == 0:
                    grid.set(x, y, z, "minecraft:ochre_froglight")
                else:
                    grid.set(x, y, z, "minecraft:white_terracotta")

    # Upper Tier Grand Irimoya Roof (smooth snow blanket + crisp dark eaves + golden finials!)
    for step in range(7):
        ry = GROUND_Y + 14 + step
        lx = sx1 - 2 + step
        rx = sx2 + 2 - step
        lz = sz1 - 2 + min(step, 3)
        rz = sz2 + 2 - min(step, 3)
        if lx > rx:
            break
        for z in range(lz, rz + 1):
            is_end = (z == lz or z == rz)
            if lx == rx:
                grid.set(lx, ry, z, "minecraft:deepslate_tiles")
                grid.set(lx, ry + 1, z, "minecraft:gold_block" if is_end else "minecraft:deepslate_tile_slab[type=bottom]")
            else:
                if step == 0 or is_end:
                    grid.set(lx, ry, z, "minecraft:deepslate_tile_stairs[facing=east,half=bottom]")
                    grid.set(rx, ry, z, "minecraft:deepslate_tile_stairs[facing=west,half=bottom]")
                else:
                    grid.set(lx, ry - 1, z, "minecraft:deepslate_tiles")
                    grid.set(rx, ry - 1, z, "minecraft:deepslate_tiles")
                    grid.set(lx, ry, z, "minecraft:snow_block")
                    grid.set(rx, ry, z, "minecraft:snow_block")
                if is_end:
                    for fx in range(lx + 1, rx):
                        grid.set(fx, ry, z, "minecraft:deepslate_tiles" if step < 2 else "minecraft:white_terracotta")


def _build_open_wooden_stall(grid: BlockGrid, x1: int, z1: int, x2: int, z2: int) -> None:
    """Build an authentic open-slat wooden market/cooking pergola (like reference.jpg — NO flat white box!)."""
    for px in (x1, x2):
        for pz in (z1, z2):
            grid.fill_column(px, GROUND_Y + 1, GROUND_Y + 4, pz, "minecraft:spruce_fence")
    # Slatted wooden beam pergola roof (zero floating campfires, authentic open-beam timber look!)
    for x in range(x1, x2 + 1):
        for z in range(z1, z2 + 1):
            if (x - x1) % 2 == 0 or z in (z1, z2):
                grid.set(x, GROUND_Y + 5, z, "minecraft:spruce_slab[type=bottom]")
            else:
                grid.set(x, GROUND_Y + 5, z, "minecraft:spruce_trapdoor[facing=north,half=bottom,open=false]")
    mx, mz = (x1 + x2) // 2, (z1 + z2) // 2
    grid.set(mx, GROUND_Y + 5, mz, "minecraft:spruce_planks")
    grid.set(mx, GROUND_Y + 4, mz, "minecraft:lantern[hanging=true]")


def _build_cooking_and_depot(grid: BlockGrid) -> None:
    """Build open-slat wooden cooking stalls (調理場) & a gabled timber repair shed (資材置き場)
    while keeping the Great Hearth Plaza wide open and uncluttered!"""
    # 1. Main Cooking Stall (調理場・大鍋エリア) tucked neatly north-west of Hearth (X=-10..-4, Z=-17..-13)
    _build_open_wooden_stall(grid, -10, -17, -4, -13)
    grid.set(-8, GROUND_Y + 1, -15, "minecraft:campfire[lit=true]")
    grid.set(-8, GROUND_Y + 2, -15, "minecraft:cauldron")
    grid.set(-6, GROUND_Y + 1, -15, "minecraft:campfire[lit=true]")
    grid.set(-6, GROUND_Y + 2, -15, "minecraft:cauldron")
    grid.set(-9, GROUND_Y + 1, -16, "minecraft:crafting_table")
    grid.set(-5, GROUND_Y + 1, -16, "minecraft:barrel[facing=up]")

    # 2. Foreground Market Cooking Stall on the south-east side of Plaza (X=11..17, Z=7..12)
    _build_open_wooden_stall(grid, 11, 7, 17, 12)
    grid.set(13, GROUND_Y + 1, 9, "minecraft:campfire[lit=true]")
    grid.set(13, GROUND_Y + 2, 9, "minecraft:cauldron")
    grid.set(15, GROUND_Y + 1, 9, "minecraft:barrel[facing=up]")
    grid.set(16, GROUND_Y + 1, 9, "minecraft:crafting_table")
    grid.set(16, GROUND_Y + 1, 11, "minecraft:hay_block[axis=y]")

    # 3. Repair Material Depot (資材置き場) — Gabled Timber Lumber Shed (X=15..24, Z=-16..-10)!
    x1, z1, x2, z2 = 15, -16, 24, -10
    for px in (x1, x2):
        for pz in (z1, z2):
            grid.fill_column(px, GROUND_Y + 1, GROUND_Y + 4, pz, "minecraft:spruce_log[axis=y]")
    # Gabled dark-oak & snow roof (NOT a flat white rectangle!)
    for step in range(4):
        ry = GROUND_Y + 5 + step
        lz = z1 - 1 + step
        rz = z2 + 1 - step
        if lz > rz:
            break
        for x in range(x1 - 1, x2 + 2):
            if lz == rz:
                grid.set(x, ry, lz, "minecraft:deepslate_tile_slab[type=bottom]")
            elif step == 0 or x in (x1 - 1, x2 + 1):
                grid.set(x, ry, lz, "minecraft:deepslate_tile_stairs[facing=south,half=bottom]")
                grid.set(x, ry, rz, "minecraft:deepslate_tile_stairs[facing=north,half=bottom]")
            else:
                grid.set(x, ry - 1, lz, "minecraft:deepslate_tiles")
                grid.set(x, ry - 1, rz, "minecraft:deepslate_tiles")
                grid.set(x, ry, lz, "minecraft:snow_block")
                grid.set(x, ry, rz, "minecraft:snow_block")
    grid.set(19, GROUND_Y + 5, -13, "minecraft:spruce_planks")
    grid.set(19, GROUND_Y + 4, -13, "minecraft:lantern[hanging=true]")
    # Stacked logs, anvil, chests & barrels inside lumber shed
    for lx in range(16, 21):
        grid.set(lx, GROUND_Y + 1, -15, "minecraft:spruce_log[axis=x]")
        grid.set(lx, GROUND_Y + 2, -15, "minecraft:spruce_log[axis=x]")
    grid.set(18, GROUND_Y + 1, -12, "minecraft:anvil[facing=south]")
    grid.set(22, GROUND_Y + 1, -14, "minecraft:barrel[facing=up]")
    grid.set(23, GROUND_Y + 1, -14, "minecraft:barrel[facing=up]")
    grid.set(23, GROUND_Y + 2, -14, "minecraft:barrel[facing=up]")
    grid.set(22, GROUND_Y + 1, -12, "minecraft:chest[facing=west]")


def _build_watchtower(grid: BlockGrid, cx: int, cz: int, tier: int = 1) -> None:
    """Build a detailed fortified Japanese watchtower (物見櫓) with smooth snow pagoda roof & warm lanterns."""
    r = 3 if tier >= 2 else 2
    base_h = 18 if tier >= 2 else 11

    grid.fill(cx - r, GROUND_Y, cz - r, cx + r, GROUND_Y + 2, cz + r, "minecraft:stone_bricks")
    grid.fill(cx - r + 1, GROUND_Y + 3, cz - r + 1, cx + r - 1, GROUND_Y + base_h + 7, cz + r - 1, "minecraft:air")

    for dx in (-r, r):
        for dz in (-r, r):
            grid.fill_column(cx + dx, GROUND_Y + 1, GROUND_Y + base_h + 4, cz + dz, "minecraft:dark_oak_log[axis=y]")

    for y in range(GROUND_Y + 3, GROUND_Y + base_h):
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                if (abs(dx) == r or abs(dz) == r) and not (abs(dx) == r and abs(dz) == r):
                    if tier >= 2 and y == GROUND_Y + 10:
                        grid.set(cx + dx, y, cz + dz, "minecraft:dark_oak_planks")
                    elif y % 4 == 2 and (dx == 0 or dz == 0):
                        grid.set(cx + dx, y, cz + dz, "minecraft:ochre_froglight")
                    else:
                        grid.set(cx + dx, y, cz + dz, "minecraft:spruce_planks" if y % 2 == 0 else "minecraft:stripped_spruce_log[axis=y]")

    if tier >= 2:
        mid_y = GROUND_Y + 10
        for dx in range(-r - 1, r + 2):
            for dz in range(-r - 1, r + 2):
                if abs(dx) == r + 1 or abs(dz) == r + 1:
                    grid.set(cx + dx, mid_y, cz + dz, "minecraft:deepslate_tiles")
                    _snow_safe(grid, cx + dx, mid_y + 1, cz + dz, 1)

    deck_y = GROUND_Y + base_h
    grid.fill(cx - r - 1, deck_y, cz - r - 1, cx + r + 1, deck_y, cz + r + 1, "minecraft:dark_oak_planks")
    for dx in range(-r - 1, r + 2):
        for dz in range(-r - 1, r + 2):
            if abs(dx) == r + 1 or abs(dz) == r + 1:
                grid.set(cx + dx, deck_y + 1, cz + dz, "minecraft:spruce_fence")

    grid.set(cx, deck_y + 1, cz, "minecraft:ochre_froglight")
    grid.set(cx, deck_y + 2, cz, "minecraft:ochre_froglight")

    # Smooth snow-topped dark-slate pyramidal roof
    for step in range(r + 3):
        ry = deck_y + 4 + step
        rad = (r + 2) - step
        if rad < 0:
            break
        for dx in range(-rad, rad + 1):
            for dz in range(-rad, rad + 1):
                if abs(dx) == rad or abs(dz) == rad or rad == 0:
                    if step == 0 or rad == 0:
                        grid.set(cx + dx, ry, cz + dz, "minecraft:deepslate_tiles")
                    else:
                        grid.set(cx + dx, ry - 1, cz + dz, "minecraft:deepslate_tiles")
                        grid.set(cx + dx, ry, cz + dz, "minecraft:snow_block")
                    if rad == 0:
                        grid.set(cx, ry + 1, cz, "minecraft:dark_oak_fence")
                        grid.set(cx, ry + 2, cz, "minecraft:lantern[hanging=false]")

    for dx, dz in [(-(r + 2), 0), (r + 2, 0), (0, -(r + 2)), (0, r + 2)]:
        grid.set(cx + dx, deck_y + 3, cz + dz, "minecraft:lantern[hanging=true]")


def _build_gatehouse(grid: BlockGrid, cx: int, cz: int, axis: str = "z", grand: bool = False) -> None:
    """Build a detailed fortified Japanese gatehouse (門) with smooth snow roof & hanging lanterns."""
    half_open = 4 if grand else 3
    clear_h = 7 if grand else 5
    roof_w = half_open + 4

    for w in range(-half_open, half_open + 1):
        for d in range(-2, 3):
            for y in range(GROUND_Y + 1, GROUND_Y + clear_h + 1):
                gx, gz = (cx + w, cz + d) if axis == "z" else (cx + d, cz + w)
                grid.set(gx, y, gz, "minecraft:air")
                if y == GROUND_Y + 1:
                    grid.set(gx, GROUND_Y, gz, "minecraft:stone_bricks")

    for side in (-half_open - 1, half_open + 1):
        for d in (-1, 0, 1):
            px, pz = (cx + side, cz + d) if axis == "z" else (cx + d, cz + side)
            grid.fill_column(px, GROUND_Y, GROUND_Y + clear_h + 3, pz, "minecraft:dark_oak_log[axis=y]")
        for sign in (-2, 2):
            lx, lz = (cx + side, cz + sign) if axis == "z" else (cx + sign, cz + side)
            grid.set(lx, GROUND_Y + clear_h, lz, "minecraft:spruce_fence")
            grid.set(lx, GROUND_Y + clear_h - 1, lz, "minecraft:lantern[hanging=true]")

    for w in range(-half_open - 1, half_open + 2):
        for d in (-1, 0, 1):
            bx, bz = (cx + w, cz + d) if axis == "z" else (cx + d, cz + w)
            grid.set(bx, GROUND_Y + clear_h + 1, bz, "minecraft:dark_oak_planks")
            if d == 0 and abs(w) <= half_open:
                grid.set(bx, GROUND_Y + clear_h + 2, bz, "minecraft:white_terracotta" if w % 2 == 0 else "minecraft:spruce_log[axis=y]")
                if grand:
                    grid.set(bx, GROUND_Y + clear_h + 3, bz, "minecraft:ochre_froglight" if w % 2 == 0 else "minecraft:dark_oak_log[axis=y]")

    grid.set(cx, GROUND_Y + clear_h, cz, "minecraft:lantern[hanging=true]")

    tiers = 5 if grand else 4
    base_ry = GROUND_Y + clear_h + (4 if grand else 3)
    for step in range(tiers):
        ry = base_ry + step
        depth_r = (tiers - 1) - step
        w_lim = roof_w - (step // 2)
        for w in range(-w_lim, w_lim + 1):
            is_end = (abs(w) == w_lim)
            for d in (-depth_r, depth_r) if depth_r > 0 else (0,):
                rx, rz = (cx + w, cz + d) if axis == "z" else (cx + d, cz + w)
                if depth_r == 0:
                    grid.set(rx, ry, rz, "minecraft:deepslate_tiles")
                    grid.set(rx, ry + 1, rz, "minecraft:gold_block" if (grand and is_end) else "minecraft:deepslate_tile_slab[type=bottom]")
                elif step == 0 or is_end:
                    grid.set(rx, ry, rz, "minecraft:deepslate_tiles")
                else:
                    grid.set(rx, ry - 1, rz, "minecraft:deepslate_tiles")
                    grid.set(rx, ry, rz, "minecraft:snow_block")


def _build_palisade_segment(grid: BlockGrid, x1: int, z1: int, x2: int, z2: int, outer_dir: Tuple[int, int]) -> None:
    """Build a fortified spruce log palisade wall with stone plinth, timber crossbeam & exterior spikes."""
    xa, xb = min(x1, x2), max(x1, x2)
    za, zb = min(z1, z2), max(z1, z2)
    ox, oz = outer_dir
    axis_horiz = "x" if (xb - xa) >= (zb - za) else "z"

    for x in range(xa, xb + 1):
        for z in range(za, zb + 1):
            grid.set(x, GROUND_Y, z, "minecraft:cobblestone")
            grid.set(x, GROUND_Y + 1, z, "minecraft:stone_bricks")
            top_h = 7 if (x + z) % 2 == 0 else 6
            grid.fill_column(x, GROUND_Y + 2, GROUND_Y + top_h, z, "minecraft:spruce_log[axis=y]")
            # Horizontal timber binding beam at Y=GROUND_Y+4 for architectural realism
            if (x + z) % 4 == 2:
                grid.set(x, GROUND_Y + 4, z, f"minecraft:stripped_spruce_log[axis={axis_horiz}]")
            if top_h == 7:
                _snow_safe(grid, x, GROUND_Y + top_h + 1, z, 1)
            # Interior walkway parapet (only where air!)
            ix, iz = x - ox, z - oz
            if grid.get_raw(ix, GROUND_Y + 5, iz) == 0:
                if (x + z) % 3 == 0 and grid.get_raw(ix, GROUND_Y + 1, iz) == 0:
                    grid.fill_column(ix, GROUND_Y + 1, GROUND_Y + 4, iz, "minecraft:spruce_fence")
                grid.set(ix, GROUND_Y + 5, iz, "minecraft:spruce_slab[type=top]")
            # Exterior wooden defensive spikes
            ex, ez = x + ox, z + oz
            if (x + z) % 3 == 0 and grid.get_raw(ex, GROUND_Y + 1, ez) == 0:
                grid.set(ex, GROUND_Y + 1, ez, "minecraft:spruce_fence")
                if (x + z) % 6 == 0:
                    grid.set(ex, GROUND_Y + 2, ez, "minecraft:spruce_fence")


def build_base_town(grid: BlockGrid) -> None:
    """Construct the entire master-detailed fortified Japanese Base Town (75 x 99 blocks)."""
    _pave_base_ground(grid)

    # 1. Wide-Open Great Hearth Plaza at (0, 65, 0)
    _build_great_hearth(grid)

    # 2. Grand 2-Story Main Hall / 本陣 (-30..-14, -13..+11)
    _build_main_hall_honjin(grid)

    # 3. Open-Beam Cooking Stalls & Gabled Lumber Repair Depot
    _build_cooking_and_depot(grid)

    # 4. Courtyard 1 Houses (framed nicely around the open plaza, just like reference.jpg!)
    build_japanese_house(grid, -31, -30, -18, -22, stories=1, ridge_axis="x", door_side="south", chimney=True)
    build_japanese_house(grid, 9, -30, 27, -21, stories=1, ridge_axis="x", door_side="south", chimney=True)
    build_japanese_house(grid, -31, 14, -17, 20, stories=1, ridge_axis="x", door_side="north", chimney=True)
    build_japanese_house(grid, 22, 6, 31, 17, stories=1, ridge_axis="z", door_side="west", chimney=False)

    # 5. Courtyard 2: Dense Bustling Townhouse District (10 Varied Traditional Townhouses!)
    # West inner row
    build_japanese_house(grid, -18, 26, -7, 34, stories=2, ridge_axis="z", door_side="east", chimney=True)
    build_japanese_house(grid, -18, 37, -7, 45, stories=1, ridge_axis="x", door_side="east", chimney=False)
    build_japanese_house(grid, -18, 48, -7, 56, stories=2, ridge_axis="z", door_side="east", chimney=True)
    # West outer row
    build_japanese_house(grid, -32, 27, -21, 38, stories=2, ridge_axis="z", door_side="east", chimney=False)
    build_japanese_house(grid, -32, 41, -21, 55, stories=1, ridge_axis="z", door_side="east", chimney=True)
    # East inner row (leaving wide cross-street Z=41..46 to East Town Gate!)
    build_japanese_house(grid, 7, 26, 18, 34, stories=2, ridge_axis="z", door_side="west", chimney=False)
    build_japanese_house(grid, 7, 36, 17, 40, stories=1, ridge_axis="x", door_side="west", chimney=False)
    build_japanese_house(grid, 7, 48, 18, 56, stories=2, ridge_axis="x", door_side="west", chimney=True)
    # East outer row
    build_japanese_house(grid, 21, 27, 31, 37, stories=2, ridge_axis="z", door_side="west", chimney=True)
    build_japanese_house(grid, 21, 48, 31, 56, stories=1, ridge_axis="z", door_side="west", chimney=False)

    # Warm lantern lampposts lining the central avenue
    for lz in (15, 28, 37, 45, 53, 59):
        for lx in (-5, 5):
            grid.set(lx, GROUND_Y + 1, lz, "minecraft:cobblestone_wall")
            grid.fill_column(lx, GROUND_Y + 2, GROUND_Y + 5, lz, "minecraft:spruce_fence")
            grid.set(lx, GROUND_Y + 6, lz, "minecraft:spruce_slab[type=bottom]")
            in_x = lx + (1 if lx < 0 else -1)
            grid.set(in_x, GROUND_Y + 5, lz, "minecraft:spruce_fence")
            grid.set(in_x, GROUND_Y + 4, lz, "minecraft:lantern[hanging=true]")

    # 6. Outer Palisade Perimeter (X=-36..+35, Z=-34..+62)
    _build_palisade_segment(grid, -35, -34, -5, -34, (0, -1))
    _build_palisade_segment(grid, 5, -34, 34, -34, (0, -1))
    # West wall (West Mountain Shrine Gate at Z=-22..-14!)
    _build_palisade_segment(grid, -36, -33, -36, -23, (-1, 0))
    _build_palisade_segment(grid, -36, -13, -36, 61, (-1, 0))
    # East wall (East Plaza Gate at Z=-4..+4, East Town Gate at Z=+40..+47)
    _build_palisade_segment(grid, 35, -33, 35, -5, (1, 0))
    _build_palisade_segment(grid, 35, 5, 35, 39, (1, 0))
    _build_palisade_segment(grid, 35, 48, 35, 61, (1, 0))
    # South / Bridge-facing wall (Grand Bridge Gate at X=-6..+6)
    _build_palisade_segment(grid, -35, 62, -7, 62, (0, 1))
    _build_palisade_segment(grid, 7, 62, 34, 62, (0, 1))
    # Inner dividing palisade (Z=+22)
    _build_palisade_segment(grid, -34, 22, -5, 22, (0, 1))
    _build_palisade_segment(grid, 5, 22, 33, 22, (0, 1))

    # 7. Six Fortified Watchtowers (物見櫓)
    _build_watchtower(grid, -36, -34, tier=1)  # NW corner
    _build_watchtower(grid, 35, -34, tier=1)   # NE corner
    _build_watchtower(grid, -36, 22, tier=1)   # Mid-west divider tower
    _build_watchtower(grid, 35, 22, tier=1)    # Mid-east divider tower
    _build_watchtower(grid, -18, 62, tier=2)   # HERO TALL 3-Story Bridge Gate West Watchtower!
    _build_watchtower(grid, 18, 62, tier=1)    # Bridge Gate East Watchtower

    # 8. Six Fortified Gatehouses
    _build_gatehouse(grid, 0, -34, axis="z", grand=False)     # North Forest Gate
    _build_gatehouse(grid, -36, -18, axis="x", grand=False)   # West Mountain Shrine Gate
    _build_gatehouse(grid, 0, 22, axis="z", grand=False)      # Inner Dividing Gate (中門)
    _build_gatehouse(grid, 35, 0, axis="x", grand=False)      # East Plaza Gate
    _build_gatehouse(grid, 35, 43, axis="x", grand=False)     # East Town Gate
    _build_gatehouse(grid, 0, 62, axis="z", grand=True)       # Grand Bridge Gate (大門・橋門)

    # 9. Destructible Barricades flanking the Bridge Gate entrance (leaving X=-3..+3 open!)
    for bx in list(range(-13, -3)) + list(range(4, 14)):
        grid.set(bx, GROUND_Y + 1, 64, "minecraft:spruce_fence")
        if abs(bx) % 2 == 1:
            grid.set(bx, GROUND_Y + 2, 64, "minecraft:spruce_fence")

    # 10. Foreground Rustic Fence, Roadside Warm Lanterns & Supply Crates (matching bottom of reference.jpg!)
    for z in range(-28, 36):
        if -4 <= z <= 4:
            continue
        if grid.get_raw(41, GROUND_Y + 1, z) == 0:
            grid.set(41, GROUND_Y + 1, z, "minecraft:spruce_fence")
            if z % 12 == 0:
                grid.set(41, GROUND_Y + 2, z, "minecraft:spruce_fence")
                grid.set(41, GROUND_Y + 3, z, "minecraft:lantern[hanging=false]")
    for cx, cz in [(37, 12), (38, 12), (37, 13), (37, 29), (38, 30), (24, 64), (-25, 64)]:
        grid.set(cx, GROUND_Y + 1, cz, "minecraft:barrel[facing=up]")
        if (cx + cz) % 2 == 0:
            grid.set(cx, GROUND_Y + 2, cz, "minecraft:spruce_slab[type=bottom]")
