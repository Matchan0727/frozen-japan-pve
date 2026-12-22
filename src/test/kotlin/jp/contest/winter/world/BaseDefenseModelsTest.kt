package jp.contest.winter.world

import jp.contest.winter.api.BlockPos
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BaseDefenseModelsTest {

    @Test
    fun `hearth triggers defeat callback once when HP reaches zero`() {
        var defeatCount = 0
        val hearth = HearthModel(100.0)

        hearth.damage(40.0) { defeatCount++ }
        assertEquals(60.0, hearth.hp)
        assertEquals(0, defeatCount)

        hearth.damage(80.0) { defeatCount++ }
        assertEquals(0.0, hearth.hp)
        assertEquals(1, defeatCount)

        // 追撃ダメージで二重発火しない
        hearth.damage(10.0) { defeatCount++ }
        assertEquals(1, defeatCount)

        // 回復上限クランプ
        hearth.heal(150.0)
        assertEquals(100.0, hearth.hp)
    }

    @Test
    fun `repair queue consumes material pool and restores broken blocks in FIFO order`() {
        val queue = RepairQueueModel<String>(materialCostPerBlock = 2)
        val p1 = BlockPos(0, 65, 17)
        val p2 = BlockPos(1, 65, 17)
        val p3 = BlockPos(99, 65, 99) // 未登録座標

        queue.register(p1, "minecraft:oak_fence[east=true]")
        queue.register(p2, "minecraft:spruce_fence_gate[facing=north]")

        assertNotNull(queue.breakBlock(p1))
        assertNotNull(queue.breakBlock(p2))
        assertNull(queue.breakBlock(p1)) // 二重破壊は無視
        assertNull(queue.breakBlock(p3)) // 未登録は無視
        assertEquals(setOf(p1, p2), queue.getBrokenBlocks())

        // 資材不足では修復されない
        assertNull(queue.tryRepairOne())
        queue.addMaterial(1)
        assertNull(queue.tryRepairOne())

        // 資材が足りれば先頭 p1 から修復・消費
        queue.addMaterial(2) // 合計 3
        val firstRepaired = queue.tryRepairOne()
        assertEquals(p1 to "minecraft:oak_fence[east=true]", firstRepaired)
        assertEquals(1, queue.repairMaterialPool)
        assertFalse(queue.isBroken(p1))
        assertTrue(queue.isBroken(p2))

        // リセット時に残り破損ブロックを返す
        val toRestore = queue.collectBrokenAndReset()
        assertEquals(mapOf(p2 to "minecraft:spruce_fence_gate[facing=north]"), toRestore)
        assertTrue(queue.getBrokenBlocks().isEmpty())
        assertEquals(0, queue.repairMaterialPool)
    }

    @Test
    fun `collectAllOriginalAndReset returns every registered block and clears queue and pool`() {
        val queue = RepairQueueModel<String>(materialCostPerBlock = 1)
        val p1 = BlockPos(0, 65, 17)
        val p2 = BlockPos(1, 65, 17)

        queue.register(p1, "minecraft:oak_fence")
        queue.register(p2, "minecraft:oak_planks")
        queue.breakBlock(p1)
        queue.addMaterial(10)

        val allOriginal = queue.collectAllOriginalAndReset()
        assertEquals(
            mapOf(
                p1 to "minecraft:oak_fence",
                p2 to "minecraft:oak_planks"
            ),
            allOriginal
        )
        assertTrue(queue.getBrokenBlocks().isEmpty())
        assertEquals(0, queue.repairMaterialPool)
    }
}
