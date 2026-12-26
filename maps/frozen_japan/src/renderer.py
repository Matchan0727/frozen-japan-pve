"""Pure-Python PNG renderer (top-down, isometric bird's-eye matching reference, cutaway) and offline 3D HTML viewer."""
from __future__ import annotations

import json
import math
import struct
import zlib
from pathlib import Path
from typing import Dict, List, Tuple

from grid import BlockGrid
from validator import base_block

RGB = Tuple[int, int, int]

# Minecraft-faithful block colors for rendering
BLOCK_COLORS: Dict[str, RGB] = {
    "minecraft:snow_block": (235, 243, 250),
    "minecraft:snow": (240, 246, 252),
    "minecraft:powder_snow": (232, 241, 249),
    "minecraft:ice": (132, 176, 224),
    "minecraft:packed_ice": (118, 165, 218),
    "minecraft:blue_ice": (96, 149, 214),
    "minecraft:light_blue_stained_glass": (140, 195, 238),
    "minecraft:white_stained_glass": (230, 238, 246),
    "minecraft:light_gray_stained_glass": (185, 194, 206),
    "minecraft:gray_stained_glass": (96, 108, 124),
    "minecraft:black_stained_glass": (42, 48, 60),
    "minecraft:cyan_stained_glass": (74, 114, 134),
    "minecraft:glass_pane": (140, 160, 185),
    "minecraft:spruce_leaves": (42, 74, 58),
    "minecraft:spruce_log": (74, 52, 34),
    "minecraft:stripped_spruce_log": (112, 82, 52),
    "minecraft:spruce_wood": (72, 50, 33),
    "minecraft:spruce_planks": (118, 86, 54),
    "minecraft:spruce_stairs": (114, 82, 50),
    "minecraft:spruce_slab": (118, 86, 54),
    "minecraft:spruce_fence": (108, 78, 48),
    "minecraft:spruce_fence_gate": (108, 78, 48),
    "minecraft:spruce_trapdoor": (106, 76, 46),
    "minecraft:spruce_door": (104, 74, 44),
    "minecraft:dark_oak_log": (56, 42, 28),
    "minecraft:dark_oak_planks": (68, 46, 28),
    "minecraft:dark_oak_stairs": (64, 43, 26),
    "minecraft:dark_oak_slab": (66, 45, 27),
    "minecraft:dark_oak_fence": (64, 44, 26),
    "minecraft:dark_oak_trapdoor": (62, 42, 24),
    "minecraft:oak_planks": (162, 130, 78),
    "minecraft:oak_stairs": (158, 126, 74),
    "minecraft:oak_slab": (162, 130, 78),
    "minecraft:oak_fence": (152, 120, 70),
    "minecraft:oak_log": (108, 86, 54),
    "minecraft:stripped_oak_log": (176, 144, 90),
    "minecraft:birch_planks": (196, 182, 132),
    "minecraft:birch_trapdoor": (205, 192, 142),
    "minecraft:white_concrete": (222, 226, 232),
    "minecraft:white_terracotta": (212, 188, 174),
    "minecraft:calcite": (224, 224, 220),
    "minecraft:smooth_quartz": (232, 228, 222),
    "minecraft:stone": (124, 130, 140),
    "minecraft:andesite": (136, 140, 148),
    "minecraft:polished_andesite": (142, 146, 154),
    "minecraft:cobblestone": (116, 120, 128),
    "minecraft:cobblestone_wall": (114, 118, 126),
    "minecraft:cobblestone_stairs": (116, 120, 128),
    "minecraft:cobblestone_slab": (118, 122, 130),
    "minecraft:mossy_cobblestone": (104, 118, 108),
    "minecraft:stone_bricks": (124, 128, 136),
    "minecraft:stone_brick_stairs": (122, 126, 134),
    "minecraft:stone_brick_slab": (126, 130, 138),
    "minecraft:stone_brick_wall": (120, 124, 132),
    "minecraft:cracked_stone_bricks": (118, 122, 130),
    "minecraft:chiseled_stone_bricks": (132, 136, 144),
    "minecraft:gravel": (130, 128, 132),
    "minecraft:dirt": (112, 84, 62),
    "minecraft:coarse_dirt": (106, 78, 56),
    "minecraft:grass_block": (98, 122, 86),
    "minecraft:deepslate": (76, 80, 90),
    "minecraft:cobbled_deepslate": (74, 78, 88),
    "minecraft:deepslate_bricks": (70, 74, 84),
    "minecraft:deepslate_tiles": (60, 64, 74),
    "minecraft:deepslate_tile_stairs": (58, 62, 72),
    "minecraft:deepslate_tile_slab": (62, 66, 76),
    "minecraft:deepslate_tile_wall": (60, 64, 74),
    "minecraft:polished_deepslate": (78, 82, 92),
    "minecraft:polished_blackstone_bricks": (50, 48, 56),
    "minecraft:blackstone": (46, 44, 52),
    "minecraft:tuff": (108, 112, 110),
    "minecraft:gray_concrete": (68, 74, 84),
    "minecraft:light_gray_concrete": (138, 144, 152),
    "minecraft:cyan_terracotta": (88, 96, 106),
    "minecraft:gray_terracotta": (78, 70, 70),
    "minecraft:light_gray_terracotta": (140, 126, 122),
    "minecraft:brown_terracotta": (90, 68, 54),
    "minecraft:bricks": (146, 84, 72),
    "minecraft:brick_stairs": (146, 84, 72),
    "minecraft:mud_bricks": (138, 116, 98),
    "minecraft:red_concrete": (182, 42, 36),
    "minecraft:red_terracotta": (158, 56, 46),
    "minecraft:mangrove_planks": (144, 48, 44),
    "minecraft:mangrove_log": (114, 44, 42),
    "minecraft:mangrove_stairs": (144, 48, 44),
    "minecraft:mangrove_slab": (144, 48, 44),
    "minecraft:mangrove_fence": (138, 46, 42),
    "minecraft:crimson_planks": (136, 44, 58),
    "minecraft:iron_bars": (130, 136, 144),
    "minecraft:chain": (78, 84, 96),
    "minecraft:barrel": (128, 94, 58),
    "minecraft:crafting_table": (142, 104, 62),
    "minecraft:furnace": (108, 110, 116),
    "minecraft:cauldron": (66, 68, 74),
    "minecraft:anvil": (74, 76, 82),
    "minecraft:chest": (162, 118, 58),
    "minecraft:red_wool": (176, 48, 44),
    "minecraft:white_wool": (228, 228, 232),
    "minecraft:red_carpet": (178, 48, 44),
    "minecraft:white_carpet": (232, 234, 240),
    "minecraft:brown_carpet": (110, 76, 50),
    "minecraft:yellow_carpet": (212, 178, 66),
    "minecraft:hay_block": (190, 158, 56),
    "minecraft:cobweb": (216, 222, 232),
    "minecraft:iron_block": (200, 206, 214),
    "minecraft:copper_block": (174, 108, 82),
    "minecraft:oxidized_copper": (92, 156, 134),
    # Emissive warm lights!
    "minecraft:ochre_froglight": (255, 224, 132),
    "minecraft:glowstone": (255, 210, 106),
    "minecraft:shroomlight": (255, 172, 74),
    "minecraft:lantern": (255, 198, 88),
    "minecraft:campfire": (255, 142, 34),
    "minecraft:fire": (255, 156, 38),
    "minecraft:magma_block": (238, 102, 28),
    "minecraft:redstone_lamp": (255, 206, 114),
    "minecraft:torch": (255, 212, 98),
    "minecraft:sea_lantern": (196, 234, 244),
    "minecraft:gold_block": (244, 204, 68),
}

