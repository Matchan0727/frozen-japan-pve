---
name: resourcepack-font
description: >
  Use when building or adjusting the resource pack custom fonts, negative-space offsets,
  UiGlyphs constant generation, screen fade overlays, or HUD components (BossBar, ActionBar, Sidebar, warning toasts).
  Do NOT use for game mechanics, combat AI, or 3D DisplayEntity logic.
---

# カスタムフォント・リソースパック・HUD 構築スキル

## HUD スロット責務（競合禁止）
各表示枠の役割を厳密に守り、表示の上書き衝突を起こさないこと。
- **BossBar #1（常時・最上部）:** 大囲炉裏 HP ゲージ、現在の節、残り時間、現在地気温（バニラバー枠は透明化）。
- **BossBar #2（動的・上段下）:** ポップな警告・イベント通知バナー（例：`大寒波接近！` `柵が破壊された！` `就寝してください！`）。
  - 必ず優先度付きキュー（`CRITICAL > EVENT > INFO`）で管理し、2.5〜4秒表示後に自動消去する。
- **ActionBar（常時・下部）:** 現在の体温ゲージ（0〜100、16〜20段階画像）、耐寒状態、お餅ランチャー残弾/CD。危険時は赤/氷色フレーム点滅。
- **Sidebar（常時・右端）:** 現在の目標、修復資材量、就寝人数（`2/4`）。`NumberFormat.blank()` で赤いスコア数値を完全に消去する。
- **Title（遷移時のみ）:** 就寝・季節切替の黒/白フェードオーバーレイ（影MODでも崩れないカスタムフォント全画面テクスチャを基本とする）。

## フォント管理と自動生成ルール
- 冬囲い工房は `docs/ui-mockups/v2_hub_craft.jpg` のみを参照。クリーム白・アイスブルー・朱オレンジのポップな冬を HTML/CSS・インライン SVG で制作し、Playwright で描画。`scripts/ui_pipeline/` で切り出し・フォント・`UiScreensGenerated.kt` を生成し、プレビューと判定枠を確認する。
- Unicode コードポイント（`\uE000`〜）を手動で直接ソースコードへハードコードしない。
- 素材PNGは `resourcepack/assets/winter/textures/ui/` に配置し、生成スクリプト経由で `font/*.json` と `UiGlyphs.kt` を同時更新する。
- スクリプトを実行する際は、無駄なトークン消費を避けるためまず `--help` で引数仕様を確認してから実行する。

## 座標・ピクセルズレ調整手順
- ユーザーからゲーム内スクリーンショットでズレ（例：「体温バーが左に4pxズレている」）を指摘された場合、ネガティブスペース文字（`space` プロバイダ）の advance 値または `ascent` / `height` を数値計算で補正し、変更ピクセル数と理由を明記して報告する。
- 変更後は必ず全 JSON ファイルの構文エラー（末尾カンマ・不正エスケープ・重複コードポイント）を検証する。
