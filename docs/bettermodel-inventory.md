# BetterModel アセットインベントリ（実ファイル自動抽出）

> `scripts/inspect_bbmodels.py` により `assets/bettermodel/{enemies,props}/*.bbmodel` から自動生成。
> 推測によるモデルID・アニメーション名の記述を避け、常にこのファイルと `docs/models/*.md` を正とする。

## サマリー

- 敵モデル (`enemies/`): **7** ファイル
- プロップモデル (`props/`): **11** ファイル
- 合計: **18** ファイル

| モデルID | 区分 | format | テクスチャ | Cube | Locator | 他要素 | ボーン | アニメ | ヒットボックス設定 | 警告 |
|---|---|---|---|---:|---:|---:|---:|---:|---|---|
| `bandit_sled` | `enemies` | 5.0 | 256x256 | 109 | 2 | 0 | 14 | 12 | なし | なし（Cube/Locatorのみ） |
| `winter_bandit` | `enemies` | 5.0 | 256x256 | 213 | 3 | 0 | 70 | 46 | なし | なし（Cube/Locatorのみ） |
| `winter_bandit_firewood` | `enemies` | 5.0 | 512x256 | 232 | 3 | 0 | 69 | 49 | なし | なし（Cube/Locatorのみ） |
| `winter_bandit_food` | `enemies` | 5.0 | 512x256 | 225 | 3 | 0 | 69 | 49 | なし | なし（Cube/Locatorのみ） |
| `winter_bandit_sled` | `enemies` | 5.0 | 256x256 | 197 | 4 | 0 | 67 | 54 | なし | なし（Cube/Locatorのみ） |
| `winter_bear` | `enemies` | 5.0 | 512x256 | 274 | 2 | 0 | 62 | 23 | なし | なし（Cube/Locatorのみ） |
| `yukioni` | `enemies` | 5.0 | 512x512 | 301 | 3 | 0 | 79 | 75 | なし | なし（Cube/Locatorのみ） |
| `bandit_mallet` | `props` | 5.0 | 128x128 | 5 | 0 | 0 | 2 | 0 | なし | なし（Cube/Locatorのみ） |
| `firewood_bundle` | `props` | 5.0 | 128x128 | 11 | 0 | 0 | 2 | 0 | なし | なし（Cube/Locatorのみ） |
| `furoshiki_food` | `props` | 5.0 | 128x128 | 17 | 0 | 0 | 3 | 0 | なし | なし（Cube/Locatorのみ） |
| `giant_snowball` | `props` | 5.0 | 512x512 | 41 | 0 | 0 | 3 | 3 | なし | なし（Cube/Locatorのみ） |
| `loot_sack` | `props` | 5.0 | 128x128 | 4 | 0 | 0 | 2 | 0 | なし | なし（Cube/Locatorのみ） |
| `mochi_foot_splat` | `props` | 5.0 | 128x128 | 6 | 0 | 0 | 2 | 2 | なし | なし（Cube/Locatorのみ） |
| `mochi_in_mouth` | `props` | 5.0 | 128x128 | 6 | 0 | 0 | 2 | 2 | なし | なし（Cube/Locatorのみ） |
| `mochi_stretched` | `props` | 5.0 | 128x128 | 7 | 0 | 0 | 4 | 2 | なし | なし（Cube/Locatorのみ） |
| `rice_bale` | `props` | 5.0 | 128x128 | 7 | 0 | 0 | 2 | 0 | なし | なし（Cube/Locatorのみ） |
| `yakimochi` | `props` | 5.0 | 128x128 | 3 | 0 | 0 | 2 | 2 | なし | なし（Cube/Locatorのみ） |
| `zunda_splat` | `props` | 5.0 | 128x128 | 6 | 0 | 0 | 2 | 2 | なし | なし（Cube/Locatorのみ） |

## 敵モデル詳細 (`enemies/`)

### `bandit_sled`

- ファイル: `assets/bettermodel/enemies/bandit_sled.bbmodel`
- `model_identifier`: `bandit_sled` / format: `5.0` / テクスチャ: `256x256`
- 要素数: `{'cube': 109, 'locator': 2}`
- 非Cube警告: なし（Cube / Locator のみ）
- 互換メモ: スケールキーフレーム使用あり（BetterModel 3.x 実機確認推奨）
- ヒットボックス設定: なし（プラグイン側で `mouth_center` 等から判定）
- ロケーター (2): `cargo_center` [0, 12, 0], `rope_attach` [0, 8.25, -23.8]
- 主要ボーン (3/14): `root`, `tow_rope`, `cargo`
- 全ボーン一覧 (14): `root`, `sled`, `runner_right`, `runner_left`, `tow_rope`, `cargo`, `cargo_bale_a`, `cargo_firewood`, `cargo_sack`, `cargo_bale_b`, `cargo_furoshiki`, `cargo_barrel`, `cargo_box`, `lashing`

#### アニメーション一覧 (12本)

| 名前 | 秒 | tick (20TPS) | ループ設定 |
|---|---:|---:|---|
| `idle` | 2.00 | 40 | `loop` |
| `move` | 1.20 | 24 | `loop` |
| `move_fast` | 0.80 | 16 | `loop` |
| `shake` | 0.80 | 16 | `once` |
| `brake` | 1.00 | 20 | `hold` |
| `hit` | 0.60 | 12 | `once` |
| `overturn` | 1.60 | 32 | `hold` |
| `unload` | 1.40 | 28 | `hold` |
| `blown_away` | 1.60 | 32 | `hold` |
| `state_empty` | 0.10 | 2 | `loop` |
| `state_some` | 0.10 | 2 | `loop` |
| `state_full` | 0.10 | 2 | `loop` |

### `winter_bandit`

