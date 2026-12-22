"""v3 Organic Winter Terrain:
- Broad snowy alpine mountain massif with earthy brown-gray stratified cliff ledges (matching reference.jpg!)
- Natural terraced shoulder seamlessly carrying the Torii stairway up to the Mountain Shrine (-84, 108, -32)
- Recessed rocky Frozen Waterfall gorge on the far-left front cliff
- Meandering organic Frozen River & sweeping snowy floodplain valley (NO straight artificial trenches!)
- Stepped snowy riverbanks, broad city waterfront shore, and seamless foreground Frozen Creek."""
from __future__ import annotations

import math
from typing import Dict, Tuple

from grid import BlockGrid

GROUND_Y = 64
RIVER_ICE_Y = 60
CREEK_ICE_Y = 61


def _hash2(ix: int, iz: int, seed: int = 1337) -> float:
    n = (ix * 374761393 + iz * 668265263 + seed * 1442695041) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFFFF) / 16777216.0


def value_noise(x: float, z: float, scale: float, seed: int = 1337) -> float:
    fx = x / scale
    fz = z / scale
    ix = math.floor(fx)
    iz = math.floor(fz)
    tx = fx - ix
    tz = fz - iz
    ux = tx * tx * (3.0 - 2.0 * tx)
    uz = tz * tz * (3.0 - 2.0 * tz)
    a = _hash2(ix, iz, seed)
    b = _hash2(ix + 1, iz, seed)
    c = _hash2(ix, iz + 1, seed)
    d = _hash2(ix + 1, iz + 1, seed)
    return (a * (1.0 - ux) + b * ux) * (1.0 - uz) + (c * (1.0 - ux) + d * ux) * uz


def fbm(x: float, z: float, scale: float = 36.0, octaves: int = 4, seed: int = 1337) -> float:
    total = 0.0
    amp = 0.5
    freq = 1.0
    norm = 0.0
    for o in range(octaves):
        total += amp * value_noise(x * freq, z * freq, scale, seed + o * 97)
        norm += amp
        amp *= 0.5
        freq *= 2.05
    return total / norm


def ridged_fbm(x: float, z: float, scale: float = 40.0, octaves: int = 4, seed: int = 4242) -> float:
    total = 0.0
    amp = 0.55
    freq = 1.0
    norm = 0.0
    for o in range(octaves):
        v = value_noise(x * freq, z * freq, scale, seed + o * 131)
        r = 1.0 - abs(2.0 * v - 1.0)
        total += amp * (r * r)
        norm += amp
        amp *= 0.48
        freq *= 2.1
    return total / norm


def smoothstep(edge0: float, edge1: float, x: float) -> float:
    if edge1 == edge0:
        return 0.0 if x < edge0 else 1.0
    t = max(0.0, min(1.0, (x - edge0) / (edge1 - edge0)))
    return t * t * (3.0 - 2.0 * t)


def river_bounds(x: int) -> Tuple[float, float]:
    """Return organic meandering (z_town_bank, z_city_bank) for the Wide Frozen River.
    Around the Bridge (X in -14..+14): spans Z = 67..147 (80m wide).
    Sweeps organically with snow peninsulas & bends toward the left (-X) valley!
    """
    # Organic multi-scale riverbank curves (damped smoothly right at the bridge approaches X=-10..+10)
    bridge_damp = smoothstep(8.0, 26.0, abs(float(x)))
    wiggle0 = (fbm(x, 70.0, 32.0, 3, 101) - 0.5) * 24.0 * bridge_damp
    wiggle1 = (fbm(x, 145.0, 36.0, 3, 202) - 0.5) * 20.0 * bridge_damp
    meander = 10.0 * math.sin(x / 54.0) * bridge_damp

    # Left (-X) valley bends gracefully into a sweeping river corridor between mountain & city!
    left_sweep = max(0.0, (-x - 24) * 0.22)
    z0 = 67.5 + meander + wiggle0 + left_sweep * 0.35
    z1 = 146.5 + meander * 0.5 + wiggle1 + left_sweep * 0.12
    # Keep a generous snow waterfront terrace before the viaduct (Z >= 165)
    z1 = min(155.0, max(136.0, z1))
    return z0, z1


