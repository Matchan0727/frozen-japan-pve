# アニメーション一覧

20 TPS = 1 tick 0.05秒。`tools/gen_docs.py` がモデル定義から生成。
イベント時刻は .bbmodel には埋め込まれていない。この表と `exports/model_spec.json` を使う。

## winter_bear (冬熊) — 23本

| 名前 | 秒 | tick | 再生 | マーカー(秒/tick) | 備考 |
|---|---|---|---|---|---|
| idle | 5.20 | 104 | ループ |  |  |
| idle_sniff | 3.00 | 60 | ループ |  |  |
| walk | 1.50 | 30 | ループ | step_hind_left 0.00/0, step_fore_left 0.40/8, step_hind_right 0.75/15, step_fore_right 1.15/23 | ground speed 0.67 blocks/s |
| run | 0.70 | 14 | ループ | hind_contact 0.00/0, fore_contact 0.35/7 | ground speed 3.72 blocks/s |
| search_food | 3.60 | 72 | ループ | found_face 2.55/51 | second half shows the happy 'found it' face |
| stand_up | 1.45 | 29 | 最終姿勢を保持 | upright 0.95/19 |  |
| roar | 2.20 | 44 | 最終姿勢を保持 | roar_start 0.70/14, roar_end 1.75/35 | from the standing pose (after stand_up) |
| attack_left | 1.25 | 25 | 1回 | hit 0.62/12 |  |
| attack_right | 1.25 | 25 | 1回 | hit 0.62/12 |  |
| attack_both | 2.10 | 42 | 1回 | takeoff 0.45/9, hit 1.25/25 |  |
| charge_start | 1.10 | 22 | 最終姿勢を保持 | go 1.10/22 |  |
| charge_loop | 0.60 | 12 | ループ |  | ground speed 4.63 blocks/s |
| charge_end | 1.20 | 24 | 1回 | skid_stop 0.60/12 |  |
| hurt | 0.55 | 11 | 1回 |  |  |
| knockback | 1.00 | 20 | 1回 |  |  |
| stumble | 1.60 | 32 | 1回 | chin_hits 0.55/11 |  |
| mochi_stuck | 2.60 | 52 | ループ |  | stop world movement while this plays |
| mochi_nose | 3.20 | 64 | 1回 | lands 0.00/0, flung_off 2.50/50 | extra: mochi stuck on the nose; bear sits and paws at it, then flings it off |
| mochi_mouth_hit | 3.30 | 66 | 1回 | lands 0.00/0, spit 2.60/52 | mochi thrown into the open mouth while roaring |
| mochi_hot | 1.00 | 20 | ループ |  |  |
| zunda_stuck | 3.00 | 60 | 1回 | splat 0.00/0, flop 0.95/19, clear 2.75/55 |  |
| blown_away | 3.80 | 76 | 1回 | impact 0.00/0, lands 1.30/26, bounce 1.55/31, up 3.30/66 | kagami-mochi cannon; the plugin moves the entity, the clip only tumbles in place |
| defeat | 4.40 | 88 | 最終姿勢を保持 | sits 1.70/34, lies_down 3.00/60, asleep 3.40/68 | ends curled asleep; no blood |

## winter_bandit (野盗) — 46本