- ファイル: `assets/bettermodel/enemies/winter_bandit.bbmodel`
- `model_identifier`: `winter_bandit` / format: `5.0` / テクスチャ: `256x256`
- 要素数: `{'cube': 213, 'locator': 3}`
- 非Cube警告: なし（Cube / Locator のみ）
- 互換メモ: スケールキーフレーム使用あり（BetterModel 3.x 実機確認推奨）
- ヒットボックス設定: なし（プラグイン側で `mouth_center` 等から判定）
- ロケーター (3): `mouth_attach` [0, 25.11, -3.97], `projectile_origin` [0, 24.88, -6.27], `mouth_target` [0, 24.19, -5.35]
- 主要ボーン (16/70): `root`, `body`, `chest`, `weapon`, `neck`, `head`, `mouth_back`, `mouth_inner`, `jaw`, `mochi_in_mouth`, `mochi_stretch`, `mochi_tip`, `mouth_center`, `mouth_forward`, `bundle`, `effects`
- 全ボーン一覧 (70): `root`, `thigh_right`, `shin_right`, `foot_right`, `thigh_left`, `shin_left`, `foot_left`, `body`, `waist`, `sash_tail`, `hem_front_right`, `hem_front_left`, `hem_back`, `chest`, `upper_arm_right`, `forearm_right`, `hand_right`, `item_right`, `weapon`, `mino_right`, `upper_arm_left`, `forearm_left`, `hand_left`, `item_left`, `mino_left`, `neck`, `head`, `mouth_back`, `mouth_inner`, `upper_teeth`, `cheek_right`, `cheek_left`, `jaw`, `lower_teeth`, `tongue`, `eye_right`, `eye_left`, `eyelids`, `eyebrow_right`, `eyebrow_left`, `nose`, `eyes_happy`, `eyes_shock`, `eyes_dizzy`, `face_red`, `tears`, `sweat`, `mochi_in_mouth`, `mochi_stretch`, `mochi_tip`, `mouth_center`, `mouth_forward`, `headband`, `headband_tail`, `steam`, `stun_stars`, `jaw_hinge`, `cape`, `bundle`, `bundle_tie`, `loot`, `zunda_body`, `mochi_body`, `effects`, `mochi_feet_right`, `mochi_strand_right`, `zunda_feet_right`, `mochi_feet_left`, `mochi_strand_left`, `zunda_feet_left`

#### アニメーション一覧 (46本)

| 名前 | 秒 | tick (20TPS) | ループ設定 |
|---|---:|---:|---|
| `idle` | 2.00 | 40 | `loop` |
| `idle_look_around` | 4.00 | 80 | `loop` |
| `idle_shiver` | 2.00 | 40 | `loop` |
| `walk` | 0.90 | 18 | `loop` |
| `run` | 0.60 | 12 | `loop` |
| `sneak` | 1.40 | 28 | `loop` |
| `search` | 3.20 | 64 | `loop` |
| `steal` | 1.60 | 32 | `hold` |
| `pickup` | 1.10 | 22 | `hold` |
| `carry_idle` | 2.00 | 40 | `loop` |
| `carry_walk` | 1.00 | 20 | `loop` |
| `carry_run` | 0.70 | 14 | `loop` |
| `escape` | 1.20 | 24 | `loop` |
| `drop_loot` | 1.00 | 20 | `hold` |
| `attack` | 1.10 | 22 | `once` |
| `attack_heavy` | 1.90 | 38 | `once` |
| `laugh` | 1.60 | 32 | `loop` |
| `shout` | 1.30 | 26 | `once` |
| `mouth_open_start` | 0.60 | 12 | `hold` |
| `mouth_open_loop` | 1.00 | 20 | `loop` |
| `mouth_open_end` | 0.40 | 8 | `once` |
| `mochi_mouth_hit` | 1.00 | 20 | `hold` |
| `mochi_choke_loop` | 2.00 | 40 | `loop` |
| `mochi_spit` | 1.00 | 20 | `hold` |
| `mochi_recover` | 1.50 | 30 | `once` |
| `mochi_stuck` | 2.40 | 48 | `loop` |
| `zunda_stuck` | 2.40 | 48 | `loop` |
| `mochi_hot` | 1.20 | 24 | `loop` |
| `hurt` | 0.40 | 8 | `once` |
| `knockback` | 0.90 | 18 | `once` |
| `blown_away` | 2.00 | 40 | `hold` |
| `recover` | 1.80 | 36 | `once` |
| `stumble` | 1.10 | 22 | `once` |
| `stun` | 2.00 | 40 | `loop` |
| `defeat` | 2.40 | 48 | `hold` |
| `expr_normal` | 0.10 | 2 | `hold` |
| `expr_smirk` | 0.10 | 2 | `hold` |
| `expr_found_loot` | 0.10 | 2 | `hold` |
| `expr_angry` | 0.10 | 2 | `hold` |
| `expr_surprised` | 0.10 | 2 | `hold` |
| `expr_laugh` | 0.10 | 2 | `hold` |
| `expr_mouth_open` | 0.10 | 2 | `hold` |
| `expr_mochi_panic` | 0.10 | 2 | `hold` |
| `expr_hot` | 0.10 | 2 | `hold` |
| `expr_crying` | 0.10 | 2 | `hold` |
| `expr_faint` | 0.10 | 2 | `hold` |

### `winter_bandit_firewood`

