package app.casinha.feature.house

import kotlin.random.Random

/** One occasional encounter for the whole house, independent of how many viewports render it. */
internal class HouseSocial(private val house: HouseSim, seed: Int) {
    private val random = Random(seed xor 0x51A1)
    private data class Encounter(
        val first: HouseSim, val second: HouseSim, val seated: Boolean, val topic: Int,
        var approaching: Float = 0f, var talking: Float = 0f, var turn: Int = -1,
        val duration: Float,
    )
    private var encounter: Encounter? = null
    private var nextIn = 6f
    private var nextOnSofa = true
    internal val active get() = encounter != null
    internal val seated get() = encounter?.seated == true
    internal val chatting get() = (encounter?.turn ?: -1) >= 0

    fun update(dt: Float) {
        val current = encounter
        if (current == null) {
            if (house.residents.size < 2) return
            nextIn -= dt
            if (nextIn <= 0f) {
                if (start(nextOnSofa)) nextOnSofa = !nextOnSofa
                else nextIn = 3f
            }
            return
        }
        if (!current.first.readyToChat || !current.second.readyToChat) {
            current.approaching += dt
            if (current.approaching > 18f) finish()
            return
        }
        current.talking += dt
        if (current.talking >= current.duration) { finish(); return }
        val turn = (current.talking / 1.8f).toInt()
        current.first.speaking = turn % 2 == 0
        current.second.speaking = turn % 2 != 0
        if (turn != current.turn) {
            current.turn = turn
            val speaker = if (turn % 2 == 0) current.first else current.second
            speaker.emitEmoji(current.topic * 3 + turn % 3)
        }
    }

    internal fun start(onSofa: Boolean): Boolean {
        if (encounter != null) return false
        val candidates = house.residents.filter { it.canSocialize }.shuffled(random)
        if (candidates.size < 2) return false
        // A reservation lasts through approach, sitting and standing up; never share a cushion.
        val seated = onSofa && house.residents.none { it.sofaSlot != null }
        val first = candidates[0]; val second = candidates[1]
        first.startSocial(second, if (seated) 0 else null, 3.5f, 4.5f)
        second.startSocial(first, if (seated) 1 else null, 4.5f, 4.5f)
        encounter = Encounter(first, second, seated, random.nextInt(4), duration = 10f + random.nextFloat() * 4f)
        return true
    }

    fun cancelFor(actor: HouseSim) {
        val current = encounter ?: return
        if (current.first === actor || current.second === actor) finish()
    }

    fun cancelIfMissing(residents: List<HouseSim>) {
        val current = encounter ?: return
        if (current.first !in residents || current.second !in residents) finish()
    }

    private fun finish() {
        val current = encounter ?: return
        current.first.finishSocial(); current.second.finishSocial()
        encounter = null
        nextIn = 14f + random.nextFloat() * 12f
    }
}