| 名前 | 秒 | tick | 再生 | マーカー(秒/tick) | 備考 |
|---|---|---|---|---|---|
| idle | 2.00 | 40 | ループ |  |  |
| idle_look_around | 4.00 | 80 | ループ |  |  |
| idle_shiver | 2.00 | 40 | ループ |  |  |
| walk | 0.90 | 18 | ループ | footfall_right 0.00/0, footfall_left 0.45/9 | ground speed 0.93 blocks/s |
| run | 0.60 | 12 | ループ | footfall_right 0.00/0, footfall_left 0.30/6 | ground speed 2.60 blocks/s |
| sneak | 1.40 | 28 | ループ |  | ground speed 0.45 blocks/s |
| search | 3.20 | 64 | ループ |  |  |
| steal | 1.60 | 32 | 最終姿勢を保持 | grab 0.65/13, loot_in_arms 1.35/27 |  |
| pickup | 1.10 | 22 | 最終姿勢を保持 | grab 0.50/10, loot_in_arms 0.90/18 |  |
| carry_idle | 2.00 | 40 | ループ |  |  |
| carry_walk | 1.00 | 20 | ループ |  | ground speed 0.73 blocks/s |
| carry_run | 0.70 | 14 | ループ |  | ground speed 2.01 blocks/s |
| escape | 1.20 | 24 | ループ |  | ground speed 2.60 blocks/s; looks back while laughing |
| drop_loot | 1.00 | 20 | 最終姿勢を保持 | release 0.20/4, loot_lands 0.60/12 |  |
| attack | 1.10 | 22 | 1回 | hit 0.55/11 |  |
| attack_heavy | 1.90 | 38 | 1回 | takeoff 0.55/11, hit 1.05/21 |  |
| laugh | 1.60 | 32 | ループ |  |  |
| shout | 1.30 | 26 | 1回 | voice 0.45/9 |  |
| mouth_open_start | 0.60 | 12 | 最終姿勢を保持 | tell 0.20/4, mouth_opening 0.25/5, mouth_max_open 0.45/9 |  |
| mouth_open_loop | 1.00 | 20 | ループ | target_active 0.00/0 |  |
| mouth_open_end | 0.40 | 8 | 1回 | mouth_closed 0.20/4 |  |
| mochi_mouth_hit | 1.00 | 20 | 最終姿勢を保持 | mochi_lands 0.00/0, eyes_wide 0.10/2, hands_at_mouth 0.65/13 |  |
| mochi_choke_loop | 2.00 | 40 | ループ | tug_a 0.25/5, tug_b 1.25/25 |  |
| mochi_spit | 1.00 | 20 | 最終姿勢を保持 | inhale 0.35/7, spit 0.50/10, mochi_gone 0.80/16 |  |
| mochi_recover | 1.50 | 30 | 1回 | can_act 1.40/28 |  |
| mochi_stuck | 2.40 | 48 | ループ |  | feet stay glued; stop any world movement while this plays |
| zunda_stuck | 2.40 | 48 | ループ |  | green mochi: splats on body and feet, footing slips |
| mochi_hot | 1.20 | 24 | ループ | hop_right 0.00/0, hop_left 0.60/12 |  |
| hurt | 0.40 | 8 | 1回 |  |  |
| knockback | 0.90 | 18 | 1回 | impact 0.00/0, recovered 0.90/18 |  |
| blown_away | 2.00 | 40 | 最終姿勢を保持 | impact 0.00/0, first_land 0.90/18, rest 1.25/25 | falls on its back with the body centred on the origin; the server applies the knockback distance |
| recover | 1.80 | 36 | 1回 | standing 1.62/32 | starts from the blown_away end pose and stands up at the origin |
| stumble | 1.10 | 22 | 1回 |  |  |
| stun | 2.00 | 40 | ループ |  |  |
| defeat | 2.40 | 48 | 最終姿勢を保持 | sits 1.00/20, gives_up 2.40/48 |  |
| expr_normal | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_smirk | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_found_loot | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_angry | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_surprised | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_laugh | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_mouth_open | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_mochi_panic | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_hot | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_crying | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_faint | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |

## winter_bandit_firewood (薪泥棒) — 49本