EMISSIVE_BLOCKS = {
    "minecraft:ochre_froglight",
    "minecraft:glowstone",
    "minecraft:shroomlight",
    "minecraft:lantern",
    "minecraft:campfire",
    "minecraft:fire",
    "minecraft:magma_block",
    "minecraft:redstone_lamp",
    "minecraft:torch",
    "minecraft:sea_lantern",
}


def _color_for(state: str) -> Tuple[RGB, bool]:
    b = base_block(state)
    c = BLOCK_COLORS.get(b)
    if c is None:
        if "snow" in b:
            c = (236, 242, 250)
        elif "ice" in b:
            c = (118, 165, 218)
        elif "spruce" in b:
            c = (108, 78, 48)
        elif "dark_oak" in b:
            c = (64, 44, 26)
        elif "deepslate" in b:
            c = (64, 68, 78)
        elif "stone" in b or "cobble" in b:
            c = (122, 126, 134)
        elif "red" in b or "mangrove" in b:
            c = (168, 46, 40)
        elif "glass" in b:
            c = (150, 172, 196)
        else:
            c = (138, 142, 150)
    return c, (b in EMISSIVE_BLOCKS)


def write_png(path: Path, width: int, height: int, rgb_bytes: bytearray) -> None:
    """Write an RGB bytearray (len == width*height*3) to a valid PNG file."""
    path.parent.mkdir(parents=True, exist_ok=True)
    stride = width * 3
    raw_rows = bytearray()
    for y in range(height):
        raw_rows.append(0)  # Filter type 0 (None)
        start = y * stride
        raw_rows.extend(rgb_bytes[start : start + stride])

    def chunk(tag: bytes, data: bytes) -> bytes:
        crc = zlib.crc32(tag + data) & 0xFFFFFFFF
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", crc)

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    idat = zlib.compress(bytes(raw_rows), level=6)
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", idat) + chunk(b"IEND", b"")
    path.write_bytes(png)


