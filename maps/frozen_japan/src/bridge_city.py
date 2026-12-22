"""v3 Bridges & Frozen City — Architectural Realism Overhaul:
- Two detailed foreground Frozen Creek bridges (Stone Arched Bridge + Timber Bridge)
- Sleek 92-block 7-Arch Long Bridge across the meandering Frozen River (Z=65..156, X=-5..+5)
- Snowy Waterfront Shore + Low Waterfront Storefronts in front of the Viaduct (Z=152..163)
- Authentic Weathered Railway Viaduct / Arched Overpass with Illuminated Commuter Train (Z=165..174, Y=77)
- Realistic Varied Shopping District (Z=176..208) + Non-Uniform Skyscrapers (clustered warm office rooms,
  curtain-wall glass, setbacks, spires up to Y=166) + Left-Cluster Industrial Smokestacks (like reference.jpg!)."""
from __future__ import annotations

import math

from grid import BlockGrid
from terrain import GROUND_Y, RIVER_ICE_Y, _hash2, creek_center_x


def build_creek_bridges(grid: BlockGrid) -> None:
    """Build the two foreground bridges spanning the winding Frozen Creek on the +X side of the Base Town."""
    # --- Bridge 1: Stone Arched Bridge (Z=-3..+3, X=37..80) ---
    cx_mid = int(round(creek_center_x(0)))
    for x in range(37, 81):
        t = (x - cx_mid) / 16.0
        arch_lift = max(0, int(round(2.8 * (1.0 - t * t))))
        deck_y = GROUND_Y + arch_lift
        for z in range(-3, 4):
            grid.clear_column_above(x, deck_y + 1, z)
            is_edge = (z == -3 or z == 3)
            grid.set(x, deck_y, z, "minecraft:stone_bricks" if is_edge else ("minecraft:cobblestone" if (x + z) % 2 == 0 else "minecraft:andesite"))
            if abs(x - cx_mid) >= 10:
                grid.fill_column(x, 57, deck_y - 1, z, "minecraft:stone_bricks")
            else:
                grid.set(x, deck_y - 1, z, "minecraft:stone_bricks")
                if abs(x - cx_mid) >= 7:
                    grid.fill_column(x, 58, deck_y - 2, z, "minecraft:stone_bricks")
            if is_edge:
                grid.set(x, deck_y + 1, z, "minecraft:stone_brick_wall")
                if x in (42, cx_mid - 7, cx_mid, cx_mid + 7, 76):
                    grid.set(x, deck_y + 2, z, "minecraft:lantern[hanging=false]")

    # --- Bridge 2: Timber Footbridge (Z=40..46, X=37..86) ---
    for x in range(37, 87):
        for z in range(40, 47):
            grid.clear_column_above(x, GROUND_Y + 1, z)
            is_edge = (z == 40 or z == 46)
            grid.set(x, GROUND_Y, z, "minecraft:spruce_log[axis=x]" if is_edge else "minecraft:spruce_planks")
            if is_edge:
                grid.set(x, GROUND_Y + 1, z, "minecraft:spruce_fence")
                if x % 8 == 0:
                    grid.fill_column(x, 57, GROUND_Y - 1, z, "minecraft:spruce_log[axis=y]")
                    grid.set(x, GROUND_Y + 2, z, "minecraft:lantern[hanging=false]")