- ファイル: `assets/bettermodel/enemies/winter_bandit_firewood.bbmodel`
- `model_identifier`: `winter_bandit_firewood` / format: `5.0` / テクスチャ: `512x256`
- 要素数: `{'cube': 232, 'locator': 3}`
- 非Cube警告: なし（Cube / Locator のみ）
- 互換メモ: スケールキーフレーム使用あり（BetterModel 3.x 実機確認推奨）
- ヒットボックス設定: なし（プラグイン側で `mouth_center` 等から判定）
- ロケーター (3): `mouth_attach` [0, 25.11, -3.97], `projectile_origin` [0, 24.88, -6.27], `mouth_target` [0, 24.19, -5.35]
- 主要ボーン (16/69): `root`, `body`, `chest`, `weapon`, `neck`, `head`, `mouth_back`, `mouth_inner`, `jaw`, `mochi_in_mouth`, `mochi_stretch`, `mochi_tip`, `mouth_center`, `mouth_forward`, `shoiko`, `effects`
- 全ボーン一覧 (69): `root`, `thigh_right`, `shin_right`, `foot_right`, `thigh_left`, `shin_left`, `foot_left`, `body`, `waist`, `sash_tail`, `hem_front_right`, `hem_front_left`, `hem_back`, `chest`, `upper_arm_right`, `forearm_right`, `hand_right`, `item_right`, `weapon`, `upper_arm_left`, `forearm_left`, `hand_left`, `item_left`, `neck`, `head`, `mouth_back`, `mouth_inner`, `upper_teeth`, `cheek_right`, `cheek_left`, `jaw`, `lower_teeth`, `tongue`, `eye_right`, `eye_left`, `eyelids`, `eyebrow_right`, `eyebrow_left`, `nose`, `eyes_happy`, `eyes_shock`, `eyes_dizzy`, `face_red`, `tears`, `sweat`, `mochi_in_mouth`, `mochi_stretch`, `mochi_tip`, `mouth_center`, `mouth_forward`, `headband`, `steam`, `stun_stars`, `jaw_hinge`, `shoiko`, `shoiko_shelf`, `firewood_low`, `firewood_mid`, `firewood_top`, `loot`, `zunda_body`, `mochi_body`, `effects`, `mochi_feet_right`, `mochi_strand_right`, `zunda_feet_right`, `mochi_feet_left`, `mochi_strand_left`, `zunda_feet_left`

#### アニメーション一覧 (49本)

| 名前 | 秒 | tick (20TPS) | ループ設定 |
|---|---:|---:|---|
| `idle` | 2.00 | 40 | `loop` |
| `idle_look_around` | 4.00 | 80 | `loop` |
| `idle_shiver` | 2.00 | 40 | `loop` |
| `walk` | 1.10 | 22 | `loop` |
| `run` | 0.75 | 15 | `loop` |
| `sneak` | 1.40 | 28 | `loop` |
| `search` | 3.20 | 64 | `loop` |
| `steal` | 1.60 | 32 | `hold` |
| `pickup` | 1.10 | 22 | `hold` |
| `carry_idle` | 2.00 | 40 | `loop` |
| `carry_walk` | 1.25 | 25 | `loop` |
| `carry_run` | 0.90 | 18 | `loop` |
| `escape` | 1.20 | 24 | `loop` |
| `drop_loot` | 1.00 | 20 | `hold` |
| `attack` | 1.10 | 22 | `once` |
| `attack_heavy` | 1.90 | 38 | `once` |
| `laugh` | 1.60 | 32 | `loop` |
| `shout` | 1.30 | 26 | `once` |
| `mouth_open_start` | 0.60 | 12 | `hold` |
| `mouth_open_loop` | 1.00 | 20 | `loop` |
| `mouth_open_end` | 0.40 | 8 | `once` |
| `mochi_mouth_hit` | 1.00 | 20 | `hold` |
| `mochi_choke_loop` | 2.00 | 40 | `loop` |
| `mochi_spit` | 1.00 | 20 | `hold` |
| `mochi_recover` | 1.50 | 30 | `once` |
| `mochi_stuck` | 2.40 | 48 | `loop` |
| `zunda_stuck` | 2.40 | 48 | `loop` |
| `mochi_hot` | 1.20 | 24 | `loop` |
| `hurt` | 0.40 | 8 | `once` |
| `knockback` | 0.90 | 18 | `once` |
| `blown_away` | 2.00 | 40 | `hold` |
| `recover` | 1.80 | 36 | `once` |
| `stumble` | 1.10 | 22 | `once` |
| `stun` | 2.00 | 40 | `loop` |
| `defeat` | 2.40 | 48 | `hold` |
| `expr_normal` | 0.10 | 2 | `hold` |
| `expr_smirk` | 0.10 | 2 | `hold` |
| `expr_found_loot` | 0.10 | 2 | `hold` |
| `expr_angry` | 0.10 | 2 | `hold` |
| `expr_surprised` | 0.10 | 2 | `hold` |
| `expr_laugh` | 0.10 | 2 | `hold` |
| `expr_mouth_open` | 0.10 | 2 | `hold` |
| `expr_mochi_panic` | 0.10 | 2 | `hold` |
| `expr_hot` | 0.10 | 2 | `hold` |
| `expr_crying` | 0.10 | 2 | `hold` |
| `expr_faint` | 0.10 | 2 | `hold` |
| `drop_firewood` | 1.60 | 32 | `hold` |
| `state_unloaded` | 0.10 | 2 | `loop` |
| `state_loaded` | 0.10 | 2 | `loop` |

### `winter_bandit_food`

- ファイル: `assets/bettermodel/enemies/winter_bandit_food.bbmodel`
- `model_identifier`: `winter_bandit_food` / format: `5.0` / テクスチャ: `512x256`
- 要素数: `{'cube': 225, 'locator': 3}`
- 非Cube警告: なし（Cube / Locator のみ）
- 互換メモ: スケールキーフレーム使用あり（BetterModel 3.x 実機確認推奨）
- ヒットボックス設定: なし（プラグイン側で `mouth_center` 等から判定）
- ロケーター (3): `mouth_attach` [0, 25.11, -3.97], `projectile_origin` [0, 24.88, -6.27], `mouth_target` [0, 24.19, -5.35]
- 主要ボーン (16/69): `root`, `body`, `chest`, `weapon`, `neck`, `head`, `mouth_back`, `mouth_inner`, `jaw`, `mochi_in_mouth`, `mochi_stretch`, `mochi_tip`, `mouth_center`, `mouth_forward`, `bundle`, `effects`
- 全ボーン一覧 (69): `root`, `thigh_right`, `shin_right`, `foot_right`, `thigh_left`, `shin_left`, `foot_left`, `body`, `waist`, `sash_tail`, `hem_front_right`, `hem_front_left`, `hem_back`, `chest`, `upper_arm_right`, `forearm_right`, `hand_right`, `item_right`, `weapon`, `upper_arm_left`, `forearm_left`, `hand_left`, `item_left`, `neck`, `head`, `mouth_back`, `mouth_inner`, `upper_teeth`, `cheek_right`, `cheek_left`, `jaw`, `lower_teeth`, `tongue`, `eye_right`, `eye_left`, `eyelids`, `eyebrow_right`, `eyebrow_left`, `nose`, `eyes_happy`, `eyes_shock`, `eyes_dizzy`, `face_red`, `tears`, `sweat`, `mochi_in_mouth`, `mochi_stretch`, `mochi_tip`, `mouth_center`, `mouth_forward`, `headband`, `steam`, `stun_stars`, `jaw_hinge`, `bundle`, `bundle_cloth`, `food_daikon`, `food_fish`, `food_bale`, `loot`, `zunda_body`, `mochi_body`, `effects`, `mochi_feet_right`, `mochi_strand_right`, `zunda_feet_right`, `mochi_feet_left`, `mochi_strand_left`, `zunda_feet_left`