def creek_center_x(z: int) -> float:
    """Organic winding center X of the foreground Frozen Creek along the +X side of the Base Town."""
    wiggle = (fbm(56.0, z, 24.0, 2, 313) - 0.5) * 8.0
    return 58.0 + 6.5 * math.sin(z / 20.0) + max(0.0, (z - 38) * 0.25) + wiggle


def creek_half_width(z: int) -> float:
    if z > 82:
        return 0.0
    if z < -38:
        return max(0.0, 9.5 - (-38 - z) * 0.35)
    return 9.5 + max(0.0, (z - 32) * 0.38)


def _stair_shoulder_boost(x: int, z: int) -> float:
    """Natural gently-sloping mountain ridge carrying the winding Torii stairway up to the Shrine (-84, 108, -32)
    so the stone steps hug the snowy terrain instead of sitting on a giant gray stone bunker!"""
    # Softly blend a natural snowy mountain spur under the stairway polyline
    anchors = [
        (-42.0, -18.0, 65.0, 14.0),
        (-54.0, -24.0, 72.0, 16.0),
        (-64.0, -34.0, 81.0, 16.0),
        (-68.0, -20.0, 91.0, 16.0),
        (-76.0, -26.0, 100.0, 17.0),
        (-84.0, -32.0, 108.0, 18.0),
    ]
    best = 0.0
    for ax, az, ay, rad in anchors:
        d = math.hypot(x - ax, z - az)
        if d < rad * 1.45:
            t = 1.0 - smoothstep(rad * 0.35, rad * 1.45, d)
            h_here = (ay - GROUND_Y) * t
            if h_here > best:
                best = h_here
    return best


