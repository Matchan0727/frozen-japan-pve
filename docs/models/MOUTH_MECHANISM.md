# 口ギミック仕様

数値は `tools/gen_docs.py` がモデル定義から生成。説明文は下記スクリプト内。

## 状態の流れ

```
通常 → 予兆(mouth_open_start の tell) → 開き始め → 最大(open_max / mouth_max_open)
     → 保持(mouth_open_loop = 弱点時間) → 閉じる(mouth_open_end)
保持中に餅が命中: mochi_mouth_hit → (雪鬼のみ mochi_cheeks_expand → mochi_choke_start)
     → mochi_choke_loop(行動不能) → mochi_spit → (雪鬼のみ mochi_stagger) → mochi_recover → 通常
```

- 当たり判定はプラグイン側で作る。中心は `mouth_center` ボーン(またはロケーター `mouth_target`)、向きは `mouth_forward`。
- 雪鬼の `guard` は拳で口を覆う動き。この間は命中させない。`guard_break` は一時的に口が開く。
- 口を閉じている間、口内の餅は頭の中に隠れる(アニメーションで出る)。

## winter_bear (冬熊)

- 口の中心(ブロック, 原点基準): [-0.04, 1.93, -0.65](`roar` で測定)
- 顎の支点(ユニット): [0.0, 20.75, -15.5] / 最大開度 42.0°
- 口の幅 6.5 ユニット、開口の高さ 約6.5 ユニット
- 推奨判定半径: 0.2 ブロック(遊びやすさに応じて拡大してよい)
- 口まわりのボーン: head, jaw, mouth_inner, mouth_back, upper_teeth, lower_teeth, tongue, cheek_left, cheek_right, eye_left, eye_right, eyebrow_left, eyebrow_right, mochi_in_mouth, mochi_stretch, mouth_center, mouth_forward

| クリップ | 秒 | tick | 再生 | イベント(秒/tick) |
|---|---|---|---|---|
| mochi_mouth_hit | 3.30 | 66 | 1回 | lands 0.00/0, spit 2.60/52 |
| roar | 2.20 | 44 | 最終姿勢を保持 | roar_start 0.70/14, roar_end 1.75/35 |
| mochi_nose | 3.20 | 64 | 1回 | lands 0.00/0, flung_off 2.50/50 |

## winter_bandit (野盗)

- 口の中心(ブロック, 原点基準): [0.0, 1.51, -0.56](`mouth_open_loop` で測定)
- 顎の支点(ユニット): [0.0, 26.26, 0.17] / 最大開度 40.0°
- 口の幅 6.9 ユニット、開口の高さ 約4.0 ユニット
- 推奨判定半径: 0.22 ブロック(遊びやすさに応じて拡大してよい)
- 口まわりのボーン: head, jaw, mouth_inner, mouth_back, upper_teeth, lower_teeth, tongue, cheek_left, cheek_right, eye_left, eye_right, eyebrow_left, eyebrow_right, mochi_in_mouth, mochi_stretch, mochi_tip, mouth_center, mouth_forward

| クリップ | 秒 | tick | 再生 | イベント(秒/tick) |
|---|---|---|---|---|
| mouth_open_start | 0.60 | 12 | 最終姿勢を保持 | tell 0.20/4, mouth_opening 0.25/5, mouth_max_open 0.45/9 |
| mouth_open_loop | 1.00 | 20 | ループ | target_active 0.00/0 |
| mouth_open_end | 0.40 | 8 | 1回 | mouth_closed 0.20/4 |
| mochi_mouth_hit | 1.00 | 20 | 最終姿勢を保持 | mochi_lands 0.00/0, eyes_wide 0.10/2, hands_at_mouth 0.65/13 |
| mochi_choke_loop | 2.00 | 40 | ループ | tug_a 0.25/5, tug_b 1.25/25 |
| mochi_spit | 1.00 | 20 | 最終姿勢を保持 | inhale 0.35/7, spit 0.50/10, mochi_gone 0.80/16 |
| mochi_recover | 1.50 | 30 | 1回 | can_act 1.40/28 |

## winter_bandit_firewood (薪泥棒)

- 口の中心(ブロック, 原点基準): [0.0, 1.27, -0.78](`mouth_open_loop` で測定)
- 顎の支点(ユニット): [0.0, 26.26, 0.17] / 最大開度 40.0°
- 口の幅 6.9 ユニット、開口の高さ 約4.0 ユニット
- 推奨判定半径: 0.22 ブロック(遊びやすさに応じて拡大してよい)
- 口まわりのボーン: head, jaw, mouth_inner, mouth_back, upper_teeth, lower_teeth, tongue, cheek_left, cheek_right, eye_left, eye_right, eyebrow_left, eyebrow_right, mochi_in_mouth, mochi_stretch, mochi_tip, mouth_center, mouth_forward

| クリップ | 秒 | tick | 再生 | イベント(秒/tick) |
|---|---|---|---|---|
| mouth_open_start | 0.60 | 12 | 最終姿勢を保持 | tell 0.20/4, mouth_opening 0.25/5, mouth_max_open 0.45/9 |
| mouth_open_loop | 1.00 | 20 | ループ | target_active 0.00/0 |
| mouth_open_end | 0.40 | 8 | 1回 | mouth_closed 0.20/4 |
| mochi_mouth_hit | 1.00 | 20 | 最終姿勢を保持 | mochi_lands 0.00/0, eyes_wide 0.10/2, hands_at_mouth 0.65/13 |
| mochi_choke_loop | 2.00 | 40 | ループ | tug_a 0.25/5, tug_b 1.25/25 |
| mochi_spit | 1.00 | 20 | 最終姿勢を保持 | inhale 0.35/7, spit 0.50/10, mochi_gone 0.80/16 |
| mochi_recover | 1.50 | 30 | 1回 | can_act 1.40/28 |