| 名前 | 秒 | tick | 再生 | マーカー(秒/tick) | 備考 |
|---|---|---|---|---|---|
| idle | 2.00 | 40 | ループ |  |  |
| idle_look_around | 4.00 | 80 | ループ |  |  |
| idle_shiver | 2.00 | 40 | ループ |  |  |
| walk | 1.10 | 22 | ループ | footfall_right 0.00/0, footfall_left 0.56/11 | ground speed 0.59 blocks/s |
| run | 0.75 | 15 | ループ | footfall_right 0.00/0, footfall_left 0.38/8 | ground speed 1.67 blocks/s |
| sneak | 1.40 | 28 | ループ |  | ground speed 0.45 blocks/s |
| search | 3.20 | 64 | ループ |  |  |
| steal | 1.60 | 32 | 最終姿勢を保持 | grab 0.65/13, loot_in_arms 1.35/27 |  |
| pickup | 1.10 | 22 | 最終姿勢を保持 | grab 0.50/10, loot_in_arms 0.90/18 |  |
| carry_idle | 2.00 | 40 | ループ |  |  |
| carry_walk | 1.25 | 25 | ループ |  | ground speed 0.58 blocks/s |
| carry_run | 0.90 | 18 | ループ |  | ground speed 1.61 blocks/s |
| escape | 1.20 | 24 | ループ |  | ground speed 2.60 blocks/s; looks back while laughing |
| drop_loot | 1.00 | 20 | 最終姿勢を保持 | release 0.20/4, loot_lands 0.60/12 |  |
| attack | 1.10 | 22 | 1回 | hit 0.55/11 |  |
| attack_heavy | 1.90 | 38 | 1回 | takeoff 0.55/11, hit 1.05/21 |  |
| laugh | 1.60 | 32 | ループ |  |  |
| shout | 1.30 | 26 | 1回 | voice 0.45/9 |  |
| mouth_open_start | 0.60 | 12 | 最終姿勢を保持 | tell 0.20/4, mouth_opening 0.25/5, mouth_max_open 0.45/9 |  |
| mouth_open_loop | 1.00 | 20 | ループ | target_active 0.00/0 |  |
| mouth_open_end | 0.40 | 8 | 1回 | mouth_closed 0.20/4 |  |
| mochi_mouth_hit | 1.00 | 20 | 最終姿勢を保持 | mochi_lands 0.00/0, eyes_wide 0.10/2, hands_at_mouth 0.65/13 |  |
| mochi_choke_loop | 2.00 | 40 | ループ | tug_a 0.25/5, tug_b 1.25/25 |  |
| mochi_spit | 1.00 | 20 | 最終姿勢を保持 | inhale 0.35/7, spit 0.50/10, mochi_gone 0.80/16 |  |
| mochi_recover | 1.50 | 30 | 1回 | can_act 1.40/28 |  |
| mochi_stuck | 2.40 | 48 | ループ |  | feet stay glued; stop any world movement while this plays |
| zunda_stuck | 2.40 | 48 | ループ |  | green mochi: splats on body and feet, footing slips |
| mochi_hot | 1.20 | 24 | ループ | hop_right 0.00/0, hop_left 0.60/12 |  |
| hurt | 0.40 | 8 | 1回 |  |  |
| knockback | 0.90 | 18 | 1回 | impact 0.00/0, recovered 0.90/18 |  |
| blown_away | 2.00 | 40 | 最終姿勢を保持 | impact 0.00/0, first_land 0.90/18, rest 1.25/25 | falls on its back with the body centred on the origin; the server applies the knockback distance |
| recover | 1.80 | 36 | 1回 | standing 1.62/32 | starts from the blown_away end pose and stands up at the origin |
| stumble | 1.10 | 22 | 1回 |  |  |
| stun | 2.00 | 40 | ループ |  |  |
| defeat | 2.40 | 48 | 最終姿勢を保持 | sits 1.00/20, gives_up 2.40/48 |  |
| expr_normal | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_smirk | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_found_loot | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_angry | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_surprised | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_laugh | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_mouth_open | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_mochi_panic | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_hot | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_crying | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_faint | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| drop_firewood | 1.60 | 32 | 最終姿勢を保持 | top_leaves 0.35/7, mid_leaves 0.55/11, low_leaves 0.75/15, load_gone 1.35/27 | play on yakimochi hit; hide firewood_* afterwards (state_unloaded) and spawn drops in game |
| state_unloaded | 0.10 | 2 | ループ |  | overlay: empty back frame after the firewood was lost |
| state_loaded | 0.10 | 2 | ループ |  | overlay: firewood present |

## winter_bandit_food (食料泥棒) — 49本