def compute_terrain_height(x: int, z: int) -> Tuple[int, str]:
    """Compute height and terrain kind matching EVERY geographical feature of reference.jpg."""
    # 1. Base Town plateau (X: -39..+38, Z: -36..+64)
    if -39 <= x <= 38 and -36 <= z <= 64:
        return GROUND_Y, "town"

    # 2. City urban ground plateau (Z >= 164)
    if z >= 164:
        return GROUND_Y, "city"

    # 3. Wide Meandering Frozen River + Organic Snowy Shoals & Banks
    rz0, rz1 = river_bounds(x)
    in_creek_channel = False
    if -62 <= z <= 82:
        cx_c = creek_center_x(z)
        hw_c = creek_half_width(z)
        if hw_c > 0.5 and abs(x - cx_c) <= hw_c:
            in_creek_channel = True

    if rz0 <= z <= rz1:
        # Organic sloping snowbanks (6-9 blocks wide!) descending in gentle terraces to ice!
        bank_w = 7.5 + (fbm(x, z, 20.0, 2, 414) - 0.5) * 4.0
        d_bank = min(z - rz0, rz1 - z)
        if d_bank < bank_w and not in_creek_channel:
            t = smoothstep(0.0, bank_w, d_bank)
            y = int(round(GROUND_Y * (1.0 - t) + RIVER_ICE_Y * t))
            return y, "bank"
        # Scenic low snow-covered river sandbars / frozen islands in the far-left & right reaches (away from bridge!)
        if abs(x) > 16:
            shoal = fbm(x * 0.75, z * 0.9, 28.0, 3, 515)
            if shoal > 0.67:
                sh_h = RIVER_ICE_Y + 1 + int((shoal - 0.67) * 14.0)
                return min(GROUND_Y - 1, sh_h), "shoal"
        return RIVER_ICE_Y, "river"

    # 4. City Waterfront Snow Shore (Z = rz1 .. 163): gentle terraced snow shore before the viaduct!
    if z > rz1 and z < 164:
        undul = (fbm(x, z, 24.0, 2, 616) - 0.5) * 2.4 * smoothstep(8.0, 24.0, abs(float(x)))
        # Keep bridge landing road (X=-10..+10) flat at GROUND_Y
        return max(GROUND_Y - 1, int(round(GROUND_Y + undul))), "shore"

    # 5. Foreground Frozen Creek along +X side of Base Town
    if -62 <= z <= 82:
        cx = creek_center_x(z)
        hw = creek_half_width(z)
        dx_c = abs(x - cx)
        if hw > 0.5 and dx_c <= hw + 6.5:
            if dx_c <= hw:
                return CREEK_ICE_Y, "creek"
            t = smoothstep(hw, hw + 6.5, dx_c)
            y = int(round(CREEK_ICE_Y * (1.0 - t) + GROUND_Y * t))
            return y, "bank"

    # 6. Foreground +X Snowy Spruce Woods (gentle rolling hills Y = 64..72)
    if x > 70 and z > -45:
        east_bump = max(0.0, (fbm(x, z, 26.0, 3, 303) - 0.35) * 7.5) * smoothstep(70.0, 92.0, float(x))
        return int(round(GROUND_Y + east_bump)), "foothill"

    # 7. Alpine Snow Mountain Massif + Sweeping Valley Foothills (-X and -Z)
    plain_noise = (fbm(x, z, 38.0, 3, 202) - 0.44) * 5.0

    # Main Towering Snow Peak (top-left, behind & left of Waterfall and Mountain Shrine!): Y ~ 188
    d_main = math.hypot((x + 110.0) / 52.0, (z + 62.0) / 52.0)
    peak_main = max(0.0, 1.0 - d_main) ** 1.42 * 126.0

    # Secondary Alpine Peak behind & right (+Z) of Main Peak (fading into valley): Y ~ 152
    d_sec = math.hypot((x + 128.0) / 48.0, (z + 6.0) / 42.0)
    peak_sec = max(0.0, 1.0 - d_sec) ** 1.40 * 90.0

    # Distant Snowy Valley Ridge along far-left bank of river: Y ~ 118
    d_far = math.hypot((x + 126.0) / 44.0, (z - 52.0) / 44.0)
    peak_far = max(0.0, 1.0 - d_far) ** 1.45 * 56.0

    # Far-left Waterfall Cliff Massif directly below left flank of Main Peak
    d_cliff = math.hypot((x + 84.0) / 36.0, (z + 56.0) / 32.0)
    peak_cliff = max(0.0, 1.0 - d_cliff) ** 1.22 * 52.0

    # Natural mountain shoulder supporting the Torii stairway & Shrine seamlessly!
    shoulder = _stair_shoulder_boost(x, z)

    raw_mtn = max(peak_main, peak_sec, peak_far, peak_cliff, shoulder)
    if raw_mtn > 1.0:
        ridge = ridged_fbm(x, z, 32.0, 4, 888)
        crag = (fbm(x, z, 12.0, 3, 555) - 0.5) * 8.0
        # Keep the stair shoulder softer so the steps hug natural smooth snow!
        rough = 0.25 if shoulder >= raw_mtn - 2.0 else 1.0
        raw_mtn = raw_mtn * (0.82 + 0.30 * ridge * rough) + crag * min(1.0, raw_mtn / 24.0) * rough

    # Smooth mask around Base Town and Frozen River
    town_dx = max(0.0, -39 - x, x - 38)
    town_dz = max(0.0, -36 - z, z - 64)
    town_mask = smoothstep(1.5, 18.0, math.hypot(town_dx, town_dz))
    river_mask = smoothstep(2.0, 18.0, max(0.0, rz0 - z))

    total_h = float(GROUND_Y) + (plain_noise + raw_mtn) * town_mask * river_mask

    # Gentle natural Shrine ledge nestled into the right-front mountain shoulder at (-84, -32), Y = 108!
    d_shrine = max(abs(x + 84) / 9.5, abs(z + 32) / 9.5)
    if d_shrine < 1.55:
        t_sh = smoothstep(0.95, 1.55, d_shrine)
        total_h = 108.0 * (1.0 - t_sh) + total_h * t_sh

    # Recessed rocky waterfall gorge & icy plunge pool on the far-left front cliff (X=-76..-56, Z=-68..-48)
    if -78 <= x <= -54 and -72 <= z <= -46:
        d_pool = math.hypot((x + 63.0) / 8.5, (z + 58.0) / 7.5)
        if d_pool < 1.38:
            t_p = smoothstep(0.70, 1.38, d_pool)
            total_h = 63.0 * (1.0 - t_p) + total_h * t_p

    h_int = max(GROUND_Y, min(192, int(round(total_h))))
    kind = "mountain" if h_int >= 72 else "foothill"
    return h_int, kind