def render_topdown(grid: BlockGrid, path: Path, scale: int = 2) -> None:
    """Render top-down shaded relief map (X across, Z down-to-up or left-to-right).
    Orientation: Horizontal = Z (left=-Z Mountain, right=+Z City), Vertical = X (top=-X Mountain, bottom=+X Creek).
    Matches the left-to-right flow of the concept art!
    """
    palette_colors = [_color_for(s) for s in grid.id_to_block]
    w_cells = grid.length  # Z along horizontal (left=-Z, right=+Z)
    h_cells = grid.width   # X along vertical (top=-X, bottom=+X)

    heights = [[grid.min_y] * w_cells for _ in range(h_cells)]
    top_ids = [[0] * w_cells for _ in range(h_cells)]

    data = grid.data
    width = grid.width
    slice_size = grid.slice_size

    for z_idx in range(grid.length):
        z_off = z_idx * width
        for x_idx in range(grid.width):
            col_off = z_off + x_idx
            for y_idx in range(grid.height - 1, -1, -1):
                bid = data[y_idx * slice_size + col_off]
                if bid != 0:
                    heights[x_idx][z_idx] = y_idx + grid.min_y
                    top_ids[x_idx][z_idx] = bid
                    break

    img_w = w_cells * scale
    img_h = h_cells * scale
    buf = bytearray(img_w * img_h * 3)

    for r in range(h_cells):
        for c in range(w_cells):
            bid = top_ids[r][c]
            if bid == 0:
                cr, cg, cb = (20, 24, 36)
            else:
                (br, bg, bb), em = palette_colors[bid]
                if em:
                    cr, cg, cb = br, bg, bb
                else:
                    h = heights[r][c]
                    h_left = heights[r][c - 1] if c > 0 else h
                    h_up = heights[r - 1][c] if r > 0 else h
                    slope = (h - h_left) * 0.6 + (h - h_up) * 0.6
                    shade = max(0.55, min(1.22, 0.92 + slope * 0.08 + (h - 64) * 0.0022))
                    # Slight winter blue night tint
                    cr = int(min(255, max(0, br * shade * 0.94)))
                    cg = int(min(255, max(0, bg * shade * 0.96)))
                    cb = int(min(255, max(0, bb * shade * 1.04)))

            for sy in range(scale):
                py = r * scale + sy
                row_start = py * img_w * 3 + c * scale * 3
                for sx in range(scale):
                    p = row_start + sx * 3
                    buf[p] = cr
                    buf[p + 1] = cg
                    buf[p + 2] = cb

    write_png(path, img_w, img_h, buf)


