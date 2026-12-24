# Paper Dialog API 動作確認済みリファレンス（Day 1 凍結）

- **対象 Paper API バージョン:** `26.3.build.277-stable`（`io.papermc.paper:paper-api:26.3.build.+` で解決）
- **対象 Adventure API バージョン:** `5.2.0`
- **Kotlin / Java:** Kotlin `2.5.0` / Java `25` / Gradle `9.1.0`
- **最終コンパイル確認日:** `2026-12-22`
- **実機確認用コマンド:** `/winter dialogtest <basic|input|item>`（[DialogTestScreens.kt](file:///c:/Users/Matchan/frozen-japan-pve/src/main/kotlin/jp/contest/winter/ui/dialog/DialogTestScreens.kt)）

> AI への指示：Dialog API を実装する際は、必ずこのファイルに記載された import とビルダー構文のみを使用すること。未記載のメソッドを推測して書かないこと。

## 統合メニューの本文幅

Paper 26.3.build.278-stable の DialogBody を javap で確認。幅指定は
`DialogBody.plainMessage(Component, int)`。26.3 の FocusableTextWidget は左右各 4px の余白を引く。

## 1. 確認済み Import 一覧
`DialogTestScreens.kt` で `.\gradlew.bat build` がエラー 0 で通過した実在 import のみ記載。

```kotlin
import io.papermc.paper.datacomponent.DataComponentTypes
import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.body.DialogBody
import io.papermc.paper.registry.data.dialog.input.DialogInput
import io.papermc.paper.registry.data.dialog.type.DialogType
import net.kyori.adventure.text.event.ClickCallback
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Material
import org.bukkit.inventory.ItemStack
import java.time.Duration
```

## 2. 最小動作サンプル①：複数ボタン＋MiniMessage本文（`MultiAction`）
```kotlin
val mm = MiniMessage.miniMessage()

val options = ClickCallback.Options.builder()
    .uses(1)
    .lifetime(Duration.ofMinutes(5))
    .build()

val buttonA = ActionButton.builder(mm.deserialize("<gold>標準モード</gold>"))
    .tooltip(mm.deserialize("<gray>クリックしてチャットへ通知</gray>"))
    .width(140)
    .action(
        DialogAction.customClick(
            { _, audience ->
                audience.sendMessage(mm.deserialize("<green>[DialogTest]</green> 「標準モード」が選択されました。"))
            },
            options
        )
    )
    .build()

val buttonB = ActionButton.builder(mm.deserialize("<aqua>サクッとモード</aqua>"))
    .tooltip(mm.deserialize("<gray>クリックしてチャットへ通知</gray>"))
    .width(140)
    .action(
        DialogAction.customClick(
            { _, audience ->
                audience.sendMessage(mm.deserialize("<aqua>[DialogTest]</aqua> 「サクッとモード」が選択されました。"))
            },
            options
        )
    )
    .build()

val closeButton = ActionButton.builder(mm.deserialize("<gray>閉じる</gray>"))
    .width(100)
    .build()

val dialog = Dialog.create { builder ->
    builder.empty()
        .base(
            DialogBase.builder(mm.deserialize("<bold><yellow>Dialog 検証: basic</yellow></bold>"))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.CLOSE)
                .body(
                    listOf(
                        DialogBody.plainMessage(
                            mm.deserialize(
                                "<white>MiniMessage 本文の表示テストです。</white>\n" +
                                    "<gray>下の2つのボタンをクリックしてチャット反応を確認してください。</gray>"
                            )
                        )
                    )
                )
                .build()
        )
        .type(
            DialogType.multiAction(listOf(buttonA, buttonB))
                .exitAction(closeButton)
                .columns(2)
                .build()
        )
}

player.showDialog(dialog)
```

## 3. 最小動作サンプル②：スライダー入力＋確定コールバック（`NumberRangeDialogInput`）
```kotlin
val mm = MiniMessage.miniMessage()

val options = ClickCallback.Options.builder()
    .uses(1)
    .lifetime(Duration.ofMinutes(5))
    .build()

val timeSlider = DialogInput.numberRange(
    "prep_minutes",
    mm.deserialize("<yellow>準備時間（分）</yellow>"),
    1.0f,
    10.0f
)
    .width(200)
    .initial(3.0f)
    .step(1.0f)
    .build()

val confirmButton = ActionButton.builder(mm.deserialize("<green>確定</green>"))
    .tooltip(mm.deserialize("<gray>現在の入力値をチャットへ表示</gray>"))
    .width(140)
    .action(
        DialogAction.customClick(
            { view, audience ->
                val value = view.getFloat("prep_minutes")
                audience.sendMessage(
                    mm.deserialize("<green>[DialogTest]</green> 入力された準備時間: <yellow>${value ?: "取得失敗"}</yellow> 分")
                )
            },
            options
        )
    )
    .build()

val cancelButton = ActionButton.builder(mm.deserialize("<gray>キャンセル</gray>"))
    .width(120)
    .build()

val dialog = Dialog.create { builder ->
    builder.empty()
        .base(
            DialogBase.builder(mm.deserialize("<bold><aqua>Dialog 検証: input</aqua></bold>"))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.CLOSE)
                .body(
                    listOf(
                        DialogBody.plainMessage(
                            mm.deserialize("<white>スライダーを動かして「確定」を押してください。</white>")
                        )
                    )
                )
                .inputs(listOf(timeSlider))
                .build()
        )
        .type(DialogType.confirmation(confirmButton, cancelButton))
}

player.showDialog(dialog)
```

## 4. 最小動作サンプル③：アイテムプレビュー（`DialogBody.item`）
```kotlin
val mm = MiniMessage.miniMessage()

val previewItem = ItemStack.of(Material.MUSHROOM_STEW)
previewItem.setData(
    DataComponentTypes.CUSTOM_NAME,
    mm.deserialize("<gold>特製・極寒みそ鍋</gold>")
)

val itemBody = DialogBody.item(previewItem)
    .description(
        DialogBody.plainMessage(
            mm.deserialize(
                "<yellow>特製・極寒みそ鍋</yellow>\n" +
                    "<gray>耐寒 +15℃ / 大囲炉裏の周りで効果上昇</gray>"
            )
        )
    )
    .showDecorations(true)
    .showTooltip(true)
    .width(16)
    .height(16)
    .build()

val closeButton = ActionButton.builder(mm.deserialize("<gray>閉じる</gray>"))
    .width(120)
    .build()

val dialog = Dialog.create { builder ->
    builder.empty()
        .base(
            DialogBase.builder(mm.deserialize("<bold><gold>Dialog 検証: item</gold></bold>"))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.CLOSE)
                .body(listOf(itemBody))
                .build()
        )
        .type(DialogType.notice(closeButton))
}

player.showDialog(dialog)
```

## 5. 既知の制約・注意点（API確認・実機検証メモ）
- **`Dialog.create` のビルダー初期化:** `builder.empty()` を呼んでから `.base(...)` / `.type(...)` を設定する（`RegistryBuilderFactory#empty()`）。
- **表示メソッド:** `player.showDialog(dialog)` は `net.kyori.adventure.audience.Audience#showDialog(DialogLike)` 由来で、`Dialog` は `net.kyori.adventure.dialog.DialogLike` を実装している。
- **コールバックの引数と回数制限:**
  - `DialogAction.customClick(DialogActionCallback, ClickCallback.Options)` のコールバックシグネチャは `(DialogResponseView, Audience) -> Unit`。
  - `ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(5)).build()` のように使用回数と有効期限を必ず指定する。1画面に複数ボタンを置く場合、ボタンごとに `options` を個別または共有で渡す（実機で同一 `options` の消費挙動を確認推奨）。
- **`DialogResponseView` の型:** `getText(String)` / `getBoolean(String)` / `getFloat(String)` / `payload()` が存在する。`NumberRangeDialogInput` の値は `getFloat(key)` で取得する（nullable）。
- **`DialogBase.DialogAfterAction`:** `CLOSE` / `NONE` / `WAIT_FOR_RESPONSE` の3種。ボタン押下後に画面を閉じる場合は `CLOSE` を指定する。
- **アイテムカスタム名:** 旧 `ItemMeta` ではなく `ItemStack.of(Material)` + `setData(DataComponentTypes.CUSTOM_NAME, component)` を使用する。
- **実機確認待ち項目:** カスタムフォントの高さ上限、折り返し幅の目安、`ESC` で閉じた時の挙動、`showTooltip(true)` 時のアイテムツールチップ表示位置。

Adventure API 5.2.0 の Audience を javap で確認。見学時は `player.closeDialog()` で画面を閉じる。
