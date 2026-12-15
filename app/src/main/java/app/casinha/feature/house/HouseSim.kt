package app.casinha.feature.house

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import app.casinha.data.AvatarTone
import app.casinha.data.Member
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** Mola 1D amortecida: o "elástico" de tudo que balança na casinha. */
class Spring(var k: Float, var c: Float, rest: Float = 0f) {
    var x = rest
    var v = 0f
    var target = rest
    fun kick(impulse: Float) { v += impulse }
    fun step(dt: Float) {
        // dois meio-passos: estável mesmo com dt de 50 ms
        repeat(2) {
            val h = dt / 2
            v += (-k * (x - target) - c * v) * h
            x += v * h
        }
    }
}

/**
 * Um móvel com que o personagem interage: área ocupada no chão (x, z em metros), ponto de
 * chegada, ponto da ação e para onde ele olha. Tarefas da casa vão virar ações sobre
 * móveis como este (lavar louça → pia, varrer → vassoura...).
 */
data class Furniture(
    val id: String,
    val x0: Float, val x1: Float, val z0: Float, val z1: Float,
    val approachX: Float, val approachZ: Float,
    val spotX: Float, val spotZ: Float, val spotY: Float,
    val spotYaw: Float,
)

/**
 * Simulação estilo "life sim". O chão é uma grade de 8×6 células de 1 m; o personagem
 * passeia sozinho, às vezes vai sentar no sofá, e responde a toques. Tudo que ele faz
 * passa por molas (achatar ao pousar, cabeça atrasada, móveis que balançam).
 * Roda na thread de GL; entradas e passos são sincronizados.
 */
/** [stayPut]: nunca sai do lugar sozinho (o personagem do login só reage). */
class HouseSim(seed: Int = 7, private val canUseSofa: Boolean = true, private val stayPut: Boolean = false) {
    internal val social = HouseSocial(this, seed)
    private var houseOwner: HouseSim = this
    private val companions = mutableMapOf<String, HouseSim>()
    @Volatile var residents: List<HouseSim> = listOf(this)
        private set

    /** Same roster as the house UI; retain each resident's simulation across updates. */
    @Synchronized fun setMembers(members: List<Member>, meId: String) {
        val roster = members.distinctBy { it.id }
        val primaryId = roster.firstOrNull { it.id == meId }?.id ?: roster.firstOrNull()?.id
        companions.keys.retainAll(roster.filter { it.id != primaryId }.map { it.id }.toSet())
        val openCells = (0 until cols).flatMap { i ->
            (0 until rows).filter { j -> !isBlocked(i, j) }.map { j -> i to j }
        }.filter { (i, j) -> i != floor(x).toInt() || j != floor(z).toInt() }
        residents = roster.sortedBy { if (it.id == primaryId) 0 else 1 }.mapIndexed { index, member ->
            if (member.id == primaryId) this else companions.getOrPut(member.id) {
                HouseSim(seed = member.id.hashCode(), canUseSofa = false).apply {
                    houseOwner = this@HouseSim
                    val cell = openCells[(index * 7) % openCells.size]
                    x = cell.first + 0.5f
                    z = cell.second + 0.5f
                    idleFor = 0.7f + index * 0.8f
                    color = when (member.tone) {
                        AvatarTone.Blue -> Color(0xFF4F8CFF)
                        AvatarTone.Peach -> Color(0xFFFF924F)
                        AvatarTone.Mint -> Color(0xFF45D88A)
                        AvatarTone.Lavender -> Color(0xFFB39BFF)
                    }
                }
            }
        }
        social.cancelIfMissing(residents)
    }
    val cols = 8
    val rows = 6

    /** Sofá encostado no vidro, virado para a sala (olha para -x). */
    val sofa = Furniture(
        "sofa", 6.85f, 7.85f, 3.35f, 5.65f,
        approachX = 6.3f, approachZ = 4.5f,
        spotX = 7.3f, spotZ = 4.5f, spotY = 0.4f,
        spotYaw = (-PI / 2).toFloat(),
    )