def render_elevation_profile(grid: BlockGrid, path: Path) -> None:
    """Render side cutaway elevation along Z (left=-Z Mountain, right=+Z City), projecting max height along X."""
    palette_colors = [_color_for(s) for s in grid.id_to_block]
    scale = 2
    img_w = grid.length * scale
    img_h = grid.height * scale
    buf = bytearray(img_w * img_h * 3)

    # Twilight winter sky gradient
    for py in range(img_h):
        t = py / max(1, img_h - 1)
        sr = int(34 + 62 * t)
        sg = int(44 + 54 * t)
        sb = int(84 + 52 * t)
        for px in range(img_w):
            p = (py * img_w + px) * 3
            buf[p] = sr
            buf[p + 1] = sg
            buf[p + 2] = sb

    # Painter's algorithm from far X (-X) to near X (+X)
    data = grid.data
    width = grid.width
    slice_size = grid.slice_size

    # Sample key silhouette: iterate X from min_x to max_x, draw blocks
    for z_idx in range(grid.length):
        for y_idx in range(grid.height):
            y_off = y_idx * slice_size + z_idx * width
            # Find nearest-to-camera or prominent block
            # Draw from back (-X, x_idx=0) to front (+X, x_idx=width-1) with distance fog
            chosen_rgb = None
            for x_idx in range(width - 1, -1, -1):
                bid = data[y_off + x_idx]
                if bid != 0:
                    (br, bg, bb), em = palette_colors[bid]
                    if em:
                        chosen_rgb = (br, bg, bb)
                    else:
                        fog = (width - 1 - x_idx) / float(width) * 0.38
                        cr = int(br * (1.0 - fog) + 92 * fog)
                        cg = int(bg * (1.0 - fog) + 104 * fog)
                        cb = int(bb * (1.0 - fog) + 138 * fog)
                        chosen_rgb = (cr, cg, cb)
                    break
            if chosen_rgb is not None:
                cr, cg, cb = chosen_rgb
                py_base = (grid.height - 1 - y_idx) * scale
                px_base = z_idx * scale
                for sy in range(scale):
                    for sx in range(scale):
                        p = ((py_base + sy) * img_w + (px_base + sx)) * 3
                        buf[p] = cr
                        buf[p + 1] = cg
                        buf[p + 2] = cb

    write_png(path, img_w, img_h, buf)


