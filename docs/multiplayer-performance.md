# 多人数戦の負荷確認

## 設定

- `enemies.yml` 直下の `direct-loot: true` で撃破者を優先し、対象外なら同一ワールドの32m以内で最寄りの生存参加者に渡す。受取人がいない場合と false の場合は地面に落とす。通常の敵ドロップは40 tickごとに点検し、900 tick以上のものを削除してから古い順に80個まで整理する。ボスの未回収報酬は立春への移行時に別途配る。
- 同ファイルの `spawning-scaling.max-concurrent-hard-cap` は1〜12。旧設定の18は読み込み時に12へ制限する。少人数では従来の基本数と人数加算も適用する。敵設定は `/winter enemy reload` で反映できる。
- `config/presets.yml` 直下の `max-active-players: 10` で超過者を観戦へ回す。0は無制限。`scaling-player-cap: 8` は人数補正だけに適用し、就寝や救助の人数判定は実人数を使う。変更後はサーバーを再起動する。

## 比較条件と期待値

同じマップ、設定、視距離、参加人数で旧版と新版を各3回測る。計測前にチャンク読み込みを済ませる。以下の数値は設計からの試算。

1. 8人で節分の第1波を確認する。既定設定では16〜18体。熊などがいない場合、最初は12体、待機4〜6体となる。撃破後は約2秒ごとに空き枠へ補充し、最後の1体を倒すまで休憩に入らない。18体から12体なら同一モデル・同一視聴者数で敵モデルの更新対象は最大時に約33%減る。
2. 11人で開始し、11人目の観戦、途中参加、再接続、暗転、終了後の復帰を確認する。通常時・全員連射時・ウェーブ補充時に `/winter perf` で記録する。地面アイテムとDisplayはロード済みのセッションタグ付き実体を数える。BetterModelは実体と小道具のトラッカー合計で、仮想の骨の数は含まない。
3. 空きあり・満杯・直接付与OFFで同じ戦利品の総数を比較する。全量入るときは地面に出る数は0。豆と餅を空へ撃ち、射撃停止からそれぞれ30、60 tick経過後の共有2 tick処理で消えることを確認する。1 tickあたり24発、同時192発が全体の上限。
4. 32mの内外にプレイヤーを配置し、着弾、囲炉裏、ずんだ、雪の演出を確認する。10人中4人が範囲内なら送信先は4人。旧版でもサーバー側の距離制限が働くため、実際のパケット削減率は計測する。静止時のActionBarは表示維持の更新を20から50 tickへ延ばし、持続中の定期送信は約60%減る。
5. Sparkで同じ120秒間のMSPT中央値・p95と上位処理を比較し、JFRの割り当て量・GC停止時間と、サーバー送信量またはパケット計測を別々に比較する。終了後は敵・待機・飛翔体が0に戻り、試合を繰り返してもDisplayとトラッカーが増え続けないことを確認する。ロビーや敗北演出で残す設備は除外する。

## 変更ファイル

Kotlin本体は `src/main/kotlin/jp/contest/winter/`、テストは `src/test/kotlin/jp/contest/winter/combat/`、設定は `src/main/resources/` 配下。

- **本体**　`WinterPlugin.kt`
- **combat**　`AllySummonService.kt`、`BeanMachineGunHandler.kt`、`BearController.kt`、`BearSpawner.kt`、`CombatLimits.kt`、`CombatServiceImpl.kt`、`EnemyNavigation.kt`、`EnemySettings.kt`、`EnemyTactics.kt`、`KotatsuTrapService.kt`、`MochiLauncherHandler.kt`、`PlayerCountScaler.kt`、`SessionEntityIndex.kt`、`WaveDirector.kt`
- **cooking**　`MochiUsuView.kt`、`NabeStationService.kt`
- **core**　`SessionDrops.kt`、`SessionModels.kt`、`SessionParticipantTracker.kt`、`SessionServiceImpl.kt`、`TickPlayers.kt`、`WinterCommand.kt`
- **display**　`DefaultDisplayFacade.kt`、`HearthVisualService.kt`、`KotatsuView.kt`
- **display/bettermodel**　`BetterModelBridge.kt`、`ModelBridge.kt`
- **shrine**　`ShrineBoxView.kt`、`ShrineRewardRegistry.kt`
- **temp**　`PlayerDownedService.kt`、`TemperatureServiceImpl.kt`
- **ui/dialog**　`DialogStationController.kt`
- **ui/hud**　`HudLayout.kt`、`HudServiceImpl.kt`、`PlayerZoneTracker.kt`
- **world**　`BaseDefenseServiceImpl.kt`、`MapStageServiceImpl.kt`、`SnowVehicleService.kt`、`WorldBlockListener.kt`
- **テスト**　`CombatLimitsTest.kt`、`EnemyNavigationTest.kt`、`EnemyOverhaulLogicTest.kt`、`EnemySettingsTest.kt`、`PlayerCountScalerTest.kt`、`WaveDirectorTest.kt`
- **設定**　`enemies.yml`、`config/presets.yml`
