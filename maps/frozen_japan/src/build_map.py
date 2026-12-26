"""Main orchestrator for v3 Master-Detail Frozen Japan PvE Map (271 x 140 x 361)."""
from __future__ import annotations

import csv
import json
import sys
import time
from pathlib import Path

SRC_DIR = Path(__file__).resolve().parent
PROJECT_DIR = SRC_DIR.parent
ARTIFACTS_DIR = PROJECT_DIR / "artifacts"
RELEASE_DIR = PROJECT_DIR / "release"

sys.path.insert(0, str(SRC_DIR))

from basetown import build_base_town
from bridge_city import build_creek_bridges, build_frozen_city, build_long_arched_bridge
from grid import BlockGrid
from mountain_shrine import build_mountain_shrine
from nbt_schem import write_sponge_v2
from renderer import (
    export_offline_3d_html,
    render_elevation_profile,
    render_isometric_view,
    render_topdown,
)
from terrain import GROUND_Y, generate_terrain, populate_forests
from validator import validate_schematic

# Render-distance-optimized True-Scale Map Bounds: 271 x 140 x 361
# Entire panorama (Snow Peak Y=188 -> Base Town -> Meandering River & 92m Bridge -> Viaduct -> Skyscrapers Y=166)
# fits dramatically inside standard 16-20 chunk in-game render distance!
MIN_X, MAX_X = -145, 125
MIN_Y, MAX_Y = 56, 195
MIN_Z, MAX_Z = -95, 265


def write_materials_csv(grid: BlockGrid, path: Path) -> None:
    counts = grid.count_blocks()
    sorted_items = sorted(counts.items(), key=lambda kv: kv[1], reverse=True)
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", encoding="utf-8", newline="") as f:
        w = csv.writer(f)
        w.writerow(["block_state", "count", "stacks_64"])
        for block, cnt in sorted_items:
            w.writerow([block, cnt, f"{cnt / 64.0:.1f}"])