| 名前 | 秒 | tick | 再生 | マーカー(秒/tick) | 備考 |
|---|---|---|---|---|---|
| idle | 2.00 | 40 | ループ |  |  |
| idle_look_around | 4.00 | 80 | ループ |  |  |
| idle_shiver | 2.00 | 40 | ループ |  |  |
| walk | 0.85 | 17 | ループ | footfall_right 0.00/0, footfall_left 0.43/9 | ground speed 1.02 blocks/s |
| run | 0.55 | 11 | ループ | footfall_right 0.00/0, footfall_left 0.28/6 | ground speed 2.88 blocks/s |
| sneak | 1.40 | 28 | ループ |  | ground speed 0.45 blocks/s |
| search | 3.20 | 64 | ループ |  |  |
| steal | 1.60 | 32 | 最終姿勢を保持 | grab 0.65/13, loot_in_arms 1.35/27 |  |
| pickup | 1.10 | 22 | 最終姿勢を保持 | grab 0.50/10, loot_in_arms 0.90/18 |  |
| carry_idle | 2.00 | 40 | ループ |  |  |
| carry_walk | 0.95 | 19 | ループ |  | ground speed 0.77 blocks/s |
| carry_run | 0.65 | 13 | ループ |  | ground speed 2.11 blocks/s |
| escape | 1.20 | 24 | ループ |  | ground speed 2.60 blocks/s; looks back while laughing |
| drop_loot | 1.00 | 20 | 最終姿勢を保持 | release 0.20/4, loot_lands 0.60/12 |  |
| attack | 1.10 | 22 | 1回 | hit 0.55/11 |  |
| attack_heavy | 1.90 | 38 | 1回 | takeoff 0.55/11, hit 1.05/21 |  |
| laugh | 1.60 | 32 | ループ |  |  |
| shout | 1.30 | 26 | 1回 | voice 0.45/9 |  |
| mouth_open_start | 0.60 | 12 | 最終姿勢を保持 | tell 0.20/4, mouth_opening 0.25/5, mouth_max_open 0.45/9 |  |
| mouth_open_loop | 1.00 | 20 | ループ | target_active 0.00/0 |  |
| mouth_open_end | 0.40 | 8 | 1回 | mouth_closed 0.20/4 |  |
| mochi_mouth_hit | 1.00 | 20 | 最終姿勢を保持 | mochi_lands 0.00/0, eyes_wide 0.10/2, hands_at_mouth 0.65/13 |  |
| mochi_choke_loop | 2.00 | 40 | ループ | tug_a 0.25/5, tug_b 1.25/25 |  |
| mochi_spit | 1.00 | 20 | 最終姿勢を保持 | inhale 0.35/7, spit 0.50/10, mochi_gone 0.80/16 |  |
| mochi_recover | 1.50 | 30 | 1回 | can_act 1.40/28 |  |
| mochi_stuck | 2.40 | 48 | ループ |  | feet stay glued; stop any world movement while this plays |
| zunda_stuck | 2.40 | 48 | ループ |  | green mochi: splats on body and feet, footing slips |
| mochi_hot | 1.20 | 24 | ループ | hop_right 0.00/0, hop_left 0.60/12 |  |
| hurt | 0.40 | 8 | 1回 |  |  |
| knockback | 0.90 | 18 | 1回 | impact 0.00/0, recovered 0.90/18 |  |
| blown_away | 2.00 | 40 | 最終姿勢を保持 | impact 0.00/0, first_land 0.90/18, rest 1.25/25 | falls on its back with the body centred on the origin; the server applies the knockback distance |
| recover | 1.80 | 36 | 1回 | standing 1.62/32 | starts from the blown_away end pose and stands up at the origin |
| stumble | 1.10 | 22 | 1回 |  |  |
| stun | 2.00 | 40 | ループ |  |  |
| defeat | 2.40 | 48 | 最終姿勢を保持 | sits 1.00/20, gives_up 2.40/48 |  |
| expr_normal | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_smirk | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_found_loot | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_angry | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_surprised | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_laugh | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_mouth_open | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_mochi_panic | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_hot | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_crying | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_faint | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| found_food | 1.80 | 36 | 1回 | notice 0.30/6 |  |
| drop_food | 1.60 | 32 | 最終姿勢を保持 | daikon_leaves 0.20/4, fish_leaves 0.30/6, bale_leaves 0.45/9, food_lands 1.05/21 | panic drop; hide food_* afterwards (state_unloaded) and spawn item drops in game |
| state_unloaded | 0.10 | 2 | ループ |  | overlay: food was dropped |

## winter_bandit_sled (ソリ引き野盗) — 54本