def build_long_arched_bridge(grid: BlockGrid) -> None:
    """Build the sleek, 92-block-long 7-Arch Stone Bridge spanning the meandering Frozen River (Z=65..156, X=-5..+5)."""
    z_start, z_end = 65, 156
    # 7 graceful 13-block arches: piers at Z = 65, 78, 91, 104, 117, 130, 143, 156
    pier_zs = [65 + 13 * i for i in range(8)]

    for z in range(z_start, z_end + 1):
        for x in range(-5, 6):
            grid.clear_column_above(x, GROUND_Y + 1, z)

    for z in range(z_start, z_end + 1):
        nearest_pier = min(abs(z - pz) for pz in pier_zs)
        is_pier = (nearest_pier <= 1)

        for x in range(-5, 6):
            if abs(x) == 5:
                grid.set(x, GROUND_Y, z, "minecraft:stone_bricks")
            elif abs(x) == 4:
                grid.set(x, GROUND_Y, z, "minecraft:polished_andesite")
            else:
                n = _hash2(x, z, 777)
                grid.set(x, GROUND_Y, z, "minecraft:cobblestone" if n < 0.42 else ("minecraft:stone_bricks" if n < 0.78 else "minecraft:andesite"))

            grid.set(x, GROUND_Y - 1, z, "minecraft:stone_bricks")

            if is_pier:
                grid.fill_column(x, 56, GROUND_Y - 2, z, "minecraft:stone_bricks" if (x + z) % 3 != 0 else "minecraft:cracked_stone_bricks")
                if nearest_pier == 0 and abs(x) == 5:
                    nose_x = 6 if x > 0 else -6
                    grid.fill_column(nose_x, 56, GROUND_Y - 1, z, "minecraft:polished_deepslate")
                    grid.set(nose_x, GROUND_Y, z, "minecraft:stone_brick_slab[type=bottom]")
            else:
                # Graceful arch curve underneath bridge
                arch_under = min(GROUND_Y - 1, 59 + int(round(4.2 * math.sin((nearest_pier - 1) / 5.5 * (math.pi / 2.0)))))
                if arch_under <= GROUND_Y - 2:
                    grid.fill_column(x, arch_under, GROUND_Y - 2, z, "minecraft:stone_bricks")
                for cy in range(RIVER_ICE_Y + 1, arch_under):
                    grid.set(x, cy, z, "minecraft:air")

            # Sleek balustrades & warm vintage iron-bar streetlamps every 13 blocks (at piers + midpoints)
            if abs(x) == 5:
                if nearest_pier == 0:
                    grid.set(x, GROUND_Y + 1, z, "minecraft:chiseled_stone_bricks")
                    grid.set(x, GROUND_Y + 2, z, "minecraft:stone_brick_wall")
                    grid.fill_column(x, GROUND_Y + 3, GROUND_Y + 5, z, "minecraft:iron_bars")
                    grid.set(x, GROUND_Y + 6, z, "minecraft:deepslate_tile_slab[type=bottom]")
                    in_x = 4 if x > 0 else -4
                    grid.set(in_x, GROUND_Y + 5, z, "minecraft:iron_bars")
                    grid.set(in_x, GROUND_Y + 4, z, "minecraft:lantern[hanging=true]")
                elif z % 2 == 0:
                    grid.set(x, GROUND_Y + 1, z, "minecraft:stone_brick_wall")
                    grid.set(x, GROUND_Y + 2, z, "minecraft:stone_brick_slab[type=bottom]")
                else:
                    grid.set(x, GROUND_Y + 1, z, "minecraft:iron_bars")

    # Pave bridge landing plaza on the snowy city waterfront (X=-8..+8, Z=156..165)
    for z in range(156, 166):
        for x in range(-8, 9):
            grid.clear_column_above(x, GROUND_Y + 1, z)
            grid.fill_column(x, 60, GROUND_Y - 1, z, "minecraft:stone")
            grid.set(x, GROUND_Y, z, "minecraft:cobblestone" if (x + z) % 2 == 0 else "minecraft:stone_bricks")
            if abs(x) == 8 and z % 4 == 0:
                grid.set(x, GROUND_Y + 1, z, "minecraft:stone_brick_wall")
                grid.fill_column(x, GROUND_Y + 2, GROUND_Y + 4, z, "minecraft:iron_bars")
                grid.set(x, GROUND_Y + 5, z, "minecraft:lantern[hanging=false]")