    /** Cor editável do personagem (a UI escreve, a GL lê). */
    var color by mutableStateOf(CharacterColors.first().color)
    var headAccessory by mutableStateOf(HeadAccessory.None)

    private val rnd = Random(seed)
    private val blocked = Array(cols) { BooleanArray(rows) }.also { g ->
        for (i in 0..2) g[i][0] = true                       // bancada da cozinha
        g[0][1] = true                                        // geladeira
        for (i in 1..2) for (j in 2..3) g[i][j] = true        // mesa de jantar
        for (i in 3..4) for (j in 0..1) g[i][j] = true        // escada
        for (i in 0 until cols) for (j in 0 until rows) {     // piscina atrás do vidro curvo
            if (hypot(i + 0.5f - 8f, j + 0.5f) < 3.3f) g[i][j] = true
        }
        for (j in 3..5) g[7][j] = true                        // sofá
        g[5][4] = true                                        // mesinha de centro
        g[6][5] = true                                        // luminária
        g[0][5] = true                                        // planta grande
        g[5][2] = true                                        // planta perto do vidro
    }
    fun isBlocked(i: Int, j: Int) = i !in 0 until cols || j !in 0 until rows || blocked[i][j]

    // ---- estado lido pelo renderizador ----
    var x = 3.5f; private set
    var z = 4.5f; private set
    var y = 0f; private set
    var yaw = 0.4f; private set
    var hop = 0f; private set
    val squash = Spring(230f, 9f, 1f)
    val headX = Spring(150f, 7f)
    val headZ = Spring(150f, 7f)
    val lean = Spring(120f, 12f)
    var blink = 0f; private set
    var happy = false; private set
    var armSwing = 0f; private set
    var walking = false; private set
    internal var socialPartner: HouseSim? = null
        private set
    internal var socialBusy = false
        private set
    var speaking = false; internal set
    var bubbleEmoji = -1; private set
    var bubbleAge = -1f; private set
    var sofaSlot: Int? = null; private set
    private var activeSeat: Furniture? = null
    private var leaveAfterLanding = false
    private val seat: Furniture get() = activeSeat ?: sofa
    private var interactionCooldown = 0f
    internal val canSocialize get() = !socialBusy && reservedFixtureId == null && interactionCooldown <= 0f && (mode == Mode.Idle || mode == Mode.Walk)
    internal val readyToChat get() = if (sofaSlot != null) mode == Mode.Sit else mode == Mode.Idle
    var activity: HouseActivity? = null; private set
    private var activeInteraction: Furniture? = null
    internal val reservedFixtureId: String? get() = pendingGoal?.id ?: goal?.id ?: activeInteraction?.id ?: activeSeat?.id
    internal fun reservesFixture(id: String): Boolean =
        pendingGoal?.id == id || goal?.id == id || activeInteraction?.id == id || activeSeat?.id == id
    val fridgeDoor = Spring(65f, 17f)
    val washingDishes: Boolean get() = residents.any { it.activity == HouseActivity.WashDishes }

    @Synchronized fun tapFixture(fixtureId: String) {
        val target = HouseFixtures.all.firstOrNull { it.id == fixtureId } ?: return
        useFixture(target, manual = true)
    }

    private fun useFixture(target: Furniture, manual: Boolean): Boolean {
        if (houseOwner.residents.any { it !== this && it.reservesFixture(target.id) }) return false
        houseOwner.social.cancelFor(this)
        if (manual) interactionCooldown = 10f
        if (reservedFixtureId == target.id) return true
        goTo(floatArrayOf(target.approachX, target.approachZ), target)
        return true
    }

    internal fun startSocial(partner: HouseSim, slot: Int?, destinationX: Float, destinationZ: Float) {
        socialPartner = partner
        socialBusy = true
        if (slot != null) {
            assignSeat(slot)
            goTo(floatArrayOf(seat.approachX, seat.approachZ), seat)
        } else goTo(floatArrayOf(destinationX, destinationZ), null)
    }