def write_suggested_anchors_yml(path: Path) -> None:
    yml = """# 『DEMON BUSTERS』4ワールド共通アンカー座標設定（v3 忠実再現マップ用）
# frozen_japan_winter.schem (271x140x361) を //paste -o または (0, 65, 0) で //paste した場合の対応座標です。

worlds:
  SHIWASU: world_shiwasu
  SHOGATSU: world_shogatsu
  SETSUBUN: world_setsubun
  RISSHUN: world_risshun

force-load-chunk-radius: 4

lobby-spawn:
  x: 0.5
  y: 94.0
  z: 0.5
  yaw: 0.0
  pitch: 25.0

player-spawns:
  - x: 0.5
    y: 65.0
    z: 5.5
    yaw: 180.0
    pitch: 0.0
  - x: 5.5
    y: 65.0
    z: 4.5
    yaw: 135.0
    pitch: 0.0
  - x: -5.5
    y: 65.0
    z: 4.5
    yaw: -135.0
    pitch: 0.0
  - x: 5.5
    y: 65.0
    z: -4.5
    yaw: 45.0
    pitch: 0.0
  - x: -5.5
    y: 65.0
    z: -4.5
    yaw: -45.0
    pitch: 0.0

stations:
  hearth:
    x: 0.5
    y: 65.0
    z: 0.5
    yaw: 0.0
    pitch: 0.0
  repair-depot:
    x: 18.5
    y: 65.0
    z: -12.5
    yaw: 90.0
    pitch: 0.0
  nabe-pots:
    - id: nabe_main
      x: -7.5
      y: 65.0
      z: -14.5
      yaw: 0.0
      pitch: 0.0
    - id: nabe_stall
      x: 13.5
      y: 65.0
      z: 9.5
      yaw: 180.0
      pitch: 0.0
  gate-thermometers:
    - id: gate_north
      x: 0.5
      y: 65.0
      z: -33.5
      yaw: 0.0
      pitch: 0.0
    - id: gate_bridge
      x: 0.5
      y: 65.0
      z: 61.5
      yaw: 180.0
      pitch: 0.0
  futons:
    - id: futon_1
      x: -25.5
      y: 65.0
      z: -9.0
      yaw: -90.0
      pitch: 0.0
    - id: futon_2
      x: -25.5
      y: 65.0
      z: -5.0
      yaw: -90.0
      pitch: 0.0
    - id: futon_3
      x: -25.5
      y: 65.0
      z: 5.0
      yaw: -90.0
      pitch: 0.0
    - id: futon_4
      x: -25.5
      y: 65.0
      z: 9.0
      yaw: -90.0
      pitch: 0.0
    - id: futon_5
      x: -19.0
      y: 65.0
      z: -8.5
      yaw: 0.0
      pitch: 0.0

barricade-regions:
  - min-x: -14
    min-y: 65
    min-z: 62
    max-x: 14
    max-y: 68
    max-z: 65

zones:
  MOUNTAIN:
    min-x: -145
    min-y: 56
    min-z: -95
    max-x: 125
    max-y: 195
    max-z: -35
  BASE_TOWN:
    min-x: -37
    min-y: 58
    min-z: -34
    max-x: 36
    max-y: 105
    max-z: 64
  BRIDGE_RIVER:
    min-x: -145
    min-y: 56
    min-z: 65
    max-x: 125
    max-y: 100
    max-z: 164
  CITY:
    min-x: -145
    min-y: 56
    min-z: 165
    max-x: 125
    max-y: 195
    max-z: 265

enemy-spawns:
  city-bandits:
    - x: 4.5
      y: 65.0
      z: 185.5
      yaw: 180.0
      pitch: 0.0
    - x: -5.5
      y: 65.0
      z: 197.5
      yaw: 180.0
      pitch: 0.0
    - x: 22.5
      y: 65.0
      z: 197.5
      yaw: 90.0
      pitch: 0.0
  raid-bandits:
    - x: 2.5
      y: 65.0
      z: 132.5
      yaw: 180.0
      pitch: 0.0
    - x: -2.5
      y: 65.0
      z: 132.5
      yaw: 180.0
      pitch: 0.0
  snow-oni-boss:
    x: 0.5
    y: 65.0
    z: 169.5
    yaw: 180.0
    pitch: 0.0
  oni-minions:
    - x: 3.5
      y: 65.0
      z: 166.5
      yaw: 180.0
      pitch: 0.0
    - x: -3.5
      y: 65.0
      z: 166.5
      yaw: 180.0
      pitch: 0.0
"""
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(yml, encoding="utf-8")