def render_isometric_view(
    grid: BlockGrid,
    path: Path,
    *,
    img_w: int = 1100,
    img_h: int = 660,
    x_range: Tuple[int, int] | None = None,
    z_range: Tuple[int, int] | None = None,
    yaw_deg: float = -34.0,
    pitch_deg: float = 24.0,
    zoom: float = 3.2,
    cx_shift: float = 0.0,
    cy_shift: float = 0.0,
) -> None:
    """Render a crisp bird's-eye 3D orthographic/isometric view matching the concept art camera angle.
    Default yaw=-34 deg places Mountain (-X, -Z) at top-left, Base Town in center-foreground,
    Frozen Creek on bottom-right (+X), Bridge + Frozen River middle-right, and City Skyline (+Z) at top-right!
    """
    palette_colors = [_color_for(s) for s in grid.id_to_block]
    x0 = grid.min_x if x_range is None else max(grid.min_x, x_range[0])
    x1 = grid.max_x if x_range is None else min(grid.max_x, x_range[1])
    z0 = grid.min_z if z_range is None else max(grid.min_z, z_range[0])
    z1 = grid.max_z if z_range is None else min(grid.max_z, z_range[1])

    # Build winter twilight sky backdrop (blue-violet top -> soft peach-lavender horizon on right)
    buf = bytearray(img_w * img_h * 3)
    for py in range(img_h):
        ty = py / max(1, img_h - 1)
        for px in range(img_w):
            tx = px / max(1, img_w - 1)
            # Dusk sunset glow toward top-right horizon
            horizon_glow = max(0.0, 1.0 - abs(ty - 0.36) * 2.8) * (tx ** 1.4)
            r = int(min(255, 42 + 64 * ty + 115 * horizon_glow))
            g = int(min(255, 50 + 58 * ty + 78 * horizon_glow))
            b = int(min(255, 92 + 52 * ty + 44 * horizon_glow))
            p = (py * img_w + px) * 3
            buf[p] = r
            buf[p + 1] = g
            buf[p + 2] = b

    # Camera basis:
    # We want +Z going right-up, -X going left-up (so camera sits at +X, -Z looking toward -X, +Z)
    yaw = math.radians(yaw_deg)
    pitch = math.radians(pitch_deg)
    cy_a, sy_a = math.cos(yaw), math.sin(yaw)
    cp, sp = math.cos(pitch), math.sin(pitch)

    mid_x = (x0 + x1) * 0.5
    mid_z = (z0 + z1) * 0.5
    mid_y = 74.0

    # Extract only exposed surface voxels to render super fast!
    data = grid.data
    width = grid.width
    height = grid.height
    length = grid.length
    slice_size = grid.slice_size

    # Pre-project function:
    # Base local coords: u_raw = dz (right), v_raw = -dx (into screen/away from foreground)
    # Wait: let's verify orientation!
    # At yaw_deg = -32:
    #   Mountain (-X, -Z): dx < 0, dz < 0 -> screen left & back!
    #   Base Town (0, 0..+20): center foreground!
    #   Creek (+X, 0..+40): dx > 0, dz small -> bottom-right foreground!
    #   Bridge (0, +45..+105): middle-right!
    #   City (0, +110..+190): top-right background!
    # Let's define:
    #   rx =  dz * cy_a + dx * sy_a   (screen X, right)
    #   rz = -dx * cy_a + dz * sy_a   (depth into screen: higher = further away!)
    # Check at yaw_deg = +28 (cy=0.88, sy=0.47):
    #   Mountain (dx=-70, dz=-70): rx = -70*0.88 - 70*0.47 = -95 (LEFT!), rz = +70*0.88 - 70*0.47 = +28 (BACK!)
    #   Creek (dx=+45, dz=+20): rx = 20*0.88 + 45*0.47 = +39 (RIGHT-CENTER), rz = -45*0.88 + 20*0.47 = -30 (NEAR FOREGROUND!)
    #   City (dx=0, dz=+150): rx = +132 (FAR RIGHT!), rz = +70 (FAR BACK!)
    #   Base Town (dx=0, dz=+10): rx = +9 (CENTER!), rz = +5 (MID-FOREGROUND!)
    # OH! That matches the reference image composition almost 1-to-1!!

    yaw = math.radians(abs(yaw_deg))  # +28 to +34 deg
    cy_a, sy_a = math.cos(yaw), math.sin(yaw)

    # Z-buffer (stores depth: smaller rz = closer to camera!)
    zbuf = [1e9] * (img_w * img_h)

    half_w = img_w * 0.5 + cx_shift
    half_h = img_h * 0.56 + cy_shift

    # Tile size in pixels per voxel
    pw = max(2, int(round(zoom * 1.15)))
    ph = max(2, int(round(zoom * 1.25)))

    ix0, ix1 = x0 - grid.min_x, x1 - grid.min_x
    iz0, iz1 = z0 - grid.min_z, z1 - grid.min_z

    # Iterate over exposed voxels (air on at least one of +Y, +X, -Z, -X, +Z)
    for y_idx in range(height):
        y = y_idx + grid.min_y
        dy = y - mid_y
        y_off = y_idx * slice_size
        y_up_ok = y_idx + 1 < height
        for z_idx in range(iz0, iz1 + 1):
            z = z_idx + grid.min_z
            dz = z - mid_z
            row_off = y_off + z_idx * width
            for x_idx in range(ix0, ix1 + 1):
                bid = data[row_off + x_idx]
                if bid == 0:
                    continue
                # Quick exposure culling (check top, +X front face, -Z front-left face, +Z, -X)
                top_air = (not y_up_ok) or (data[row_off + slice_size + x_idx] == 0)
                front_x_air = (x_idx + 1 >= width) or (data[row_off + x_idx + 1] == 0)
                front_z_air = (z_idx == 0) or (data[row_off - width + x_idx] == 0)
                back_z_air = (z_idx + 1 >= length) or (data[row_off + width + x_idx] == 0)
                if not (top_air or front_x_air or front_z_air or back_z_air):
                    continue

                x = x_idx + grid.min_x
                dx = x - mid_x

                rx = dz * cy_a + dx * sy_a
                rz = -dx * cy_a + dz * sy_a  # bigger = further away from camera

                # Camera looks DOWN from +X, -Z, +Y toward -X, +Z:
                # Farther points (+rz) project HIGHER UP on screen (smaller sy), higher Y (+dy) projects HIGHER UP!
                persp = 1.0 / (1.0 + max(-120.0, rz) * 0.0018)
                sx = int(half_w + rx * zoom * persp)
                sy = int(half_h - (dy * cp + rz * sp) * zoom * persp)

                if sx < -pw or sx >= img_w + pw or sy < -ph or sy >= img_h + ph:
                    continue

                (br, bg, bb), em = palette_colors[bid]
                if em:
                    cr, cg, cb = br, bg, bb
                else:
                    # Directional shading based on exposed face
                    if top_air:
                        shade = 1.02
                    elif front_x_air:
                        shade = 0.82
                    else:
                        shade = 0.68
                    # Subtle winter atmospheric fog for distant city/mountain peaks
                    fog = max(0.0, min(0.46, (rz + 35.0) / 360.0))
                    cr = min(255, max(0, int(br * shade * (1.0 - fog) + 124 * fog)))
                    cg = min(255, max(0, int(bg * shade * (1.0 - fog) + 130 * fog)))
                    cb = min(255, max(0, int(bb * shade * (1.0 - fog) + 168 * fog)))

                # True camera-ray depth (smaller = closer to elevated camera!)
                depth_key = rz * cp - dy * sp

                px0 = max(0, sx)
                px1 = min(img_w, sx + pw)
                py0 = max(0, sy)
                py1 = min(img_h, sy + ph)
                for py in range(py0, py1):
                    zb_row = py * img_w
                    for px in range(px0, px1):
                        idx = zb_row + px
                        if depth_key < zbuf[idx]:
                            zbuf[idx] = depth_key
                            p = idx * 3
                            buf[p] = cr
                            buf[p + 1] = cg
                            buf[p + 2] = cb

    write_png(path, img_w, img_h, buf)