    private fun assignSeat(slot: Int) {
        leaveAfterLanding = false
        sofaSlot = slot
        activeSeat = sofaSeat(slot)
    }

    private fun sofaSeat(slot: Int): Furniture = sofa.copy(
            spotZ = sofa.spotZ + if (slot == 0) -0.53f else 0.53f,
            approachZ = if (slot == 0) 3.95f else 4.95f,
            spotY = 0.56f,
        )

    internal fun finishSocial() {
        socialPartner = null
        socialBusy = false
        speaking = false
        if (mode == Mode.Sit || mode == Mode.SitDown) {
            // Finish landing before standing up; this keeps interrupted hops continuous.
            sitFor = 0f
            leaveAfterLanding = mode == Mode.SitDown
        } else if (mode == Mode.Walk) {
            path.clear(); goal = null; mode = Mode.Idle; modeT = 0f
            sofaSlot = null; activeSeat = null
        }
        idleFor = 1.5f
    }

    internal fun emitEmoji(index: Int) {
        bubbleEmoji = index
        bubbleAge = 0f
    }
    /** Móveis elásticos: o sofá afunda quando senta/tocam, plantas balançam quando ele passa. */
    val sofaBoing = Spring(260f, 6f)
    val plants = arrayOf(floatArrayOf(0.5f, 5.45f), floatArrayOf(5.0f, 0.55f), floatArrayOf(5.6f, 2.85f))
    val plantBoing = Array(plants.size) { Spring(90f, 3f) }
    var time = 0f; private set

    private enum class Mode { Idle, Walk, SitDown, Sit, StandUp, Interact }
    private var mode = Mode.Idle
    private var modeT = 0f
    private var idleFor = 1.2f
    private var path = ArrayDeque<FloatArray>()
    private var goal: Furniture? = null
    private var pendingTarget: FloatArray? = null
    private var pendingGoal: Furniture? = null
    private var hopPhase = 0f
    private var hopAmp = 0f
    private var lastSin = 0f
    private var nextBlink = 2f
    private var blinkT = -1f
    private var happyT = 0f
    private var sitFor = 0f
    private var lastNanos = 0L
    private val plantCooldown = FloatArray(plants.size)

    val sitting: Boolean get() = mode == Mode.Sit || mode == Mode.SitDown

    // ---------- entradas ----------

    @Synchronized fun tapFloor(tx: Float, tz: Float) {
        val i = floor(tx).toInt(); val j = floor(tz).toInt()
        if (isBlocked(i, j)) return
        houseOwner.social.cancelFor(this)
        interactionCooldown = 8f
        goTo(floatArrayOf(i + 0.5f, j + 0.5f), null)
    }

    @Synchronized fun tapSofa() {
        houseOwner.social.cancelFor(this)
        interactionCooldown = 8f
        sofaBoing.kick(-2.2f)
        if (sitting && seat.id == "sofa") { cheer(); return }
        val occupied = houseOwner.residents.filter { it !== this }.mapNotNull { it.sofaSlot }
        val freeSlot = (0..1).firstOrNull { it !in occupied } ?: return
        val target = sofaSeat(freeSlot)
        sofaSlot = freeSlot
        if (!sitting && mode != Mode.StandUp) { activeSeat = target; leaveAfterLanding = false }
        goTo(floatArrayOf(target.approachX, target.approachZ), target)
    }

    @Synchronized fun tapCharacter() = cheer()

    private fun cheer() {
        happyT = 0.9f
        squash.kick(-2.5f)
    }

    // ---------- passo ----------

    /** Avança até [nanos]. Duas telas no mesmo instante não aceleram nada. */
    @Synchronized fun tick(nanos: Long) {
        if (lastNanos == 0L) { lastNanos = nanos; return }
        val dt = (nanos - lastNanos) / 1e9f
        if (dt < 0.004f) return
        lastNanos = nanos
        val stepDt = dt.coerceAtMost(0.05f)
        if (houseOwner === this) social.update(stepDt)
        residents.forEach { if (it !== this) it.tick(nanos) }
        step(stepDt)
        if (houseOwner === this) {
            fridgeDoor.target = if (residents.any { it.activity == HouseActivity.LookFridge }) 1f else 0f
            fridgeDoor.step(stepDt)
        }
    }