def _build_viaduct(grid: BlockGrid) -> None:
    """Build the authentic weathered Japanese Concrete & Brick Railway Viaduct (Z=165..174, Y=77)
    with a grand central bridge tunnel portal AND a glowing frozen commuter train on the tracks!"""
    deck_y = GROUND_Y + 13  # Y = 77
    z_front, z_back = 165, 173

    for x in range(grid.min_x + 3, grid.max_x - 2):
        for z in range(z_front, z_back + 1):
            grid.clear_column_above(x, GROUND_Y + 1, z)
            grid.set(x, GROUND_Y, z, "minecraft:cobblestone" if abs(x) <= 8 else "minecraft:stone_bricks")

        in_main_tunnel = (-7 <= x <= 7)
        ax = (x - 11) % 13
        is_pillar = (not in_main_tunnel) and (ax <= 2 or abs(x) in (8, 9))

        for z in range(z_front, z_back + 1):
            grid.set(x, deck_y - 1, z, "minecraft:gray_terracotta")
            grid.set(x, deck_y, z, "minecraft:polished_andesite" if z in (z_front + 1, z_back - 1) else "minecraft:deepslate")

            if z == z_front or z == z_back:
                grid.set(x, deck_y + 1, z, "minecraft:stone_brick_wall")
                if x % 16 == 0:
                    # Overhead rail catenary gantry & warm station lamp
                    grid.fill_column(x, deck_y + 2, deck_y + 5, z, "minecraft:iron_bars")
                    grid.set(x, deck_y + 6, z, "minecraft:ochre_froglight")
            elif z in (z_front + 2, z_back - 2):
                grid.set(x, deck_y + 1, z, "minecraft:iron_bars" if x % 2 == 0 else "minecraft:snow[layers=1]")

            # Glowing frozen commuter train cars resting along the elevated viaduct (X = -38..+54)!
            # Creates that unmistakable warm horizontal light-ribbon across the overpass in reference.jpg!
            if -38 <= x <= 54 and (z_front + 3 <= z <= z_back - 3):
                car_pos = (x + 38) % 16
                if car_pos < 14:
                    grid.set(x, deck_y + 1, z, "minecraft:gray_concrete")
                    if z in (z_front + 3, z_back - 3):
                        grid.set(x, deck_y + 2, z, "minecraft:ochre_froglight" if (car_pos % 2 == 1) else "minecraft:light_gray_concrete")
                    else:
                        grid.set(x, deck_y + 2, z, "minecraft:air")
                    grid.set(x, deck_y + 3, z, "minecraft:light_gray_concrete")
                    grid.set(x, deck_y + 4, z, "minecraft:snow[layers=1]")

            if is_pillar:
                mat = "minecraft:stone_bricks" if z in (z_front, z_back) else "minecraft:gray_terracotta"
                if (x + z) % 5 == 0 and z in (z_front, z_back):
                    mat = "minecraft:cracked_stone_bricks"
                grid.fill_column(x, GROUND_Y + 1, deck_y - 2, z, mat)
            elif in_main_tunnel:
                dx = abs(x)
                arch_y = deck_y - 2 if dx <= 4 else (deck_y - 4 if dx == 5 else (deck_y - 6 if dx == 6 else deck_y - 9))
                if arch_y <= deck_y - 2:
                    grid.fill_column(x, arch_y, deck_y - 2, z, "minecraft:stone_bricks")
                if dx == 0 and z in (z_front + 1, z_back - 1):
                    grid.set(x, deck_y - 2, z, "minecraft:sea_lantern")
            else:
                dist_mid = abs(ax - 7)
                arch_y = deck_y - 2 if dist_mid <= 2 else (deck_y - 4 if dist_mid == 3 else (deck_y - 6 if dist_mid == 4 else deck_y - 8))
                if arch_y <= deck_y - 2:
                    grid.fill_column(x, arch_y, deck_y - 2, z, "minecraft:stone_bricks")


