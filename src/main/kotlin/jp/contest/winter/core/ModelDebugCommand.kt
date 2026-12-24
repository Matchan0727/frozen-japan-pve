package jp.contest.winter.core

import com.mojang.brigadier.Command
import com.mojang.brigadier.LiteralMessage
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import io.papermc.paper.command.brigadier.CommandSourceStack
import io.papermc.paper.command.brigadier.Commands
import jp.contest.winter.display.bettermodel.ModelBridge
import jp.contest.winter.display.bettermodel.ModelConfig
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Bukkit
import org.bukkit.entity.Display
import org.bukkit.entity.Entity
import org.bukkit.entity.Interaction
import org.bukkit.entity.Player
import java.util.UUID

/**
 * `/winter model ...` デバッグサブコマンド群。
 */
object ModelDebugCommand {

    private val mm = MiniMessage.miniMessage()
    private val debugPropKeys = linkedSetOf<String>()
    private val debugAttachedEntities = linkedSetOf<UUID>()
    private var lastDebugPropKey: String? = null
    private var lastDebugEntityId: UUID? = null
    private var propCounter: Int = 0

    fun buildSubcommand(
        modelBridgeProvider: () -> ModelBridge,
        modelConfigProvider: () -> ModelConfig,
        onEntityAttached: (Entity, String) -> Unit = { _, _ -> }
    ): LiteralArgumentBuilder<CommandSourceStack> {
        return Commands.literal("model")
            .requires { WinterPermissions.hasAdmin(it) }
            .then(
                Commands.literal("list")
                    .executes { ctx -> listModels(ctx, modelBridgeProvider(), modelConfigProvider()) }
            )
            .then(
                Commands.literal("attach")
                    .then(
                        Commands.argument("modelId", StringArgumentType.word())
                            .suggests { _, builder ->
                                val input = builder.remainingLowerCase
                                val cfg = modelConfigProvider()
                                (cfg.enemies.keys + cfg.props.keys + modelBridgeProvider().getLoadedModelIds())
                                    .toSortedSet()
                                    .forEach { id ->
                                        if (id.lowercase().startsWith(input)) {
                                            builder.suggest(id, LiteralMessage(if (cfg.enemies.containsKey(id)) "enemy" else "prop"))
                                        }
                                    }
                                builder.buildFuture()
                            }
                            .executes { ctx ->
                                val player = requirePlayer(ctx) ?: return@executes 0
                                val modelId = StringArgumentType.getString(ctx, "modelId").trim()
                                attachToTarget(player, modelId, modelBridgeProvider(), onEntityAttached)
                            }
                    )
            )
            .then(
                Commands.literal("prop")
                    .then(
                        Commands.argument("modelId", StringArgumentType.word())
                            .suggests { _, builder ->
                                val input = builder.remainingLowerCase
                                val cfg = modelConfigProvider()
                                (cfg.props.keys + cfg.enemies.keys + modelBridgeProvider().getLoadedModelIds())
                                    .toSortedSet()
                                    .forEach { id ->
                                        if (id.lowercase().startsWith(input)) {
                                            builder.suggest(id)
                                        }
                                    }
                                builder.buildFuture()
                            }
                            .executes { ctx ->
                                val player = requirePlayer(ctx) ?: return@executes 0
                                val modelId = StringArgumentType.getString(ctx, "modelId").trim()
                                spawnTestProp(player, modelId, modelBridgeProvider())
                            }
                    )
            )
            .then(
                Commands.literal("anim")
                    .then(
                        Commands.argument("animationName", StringArgumentType.word())
                            .suggests { ctx, builder ->
                                val input = builder.remainingLowerCase
                                val bridge = modelBridgeProvider()
                                val cfg = modelConfigProvider()
                                val player = ctx.source.sender as? Player
                                val targetModelId = player?.let { resolveTargetModelId(it, bridge) }

                                if (targetModelId != null) {
                                    val candidates = linkedSetOf<String>()
                                    candidates.addAll(bridge.getModelAnimationNames(targetModelId))
                                    cfg.enemies[targetModelId]?.animations?.values?.let(candidates::addAll)
                                    cfg.props[targetModelId]?.animations?.values?.let(candidates::addAll)
                                    candidates.toSortedSet().forEach { anim ->
                                        if (anim.lowercase().startsWith(input)) {
                                            builder.suggest(anim, LiteralMessage(targetModelId))
                                        }
                                    }
                                } else {
                                    val allAnims = sortedSetOf<String>()
                                    bridge.getLoadedModelIds().forEach { id ->
                                        allAnims.addAll(bridge.getModelAnimationNames(id))
                                    }
                                    cfg.enemies.values.forEach { allAnims.addAll(it.animations.values) }
                                    cfg.props.values.forEach { allAnims.addAll(it.animations.values) }
                                    allAnims.forEach { anim ->
                                        if (anim.lowercase().startsWith(input)) {
                                            builder.suggest(anim)
                                        }
                                    }
                                }
                                builder.buildFuture()
                            }
                            .executes { ctx ->
                                val player = requirePlayer(ctx) ?: return@executes 0
                                val animName = StringArgumentType.getString(ctx, "animationName").trim()
                                playOnTarget(player, animName, modelBridgeProvider())
                            }
                    )
            )
            .then(
                Commands.literal("clear")
                    .executes { ctx -> clearDebugModels(ctx, modelBridgeProvider()) }
            )
    }