| 名前 | 秒 | tick | 再生 | マーカー(秒/tick) | 備考 |
|---|---|---|---|---|---|
| idle | 2.00 | 40 | ループ |  |  |
| idle_look_around | 4.00 | 80 | ループ |  |  |
| idle_shiver | 2.00 | 40 | ループ |  |  |
| walk | 1.00 | 20 | ループ | footfall_right 0.00/0, footfall_left 0.50/10 | ground speed 0.80 blocks/s |
| run | 0.65 | 13 | ループ | footfall_right 0.00/0, footfall_left 0.33/7 | ground speed 2.25 blocks/s |
| sneak | 1.40 | 28 | ループ |  | ground speed 0.45 blocks/s |
| search | 3.20 | 64 | ループ |  |  |
| steal | 1.60 | 32 | 最終姿勢を保持 | grab 0.65/13, loot_in_arms 1.35/27 |  |
| pickup | 1.10 | 22 | 最終姿勢を保持 | grab 0.50/10, loot_in_arms 0.90/18 |  |
| carry_idle | 2.00 | 40 | ループ |  |  |
| carry_walk | 1.10 | 22 | ループ |  | ground speed 0.66 blocks/s |
| carry_run | 0.75 | 15 | ループ |  | ground speed 1.83 blocks/s |
| escape | 1.20 | 24 | ループ |  | ground speed 2.60 blocks/s; looks back while laughing |
| drop_loot | 1.00 | 20 | 最終姿勢を保持 | release 0.20/4, loot_lands 0.60/12 |  |
| attack | 1.10 | 22 | 1回 | hit 0.55/11 |  |
| attack_heavy | 1.90 | 38 | 1回 | takeoff 0.55/11, hit 1.05/21 |  |
| laugh | 1.60 | 32 | ループ |  |  |
| shout | 1.30 | 26 | 1回 | voice 0.45/9 |  |
| mouth_open_start | 0.60 | 12 | 最終姿勢を保持 | tell 0.20/4, mouth_opening 0.25/5, mouth_max_open 0.45/9 |  |
| mouth_open_loop | 1.00 | 20 | ループ | target_active 0.00/0 |  |
| mouth_open_end | 0.40 | 8 | 1回 | mouth_closed 0.20/4 |  |
| mochi_mouth_hit | 1.00 | 20 | 最終姿勢を保持 | mochi_lands 0.00/0, eyes_wide 0.10/2, hands_at_mouth 0.65/13 |  |
| mochi_choke_loop | 2.00 | 40 | ループ | tug_a 0.25/5, tug_b 1.25/25 |  |
| mochi_spit | 1.00 | 20 | 最終姿勢を保持 | inhale 0.35/7, spit 0.50/10, mochi_gone 0.80/16 |  |
| mochi_recover | 1.50 | 30 | 1回 | can_act 1.40/28 |  |
| mochi_stuck | 2.40 | 48 | ループ |  | feet stay glued; stop any world movement while this plays |
| zunda_stuck | 2.40 | 48 | ループ |  | green mochi: splats on body and feet, footing slips |
| mochi_hot | 1.20 | 24 | ループ | hop_right 0.00/0, hop_left 0.60/12 |  |
| hurt | 0.40 | 8 | 1回 |  |  |
| knockback | 0.90 | 18 | 1回 | impact 0.00/0, recovered 0.90/18 |  |
| blown_away | 2.00 | 40 | 最終姿勢を保持 | impact 0.00/0, first_land 0.90/18, rest 1.25/25 | falls on its back with the body centred on the origin; the server applies the knockback distance |
| recover | 1.80 | 36 | 1回 | standing 1.62/32 | starts from the blown_away end pose and stands up at the origin |
| stumble | 1.10 | 22 | 1回 |  |  |
| stun | 2.00 | 40 | ループ |  |  |
| defeat | 2.40 | 48 | 最終姿勢を保持 | sits 1.00/20, gives_up 2.40/48 |  |
| expr_normal | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_smirk | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_found_loot | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_angry | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_surprised | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_laugh | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_mouth_open | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_mochi_panic | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_hot | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_crying | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_faint | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| pull_idle | 3.00 | 60 | ループ |  |  |
| pull_start | 1.10 | 22 | 最終姿勢を保持 | sled_moves 0.75/15 |  |
| pull_walk | 1.30 | 26 | ループ | footfall_right 0.00/0, footfall_left 0.65/13 | ground speed 0.55 blocks/s |
| pull_run | 0.80 | 16 | ループ | footfall_right 0.00/0, footfall_left 0.40/8 | ground speed 1.56 blocks/s |
| pull_stop | 1.20 | 24 | 最終姿勢を保持 | sled_bumps 0.45/9 |  |
| pull_struggle | 1.00 | 20 | ループ |  |  |
| release_rope | 0.90 | 18 | 最終姿勢を保持 | rope_gone 0.35/7 |  |
| fall_down | 1.20 | 24 | 最終姿勢を保持 | impact 0.62/12, rope_gone 0.25/5 | yanked over backwards, the sled takes the rope; ends in the start pose of recover |