    private fun step(dt: Float) {
        time += dt
        modeT += dt
        walking = false
        interactionCooldown = (interactionCooldown - dt).coerceAtLeast(0f)
        if (bubbleAge >= 0f) {
            bubbleAge += dt
            if (bubbleAge > 2.4f) { bubbleAge = -1f; bubbleEmoji = -1 }
        }
        var vx = 0f; var vz = 0f

        when (mode) {
            Mode.Idle -> if (!socialBusy && modeT > idleFor) wander()
            Mode.Walk -> {
                val t = path.firstOrNull()
                if (t == null) arrive() else {
                    val dx = t[0] - x; val dz = t[1] - z
                    val d = hypot(dx, dz)
                    val stepLen = SPEED * dt
                    if (d <= stepLen) { x = t[0]; z = t[1]; path.removeFirst() }
                    else { x += dx / d * stepLen; z += dz / d * stepLen }
                    walking = true
                    if (d > 0.01f) {
                        vx = dx / d * SPEED; vz = dz / d * SPEED
                        yaw = turn(yaw, atan2(dx, dz), dt * 9f)
                    }
                    hopPhase += stepLen / HOP_LEN * PI.toFloat()
                }
            }
            Mode.SitDown -> {
                val p = (modeT / 0.55f).coerceAtMost(1f)
                val e = easeInOut(p)
                x = lerp(seat.approachX, seat.spotX, e)
                z = lerp(seat.approachZ, seat.spotZ, e)
                y = lerp(0f, seat.spotY, e) + sin(p * PI.toFloat()) * 0.45f
                // de costas para o sofá: olha para onde o sofá aponta
                yaw = turn(yaw, seat.spotYaw, dt * 10f)
                if (p >= 1f) {
                    mode = Mode.Sit; modeT = 0f; y = seat.spotY
                    sitFor = when {
                        leaveAfterLanding -> 0f
                        socialBusy -> Float.POSITIVE_INFINITY
                        else -> rnd.nextFloat() * 6f + 7f
                    }
                    squash.kick(-3.2f)      // "ploft" na almofada
                    if (seat.id == "sofa") houseOwner.sofaBoing.kick(-2.8f)
                }
            }
            Mode.Sit -> {
                if (!socialBusy) yaw = turn(yaw, seat.spotYaw, dt * 4f)
                if (modeT > sitFor) { mode = Mode.StandUp; modeT = 0f; squash.kick(2f) }
            }
            Mode.StandUp -> {
                val p = (modeT / 0.5f).coerceAtMost(1f)
                val e = easeInOut(p)
                x = lerp(seat.spotX, seat.approachX, e)
                z = lerp(seat.spotZ, seat.approachZ, e)
                y = lerp(seat.spotY, 0f, e) + sin(p * PI.toFloat()) * 0.35f
                if (p >= 1f) {
                    y = 0f
                    if (pendingGoal?.id != "sofa") sofaSlot = null
                    activeSeat = null; activity = null
                    squash.kick(-2f)
                    val next = pendingTarget
                    val nextGoal = pendingGoal
                    pendingTarget = null; pendingGoal = null
                    if (next != null) { mode = Mode.Idle; goTo(next, nextGoal) }
                    else { mode = Mode.Idle; modeT = 0f; idleFor = rnd.nextFloat() * 2f + 1f }
                }
            }
            Mode.Interact -> {
                val target = activeInteraction
                if (target != null) yaw = turn(yaw, target.spotYaw, dt * 7f)
                val duration = if (activity == HouseActivity.LookFridge) 4.5f else 7f
                if (modeT > duration) {
                    activeInteraction = null; activity = null
                    mode = Mode.Idle; modeT = 0f; idleFor = 2f
                }
            }
        }

        socialPartner?.let { partner ->
            if (readyToChat) {
                val facing = if (sofaSlot != null) seat.spotYaw + if (partner.z > z) 0.65f else -0.65f
                    else atan2(partner.x - x, partner.z - z)
                yaw = turn(yaw, facing, dt * 6f)
            }
        }

        // pulinhos: cada pouso dá um "plof" na mola de achatar
        hopAmp = approach(hopAmp, if (walking) 1f else 0f, dt * (if (walking) 8f else 6f))
        if (!walking && hopAmp > 0.02f) {
            val frac = (hopPhase / PI.toFloat()) % 1f
            if (frac > 0.03f) hopPhase += dt * 7f
        }
        val s = sin(hopPhase)
        if (walking && lastSin != 0f && (s > 0f) != (lastSin > 0f)) squash.kick(-1.7f * hopAmp)
        lastSin = s
        hop = abs(s) * 0.2f * hopAmp

        // cabeça de gelatina: atrasa em relação ao corpo e volta balançando
        headX.target = -vx * 0.05f
        headZ.target = -vz * 0.05f
        lean.target = if (walking) 0.16f else 0f
        squash.step(dt); headX.step(dt); headZ.step(dt); lean.step(dt)

        // piscar
        if (blinkT < 0f && time > nextBlink) blinkT = 0f
        blink = 0f
        if (blinkT >= 0f) {
            blinkT += dt
            blink = sin((blinkT / 0.16f).coerceAtMost(1f) * PI.toFloat())
            if (blinkT > 0.16f) { blinkT = -1f; nextBlink = time + 2.2f + rnd.nextFloat() * 3f }
        }

        // pulinho de alegria
        var cheerHop = 0f
        if (happyT > 0f) {
            happyT = (happyT - dt).coerceAtLeast(0f)
            val p = 1f - happyT / 0.9f
            cheerHop = abs(sin(p * PI.toFloat() * 2f)) * 0.3f * (1f - p * 0.4f)
            if (happyT == 0f) squash.kick(-1.5f)
        }
        hop += cheerHop
        happy = happyT > 0f
        armSwing = when {
            walking -> sin(hopPhase)
            happy -> sin(time * 18f)
            else -> sin(time * 1.6f) * 0.15f
        }

        // móveis elásticos
        sofaBoing.step(dt)
        for (k in plants.indices) {
            plantCooldown[k] -= dt
            if (walking && plantCooldown[k] <= 0f && hypot(plants[k][0] - x, plants[k][1] - z) < 1.1f) {
                plantBoing[k].kick(if (rnd.nextBoolean()) 2.4f else -2.4f)
                plantCooldown[k] = 1.5f
            }
            plantBoing[k].step(dt)
        }
    }