def generate_terrain(grid: BlockGrid) -> Dict[Tuple[int, int], int]:
    """Generate the full 271x140x361 winter landscape with earthy stratified cliffs & meandering frozen river."""
    hmap: Dict[Tuple[int, int], int] = {}
    kinds: Dict[Tuple[int, int], str] = {}

    for z in range(grid.min_z, grid.max_z + 1):
        for x in range(grid.min_x, grid.max_x + 1):
            h, k = compute_terrain_height(x, z)
            hmap[(x, z)] = h
            kinds[(x, z)] = k

    id_stone = grid.get_id("minecraft:stone")
    id_andesite = grid.get_id("minecraft:andesite")
    id_deepslate = grid.get_id("minecraft:deepslate")
    id_dirt = grid.get_id("minecraft:dirt")
    id_coarse_dirt = grid.get_id("minecraft:coarse_dirt")
    id_brown_terra = grid.get_id("minecraft:brown_terracotta")
    id_snow_blk = grid.get_id("minecraft:snow_block")
    id_snow_1 = grid.get_id("minecraft:snow[layers=1]")
    id_snow_2 = grid.get_id("minecraft:snow[layers=2]")
    id_snow_3 = grid.get_id("minecraft:snow[layers=3]")
    id_ice = grid.get_id("minecraft:ice")
    id_packed_ice = grid.get_id("minecraft:packed_ice")
    id_blue_ice = grid.get_id("minecraft:blue_ice")
    id_gravel = grid.get_id("minecraft:gravel")
    id_cobble = grid.get_id("minecraft:cobblestone")
    id_tuff = grid.get_id("minecraft:tuff")

    min_y = grid.min_y
    slice_size = grid.slice_size
    width = grid.width
    data = grid.data

    for z in range(grid.min_z, grid.max_z + 1):
        z_off = (z - grid.min_z) * width
        for x in range(grid.min_x, grid.max_x + 1):
            col = z_off + (x - grid.min_x)
            h = hmap[(x, z)]
            k = kinds[(x, z)]

            h_l = hmap.get((x - 1, z), h)
            h_r = hmap.get((x + 1, z), h)
            h_u = hmap.get((x, z - 1), h)
            h_d = hmap.get((x, z + 1), h)
            slope = max(abs(h - h_l), abs(h - h_r), abs(h - h_u), abs(h - h_d))
            n_tex = _hash2(x, z, 919)

            if k == "river":
                for y in range(min_y, 58):
                    data[(y - min_y) * slice_size + col] = id_stone if y < 57 else id_gravel
                # Sweeping flow-aligned frost & dark blue-ice veins across the frozen river!
                streak = fbm(x * 0.55 + z * 0.15, z * 1.15, 22.0, 3, 616)
                crack = ridged_fbm(x * 0.8, z * 0.8, 18.0, 2, 717)
                if crack > 0.84:
                    top_ice = id_blue_ice
                elif streak > 0.62:
                    top_ice = id_ice
                elif streak > 0.34:
                    top_ice = id_packed_ice
                else:
                    top_ice = id_blue_ice
                for y in range(58, RIVER_ICE_Y + 1):
                    data[(y - min_y) * slice_size + col] = id_packed_ice if y < RIVER_ICE_Y else top_ice
                # Wind-swept organic snow drifts across the frozen river (clear of bridge!)
                if abs(x) > 10:
                    drift = fbm(x * 0.85, z * 1.1, 19.0, 3, 707)
                    if drift > 0.63:
                        data[(RIVER_ICE_Y + 1 - min_y) * slice_size + col] = id_snow_2 if drift > 0.72 else id_snow_1
                continue

            if k == "shoal":
                for y in range(min_y, h + 1):
                    if y < RIVER_ICE_Y:
                        bid = id_gravel if y >= 58 else id_stone
                    elif y < h:
                        bid = id_packed_ice if y == RIVER_ICE_Y else id_snow_blk
                    else:
                        bid = id_snow_blk
                    data[(y - min_y) * slice_size + col] = bid
                if h + 1 <= grid.max_y and n_tex > 0.5:
                    data[(h + 1 - min_y) * slice_size + col] = id_snow_1
                continue

            if k == "creek":
                for y in range(min_y, 59):
                    data[(y - min_y) * slice_size + col] = id_stone if y < 58 else id_gravel
                streak = fbm(x * 1.15, z * 0.75, 14.0, 2, 626)
                top_ice = id_blue_ice if streak > 0.62 else (id_packed_ice if streak > 0.35 else id_ice)
                for y in range(59, CREEK_ICE_Y + 1):
                    data[(y - min_y) * slice_size + col] = id_packed_ice if y < CREEK_ICE_Y else top_ice
                if abs(z) > 6 and abs(z - 40) > 6 and fbm(x, z, 12.0, 2, 727) > 0.66:
                    data[(CREEK_ICE_Y + 1 - min_y) * slice_size + col] = id_snow_1
                continue

            # Natural solid terrain column with earthy brown-gray cliff strata under alpine snow!
            for y in range(min_y, h + 1):
                if y < h - 4:
                    bid = id_deepslate if (y < 59 or (y > 118 and n_tex < 0.25)) else id_stone
                elif y < h:
                    if k == "mountain" and slope >= 2:
                        # Reference-faithful warm brown/gray stratified cliff ledges below timberline (Y < 108)!
                        if y < 108 and ((y // 3) % 3 == 0):
                            bid = id_coarse_dirt if n_tex < 0.55 else id_brown_terra
                        elif n_tex < 0.42:
                            bid = id_andesite
                        elif n_tex < 0.62:
                            bid = id_tuff
                        else:
                            bid = id_stone
                    elif k in ("town", "city"):
                        bid = id_dirt if y >= 62 else id_stone
                    else:
                        bid = id_dirt if h < 76 else id_stone
                else:
                    if k == "town" or k == "city":
                        bid = id_snow_blk if k == "town" else id_stone
                    elif k == "mountain":
                        if slope >= 4 or (slope == 3 and h < 138 and n_tex < 0.45):
                            if h < 106 and n_tex < 0.35:
                                bid = id_coarse_dirt
                            else:
                                bid = id_andesite if n_tex < 0.55 else (id_cobble if n_tex < 0.72 else id_stone)
                        else:
                            bid = id_snow_blk
                    else:
                        bid = id_snow_blk
                data[(y - min_y) * slice_size + col] = bid

            # Terraced snow blankets on natural snowy ground
            if k in ("mountain", "foothill", "bank", "shore") and h + 1 <= grid.max_y:
                if data[(h - min_y) * slice_size + col] == id_snow_blk and slope <= 1:
                    if n_tex > 0.78:
                        data[(h + 1 - min_y) * slice_size + col] = id_snow_3 if k == "mountain" else id_snow_2
                    elif n_tex > 0.42:
                        data[(h + 1 - min_y) * slice_size + col] = id_snow_1

    _build_frozen_waterfall(grid, hmap)
    return hmap


def _build_frozen_waterfall(grid: BlockGrid, hmap: Dict[Tuple[int, int], int]) -> None:
    """Sculpt a graceful, slender Frozen Waterfall nested inside an earthy brown-gray cliff gorge
    on the far-left front flank of the Snow Mountain (X=-78..-66, Z=-63..-53) — just like reference.jpg!"""
    for z in range(-62, -53):
        dist_c = abs(z + 57.5)
        crest_y = min(104, max(92, hmap.get((-80, z), 98)))
        base_y = 63

        for y in range(base_y, crest_y + 1):
            t = (crest_y - y) / max(1.0, float(crest_y - base_y))
            xf = int(round(-77.0 + t * 9.5))
            # Recessed stratified earthy cliff rock behind waterfall
            back_mat = "minecraft:brown_terracotta" if ((y // 4) % 3 == 0) else ("minecraft:deepslate" if y % 3 == 0 else "minecraft:stone")
            grid.set(xf - 1, y, z, back_mat)
            grid.set(xf - 2, y, z, "minecraft:stone")

            # Flanking rock gorge walls frame the waterfall cleanly!
            if dist_c >= 3.2:
                grid.set(xf, y, z, "minecraft:coarse_dirt" if (y % 4 == 0) else "minecraft:andesite")
                continue

            if dist_c < 1.6:
                blk = "minecraft:blue_ice" if (z + y) % 3 == 0 else "minecraft:packed_ice"
            elif dist_c < 2.5:
                blk = "minecraft:light_blue_stained_glass" if (z + y) % 2 == 0 else "minecraft:packed_ice"
            else:
                blk = "minecraft:snow_block" if (z + y) % 2 == 0 else "minecraft:ice"
            grid.set(xf, y, z, blk)

            # Clear overhanging air directly in front of the cascade
            for clear_dx in range(1, 5):
                if grid.get_raw(xf + clear_dx, y, z) != 0 and y > base_y + 2:
                    grid.set(xf + clear_dx, y, z, "minecraft:air")

            # Delicate foaming mist near plunge pool
            if dist_c < 2.2 and y < base_y + 9 and (y + z) % 3 == 0:
                grid.set(xf + 1, y, z, "minecraft:white_stained_glass")

    # Natural icy plunge pool at base (X=-69..-57, Z=-65..-51, Y=62..63)
    for z in range(-65, -50):
        for x in range(-70, -56):
            d = math.hypot((x + 63.0) / 6.8, (z + 57.5) / 6.5)
            if d <= 1.0:
                grid.fill_column(x, 60, 62, z, "minecraft:packed_ice")
                grid.set(x, 63, z, "minecraft:blue_ice" if d < 0.5 else "minecraft:ice")
                grid.clear_column_above(x, 64, z)
                if d < 0.42 and (x + z) % 2 == 0:
                    grid.set(x, 64, z, "minecraft:white_stained_glass")
                elif d < 0.72 and (x + z) % 3 == 0:
                    grid.set(x, 64, z, "minecraft:snow[layers=1]")


def place_snowy_spruce(grid: BlockGrid, cx: int, base_y: int, cz: int, height: int, seed: int = 0) -> None:
    """Build a natural multi-tier snow-capped Japanese pine/spruce tree."""
    if base_y < 63 or base_y + height + 3 > grid.max_y:
        return
    grid.fill_column(cx, base_y - 2, base_y, cz, "minecraft:dirt")
    for y in range(base_y + 1, base_y + height):
        grid.set(cx, y, cz, "minecraft:spruce_log[axis=y]")

    start_leaf_y = base_y + max(2, height // 5)
    top_y = base_y + height
    span = max(1, top_y - start_leaf_y)

    for y in range(start_leaf_y, top_y + 2):
        frac = (y - start_leaf_y) / float(span + 1)
        tier_wave = 0.6 if ((y - start_leaf_y) % 3 == 0) else (0.15 if ((y - start_leaf_y) % 3 == 1) else -0.4)
        rad = max(0.0, (1.0 - frac) * (2.5 + height * 0.14) + tier_wave)
        ir = int(math.ceil(rad))
        if y >= top_y:
            grid.set(cx, y, cz, "minecraft:spruce_leaves[persistent=true]")
            if y == top_y + 1 and y + 1 <= grid.max_y:
                grid.set(cx, y + 1, cz, "minecraft:snow[layers=2]")
            continue

        for dz in range(-ir, ir + 1):
            for dx in range(-ir, ir + 1):
                if dx == 0 and dz == 0 and y < top_y - 1:
                    continue
                d = math.hypot(dx, dz)
                arm = 0.28 if (dx == 0 or dz == 0) else 0.0
                if d <= rad + arm:
                    nx, nz = cx + dx, cz + dz
                    if grid.get_raw(nx, y, nz) == 0:
                        grid.set(nx, y, nz, "minecraft:spruce_leaves[persistent=true]")

    max_r = int(math.ceil(2.8 + height * 0.16))
    for dz in range(-max_r, max_r + 1):
        for dx in range(-max_r, max_r + 1):
            nx, nz = cx + dx, cz + dz
            for y in range(top_y + 1, start_leaf_y - 1, -1):
                if grid.get(nx, y, nz).startswith("minecraft:spruce_leaves"):
                    if y + 1 <= grid.max_y and grid.get_raw(nx, y + 1, nz) == 0:
                        layers = 2 if (dx * dx + dz * dz <= 2 or ((nx + nz + seed) % 3 == 0)) else 1
                        grid.set(nx, y + 1, nz, f"minecraft:snow[layers={layers}]")
                    break


def populate_forests(grid: BlockGrid, hmap: Dict[Tuple[int, int], int], exclusion_fn) -> int:
    """Plant lush snow-laden spruce forests across mountain slopes, stair terraces, foothills & foreground right bank."""
    planted = 0
    step = 6
    for gz in range(grid.min_z + 5, grid.max_z - 5, step):
        for gx in range(grid.min_x + 5, grid.max_x - 5, step):
            if gz > 142:
                continue
            if gz > 68 and gx > -36:
                continue

            jx = int((_hash2(gx, gz, 11) - 0.5) * 4)
            jz = int((_hash2(gx, gz, 23) - 0.5) * 4)
            x = gx + jx
            z = gz + jz
            if not (grid.min_x + 4 <= x <= grid.max_x - 4 and grid.min_z + 4 <= z <= grid.max_z - 4):
                continue
            if exclusion_fn(x, z):
                continue

            rz0, _ = river_bounds(x)
            if z > rz0 - 5:
                continue
            if -60 <= z <= 82:
                if abs(x - creek_center_x(z)) < creek_half_width(z) + 5.0:
                    continue

            y = hmap.get((x, z), GROUND_Y)
            if y < GROUND_Y or y > 120:
                continue
            slope = max(
                abs(y - hmap.get((x - 1, z), y)),
                abs(y - hmap.get((x + 1, z), y)),
                abs(y - hmap.get((x, z - 1), y)),
                abs(y - hmap.get((x, z + 1), y)),
            )
            if slope >= 3:
                continue

            density_roll = _hash2(x, z, 37)
            if x > 72 and z < 66:
                thresh = 0.55  # Foreground right snowy pine grove
            elif x < -42 and z < 65:
                thresh = 0.64 if y < 98 else 0.42  # Mountain pine slopes (including around Torii & Waterfall!)
            elif z < -38:
                thresh = 0.58 if y < 96 else 0.36
            else:
                thresh = 0.25

            if density_roll > thresh:
                continue

            tree_h = 9 + int(_hash2(x, z, 53) * 9)
            if y > 98:
                tree_h = max(7, tree_h - 3)
            place_snowy_spruce(grid, x, y, z, tree_h, seed=x * 31 + z)
            planted += 1

    # Sparse frozen dead trees on the far snowy riverbank (cleanly clear of waterfront shop awnings!)
    for tx, tz in [(-54, 152), (-38, 153), (-30, 152), (-12, 152), (12, 152), (31, 153), (52, 152)]:
        ty = hmap.get((tx, tz), GROUND_Y)
        if ty >= 62:
            grid.fill_column(tx, ty + 1, ty + 4, tz, "minecraft:spruce_fence")
            grid.set(tx + 1, ty + 3, tz, "minecraft:spruce_fence")
            grid.set(tx - 1, ty + 4, tz, "minecraft:spruce_fence")
            grid.set(tx, ty + 4, tz + 1, "minecraft:spruce_fence")

    return planted