## bandit_sled (略奪用ソリ) — 12本

| 名前 | 秒 | tick | 再生 | マーカー(秒/tick) | 備考 |
|---|---|---|---|---|---|
| idle | 2.00 | 40 | ループ |  |  |
| move | 1.20 | 24 | ループ |  |  |
| move_fast | 0.80 | 16 | ループ |  |  |
| shake | 0.80 | 16 | 1回 |  |  |
| brake | 1.00 | 20 | 最終姿勢を保持 | stop 0.18/4 |  |
| hit | 0.60 | 12 | 1回 | impact 0.00/0 |  |
| overturn | 1.60 | 32 | 最終姿勢を保持 | tip 0.45/9, cargo_leaves 0.45/9, rest 1.30/26 | rolls to the sled's left (-X) |
| unload | 1.40 | 28 | 最終姿勢を保持 | start 0.10/2, all_off 1.30/26 | cargo thrown to both sides; afterwards hide cargo_* and spawn item drops in game |
| blown_away | 1.60 | 32 | 最終姿勢を保持 | launch 0.00/0, land 1.30/26 | kagami mochi cannon hit; lands upside down |
| state_empty | 0.10 | 2 | ループ |  | overlay |
| state_some | 0.10 | 2 | ループ |  | overlay |
| state_full | 0.10 | 2 | ループ |  | overlay |

## yukioni (雪鬼) — 75本