    private fun wander() {
        if (stayPut) { modeT = 0f; return }
        if (rnd.nextFloat() < 0.32f) {
            val target = HouseFixtures.all[rnd.nextInt(HouseFixtures.all.size)]
            if (useFixture(target, manual = false)) return
        }
        if (canUseSofa && houseOwner.residents.size < 2 && rnd.nextFloat() < 0.25f) { tapSofa(); return }
        repeat(16) {
            val i = rnd.nextInt(cols); val j = rnd.nextInt(rows)
            if (!isBlocked(i, j) && hypot(i + 0.5f - x, j + 0.5f - z) > 1.5f) {
                goTo(floatArrayOf(i + 0.5f, j + 0.5f), null); return
            }
        }
        modeT = 0f
    }

    private fun goTo(dest: FloatArray, furniture: Furniture?) {
        if (mode == Mode.Sit || mode == Mode.SitDown || mode == Mode.StandUp) {
            pendingTarget = dest; pendingGoal = furniture
            if (mode == Mode.SitDown) { leaveAfterLanding = true; return }
            if (mode != Mode.StandUp) { mode = Mode.StandUp; modeT = 0f; squash.kick(2f) }
            return
        }
        activeInteraction = null; activity = null
        // A redirected walk releases the old reservation immediately.
        if (mode == Mode.Walk && furniture?.id != "sofa") { activeSeat = null; sofaSlot = null }
        val cells = findPath(cell(x, cols), cell(z, rows), cell(dest[0], cols), cell(dest[1], rows))
        path = ArrayDeque(cells.drop(1).map { floatArrayOf(it.first + 0.5f, it.second + 0.5f) })
        val last = path.lastOrNull()
        if (last == null || last[0] != dest[0] || last[1] != dest[1]) path.addLast(dest)
        goal = furniture
        mode = Mode.Walk; modeT = 0f
    }