#### アニメーション一覧 (49本)

| 名前 | 秒 | tick (20TPS) | ループ設定 |
|---|---:|---:|---|
| `idle` | 2.00 | 40 | `loop` |
| `idle_look_around` | 4.00 | 80 | `loop` |
| `idle_shiver` | 2.00 | 40 | `loop` |
| `walk` | 0.85 | 17 | `loop` |
| `run` | 0.55 | 11 | `loop` |
| `sneak` | 1.40 | 28 | `loop` |
| `search` | 3.20 | 64 | `loop` |
| `steal` | 1.60 | 32 | `hold` |
| `pickup` | 1.10 | 22 | `hold` |
| `carry_idle` | 2.00 | 40 | `loop` |
| `carry_walk` | 0.95 | 19 | `loop` |
| `carry_run` | 0.65 | 13 | `loop` |
| `escape` | 1.20 | 24 | `loop` |
| `drop_loot` | 1.00 | 20 | `hold` |
| `attack` | 1.10 | 22 | `once` |
| `attack_heavy` | 1.90 | 38 | `once` |
| `laugh` | 1.60 | 32 | `loop` |
| `shout` | 1.30 | 26 | `once` |
| `mouth_open_start` | 0.60 | 12 | `hold` |
| `mouth_open_loop` | 1.00 | 20 | `loop` |
| `mouth_open_end` | 0.40 | 8 | `once` |
| `mochi_mouth_hit` | 1.00 | 20 | `hold` |
| `mochi_choke_loop` | 2.00 | 40 | `loop` |
| `mochi_spit` | 1.00 | 20 | `hold` |
| `mochi_recover` | 1.50 | 30 | `once` |
| `mochi_stuck` | 2.40 | 48 | `loop` |
| `zunda_stuck` | 2.40 | 48 | `loop` |
| `mochi_hot` | 1.20 | 24 | `loop` |
| `hurt` | 0.40 | 8 | `once` |
| `knockback` | 0.90 | 18 | `once` |
| `blown_away` | 2.00 | 40 | `hold` |
| `recover` | 1.80 | 36 | `once` |
| `stumble` | 1.10 | 22 | `once` |
| `stun` | 2.00 | 40 | `loop` |
| `defeat` | 2.40 | 48 | `hold` |
| `expr_normal` | 0.10 | 2 | `hold` |
| `expr_smirk` | 0.10 | 2 | `hold` |
| `expr_found_loot` | 0.10 | 2 | `hold` |
| `expr_angry` | 0.10 | 2 | `hold` |
| `expr_surprised` | 0.10 | 2 | `hold` |
| `expr_laugh` | 0.10 | 2 | `hold` |
| `expr_mouth_open` | 0.10 | 2 | `hold` |
| `expr_mochi_panic` | 0.10 | 2 | `hold` |
| `expr_hot` | 0.10 | 2 | `hold` |
| `expr_crying` | 0.10 | 2 | `hold` |
| `expr_faint` | 0.10 | 2 | `hold` |
| `found_food` | 1.80 | 36 | `once` |
| `drop_food` | 1.60 | 32 | `hold` |
| `state_unloaded` | 0.10 | 2 | `loop` |

### `winter_bandit_sled`

- ファイル: `assets/bettermodel/enemies/winter_bandit_sled.bbmodel`
- `model_identifier`: `winter_bandit_sled` / format: `5.0` / テクスチャ: `256x256`
- 要素数: `{'cube': 197, 'locator': 4}`
- 非Cube警告: なし（Cube / Locator のみ）
- 互換メモ: スケールキーフレーム使用あり（BetterModel 3.x 実機確認推奨）
- ヒットボックス設定: なし（プラグイン側で `mouth_center` 等から判定）
- ロケーター (4): `mouth_attach` [0, 25.11, -3.97], `projectile_origin` [0, 24.88, -6.27], `mouth_target` [0, 24.19, -5.35], `rope_end` [0, 13.5, 14.7]
- 主要ボーン (15/67): `root`, `body`, `chest`, `neck`, `head`, `mouth_back`, `mouth_inner`, `jaw`, `mochi_in_mouth`, `mochi_stretch`, `mochi_tip`, `mouth_center`, `mouth_forward`, `rope_tail_end`, `effects`
- 全ボーン一覧 (67): `root`, `thigh_right`, `shin_right`, `foot_right`, `thigh_left`, `shin_left`, `foot_left`, `body`, `waist`, `sash_tail`, `hem_front_right`, `hem_front_left`, `hem_back`, `chest`, `upper_arm_right`, `forearm_right`, `hand_right`, `item_right`, `upper_arm_left`, `forearm_left`, `hand_left`, `item_left`, `neck`, `head`, `mouth_back`, `mouth_inner`, `upper_teeth`, `cheek_right`, `cheek_left`, `jaw`, `lower_teeth`, `tongue`, `eye_right`, `eye_left`, `eyelids`, `eyebrow_right`, `eyebrow_left`, `nose`, `eyes_happy`, `eyes_shock`, `eyes_dizzy`, `face_red`, `tears`, `sweat`, `mochi_in_mouth`, `mochi_stretch`, `mochi_tip`, `mouth_center`, `mouth_forward`, `headband`, `steam`, `stun_stars`, `jaw_hinge`, `rope_coil`, `rope_grip`, `rope_tail`, `rope_tail_end`, `loot`, `zunda_body`, `mochi_body`, `effects`, `mochi_feet_right`, `mochi_strand_right`, `zunda_feet_right`, `mochi_feet_left`, `mochi_strand_left`, `zunda_feet_left`