| 名前 | 秒 | tick | 再生 | マーカー(秒/tick) | 備考 |
|---|---|---|---|---|---|
| idle | 3.20 | 64 | ループ |  |  |
| idle_breathe | 4.00 | 80 | ループ |  |  |
| idle_look | 5.00 | 100 | ループ |  |  |
| walk | 2.00 | 40 | ループ | step_right 0.00/0, step_left 1.00/20 | ground speed 0.85 blocks/s |
| run | 1.20 | 24 | ループ | step_right 0.00/0, step_left 0.60/12 | ground speed 2.92 blocks/s |
| turn_left | 1.60 | 32 | ループ |  | stepping in place while the entity yaws left |
| turn_right | 1.60 | 32 | ループ |  | stepping in place while the entity yaws right |
| spawn_start | 2.00 | 40 | 最終姿勢を保持 | rumble 0.20/4 | buried under a rising snow mound |
| spawn_emerge | 2.60 | 52 | 最終姿勢を保持 | hands_break_snow 0.60/12, up 2.00/40 |  |
| spawn_roar | 2.60 | 52 | 最終姿勢を保持 | roar 0.85/17, roar_end 2.10/42 |  |
| spawn_end | 1.00 | 20 | 1回 |  |  |
| attack_left | 1.90 | 38 | 1回 | telegraph 0.00/0, hit 0.95/19 |  |
| attack_right | 1.90 | 38 | 1回 | telegraph 0.00/0, hit 0.95/19 |  |
| attack_combo | 3.40 | 68 | 1回 | hit_1 0.75/15, hit_2 1.45/29, hit_3 2.65/53 |  |
| attack_slam | 2.40 | 48 | 1回 | telegraph 0.00/0, hit 1.15/23 |  |
| attack_double_slam | 2.80 | 56 | 1回 | telegraph 0.00/0, hit 1.50/30, hit_2 1.85/37 |  |
| attack_sweep | 2.20 | 44 | 1回 | telegraph 0.00/0, hit 0.90/18, hit_end 1.20/24 |  |
| stomp | 1.90 | 38 | 1回 | telegraph 0.00/0, hit 0.90/18 |  |
| snow_collect_start | 1.00 | 20 | 最終姿勢を保持 |  |  |
| snow_collect_loop | 1.40 | 28 | ループ |  | repeat while the ogre gathers |
| snow_collect_end | 0.60 | 12 | 最終姿勢を保持 | ball_appears 0.25/5 |  |
| snowball_form | 1.50 | 30 | 最終姿勢を保持 | full_size 1.30/26 |  |
| snowball_lift | 1.50 | 30 | 最終姿勢を保持 | overhead 1.30/26 |  |
| snowball_aim | 1.60 | 32 | ループ |  | hold while turning toward the target |
| snowball_throw | 0.90 | 18 | 最終姿勢を保持 | release 0.55/11 | spawn the projectile at root offset (0.0, 98.0, -54.0) (units) on 'release', then hide the model ball |
| snowball_recover | 1.10 | 22 | 1回 |  |  |
| roar_start | 0.90 | 18 | 最終姿勢を保持 | roar 0.75/15 |  |
| roar_loop | 1.20 | 24 | ループ |  |  |
| roar_end | 0.80 | 16 | 1回 |  |  |
| blizzard_charge | 2.00 | 40 | 最終姿勢を保持 | inhale_start 0.30/6 |  |
| blizzard_release | 2.60 | 52 | 1回 | breath_start 0.25/5, breath_end 2.10/42 | cone from mouth_center toward mouth_forward; sweeps left-right about 22 degrees |
| rage_start | 1.40 | 28 | 最終姿勢を保持 | rage 1.05/21 |  |
| rage_loop | 1.60 | 32 | ループ |  |  |
| rage_end | 0.90 | 18 | 1回 |  |  |
| mouth_open_start | 0.90 | 18 | 最終姿勢を保持 | tell 0.00/0, open_max 0.70/14 | mouth_target is hittable from open_max |
| mouth_open_loop | 1.60 | 32 | ループ |  | weak point window |
| mouth_open_end | 0.60 | 12 | 1回 | closed 0.45/9 |  |
| mochi_mouth_hit | 0.60 | 12 | 最終姿勢を保持 | impact 0.00/0 | play when a mochi shot enters the mouth; chain mochi_cheeks_expand |
| mochi_cheeks_expand | 0.80 | 16 | 最終姿勢を保持 |  |  |
| mochi_choke_start | 0.60 | 12 | 最終姿勢を保持 |  |  |
| mochi_choke_loop | 2.00 | 40 | ループ |  | incapacitated; big comedic window |
| mochi_spit | 1.00 | 20 | 最終姿勢を保持 | spit 0.36/7 |  |
| mochi_stagger | 1.60 | 32 | 最終姿勢を保持 |  |  |
| mochi_recover | 1.40 | 28 | 1回 | vulnerable_end 0.00/0 |  |
| hurt | 0.60 | 12 | 1回 |  |  |
| hurt_heavy | 1.20 | 24 | 1回 |  |  |
| guard | 0.50 | 10 | 最終姿勢を保持 | guarding 0.30/6 | arms cover the mouth: mouth cannot be hit |
| guard_break | 1.20 | 24 | 1回 | open 0.45/9 | arms flung wide; mouth briefly exposed |
| stagger | 1.60 | 32 | 1回 |  |  |
| knockback | 1.30 | 26 | 1回 |  |  |
| stun_start | 0.90 | 18 | 最終姿勢を保持 |  |  |
| stun_loop | 2.40 | 48 | ループ |  |  |
| stun_end | 1.00 | 20 | 1回 |  |  |
| mochi_stuck | 3.00 | 60 | ループ |  | stop world movement while this plays |
| zunda_stuck | 3.00 | 60 | 1回 | splat 0.00/0, clear 2.55/51 |  |
| mochi_hot | 2.00 | 40 | ループ |  |  |
| blown_away | 4.40 | 88 | 1回 | impact 0.00/0, lands 1.00/20, up 4.00/80 | kagami-mochi cannon; the plugin moves the entity, the clip only tumbles in place |
| defeat_start | 1.80 | 36 | 最終姿勢を保持 |  |  |
| defeat_kneel | 1.80 | 36 | 最終姿勢を保持 | knees_hit 1.00/20 |  |
| defeat_collapse | 2.20 | 44 | 最終姿勢を保持 | lands 1.40/28 |  |
| defeat_end | 3.00 | 60 | 最終姿勢を保持 | peaceful 1.20/24 | final frame: sleeping peacefully; hand over to the spring (risshun) effects here |
| expr_normal | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_intimidate | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_angry | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_mocking | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_laugh | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_roar | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_strain | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_mouth_open | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_mochi_hit | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_panic | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_cheeks | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_faint | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_tired | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
| expr_defeated | 0.10 | 2 | 最終姿勢を保持 |  | face bones only; layer on top of body animations |