def _build_city_building(
    grid: BlockGrid,
    x1: int,
    z1: int,
    x2: int,
    z2: int,
    height: int,
    *,
    wall_mat: str,
    trim_mat: str,
    glass_mat: str = "minecraft:gray_stained_glass",
    awning_mat: str | None = None,
    style: str = "modern",  # "modern", "curtain", "stepped", "shop_gable"
    spire: bool = False,
    seed: int = 1,
) -> None:
    """Build a realistic, varied urban commercial storefront or skyscraper with CLUSTERED warm lit office rooms
    (NOT noisy 1x1 checkerboard dots!) and diverse architectural styles."""
    xa, xb = min(x1, x2), max(x1, x2)
    za, zb = min(z1, z2), max(z1, z2)
    top_y = min(grid.max_y - 16, GROUND_Y + height)
    floor_h = 4

    grid.fill(xa, GROUND_Y, za, xb, GROUND_Y, zb, "minecraft:polished_andesite")

    for y in range(GROUND_Y + 1, top_y + 1):
        rel = y - GROUND_Y
        is_floor_band = (rel % floor_h == 0)
        is_win_row = (rel % floor_h in (2, 3))
        floor_idx = rel // floor_h

        inset = 0
        if style == "stepped" and height >= 30 and (xb - xa) >= 10 and (zb - za) >= 10:
            if rel > int(height * 0.76):
                inset = 2
            elif rel > int(height * 0.52):
                inset = 1

        cxa, cxb = xa + inset, xb - inset
        cza, czb = za + inset, zb - inset

        # Snow-topped setback terrace ledge
        if inset > 0 and (rel == int(height * 0.52) + 1 or rel == int(height * 0.76) + 1):
            pxa, pxb = xa + inset - 1, xb - inset + 1
            pza, pzb = za + inset - 1, zb - inset + 1
            grid.fill(pxa, y - 1, pza, pxb, y - 1, pzb, trim_mat)
            for sx in range(pxa, pxb + 1):
                for sz in range(pza, pzb + 1):
                    if sx == pxa or sx == pxb or sz == pza or sz == pzb:
                        grid.set(sx, y, sz, "minecraft:snow[layers=1]")

        for x in range(cxa, cxb + 1):
            for z in range(cza, czb + 1):
                on_x = (x == cxa or x == cxb)
                on_z = (z == cza or z == czb)
                if not (on_x or on_z):
                    continue
                is_corner = on_x and on_z
                coord_along = (x - cxa) if on_z else (z - cza)
                span_len = (cxb - cxa) if on_z else (czb - cza)

                if is_corner or is_floor_band:
                    grid.set(x, y, z, trim_mat)
                elif is_win_row:
                    # Continuous ribbon windows for "curtain" style; grouped 3-wide office windows for "modern/stepped"
                    is_mullion = (coord_along % 4 == 0) if style != "curtain" else (coord_along == 0 or coord_along == span_len)
                    if is_mullion:
                        grid.set(x, y, z, wall_mat)
                    else:
                        # Clustered room lighting (4-block wide rooms share lit/unlit state -> looks 10x more realistic!)
                        room_id = coord_along // 4
                        lit_roll = _hash2(room_id * 11 + seed * 5, floor_idx * 17 + (1 if on_z else 3), 505)
                        if rel <= 3 and awning_mat is not None:
                            grid.set(x, y, z, "minecraft:ochre_froglight" if lit_roll < 0.78 else glass_mat)
                        elif lit_roll < 0.24:
                            grid.set(x, y, z, "minecraft:ochre_froglight")
                        elif lit_roll < 0.30:
                            grid.set(x, y, z, "minecraft:glowstone")
                        else:
                            grid.set(x, y, z, glass_mat)
                else:
                    grid.set(x, y, z, wall_mat)

    final_inset = 2 if (style == "stepped" and height >= 30 and (xb - xa) >= 10 and (zb - za) >= 10) else 0
    rxa, rxb = xa + final_inset, xb - final_inset
    rza, rzb = za + final_inset, zb - final_inset

    if style == "shop_gable" and (rzb - rza) <= 12:
        # Pitched snowy urban commercial roof for front shopping street variety!
        half_s = (rzb - rza) // 2
        for st in range(half_s + 1):
            ry = top_y + st
            lz, rz = rza + st, rzb - st
            if lz > rz:
                break
            for x in range(rxa, rxb + 1):
                if lz == rz:
                    grid.set(x, ry, lz, "minecraft:deepslate_tiles")
                elif st == 0 or x in (rxa, rxb):
                    grid.set(x, ry, lz, "minecraft:deepslate_tile_stairs[facing=south,half=bottom]")
                    grid.set(x, ry, rz, "minecraft:deepslate_tile_stairs[facing=north,half=bottom]")
                else:
                    grid.set(x, ry - 1, lz, "minecraft:deepslate_tiles")
                    grid.set(x, ry - 1, rz, "minecraft:deepslate_tiles")
                    grid.set(x, ry, lz, "minecraft:snow_block")
                    grid.set(x, ry, rz, "minecraft:snow_block")
                if x in (rxa, rxb):
                    for fz in range(lz + 1, rz):
                        grid.set(x, ry, fz, wall_mat)
    else:
        grid.fill(rxa, top_y, rza, rxb, top_y, rzb, trim_mat)
        for x in range(rxa, rxb + 1):
            for z in range(rza, rzb + 1):
                if x == rxa or x == rxb or z == rza or z == rzb:
                    grid.set(x, top_y + 1, z, trim_mat)
                    if top_y + 2 <= grid.max_y:
                        grid.set(x, top_y + 2, z, "minecraft:snow[layers=1]")
                else:
                    grid.set(x, top_y + 1, z, "minecraft:snow[layers=2]" if (x + z) % 2 == 0 else "minecraft:snow[layers=1]")

        mx, mz = (rxa + rxb) // 2, (rza + rzb) // 2
        if spire and top_y + 16 <= grid.max_y:
            grid.fill(mx - 2, top_y + 1, mz - 2, mx + 2, top_y + 4, mz + 2, "minecraft:gray_concrete")
            grid.fill_column(mx, top_y + 5, top_y + 14, mz, "minecraft:iron_bars")
            grid.set(mx, top_y + 15, mz, "minecraft:red_concrete")
            grid.set(mx, top_y + 16, mz, "minecraft:redstone_lamp[lit=true]")
        elif height >= 16 and (rxb - rxa) >= 8 and (rzb - rza) >= 8:
            # Asymmetric rooftop elevator penthouse & water tank silhouette
            px1, pz1 = rxa + 2, rza + 2
            grid.fill(px1, top_y + 1, pz1, px1 + 3, top_y + 3, pz1 + 3, "minecraft:light_gray_concrete")
            grid.fill(px1, top_y + 4, pz1, px1 + 3, top_y + 4, pz1 + 3, "minecraft:snow[layers=1]")
            grid.fill_column(rxb - 2, top_y + 1, top_y + 4, rzb - 2, "minecraft:iron_bars")

    if awning_mat is not None:
        for x in range(xa + 1, xb):
            grid.set(x, GROUND_Y + 4, za - 1, awning_mat if x % 2 == 0 else "minecraft:white_wool")
            grid.set(x, GROUND_Y + 5, za - 1, "minecraft:snow[layers=1]")