#### アニメーション一覧 (54本)

| 名前 | 秒 | tick (20TPS) | ループ設定 |
|---|---:|---:|---|
| `idle` | 2.00 | 40 | `loop` |
| `idle_look_around` | 4.00 | 80 | `loop` |
| `idle_shiver` | 2.00 | 40 | `loop` |
| `walk` | 1.00 | 20 | `loop` |
| `run` | 0.65 | 13 | `loop` |
| `sneak` | 1.40 | 28 | `loop` |
| `search` | 3.20 | 64 | `loop` |
| `steal` | 1.60 | 32 | `hold` |
| `pickup` | 1.10 | 22 | `hold` |
| `carry_idle` | 2.00 | 40 | `loop` |
| `carry_walk` | 1.10 | 22 | `loop` |
| `carry_run` | 0.75 | 15 | `loop` |
| `escape` | 1.20 | 24 | `loop` |
| `drop_loot` | 1.00 | 20 | `hold` |
| `attack` | 1.10 | 22 | `once` |
| `attack_heavy` | 1.90 | 38 | `once` |
| `laugh` | 1.60 | 32 | `loop` |
| `shout` | 1.30 | 26 | `once` |
| `mouth_open_start` | 0.60 | 12 | `hold` |
| `mouth_open_loop` | 1.00 | 20 | `loop` |
| `mouth_open_end` | 0.40 | 8 | `once` |
| `mochi_mouth_hit` | 1.00 | 20 | `hold` |
| `mochi_choke_loop` | 2.00 | 40 | `loop` |
| `mochi_spit` | 1.00 | 20 | `hold` |
| `mochi_recover` | 1.50 | 30 | `once` |
| `mochi_stuck` | 2.40 | 48 | `loop` |
| `zunda_stuck` | 2.40 | 48 | `loop` |
| `mochi_hot` | 1.20 | 24 | `loop` |
| `hurt` | 0.40 | 8 | `once` |
| `knockback` | 0.90 | 18 | `once` |
| `blown_away` | 2.00 | 40 | `hold` |
| `recover` | 1.80 | 36 | `once` |
| `stumble` | 1.10 | 22 | `once` |
| `stun` | 2.00 | 40 | `loop` |
| `defeat` | 2.40 | 48 | `hold` |
| `expr_normal` | 0.10 | 2 | `hold` |
| `expr_smirk` | 0.10 | 2 | `hold` |
| `expr_found_loot` | 0.10 | 2 | `hold` |
| `expr_angry` | 0.10 | 2 | `hold` |
| `expr_surprised` | 0.10 | 2 | `hold` |
| `expr_laugh` | 0.10 | 2 | `hold` |
| `expr_mouth_open` | 0.10 | 2 | `hold` |
| `expr_mochi_panic` | 0.10 | 2 | `hold` |
| `expr_hot` | 0.10 | 2 | `hold` |
| `expr_crying` | 0.10 | 2 | `hold` |
| `expr_faint` | 0.10 | 2 | `hold` |
| `pull_idle` | 3.00 | 60 | `loop` |
| `pull_start` | 1.10 | 22 | `hold` |
| `pull_walk` | 1.30 | 26 | `loop` |
| `pull_run` | 0.80 | 16 | `loop` |
| `pull_stop` | 1.20 | 24 | `hold` |
| `pull_struggle` | 1.00 | 20 | `loop` |
| `release_rope` | 0.90 | 18 | `hold` |
| `fall_down` | 1.20 | 24 | `hold` |

### `winter_bear`

- ファイル: `assets/bettermodel/enemies/winter_bear.bbmodel`
- `model_identifier`: `winter_bear` / format: `5.0` / テクスチャ: `512x256`
- 要素数: `{'cube': 274, 'locator': 2}`
- 非Cube警告: なし（Cube / Locator のみ）
- 互換メモ: スケールキーフレーム使用あり（BetterModel 3.x 実機確認推奨）
- ヒットボックス設定: なし（プラグイン側で `mouth_center` 等から判定）
- ロケーター (2): `mouth_target` [0, 19.5, -24.5], `mouth_attach` [0, 20, -22]
- 主要ボーン (14/62): `root`, `pelvis`, `spine`, `chest`, `neck`, `head`, `mouth_inner`, `mouth_back`, `jaw`, `mochi_in_mouth`, `mochi_stretch`, `mouth_center`, `mouth_forward`, `effects`
- 全ボーン一覧 (62): `root`, `pelvis`, `tail`, `spine`, `chest`, `moon_four`, `moon_upright`, `upper_arm_right`, `forearm_right`, `paw_right`, `upper_arm_left`, `forearm_left`, `paw_left`, `neck`, `head`, `ear_right`, `cheek_right`, `ear_left`, `cheek_left`, `nose`, `mouth_inner`, `mouth_back`, `upper_teeth`, `jaw`, `lower_teeth`, `tongue`, `eye_right`, `eye_left`, `eyelids`, `eyebrow_right`, `eyebrow_left`, `eyes_happy`, `eyes_shock`, `eyes_dizzy`, `mochi_on_nose`, `mochi_in_mouth`, `mochi_stretch`, `yakimochi`, `mouth_center`, `mouth_forward`, `steam`, `zunda_face`, `zunda_back`, `thigh_right`, `shin_right`, `foot_right`, `thigh_left`, `shin_left`, `foot_left`, `effects`, `zunda_paw_right`, `mochi_paw_right`, `mochi_strand_paw_right`, `zunda_paw_left`, `mochi_paw_left`, `mochi_strand_paw_left`, `zunda_foot_right`, `mochi_foot_right`, `mochi_strand_foot_right`, `zunda_foot_left`, `mochi_foot_left`, `mochi_strand_foot_left`

