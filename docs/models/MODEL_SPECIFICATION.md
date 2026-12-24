# モデル仕様

`tools/gen_docs.py` が生成。機械可読版は `exports/model_spec.json`。

- 原点: 足元中央、地面は y=0。正面は -Z、キャラクターの右手側は +X。
- 16ユニット = 1ブロック。

| ID | 名称 | 幅×高さ×奥行(ブロック) | ボーン | キューブ | アニメ | キー | テクスチャ | ファイルKB |
|---|---|---|---|---|---|---|---|---|
| winter_bear | 冬熊 | 1.53×2.20×3.09 | 62 | 274 | 23 | 10934 | 512×256 | 2187 |
| winter_bandit | 野盗 | 1.31×2.25×1.68 | 70 | 213 | 46 | 13701 | 256×256 | 2623 |
| winter_bandit_firewood | 薪泥棒 | 1.30×2.49×1.80 | 69 | 232 | 49 | 13763 | 512×256 | 2658 |
| winter_bandit_food | 食料泥棒 | 1.16×2.38×1.95 | 69 | 225 | 49 | 14052 | 512×256 | 2706 |
| winter_bandit_sled | ソリ引き野盗 | 1.28×2.29×0.71 | 67 | 197 | 54 | 14374 | 256×256 | 2745 |
| bandit_sled | 略奪用ソリ | 1.25×1.33×2.61 | 14 | 109 | 12 | 1951 | 256×256 | 430 |
| yukioni | 雪鬼 | 5.35×6.76×4.00 | 79 | 301 | 75 | 21724 | 512×512 | 4338 |

寸法は静止姿勢(ポーズなし)の外形。サーバー負荷・FPSは測定していない。

## 口(餅の当たり位置)

| ID | 測定クリップ | 口の中心(ブロック x,y,z) | 顎の開き(度) | 幅×開き(ユニット) | 推奨判定半径(ブロック) |
|---|---|---|---|---|---|
| winter_bear | roar | -0.04, 1.93, -0.65 | 42.0 | 6.5×6.5 | 0.2 |
| winter_bandit | mouth_open_loop | 0.0, 1.51, -0.56 | 40.0 | 6.9×4.0 | 0.22 |
| winter_bandit_firewood | mouth_open_loop | 0.0, 1.27, -0.78 | 40.0 | 6.9×4.0 | 0.22 |
| winter_bandit_food | mouth_open_loop | 0.0, 1.5, -0.58 | 40.0 | 6.9×4.0 | 0.22 |
| winter_bandit_sled | mouth_open_loop | 0.0, 1.47, -0.6 | 40.0 | 6.9×4.0 | 0.22 |
| yukioni | mouth_open_loop | -0.06, 2.9, -2.64 | 40.0 | 23.0×9.1 | 0.72 |

中心はモデル原点からの相対位置(エンティティの向きで回転させる)。`mouth_center` ボーンに追従させるのが正確。

## ロケーター

| モデル | ロケーター | 親ボーン | 位置(ユニット) |
|---|---|---|---|
| winter_bear | mouth_target | head | [0.0, 19.5, -24.5] |
| winter_bear | mouth_attach | head | [0.0, 20.0, -22.0] |
| winter_bandit | mouth_attach | head | [0.0, 25.11, -3.97] |
| winter_bandit | projectile_origin | head | [0.0, 24.88, -6.27] |
| winter_bandit | mouth_target | mouth_center | [0.0, 24.19, -5.35] |
| winter_bandit_firewood | mouth_attach | head | [0.0, 25.11, -3.97] |
| winter_bandit_firewood | projectile_origin | head | [0.0, 24.88, -6.27] |
| winter_bandit_firewood | mouth_target | mouth_center | [0.0, 24.19, -5.35] |
| winter_bandit_food | mouth_attach | head | [0.0, 25.11, -3.97] |
| winter_bandit_food | projectile_origin | head | [0.0, 24.88, -6.27] |
| winter_bandit_food | mouth_target | mouth_center | [0.0, 24.19, -5.35] |
| winter_bandit_sled | mouth_attach | head | [0.0, 25.11, -3.97] |
| winter_bandit_sled | projectile_origin | head | [0.0, 24.88, -6.27] |
| winter_bandit_sled | mouth_target | mouth_center | [0.0, 24.19, -5.35] |
| winter_bandit_sled | rope_end | rope_tail_end | [0.0, 13.5, 14.7] |
| bandit_sled | cargo_center | sled | [0.0, 12.0, 0.0] |
| bandit_sled | rope_attach | tow_rope | [0.0, 8.25, -23.8] |
| yukioni | mouth_target | head | [0.0, 64.0, -31.0] |
| yukioni | mouth_attach | head | [0.0, 65.0, -25.0] |
| yukioni | projectile_origin | snowball | [0.0, 44.0, 1.0] |
