---
name: display-entity
description: >
  Use when implementing BDEngine models, StationView (hearth, NabeStation, thermometer, repair depot),
  overhead TextDisplay status plates, stretching mochi interpolation, or DisplayEntity cleanup across 4-world transitions.
  Do NOT use for Dialog API menus or 2D screen HUDs.
---

# DisplayEntity ＆ 設置物ステータス表示スキル

## 共通構造（`StationView` パターン）
拠点の設置物（大囲炉裏・調理鍋・修復資材置き場・ゲート温度計・就寝用布団）は、必ず以下の3要素を1セットで管理する。
1. **見た目本体:** BDEngine 出力モデル（`BlockDisplay` / `ItemDisplay` 群）
2. **操作判定:** `InteractionEntity`（右クリック・左クリックイベントの受け口）
3. **頭上ステータス:** `TextDisplay`（カスタムフォントでゲージ・アイコン・ポップ警告を描画）

## TextDisplay 実装規約
- 背景色は完全透過 `Color.fromARGB(0, 0, 0, 0)` にし、パネル背景や帯はカスタムフォント（`UiGlyphs`）側で描画する。
- `billboard = Display.Billboard.VERTICAL` を標準とし、プレイヤーの水平方向のみ追従させる。
- 拠点の文字過密を防ぐため `viewRange` を適切に絞る（大囲炉裏は広め、鍋・資材置き場は近距離のみ）。
- **差分更新（Dirty Flag）必須:** 毎tick無条件に `text(...)` を書き換えず、表示値（HP・具材・進行段階）が変化した時だけ更新する。

## 状態分離と4ワールド切替対応
- 鍋の具材・沸騰度・残り時間などの状態データは `cooking/` や `world/` のメモリ上オブジェクトに保持する。
- すべての DisplayEntity / InteractionEntity に `winter_session_id` PDC タグを付与する。
- `MapStageService.transitionTo(...)` の `onBlackout` コールバック時に、`despawn()` → 新ワールドの同一座標へ `respawn(currentState)` を実行しても状態が1ミリも変わらないことを保証する。

## 伸びるお餅・補間アニメーション規約
- 伸びるお餅などの動的変形は 2tick 周期の共有タスクで更新し、`interpolationDelay = 0`・`interpolationDuration = 2` を設定して滑らかに見せる。
- `Transformation` の回転（`leftRotation` / `rightRotation`）とスケール計算ではゼロベクトル除算や NaN を必ずガードする。