    private fun resolveTargetModelId(player: Player, bridge: ModelBridge): String? {
        val lookedEntity = player.world.rayTraceEntities(player.eyeLocation, player.eyeLocation.direction, 16.0) { entity ->
            entity != player && bridge.hasEntityModel(entity.uniqueId)
        }?.hitEntity
        if (lookedEntity != null) {
            bridge.getAttachedModelId(lookedEntity.uniqueId)?.let { return it }
        }
        val propKey = lastDebugPropKey
        if (propKey != null && bridge.hasPropModel(propKey)) {
            bridge.getPropModelId(propKey)?.let { return it }
        }
        val entityId = lastDebugEntityId
        if (entityId != null && bridge.hasEntityModel(entityId)) {
            bridge.getAttachedModelId(entityId)?.let { return it }
        }
        return null
    }

    private fun listModels(
        ctx: CommandContext<CommandSourceStack>,
        bridge: ModelBridge,
        config: ModelConfig
    ): Int {
        val loaded = bridge.getLoadedModelIds()
        val status = if (bridge.isAvailable) {
            "<green>BetterModel 接続中</green> <gray>(ロード済み: ${loaded.size}件)</gray>"
        } else {
            "<yellow>NoOpModelBridge フォールバック中（BetterModel 未導入）</yellow>"
        }
        val sb = StringBuilder()
        sb.append("<gold><bold>[BetterModel モデル一覧]</bold></gold> ").append(status).append("\n")
        sb.append("<aqua>■ enemies (${config.enemies.size}件):</aqua>\n")
        for ((key, def) in config.enemies) {
            val state = if (bridge.isModelLoaded(def.modelId)) "<green>OK</green>" else "<gray>未ロード</gray>"
            sb.append("  <white>${key}</white> <gray>(id=${def.modelId}, anims=${def.animations.size})</gray> [$state]\n")
        }
        sb.append("<aqua>■ props (${config.props.size}件):</aqua>\n")
        for ((key, def) in config.props) {
            val state = if (bridge.isModelLoaded(def.modelId)) "<green>OK</green>" else "<gray>未ロード</gray>"
            sb.append("  <white>${key}</white> <gray>(id=${def.modelId}, anims=${def.animations.size})</gray> [$state]\n")
        }
        ctx.source.sender.sendMessage(mm.deserialize(sb.toString().trimEnd()))
        return Command.SINGLE_SUCCESS
    }

    private fun attachToTarget(
        player: Player,
        modelId: String,
        bridge: ModelBridge,
        onEntityAttached: (Entity, String) -> Unit
    ): Int {
        if (!bridge.isAvailable) {
            player.sendMessage(mm.deserialize("<yellow>[Model]</yellow> BetterModel が未導入のためアタッチできません。"))
            return 0
        }
        val hit = player.world.rayTraceEntities(player.eyeLocation, player.eyeLocation.direction, 16.0) { entity ->
            entity != player && entity !is Display && entity !is Interaction
        }?.hitEntity
        if (hit == null) {
            player.sendMessage(mm.deserialize("<red>[Model]</red> 視線先（16m以内）にエンティティが見つかりません。"))
            return 0
        }
        val ok = bridge.attachEntityModel(hit, modelId)
        if (!ok) {
            player.sendMessage(mm.deserialize("<red>[Model]</red> モデル '<white>$modelId</white>' のアタッチに失敗しました（未ロードの可能性）。"))
            return 0
        }
        onEntityAttached(hit, modelId)
        debugAttachedEntities.add(hit.uniqueId)
        lastDebugEntityId = hit.uniqueId
        lastDebugPropKey = null
        player.sendMessage(
            mm.deserialize("<green>[Model]</green> ${hit.type.name} へ '<white>$modelId</white>' を適用しました（既存モデルがある場合は上書き置換されます）。")
        )
        return Command.SINGLE_SUCCESS
    }