#### アニメーション一覧 (23本)

| 名前 | 秒 | tick (20TPS) | ループ設定 |
|---|---:|---:|---|
| `idle` | 5.20 | 104 | `loop` |
| `idle_sniff` | 3.00 | 60 | `loop` |
| `walk` | 1.50 | 30 | `loop` |
| `run` | 0.70 | 14 | `loop` |
| `search_food` | 3.60 | 72 | `loop` |
| `stand_up` | 1.45 | 29 | `hold` |
| `roar` | 2.20 | 44 | `hold` |
| `attack_left` | 1.25 | 25 | `once` |
| `attack_right` | 1.25 | 25 | `once` |
| `attack_both` | 2.10 | 42 | `once` |
| `charge_start` | 1.10 | 22 | `hold` |
| `charge_loop` | 0.60 | 12 | `loop` |
| `charge_end` | 1.20 | 24 | `once` |
| `hurt` | 0.55 | 11 | `once` |
| `knockback` | 1.00 | 20 | `once` |
| `stumble` | 1.60 | 32 | `once` |
| `mochi_stuck` | 2.60 | 52 | `loop` |
| `mochi_nose` | 3.20 | 64 | `once` |
| `mochi_mouth_hit` | 3.30 | 66 | `once` |
| `mochi_hot` | 1.00 | 20 | `loop` |
| `zunda_stuck` | 3.00 | 60 | `once` |
| `blown_away` | 3.80 | 76 | `once` |
| `defeat` | 4.40 | 88 | `hold` |

### `yukioni`

- ファイル: `assets/bettermodel/enemies/yukioni.bbmodel`
- `model_identifier`: `yukioni` / format: `5.0` / テクスチャ: `512x512`
- 要素数: `{'cube': 301, 'locator': 3}`
- 非Cube警告: なし（Cube / Locator のみ）
- 互換メモ: スケールキーフレーム使用あり（BetterModel 3.x 実機確認推奨） / 大型Cubeあり: cube 'shoulders' max_extent=54.0u (>48u)
- ヒットボックス設定: なし（プラグイン側で `mouth_center` 等から判定）
- ロケーター (3): `mouth_target` [0, 64, -31], `mouth_attach` [0, 65, -25], `projectile_origin` [0, 44, 1]
- 主要ボーン (16/79): `root`, `pelvis`, `spine`, `chest`, `neck`, `head`, `mouth_inner`, `mouth_back`, `jaw`, `mochi_in_mouth`, `mochi_stretch`, `mochi_tip`, `mouth_center`, `mouth_forward`, `snowball`, `effects`
- 全ボーン一覧 (79): `root`, `pelvis`, `shimenawa`, `shide_1`, `shide_2`, `loincloth_front`, `loincloth_right`, `loincloth_left`, `loincloth_back`, `spine`, `chest`, `back_ice`, `neck`, `head`, `eye_right`, `eyebrow_right`, `cheek_right`, `eye_left`, `eyebrow_left`, `cheek_left`, `puff_right`, `puff_left`, `mouth_inner`, `mouth_back`, `upper_teeth`, `jaw`, `beard`, `lower_teeth`, `tongue`, `yakimochi`, `hair_top`, `hair_right`, `hair_left`, `hair_back`, `horn_right`, `horn_left`, `eyes_shock`, `eyes_closed`, `eyes_dizzy`, `eyes_squeeze`, `mochi_in_mouth`, `mochi_stretch`, `mochi_stretch_b`, `mochi_tip`, `steam`, `blizzard`, `mouth_center`, `mouth_forward`, `zunda_face`, `upper_arm_right`, `forearm_right`, `hand_right`, `fingers_right`, `thumb_right`, `zunda_hand`, `icicles_right`, `upper_arm_left`, `forearm_left`, `hand_left`, `fingers_left`, `thumb_left`, `pauldron_right`, `zunda`, `thigh_right`, `shin_right`, `foot_right`, `thigh_left`, `shin_left`, `foot_left`, `snowball`, `effects`, `snow_pile`, `mound_top`, `mound_right`, `mound_left`, `mound_front`, `mound_back`, `mochi_foot_right`, `mochi_foot_left`

#### アニメーション一覧 (75本)