def _build_smokestack(grid: BlockGrid, cx: int, cz: int, height: int) -> None:
    """Build a slender striped industrial smokestack with long drifting winter smoke plume."""
    top_y = min(grid.max_y - 20, GROUND_Y + height)
    grid.fill(cx - 3, GROUND_Y + 1, cz - 3, cx + 3, GROUND_Y + 12, cz + 3, "minecraft:bricks")
    grid.fill(cx - 3, GROUND_Y + 13, cz - 3, cx + 3, GROUND_Y + 13, cz + 3, "minecraft:snow[layers=1]")

    for y in range(GROUND_Y + 13, top_y + 1):
        rad = 2 if y < GROUND_Y + height // 2 else 1
        band = (y % 8 in (0, 1))
        mat = "minecraft:white_concrete" if band else ("minecraft:gray_concrete" if y % 2 == 0 else "minecraft:bricks")
        for dx in range(-rad, rad + 1):
            for dz in range(-rad, rad + 1):
                if abs(dx) == rad and abs(dz) == rad and rad >= 2:
                    continue
                if abs(dx) == rad or abs(dz) == rad:
                    grid.set(cx + dx, y, cz + dz, mat)

    # Billowing soft diagonal winter smoke plume drifting right-upward (matching reference.jpg!)
    for step in range(1, 20):
        sy = top_y + int(step * 0.85)
        sx = cx + int(step * 0.70)
        sz = cz - int(step * 0.25)
        if sy >= grid.max_y:
            break
        r = 1 if step < 5 else (2 if step < 12 else 3)
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                if abs(dx) + abs(dz) <= r and (dx + dz + step) % 2 == 0:
                    grid.set(sx + dx, sy, sz + dz, "minecraft:light_gray_stained_glass" if step < 10 else "minecraft:white_stained_glass")