    private fun arrive() {
        val target = goal
        if (target != null) {
            goal = null; modeT = 0f
            when (target.id) {
                "fridge", "sink" -> {
                    activeInteraction = target
                    activity = if (target.id == "fridge") HouseActivity.LookFridge else HouseActivity.WashDishes
                    mode = Mode.Interact
                    emitEmoji(if (target.id == "fridge") 12 else 13)
                }
                else -> {
                    activeSeat = target
                    leaveAfterLanding = false
                    if (target.id.startsWith("chair-")) activity = HouseActivity.SitChair
                    mode = Mode.SitDown
                }
            }
        }
        else { mode = Mode.Idle; modeT = 0f; idleFor = rnd.nextFloat() * 2.5f + 1.2f; squash.kick(-1.2f) }
    }

    private fun cell(v: Float, n: Int) = floor(v).toInt().coerceIn(0, n - 1)

    /** Busca em largura com diagonais, sem cortar quinas. */
    private fun findPath(si: Int, sj: Int, gi: Int, gj: Int): List<Pair<Int, Int>> {
        val start = si to sj
        if (si == gi && sj == gj) return listOf(start)
        val prev = HashMap<Pair<Int, Int>, Pair<Int, Int>>()
        val queue = ArrayDeque<Pair<Int, Int>>()
        queue.add(start); prev[start] = start
        val dirs = arrayOf(1 to 0, -1 to 0, 0 to 1, 0 to -1, 1 to 1, 1 to -1, -1 to 1, -1 to -1)
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            if (cur.first == gi && cur.second == gj) break
            for ((di, dj) in dirs) {
                val ni = cur.first + di; val nj = cur.second + dj
                if (isBlocked(ni, nj)) continue
                if (di != 0 && dj != 0 && (isBlocked(cur.first + di, cur.second) || isBlocked(cur.first, cur.second + dj))) continue
                val n = ni to nj
                if (n in prev) continue
                prev[n] = cur; queue.add(n)
            }
        }
        val g = gi to gj
        if (g !in prev) return listOf(start)
        val out = ArrayList<Pair<Int, Int>>()
        var c = g
        while (c != start) { out.add(c); c = prev.getValue(c) }
        out.add(start)
        return out.asReversed()
    }

    private companion object {
        const val SPEED = 1.5f
        const val HOP_LEN = 0.6f
        fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
        fun easeInOut(p: Float) = if (p < 0.5f) 2 * p * p else 1 - (-2 * p + 2).let { it * it } / 2
        fun approach(cur: Float, target: Float, k: Float) = cur + (target - cur) * k.coerceAtMost(1f)
        fun turn(cur: Float, target: Float, k: Float): Float {
            val tau = (2 * PI).toFloat()
            var d = (target - cur) % tau
            if (d > PI) d -= tau
            if (d < -PI) d += tau
            return cur + d * k.coerceAtMost(1f)
        }
    }
}

@Composable
fun rememberHouseSim(): HouseSim {
    val context = LocalContext.current.applicationContext
    val preferences = remember(context) { context.getSharedPreferences("character-appearance", 0) }
    val sim = remember(preferences) {
        HouseSim().apply {
            color = Color(preferences.getInt("color", CharacterColors.first().color.toArgb()))
            headAccessory = HeadAccessory.fromSaved(preferences.getString("head-accessory", null))
        }
    }
    LaunchedEffect(sim.color, sim.headAccessory) {
        preferences.edit().putInt("color", sim.color.toArgb())
            .putString("head-accessory", sim.headAccessory.name).apply()
    }
    return sim
}