| 名前 | 秒 | tick (20TPS) | ループ設定 |
|---|---:|---:|---|
| `idle` | 3.20 | 64 | `loop` |
| `idle_breathe` | 4.00 | 80 | `loop` |
| `idle_look` | 5.00 | 100 | `loop` |
| `walk` | 2.00 | 40 | `loop` |
| `run` | 1.20 | 24 | `loop` |
| `turn_left` | 1.60 | 32 | `loop` |
| `turn_right` | 1.60 | 32 | `loop` |
| `spawn_start` | 2.00 | 40 | `hold` |
| `spawn_emerge` | 2.60 | 52 | `hold` |
| `spawn_roar` | 2.60 | 52 | `hold` |
| `spawn_end` | 1.00 | 20 | `once` |
| `attack_left` | 1.90 | 38 | `once` |
| `attack_right` | 1.90 | 38 | `once` |
| `attack_combo` | 3.40 | 68 | `once` |
| `attack_slam` | 2.40 | 48 | `once` |
| `attack_double_slam` | 2.80 | 56 | `once` |
| `attack_sweep` | 2.20 | 44 | `once` |
| `stomp` | 1.90 | 38 | `once` |
| `snow_collect_start` | 1.00 | 20 | `hold` |
| `snow_collect_loop` | 1.40 | 28 | `loop` |
| `snow_collect_end` | 0.60 | 12 | `hold` |
| `snowball_form` | 1.50 | 30 | `hold` |
| `snowball_lift` | 1.50 | 30 | `hold` |
| `snowball_aim` | 1.60 | 32 | `loop` |
| `snowball_throw` | 0.90 | 18 | `hold` |
| `snowball_recover` | 1.10 | 22 | `once` |
| `roar_start` | 0.90 | 18 | `hold` |
| `roar_loop` | 1.20 | 24 | `loop` |
| `roar_end` | 0.80 | 16 | `once` |
| `blizzard_charge` | 2.00 | 40 | `hold` |
| `blizzard_release` | 2.60 | 52 | `once` |
| `rage_start` | 1.40 | 28 | `hold` |
| `rage_loop` | 1.60 | 32 | `loop` |
| `rage_end` | 0.90 | 18 | `once` |
| `mouth_open_start` | 0.90 | 18 | `hold` |
| `mouth_open_loop` | 1.60 | 32 | `loop` |
| `mouth_open_end` | 0.60 | 12 | `once` |
| `mochi_mouth_hit` | 0.60 | 12 | `hold` |
| `mochi_cheeks_expand` | 0.80 | 16 | `hold` |
| `mochi_choke_start` | 0.60 | 12 | `hold` |
| `mochi_choke_loop` | 2.00 | 40 | `loop` |
| `mochi_spit` | 1.00 | 20 | `hold` |
| `mochi_stagger` | 1.60 | 32 | `hold` |
| `mochi_recover` | 1.40 | 28 | `once` |
| `hurt` | 0.60 | 12 | `once` |
| `hurt_heavy` | 1.20 | 24 | `once` |
| `guard` | 0.50 | 10 | `hold` |
| `guard_break` | 1.20 | 24 | `once` |
| `stagger` | 1.60 | 32 | `once` |
| `knockback` | 1.30 | 26 | `once` |
| `stun_start` | 0.90 | 18 | `hold` |
| `stun_loop` | 2.40 | 48 | `loop` |
| `stun_end` | 1.00 | 20 | `once` |
| `mochi_stuck` | 3.00 | 60 | `loop` |
| `zunda_stuck` | 3.00 | 60 | `once` |
| `mochi_hot` | 2.00 | 40 | `loop` |
| `blown_away` | 4.40 | 88 | `once` |
| `defeat_start` | 1.80 | 36 | `hold` |
| `defeat_kneel` | 1.80 | 36 | `hold` |
| `defeat_collapse` | 2.20 | 44 | `hold` |
| `defeat_end` | 3.00 | 60 | `hold` |
| `expr_normal` | 0.10 | 2 | `hold` |
| `expr_intimidate` | 0.10 | 2 | `hold` |
| `expr_angry` | 0.10 | 2 | `hold` |
| `expr_mocking` | 0.10 | 2 | `hold` |
| `expr_laugh` | 0.10 | 2 | `hold` |
| `expr_roar` | 0.10 | 2 | `hold` |
| `expr_strain` | 0.10 | 2 | `hold` |
| `expr_mouth_open` | 0.10 | 2 | `hold` |
| `expr_mochi_hit` | 0.10 | 2 | `hold` |
| `expr_panic` | 0.10 | 2 | `hold` |
| `expr_cheeks` | 0.10 | 2 | `hold` |
| `expr_faint` | 0.10 | 2 | `hold` |
| `expr_tired` | 0.10 | 2 | `hold` |
| `expr_defeated` | 0.10 | 2 | `hold` |

## プロップモデル詳細 (`props/`)

### `bandit_mallet`

- ファイル: `assets/bettermodel/props/bandit_mallet.bbmodel`
- `model_identifier`: `bandit_mallet` / format: `5.0` / テクスチャ: `128x128`
- 要素数: `{'cube': 5}`
- 非Cube警告: なし（Cube / Locator のみ）
- ヒットボックス設定: なし（プラグイン側で `mouth_center` 等から判定）
- ロケーター: なし
- 主要ボーン (2/2): `root`, `weapon`
- 全ボーン一覧 (2): `root`, `weapon`

#### アニメーション一覧 (0本)

静的モデル（アニメーションなし）。

### `firewood_bundle`

- ファイル: `assets/bettermodel/props/firewood_bundle.bbmodel`
- `model_identifier`: `firewood_bundle` / format: `5.0` / テクスチャ: `128x128`
- 要素数: `{'cube': 11}`
- 非Cube警告: なし（Cube / Locator のみ）
- ヒットボックス設定: なし（プラグイン側で `mouth_center` 等から判定）
- ロケーター: なし
- 主要ボーン (2/2): `root`, `bundle`
- 全ボーン一覧 (2): `root`, `bundle`

#### アニメーション一覧 (0本)

静的モデル（アニメーションなし）。

### `furoshiki_food`

- ファイル: `assets/bettermodel/props/furoshiki_food.bbmodel`
- `model_identifier`: `furoshiki_food` / format: `5.0` / テクスチャ: `128x128`
- 要素数: `{'cube': 17}`
- 非Cube警告: なし（Cube / Locator のみ）
- ヒットボックス設定: なし（プラグイン側で `mouth_center` 等から判定）
- ロケーター: なし
- 主要ボーン (1/3): `root`
- 全ボーン一覧 (3): `root`, `furoshiki`, `food`

#### アニメーション一覧 (0本)

静的モデル（アニメーションなし）。

### `giant_snowball`

- ファイル: `assets/bettermodel/props/giant_snowball.bbmodel`
- `model_identifier`: `giant_snowball` / format: `5.0` / テクスチャ: `512x512`
- 要素数: `{'cube': 41}`
- 非Cube警告: なし（Cube / Locator のみ）
- 互換メモ: スケールキーフレーム使用あり（BetterModel 3.x 実機確認推奨）
- ヒットボックス設定: なし（プラグイン側で `mouth_center` 等から判定）
- ロケーター: なし
- 主要ボーン (2/3): `root`, `snowball`
- 全ボーン一覧 (3): `root`, `snowball`, `ice_chips`