def build_frozen_city(grid: BlockGrid) -> None:
    """Construct the realistic Frozen City (市街地):
    - Low waterfront shops & snow shore in front of the Viaduct (Z=154..163)
    - Weathered Elevated Railway Viaduct with Illuminated Commuter Train (Z=165..173)
    - Playable Frozen Shopping Street (Z=175..206)
    - Diverse Non-Uniform Metropolitan Skyscrapers (Z=208..260, up to Y=166)
    - Left-Cluster Industrial Smokestacks (X=-84..-52, Z=214..228, matching reference.jpg!)."""
    # 1. Pave city avenues & snowy blocks (Z=174..265)
    for z in range(174, grid.max_z + 1):
        for x in range(grid.min_x, grid.max_x + 1):
            grid.clear_column_above(x, GROUND_Y + 1, z)
            in_main_ave = (-8 <= x <= 8 and 174 <= z <= 225)
            in_cross_st = (
                (174 <= z <= 179 and -118 <= x <= 104)
                or (194 <= z <= 201 and -114 <= x <= 100)
            )
            if in_main_ave or in_cross_st:
                n = _hash2(x, z, 808)
                grid.set(x, GROUND_Y, z, "minecraft:deepslate" if abs(x) <= 4 and in_main_ave else ("minecraft:polished_andesite" if n < 0.5 else "minecraft:stone_bricks"))
                if n > 0.85 and abs(x) > 4:
                    grid.set(x, GROUND_Y + 1, z, "minecraft:snow[layers=1]")
            else:
                n = _hash2(x, z, 809)
                grid.set(x, GROUND_Y, z, "minecraft:snow_block" if (abs(x) > 106 or n > 0.44) else "minecraft:stone_bricks")
                if n > 0.72 and abs(x) <= 112:
                    grid.set(x, GROUND_Y + 1, z, "minecraft:snow[layers=1]")

    # 2. Low Waterfront Townhouses / Warehouses IN FRONT of the Viaduct on the snowy shore (Z=155..163)!
    waterfront_shops = [
        (-28, 156, -13, 163, 9, "minecraft:bricks", "minecraft:stone_bricks", "minecraft:red_wool", "shop_gable"),
        (-48, 157, -33, 163, 8, "minecraft:mud_bricks", "minecraft:polished_deepslate", None, "shop_gable"),
        (-74, 158, -58, 163, 7, "minecraft:light_gray_terracotta", "minecraft:gray_concrete", None, "modern"),
        (13, 156, 28, 163, 9, "minecraft:light_gray_terracotta", "minecraft:stone_bricks", "minecraft:cyan_terracotta", "shop_gable"),
        (33, 157, 48, 163, 8, "minecraft:bricks", "minecraft:gray_concrete", None, "shop_gable"),
        (56, 158, 74, 163, 8, "minecraft:gray_terracotta", "minecraft:stone_bricks", None, "modern"),
    ]
    for i, (x1, z1, x2, z2, h, wm, tm, awn, st) in enumerate(waterfront_shops):
        # Ensure solid ground beneath waterfront shop
        grid.fill(x1, GROUND_Y - 3, z1, x2, GROUND_Y, z2, "minecraft:stone")
        grid.fill(x1, GROUND_Y + 1, z1, x2, GROUND_Y + h + 8, z2, "minecraft:air")
        _build_city_building(grid, x1, z1, x2, z2, h, wall_mat=wm, trim_mat=tm, awning_mat=awn, style=st, seed=300 + i)

    # 3. Authentic Weathered Railway Viaduct with Illuminated Train (Z=165..173)
    _build_viaduct(grid)

    # 4. Playable Frozen Shopping District (商店街: Z=180..192 & Z=202..214)
    shop_styles = [
        ("minecraft:bricks", "minecraft:stone_bricks", "minecraft:red_wool", "shop_gable"),
        ("minecraft:light_gray_terracotta", "minecraft:gray_concrete", "minecraft:cyan_terracotta", "modern"),
        ("minecraft:mud_bricks", "minecraft:polished_deepslate", "minecraft:brown_terracotta", "shop_gable"),
        ("minecraft:cyan_terracotta", "minecraft:polished_andesite", "minecraft:red_wool", "modern"),
        ("minecraft:gray_terracotta", "minecraft:stone_bricks", None, "modern"),
        ("minecraft:light_gray_concrete", "minecraft:gray_concrete", None, "curtain"),
    ]
    idx = 0
    for row_z1, row_z2, base_h in [(180, 192, 15), (202, 214, 24)]:
        x_cur = -10
        while x_cur > -112:
            w = 12 + int(_hash2(x_cur, row_z1, 17) * 9)
            x_left = max(-114, x_cur - w)
            dist_factor = max(0.55, 1.0 - abs(x_cur) / 160.0)
            h = int((base_h + _hash2(x_left, row_z1, 29) * 12) * dist_factor)
            wm, tm, awn, st = shop_styles[idx % len(shop_styles)]
            _build_city_building(grid, x_left, row_z1, x_cur, row_z2, h, wall_mat=wm, trim_mat=tm, awning_mat=awn if abs(x_cur) < 64 else None, style=st, seed=10 + idx)
            idx += 1
            x_cur = x_left - 3
        x_cur = 10
        while x_cur < 98:
            w = 12 + int(_hash2(x_cur, row_z1, 19) * 9)
            x_right = min(102, x_cur + w)
            dist_factor = max(0.55, 1.0 - abs(x_cur) / 160.0)
            h = int((base_h + _hash2(x_right, row_z1, 31) * 12) * dist_factor)
            wm, tm, awn, st = shop_styles[idx % len(shop_styles)]
            _build_city_building(grid, x_cur, row_z1, x_right, row_z2, h, wall_mat=wm, trim_mat=tm, awning_mat=awn if abs(x_cur) < 64 else None, style=st, seed=10 + idx)
            idx += 1
            x_cur = x_right + 3

    # 5. Diverse Non-Uniform Metropolitan Skyscraper Skyline (Z=218..260, up to Y=166 — visible from Base Town!)
    # Varied footprints (wide slabs, tall narrow towers, stepped office towers, glass curtain towers)
    skyscrapers = [
        # Mid-skyline varied towers (Z=218..237)
        (-116, 220, -96, 236, 30, "minecraft:gray_terracotta", "minecraft:gray_concrete", "modern", False),
        (-42, 218, -24, 235, 56, "minecraft:cyan_terracotta", "minecraft:gray_concrete", "stepped", False),
        (-20, 219, -8, 237, 68, "minecraft:light_gray_concrete", "minecraft:polished_deepslate", "curtain", True),
        (-4, 218, 16, 234, 60, "minecraft:gray_concrete", "minecraft:light_gray_concrete", "stepped", False),
        (20, 219, 34, 237, 54, "minecraft:light_gray_terracotta", "minecraft:gray_concrete", "curtain", False),
        (38, 220, 58, 234, 44, "minecraft:cyan_terracotta", "minecraft:polished_andesite", "modern", False),
        (64, 220, 82, 236, 36, "minecraft:gray_concrete", "minecraft:stone_bricks", "modern", False),
        (86, 221, 102, 235, 26, "minecraft:light_gray_concrete", "minecraft:gray_concrete", "modern", False),
        # Far-skyline monumental downtown skyline (Z=240..260, rising up to +102 blocks -> Y=166!)
        (-122, 242, -100, 258, 34, "minecraft:gray_terracotta", "minecraft:gray_concrete", "modern", False),
        (-94, 241, -76, 259, 48, "minecraft:gray_concrete", "minecraft:polished_deepslate", "stepped", False),
        (-46, 240, -22, 259, 78, "minecraft:cyan_terracotta", "minecraft:gray_concrete", "stepped", True),
        (-18, 241, -2, 260, 92, "minecraft:light_gray_concrete", "minecraft:polished_deepslate", "curtain", True),
        (2, 239, 24, 260, 102, "minecraft:cyan_terracotta", "minecraft:polished_deepslate", "stepped", True),  # HERO CENTRAL TOWER!
        (28, 240, 44, 259, 84, "minecraft:gray_concrete", "minecraft:light_gray_concrete", "curtain", True),
        (48, 241, 68, 258, 66, "minecraft:light_gray_terracotta", "minecraft:gray_concrete", "stepped", False),
        (72, 242, 90, 258, 48, "minecraft:gray_concrete", "minecraft:polished_andesite", "modern", False),
        (94, 243, 110, 257, 32, "minecraft:light_gray_concrete", "minecraft:gray_concrete", "modern", False),
    ]
    for i, (x1, z1, x2, z2, h, wm, tm, st, sp) in enumerate(skyscrapers):
        _build_city_building(
            grid, x1, z1, x2, z2, h,
            wall_mat=wm, trim_mat=tm,
            glass_mat="minecraft:black_stained_glass" if i % 2 == 0 else "minecraft:cyan_stained_glass",
            style=st, spire=sp, seed=200 + i,
        )

    # 6. Left-Cluster Industrial Smokestacks (X=-84..-52, Z=218..248 — grouped on left of downtown just like reference.jpg!)
    _build_smokestack(grid, -82, 226, 62)
    _build_smokestack(grid, -68, 222, 72)
    _build_smokestack(grid, -56, 234, 78)
    _build_smokestack(grid, -64, 248, 68)

    # 7. Shopping Boulevard Streetlamps & Tactical Combat Cover (Z=176..218)
    for lz in range(178, 218, 9):
        for lx in (-7, 7):
            grid.set(lx, GROUND_Y + 1, lz, "minecraft:stone_brick_wall")
            grid.fill_column(lx, GROUND_Y + 2, GROUND_Y + 6, lz, "minecraft:iron_bars")
            grid.set(lx, GROUND_Y + 7, lz, "minecraft:deepslate_tile_slab[type=bottom]")
            in_x = lx + (1 if lx < 0 else -1)
            grid.set(in_x, GROUND_Y + 6, lz, "minecraft:iron_bars")
            grid.set(in_x, GROUND_Y + 5, lz, "minecraft:lantern[hanging=true]")

    for cx, cz in [(-4, 184), (4, 190), (-4, 206), (4, 211)]:
        grid.set(cx, GROUND_Y + 1, cz, "minecraft:barrel[facing=up]")
        grid.set(cx, GROUND_Y + 1, cz + 1, "minecraft:spruce_planks")
        grid.set(cx, GROUND_Y + 2, cz + 1, "minecraft:snow[layers=1]")