def export_offline_3d_html(grid: BlockGrid, html_path: Path) -> None:
    """Export a zero-dependency interactive offline 3D Canvas viewer (rotatable & zoomable)."""
    html_path.parent.mkdir(parents=True, exist_ok=True)
    palette_colors = [_color_for(s) for s in grid.id_to_block]

    # Sample exposed surface voxels (stride 2 on large outer terrain, stride 1 on key landmarks/lights/Torii)
    # Keeps HTML file crisp (~1-2 MB) and silky 60fps in any browser!
    data = grid.data
    width = grid.width
    height = grid.height
    length = grid.length
    slice_size = grid.slice_size

    voxels: List[int] = []  # flat [x, y, z, color_idx, ...]
    color_map: Dict[str, int] = {}
    color_list: List[str] = []

    def col_idx(rgb: RGB) -> int:
        hx = f"#{rgb[0]:02x}{rgb[1]:02x}{rgb[2]:02x}"
        ci = color_map.get(hx)
        if ci is None:
            ci = len(color_list)
            color_map[hx] = ci
            color_list.append(hx)
        return ci

    for y_idx in range(height):
        y = y_idx + grid.min_y
        y_off = y_idx * slice_size
        for z_idx in range(length):
            z = z_idx + grid.min_z
            row_off = y_off + z_idx * width
            in_hero = (-46 <= z <= 188)
            for x_idx in range(width):
                x = x_idx + grid.min_x
                bid = data[row_off + x_idx]
                if bid == 0:
                    continue
                # Check if surface voxel
                top_air = (y_idx + 1 >= height) or (data[row_off + slice_size + x_idx] == 0)
                if not top_air:
                    s_air = (
                        (x_idx == 0 or data[row_off + x_idx - 1] == 0)
                        or (x_idx + 1 >= width or data[row_off + x_idx + 1] == 0)
                        or (z_idx == 0 or data[row_off - width + x_idx] == 0)
                        or (z_idx + 1 >= length or data[row_off + width + x_idx] == 0)
                    )
                    if not s_air:
                        continue

                rgb, em = palette_colors[bid]
                # Keep full density for emissives & red Torii, stride 3-4 elsewhere for smooth 60fps HTML!
                is_red = rgb[0] > 150 and rgb[1] < 70
                if not em and not is_red:
                    step = 3 if (in_hero and -45 <= x <= 45) else 4
                    if (x % step) != 0 or (z % step) != 0:
                        if not (top_air and y > 82 and ((x + z) % 3 == 0)):
                            continue

                voxels.extend((x, y, z, col_idx(rgb)))

    payload = json.dumps({"colors": color_list, "voxels": voxels}, separators=(",", ":"))
    html = f"""<!DOCTYPE html>
<html lang="ja">
<head>
<meta charset="utf-8" />
<title>DEMON BUSTERS — 3D マッププレビュー</title>
<style>
  * {{ box-sizing: border-box; margin: 0; padding: 0; }}
  body {{ background: #141826; color: #eef2ff; font-family: "Segoe UI", "Yu Gothic UI", sans-serif; overflow: hidden; }}
  #ui {{
    position: fixed; top: 14px; left: 14px; z-index: 10;
    background: rgba(16, 20, 34, 0.84); border: 1px solid rgba(140, 175, 235, 0.3);
    border-radius: 10px; padding: 12px 14px; backdrop-filter: blur(8px); width: 280px;
  }}
  h1 {{ font-size: 14px; margin-bottom: 6px; color: #ffd67a; }}
  p {{ font-size: 11px; color: #b8c4e0; margin-bottom: 10px; line-height: 1.45; }}
  .btns {{ display: flex; flex-wrap: wrap; gap: 6px; margin-bottom: 10px; }}
  button {{
    background: #23304d; color: #e2ecff; border: 1px solid #3c5482; border-radius: 6px;
    padding: 5px 8px; font-size: 11px; cursor: pointer;
  }}
  button:hover {{ background: #334873; }}
  .slider {{ display: flex; align-items: center; gap: 8px; font-size: 11px; color: #cdd8f0; }}
  input[type=range] {{ flex: 1; }}
  canvas {{ display: block; width: 100vw; height: 100vh; cursor: grab; }}
  canvas:active {{ cursor: grabbing; }}
</style>
</head>
<body>
<div id="ui">
  <h1>DEMON BUSTERS 3Dマッププレビュー</h1>
  <p>左ドラッグ：回転 ／ 右ドラッグ・Shift+ドラッグ：平行移動 ／ ホイール：ズーム<br>原点 (0, 65, 0) = 大囲炉裏中心</p>
  <div class="btns">
    <button onclick="setCam(32, 22, 2.5, -10, 82, 68)">全景（参考画視点）</button>
    <button onclick="setCam(32, 26, 5.0, -2, 70, 12)">拠点・大囲炉裏</button>
    <button onclick="setCam(28, 22, 4.0, -76, 102, -38)">雪山・滝・鳥居・神社</button>
    <button onclick="setCam(52, 24, 4.2, 0, 68, 110)">凍河・長大橋</button>
    <button onclick="setCam(26, 20, 3.2, 0, 92, 212)">凍った市街地</button>
    <button onclick="setCam(0, 89, 2.1, -10, 65, 84)">真上マップ</button>
  </div>
  <div class="slider">
    <span>Y上限: <b id="ylbl">195</b></span>
    <input id="ymax" type="range" min="60" max="195" value="195" oninput="yCut=+this.value; document.getElementById('ylbl').textContent=yCut; render();" />
  </div>
</div>
<canvas id="c"></canvas>
<script>
const DATA = {payload};
const colors = DATA.colors;
const v = DATA.voxels;
const count = v.length / 4;
const canvas = document.getElementById("c");
const ctx = canvas.getContext("2d");

let yaw = 32, pitch = 22, zoom = 2.5;
let tx = -10, ty = 82, tz = 68;
let yCut = 195;

function setCam(y, p, z, x0, y0, z0) {{
  yaw = y; pitch = p; zoom = z; tx = x0; ty = y0; tz = z0;
  render();
}}

function resize() {{
  canvas.width = window.innerWidth;
  canvas.height = window.innerHeight;
  render();
}}
window.addEventListener("resize", resize);

let drag = false, pan = false, lx = 0, ly = 0;
canvas.addEventListener("contextmenu", e => e.preventDefault());
canvas.addEventListener("mousedown", e => {{
  drag = true; pan = (e.button === 2 || e.shiftKey);
  lx = e.clientX; ly = e.clientY;
}});
window.addEventListener("mouseup", () => drag = false);
window.addEventListener("mousemove", e => {{
  if (!drag) return;
  const dx = e.clientX - lx, dy = e.clientY - ly;
  lx = e.clientX; ly = e.clientY;
  if (pan) {{
    const yr = yaw * Math.PI / 180;
    tz -= (dx * Math.cos(yr) + dy * Math.sin(yr)) / zoom;
    tx -= (dx * Math.sin(yr) - dy * Math.cos(yr)) / zoom;
  }} else {{
    yaw += dx * 0.4;
    pitch = Math.max(5, Math.min(89, pitch + dy * 0.35));
  }}
  render();
}});
canvas.addEventListener("wheel", e => {{
  e.preventDefault();
  zoom = Math.max(1.2, Math.min(18, zoom * (e.deltaY > 0 ? 0.9 : 1.11)));
  render();
}}, {{ passive: false }});

function render() {{
  const W = canvas.width, H = canvas.height;
  const grad = ctx.createLinearGradient(0, 0, W, H);
  grad.addColorStop(0, "#1d2542");
  grad.addColorStop(0.45, "#464d76");
  grad.addColorStop(1, "#30344c");
  ctx.fillStyle = grad;
  ctx.fillRect(0, 0, W, H);

  const yr = yaw * Math.PI / 180;
  const pr = pitch * Math.PI / 180;
  const cy = Math.cos(yr), sy = Math.sin(yr);
  const cp = Math.cos(pr), sp = Math.sin(pr);
  const hw = W * 0.5, hh = H * 0.56;

  const pts = [];
  for (let i = 0; i < count; i++) {{
    const off = i * 4;
    const y = v[off + 1];
    if (y > yCut) continue;
    const dx = v[off] - tx;
    const dy = y - ty;
    const dz = v[off + 2] - tz;
    const rx = dz * cy + dx * sy;
    const rz = -dx * cy + dz * sy;
    const persp = 1.0 / (1.0 + Math.max(-130, rz) * 0.0018);
    const sx = hw + rx * zoom * persp;
    const sy_p = hh - (dy * cp + rz * sp) * zoom * persp;
    if (sx < -12 || sx > W + 12 || sy_p < -12 || sy_p > H + 12) continue;
    pts.push([rz * cp - dy * sp, sx, sy_p, v[off + 3], persp]);
  }}
  pts.sort((a, b) => b[0] - a[0]);

  const baseSz = Math.max(2, zoom * 1.9);
  for (let i = 0; i < pts.length; i++) {{
    const p = pts[i];
    const sz = Math.max(2, baseSz * p[4]);
    ctx.fillStyle = colors[p[3]];
    ctx.fillRect(p[1], p[2], sz, sz);
  }}
}}
resize();
</script>
</body>
</html>
"""
    html_path.write_text(html, encoding="utf-8")