#### アニメーション一覧 (3本)

| 名前 | 秒 | tick (20TPS) | ループ設定 |
|---|---:|---:|---|
| `idle` | 1.00 | 20 | `loop` |
| `spin` | 0.80 | 16 | `loop` |
| `burst` | 0.80 | 16 | `hold` |

### `loot_sack`

- ファイル: `assets/bettermodel/props/loot_sack.bbmodel`
- `model_identifier`: `loot_sack` / format: `5.0` / テクスチャ: `128x128`
- 要素数: `{'cube': 4}`
- 非Cube警告: なし（Cube / Locator のみ）
- ヒットボックス設定: なし（プラグイン側で `mouth_center` 等から判定）
- ロケーター: なし
- 主要ボーン (1/2): `root`
- 全ボーン一覧 (2): `root`, `sack`

#### アニメーション一覧 (0本)

静的モデル（アニメーションなし）。

### `mochi_foot_splat`

- ファイル: `assets/bettermodel/props/mochi_foot_splat.bbmodel`
- `model_identifier`: `mochi_foot_splat` / format: `5.0` / テクスチャ: `128x128`
- 要素数: `{'cube': 6}`
- 非Cube警告: なし（Cube / Locator のみ）
- 互換メモ: スケールキーフレーム使用あり（BetterModel 3.x 実機確認推奨）
- ヒットボックス設定: なし（プラグイン側で `mouth_center` 等から判定）
- ロケーター: なし
- 主要ボーン (1/2): `root`
- 全ボーン一覧 (2): `root`, `mochi`

#### アニメーション一覧 (2本)

| 名前 | 秒 | tick (20TPS) | ループ設定 |
|---|---:|---:|---|
| `land` | 0.45 | 9 | `hold` |
| `idle` | 1.60 | 32 | `loop` |

### `mochi_in_mouth`

- ファイル: `assets/bettermodel/props/mochi_in_mouth.bbmodel`
- `model_identifier`: `mochi_in_mouth` / format: `5.0` / テクスチャ: `128x128`
- 要素数: `{'cube': 6}`
- 非Cube警告: なし（Cube / Locator のみ）
- 互換メモ: スケールキーフレーム使用あり（BetterModel 3.x 実機確認推奨）
- ヒットボックス設定: なし（プラグイン側で `mouth_center` 等から判定）
- ロケーター: なし
- 主要ボーン (1/2): `root`
- 全ボーン一覧 (2): `root`, `mochi`

#### アニメーション一覧 (2本)

| 名前 | 秒 | tick (20TPS) | ループ設定 |
|---|---:|---:|---|
| `land` | 0.45 | 9 | `hold` |
| `idle` | 1.60 | 32 | `loop` |

### `mochi_stretched`

- ファイル: `assets/bettermodel/props/mochi_stretched.bbmodel`
- `model_identifier`: `mochi_stretched` / format: `5.0` / テクスチャ: `128x128`
- 要素数: `{'cube': 7}`
- 非Cube警告: なし（Cube / Locator のみ）
- 互換メモ: スケールキーフレーム使用あり（BetterModel 3.x 実機確認推奨）
- ヒットボックス設定: なし（プラグイン側で `mouth_center` 等から判定）
- ロケーター: なし
- 主要ボーン (1/4): `root`
- 全ボーン一覧 (4): `root`, `mochi`, `strand`, `tip`

#### アニメーション一覧 (2本)

| 名前 | 秒 | tick (20TPS) | ループ設定 |
|---|---:|---:|---|
| `land` | 0.45 | 9 | `hold` |
| `idle` | 1.60 | 32 | `loop` |

### `rice_bale`

- ファイル: `assets/bettermodel/props/rice_bale.bbmodel`
- `model_identifier`: `rice_bale` / format: `5.0` / テクスチャ: `128x128`
- 要素数: `{'cube': 7}`
- 非Cube警告: なし（Cube / Locator のみ）
- ヒットボックス設定: なし（プラグイン側で `mouth_center` 等から判定）
- ロケーター: なし
- 主要ボーン (1/2): `root`
- 全ボーン一覧 (2): `root`, `bale`

#### アニメーション一覧 (0本)

静的モデル（アニメーションなし）。

### `yakimochi`

- ファイル: `assets/bettermodel/props/yakimochi.bbmodel`
- `model_identifier`: `yakimochi` / format: `5.0` / テクスチャ: `128x128`
- 要素数: `{'cube': 3}`
- 非Cube警告: なし（Cube / Locator のみ）
- 互換メモ: スケールキーフレーム使用あり（BetterModel 3.x 実機確認推奨）
- ヒットボックス設定: なし（プラグイン側で `mouth_center` 等から判定）
- ロケーター: なし
- 主要ボーン (1/2): `root`
- 全ボーン一覧 (2): `root`, `mochi`

#### アニメーション一覧 (2本)

| 名前 | 秒 | tick (20TPS) | ループ設定 |
|---|---:|---:|---|
| `land` | 0.45 | 9 | `hold` |
| `idle` | 1.60 | 32 | `loop` |

### `zunda_splat`

- ファイル: `assets/bettermodel/props/zunda_splat.bbmodel`
- `model_identifier`: `zunda_splat` / format: `5.0` / テクスチャ: `128x128`
- 要素数: `{'cube': 6}`
- 非Cube警告: なし（Cube / Locator のみ）
- 互換メモ: スケールキーフレーム使用あり（BetterModel 3.x 実機確認推奨）
- ヒットボックス設定: なし（プラグイン側で `mouth_center` 等から判定）
- ロケーター: なし
- 主要ボーン (1/2): `root`
- 全ボーン一覧 (2): `root`, `mochi`

#### アニメーション一覧 (2本)

| 名前 | 秒 | tick (20TPS) | ループ設定 |
|---|---:|---:|---|
| `land` | 0.45 | 9 | `hold` |
| `idle` | 1.60 | 32 | `loop` |
