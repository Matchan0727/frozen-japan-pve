package jp.contest.winter.combat

internal data class PlayerCountScaler(
    val maxConcurrentBase: Int = 8,
    val maxConcurrentPerExtraPlayer: Int = 2,
    val maxConcurrentHardCap: Int = 12,
    val minionExtraPerTwoPlayers: Int = 1
) {
    fun extraPlayers(playerCount: Int): Int = playerCount.coerceAtLeast(1) - 1

    fun concurrentLimit(playerCount: Int): Int =
        (maxConcurrentBase + extraPlayers(playerCount).toLong() * maxConcurrentPerExtraPlayer)
            .coerceAtMost(maxConcurrentHardCap.toLong()).toInt()

    fun summonCount(base: Int, playerCount: Int): Int =
        (base + extraPlayers(playerCount).toLong() / 2 * minionExtraPerTwoPlayers)
            .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}