## winter_bandit_food (食料泥棒)

- 口の中心(ブロック, 原点基準): [0.0, 1.5, -0.58](`mouth_open_loop` で測定)
- 顎の支点(ユニット): [0.0, 26.26, 0.17] / 最大開度 40.0°
- 口の幅 6.9 ユニット、開口の高さ 約4.0 ユニット
- 推奨判定半径: 0.22 ブロック(遊びやすさに応じて拡大してよい)
- 口まわりのボーン: head, jaw, mouth_inner, mouth_back, upper_teeth, lower_teeth, tongue, cheek_left, cheek_right, eye_left, eye_right, eyebrow_left, eyebrow_right, mochi_in_mouth, mochi_stretch, mochi_tip, mouth_center, mouth_forward

| クリップ | 秒 | tick | 再生 | イベント(秒/tick) |
|---|---|---|---|---|
| mouth_open_start | 0.60 | 12 | 最終姿勢を保持 | tell 0.20/4, mouth_opening 0.25/5, mouth_max_open 0.45/9 |
| mouth_open_loop | 1.00 | 20 | ループ | target_active 0.00/0 |
| mouth_open_end | 0.40 | 8 | 1回 | mouth_closed 0.20/4 |
| mochi_mouth_hit | 1.00 | 20 | 最終姿勢を保持 | mochi_lands 0.00/0, eyes_wide 0.10/2, hands_at_mouth 0.65/13 |
| mochi_choke_loop | 2.00 | 40 | ループ | tug_a 0.25/5, tug_b 1.25/25 |
| mochi_spit | 1.00 | 20 | 最終姿勢を保持 | inhale 0.35/7, spit 0.50/10, mochi_gone 0.80/16 |
| mochi_recover | 1.50 | 30 | 1回 | can_act 1.40/28 |

## winter_bandit_sled (ソリ引き野盗)

- 口の中心(ブロック, 原点基準): [0.0, 1.47, -0.6](`mouth_open_loop` で測定)
- 顎の支点(ユニット): [0.0, 26.26, 0.17] / 最大開度 40.0°
- 口の幅 6.9 ユニット、開口の高さ 約4.0 ユニット
- 推奨判定半径: 0.22 ブロック(遊びやすさに応じて拡大してよい)
- 口まわりのボーン: head, jaw, mouth_inner, mouth_back, upper_teeth, lower_teeth, tongue, cheek_left, cheek_right, eye_left, eye_right, eyebrow_left, eyebrow_right, mochi_in_mouth, mochi_stretch, mochi_tip, mouth_center, mouth_forward

| クリップ | 秒 | tick | 再生 | イベント(秒/tick) |
|---|---|---|---|---|
| mouth_open_start | 0.60 | 12 | 最終姿勢を保持 | tell 0.20/4, mouth_opening 0.25/5, mouth_max_open 0.45/9 |
| mouth_open_loop | 1.00 | 20 | ループ | target_active 0.00/0 |
| mouth_open_end | 0.40 | 8 | 1回 | mouth_closed 0.20/4 |
| mochi_mouth_hit | 1.00 | 20 | 最終姿勢を保持 | mochi_lands 0.00/0, eyes_wide 0.10/2, hands_at_mouth 0.65/13 |
| mochi_choke_loop | 2.00 | 40 | ループ | tug_a 0.25/5, tug_b 1.25/25 |
| mochi_spit | 1.00 | 20 | 最終姿勢を保持 | inhale 0.35/7, spit 0.50/10, mochi_gone 0.80/16 |
| mochi_recover | 1.50 | 30 | 1回 | can_act 1.40/28 |

## yukioni (雪鬼)

- 口の中心(ブロック, 原点基準): [-0.06, 2.9, -2.64](`mouth_open_loop` で測定)
- 顎の支点(ユニット): [0.0, 67.0, -18.0] / 最大開度 40.0°
- 口の幅 23.0 ユニット、開口の高さ 約9.1 ユニット
- 推奨判定半径: 0.72 ブロック(遊びやすさに応じて拡大してよい)
- 口まわりのボーン: head, jaw, mouth_inner, mouth_back, upper_teeth, lower_teeth, tongue, cheek_left, cheek_right, puff_left, puff_right, eye_left, eye_right, eyebrow_left, eyebrow_right, mochi_in_mouth, mochi_stretch, mochi_tip, mouth_center, mouth_forward

| クリップ | 秒 | tick | 再生 | イベント(秒/tick) |
|---|---|---|---|---|
| mouth_open_start | 0.90 | 18 | 最終姿勢を保持 | tell 0.00/0, open_max 0.70/14 |
| mouth_open_loop | 1.60 | 32 | ループ |  |
| mouth_open_end | 0.60 | 12 | 1回 | closed 0.45/9 |
| mochi_mouth_hit | 0.60 | 12 | 最終姿勢を保持 | impact 0.00/0 |
| mochi_cheeks_expand | 0.80 | 16 | 最終姿勢を保持 |  |
| mochi_choke_start | 0.60 | 12 | 最終姿勢を保持 |  |
| mochi_choke_loop | 2.00 | 40 | ループ |  |
| mochi_spit | 1.00 | 20 | 最終姿勢を保持 | spit 0.36/7 |
| mochi_stagger | 1.60 | 32 | 最終姿勢を保持 |  |
| mochi_recover | 1.40 | 28 | 1回 | vulnerable_end 0.00/0 |