def main() -> None:
    t0 = time.perf_counter()
    print(f"[1/6] Allocating v3 grid {MAX_X - MIN_X + 1} x {MAX_Y - MIN_Y + 1} x {MAX_Z - MIN_Z + 1}...")
    grid = BlockGrid(MIN_X, MIN_Y, MIN_Z, MAX_X, MAX_Y, MAX_Z)

    print("[2/6] Generating organic snow mountain, earthy waterfall gorge, meandering frozen river & snowy shores...")
    hmap = generate_terrain(grid)

    print("[3/6] Building terrain-hugging stone stairs, 4 Red Torii Gates & curved-roof Mountain Shrine (-84, 108, -32)...")
    shrine_excl = build_mountain_shrine(grid, hmap)

    print("[4/6] Building master-detailed Base Town (open Hearth Plaza, smooth snow roofs, Main Hall, 10 townhouses)...")
    build_base_town(grid)

    print("[5/6] Building Creek Bridges, 92m 7-Arch Bridge, Waterfront Shops, Railway Viaduct w/ Train & Varied Skyline...")
    build_creek_bridges(grid)
    build_long_arched_bridge(grid)
    build_frozen_city(grid)

    def tree_exclusion(x: int, z: int) -> bool:
        if -42 <= x <= 42 and -39 <= z <= 68:
            return True
        if 35 <= x <= 90 and (-7 <= z <= 7 or 36 <= z <= 51):
            return True
        # Keep waterfall face & icy plunge pool clearly framed by pines (not covered!)
        if -82 <= x <= -54 and -66 <= z <= -49:
            return True
        if (x, z) in shrine_excl:
            return True
        if z >= 64 and -16 <= x <= 16:
            return True
        if z >= 145:
            return True
        return False

    planted = populate_forests(grid, hmap, tree_exclusion)
    print(f"      Planted {planted} snow-laden spruce trees.")

    schem_path = RELEASE_DIR / "frozen_japan_winter.schem"
    print(f"[6/6] Exporting Sponge v2 schematic to {schem_path}...")
    write_sponge_v2(
        grid,
        schem_path,
        paste_origin=(0, GROUND_Y + 1, 0),
        data_version=4189,
        name="Frozen Japan PvE Map (v3 Faithful)",
        author="Antigravity Build Engine",
    )

    t_build = time.perf_counter() - t0
    print(f"      Export complete in {t_build:.2f}s ({schem_path.stat().st_size / 1024:.1f} KB, palette={len(grid.id_to_block)}).")

    print("[Verify] Running independent NBT round-trip, support, lighting & 3D walkability checks...")
    walk_targets = {
        "hearth_plaza": (0, 65, 5, 2),
        "main_hall_futons": (-22, 65, -2, 3),
        "cooking_stall": (-7, 65, -13, 3),
        "repair_depot": (19, 65, -10, 3),
        "inner_gate": (0, 65, 22, 2),
        "townhouse_avenue": (0, 65, 43, 2),
        "east_stone_bridge": (58, 67, 0, 3),
        "east_wood_bridge": (60, 65, 43, 3),
        "mountain_torii_1": (-48, 69, -22, 3),
        "mountain_torii_2_waterfall": (-58, 79, -36, 3),
        "mountain_shrine_terrace": (-80, 109, -32, 3),
        "bridge_gate": (0, 65, 62, 2),
        "long_bridge_center": (0, 65, 110, 2),
        "city_viaduct_tunnel": (0, 65, 169, 2),
        "city_shopping_street": (0, 65, 197, 3),
    }
    report = validate_schematic(grid, schem_path, walk_start=(0, 65, 5), walk_targets=walk_targets)
    (ARTIFACTS_DIR / "verify_report.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    print(json.dumps(report, indent=2, ensure_ascii=False))

    print("[Render] Rendering top-down map, elevation profile, bird's-eye overview, base close-up & offline 3D HTML...")
    render_topdown(grid, ARTIFACTS_DIR / "map_topdown.png", scale=2)
    render_elevation_profile(grid, ARTIFACTS_DIR / "elevation_profile.png")
    render_isometric_view(
        grid,
        ARTIFACTS_DIR / "iso_overview.png",
        img_w=1360,
        img_h=780,
        yaw_deg=32.0,
        pitch_deg=22.0,
        zoom=2.8,
        cx_shift=-15.0,
        cy_shift=50.0,
    )
    render_isometric_view(
        grid,
        ARTIFACTS_DIR / "iso_basetown.png",
        img_w=1200,
        img_h=740,
        x_range=(-94, 88),
        z_range=(-70, 78),
        yaw_deg=32.0,
        pitch_deg=25.0,
        zoom=5.0,
        cx_shift=-10.0,
        cy_shift=42.0,
    )
    export_offline_3d_html(grid, RELEASE_DIR / "preview_3d.html")
    write_materials_csv(grid, RELEASE_DIR / "materials.csv")
    write_suggested_anchors_yml(RELEASE_DIR / "map-anchors.suggested.yml")

    for fname in ("map_topdown.png", "iso_overview.png", "iso_basetown.png", "elevation_profile.png"):
        (RELEASE_DIR / fname).write_bytes((ARTIFACTS_DIR / fname).read_bytes())

    print(f"[Done] v3 Master-Detail build complete in {time.perf_counter() - t0:.2f}s!")
    if not report["passed"]:
        sys.exit(1)


if __name__ == "__main__":
    main()
