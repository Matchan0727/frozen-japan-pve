---
name: paper-dialog-ui
description: >
  Use when creating, editing, or debugging Paper 1.21.7+ Dialog API screens
  (lobby settings, base dashboard, cold-resistance diagnosis, recipe book, frozen SOS menu).
  Do NOT use for BossBar/ActionBar/Sidebar HUDs (use resourcepack-font) or 3D in-world displays (use display-entity).
---

# Paper Dialog API UI 実装スキル（デザインファースト）

## 実装前チェック（必須）
1. `docs/dialog-api-ref.md` を必ず読み、実機でコンパイル確認済みのクラス・メソッド名だけを使うこと（推測で存在しないビルダーメソッドを書かない）。
2. 冬囲い工房は `docs/ui-mockups/v2_hub_craft.jpg` のみを参照。クリーム白・アイスブルー・朱オレンジのポップな冬を HTML/CSS・インライン SVG で制作し、Playwright で描画。`scripts/ui_pipeline/` で切り出し・フォント・`UiScreensGenerated.kt` を生成し、プレビューと判定枠を確認する。
3. 使用するアイコン・バナー・仕切り線は `UiGlyphs`（自動生成定数）経由で参照し、生の Unicode 文字列（`\uE001` 等）を直書きしない。

## 画面設計ルール
- 工房は `ui/engine/` の CanvasDialogBuilder と透明クリック領域を使用。以下の標準部品は通常の Dialog 向け。
- **入力とボタンの使い分け:**
  - プリセット切替や即時アクション → `ActionButton`
  - カスタム時間・倍率調整 → `DialogInput`（スライダー/数値入力）
  - アイテムプレビュー（料理・防寒着・お餅ランチャー） → `DialogBody.item` を活用する。
- **ステートレス描画:** Dialog 構築クラスは `ui/dialog/` に置き、現在値は `SessionService` / `BaseDefenseService` / `TemperatureService` / `SkillService` から都度取得して生成する。UIクラス内にゲームロジックを持たせない。

## 実装対象（MVP 5画面）
1. `LobbyDialog`（時間プリセット：サクッと/標準/じっくり/カスタム、参加人数、開始ボタン）
2. `CustomConfigDialog`（各節の準備/制限時間・倍率スライダー）
3. `BaseDashboardDialog`（大囲炉裏HP、気温、修復資材量、就寝状況、準備完了）
4. `ColdDiagnosisDialog`（外気温 vs 防寒内訳ゲージ、不足温度の警告バッジ、推奨料理/装備）
5. `FrozenSosDialog`（氷漬け中のSOS文言切替、最寄り味方距離、町内会レスキュー要請）

## 完了条件
- すべてのボタンコールバックでスレッド安全性・セッション状態（試合中か/氷漬けか）を再検証していること。
- `./gradlew compileKotlin`（または `./gradlew build`）がエラー0で通ること。