    private fun spawnTestProp(player: Player, modelId: String, bridge: ModelBridge): Int {
        if (!bridge.isAvailable) {
            player.sendMessage(mm.deserialize("<yellow>[Model]</yellow> BetterModel が未導入のためプロップ配置できません。"))
            return 0
        }
        val key = "debug_prop:${++propCounter}"
        val loc = player.location.clone()
        val ok = bridge.spawnPropModel(key, loc, modelId, loc.yaw)
        if (!ok) {
            player.sendMessage(mm.deserialize("<red>[Model]</red> プロップ '<white>$modelId</white>' の配置に失敗しました（未ロードの可能性）。"))
            return 0
        }
        if ("idle" in bridge.getModelAnimationNames(modelId)) {
            bridge.playAnimation(key, "idle", loop = true)
        }
        debugPropKeys.add(key)
        lastDebugPropKey = key
        lastDebugEntityId = null
        player.sendMessage(
            mm.deserialize("<green>[Model]</green> テストプロップ '<white>$modelId</white>' を配置しました <gray>(key=$key)</gray>。")
        )
        return Command.SINGLE_SUCCESS
    }

    private fun playOnTarget(player: Player, animName: String, bridge: ModelBridge): Int {
        if (!bridge.isAvailable) {
            player.sendMessage(mm.deserialize("<yellow>[Model]</yellow> BetterModel が未導入です。"))
            return 0
        }

        val lookedEntity = player.world.rayTraceEntities(player.eyeLocation, player.eyeLocation.direction, 16.0) { entity ->
            entity != player && bridge.hasEntityModel(entity.uniqueId)
        }?.hitEntity

        if (lookedEntity != null) {
            val ok = bridge.playAnimation(lookedEntity, animName, loop = null, forceRestart = true)
            val msg = if (ok) {
                "<green>[Model]</green> 視線先エンティティで '<white>$animName</white>' を再生しました。"
            } else {
                "<red>[Model]</red> アニメーション '<white>$animName</white>' の再生に失敗しました（モデル定義を確認してください）。"
            }
            player.sendMessage(mm.deserialize(msg))
            return if (ok) Command.SINGLE_SUCCESS else 0
        }

        val propKey = lastDebugPropKey
        if (propKey != null && bridge.hasPropModel(propKey)) {
            val ok = bridge.playAnimation(propKey, animName, loop = null, forceRestart = true)
            val msg = if (ok) {
                "<green>[Model]</green> プロップ ($propKey) で '<white>$animName</white>' を再生しました。"
            } else {
                "<red>[Model]</red> アニメーション '<white>$animName</white>' の再生に失敗しました。"
            }
            player.sendMessage(mm.deserialize(msg))
            return if (ok) Command.SINGLE_SUCCESS else 0
        }

        val entityId = lastDebugEntityId
        val entity = entityId?.let { Bukkit.getEntity(it) }
        if (entity != null && bridge.hasEntityModel(entity.uniqueId)) {
            val ok = bridge.playAnimation(entity, animName, loop = null, forceRestart = true)
            val msg = if (ok) {
                "<green>[Model]</green> 直近対象エンティティで '<white>$animName</white>' を再生しました。"
            } else {
                "<red>[Model]</red> アニメーション '<white>$animName</white>' の再生に失敗しました。"
            }
            player.sendMessage(mm.deserialize(msg))
            return if (ok) Command.SINGLE_SUCCESS else 0
        }

        player.sendMessage(mm.deserialize("<yellow>[Model]</yellow> 再生対象が見つかりません。先に attach / prop を実行するかモデル付き敵を見てください。"))
        return 0
    }

    private fun clearDebugModels(ctx: CommandContext<CommandSourceStack>, bridge: ModelBridge): Int {
        var count = 0
        debugPropKeys.forEach { key ->
            if (bridge.removePropModel(key)) count++
        }
        debugPropKeys.clear()
        debugAttachedEntities.forEach { id ->
            if (bridge.detachModel(id)) count++
        }
        debugAttachedEntities.clear()
        lastDebugPropKey = null
        lastDebugEntityId = null
        ctx.source.sender.sendMessage(
            mm.deserialize("<yellow>[Model]</yellow> テスト配置モデルを全削除しました（削除数: <white>$count</white>）。")
        )
        return Command.SINGLE_SUCCESS
    }

    private fun requirePlayer(ctx: CommandContext<CommandSourceStack>): Player? {
        val player = ctx.source.sender as? Player
        if (player == null) {
            ctx.source.sender.sendMessage(mm.deserialize("<red>プレイヤーのみ実行できます。</red>"))
        }
        return player
    }
}
