package app.casinha.feature.house

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

enum class HouseActivity { LookFridge, WashDishes, SitChair, Bath, Rest }

/** Shared geometry for interaction targets, reservations and rendering. Approaches are walkable. */
object HouseFixtures {
    val fridge = Furniture("fridge", 0.02f, 0.90f, 1.02f, 1.80f,
        1.5f, 1.08f, 1.5f, 1.08f, 0f, (-PI / 2).toFloat())
    val sink = Furniture("sink", 1.92f, 2.68f, 0.06f, 0.72f,
        2.3f, 1.05f, 2.3f, 1.05f, 0f, PI.toFloat())
    val chairs: List<Furniture> = (0 until 4).map { index ->
        val angle = PI / 4 + index * PI / 2
        val x = 2f + (0.82 * sin(angle)).toFloat()
        val z = 3f + (0.82 * cos(angle)).toFloat()
        val approaches = arrayOf(3.5f to 4.5f, 3.5f to 2.5f, 0.5f to 2.5f, 0.5f to 4.5f)
        Furniture("chair-$index", x - 0.32f, x + 0.32f, z - 0.32f, z + 0.32f,
            approaches[index].first, approaches[index].second, x, z, 0.54f, (angle + PI).toFloat())
    }
    /** Cama do quarto (ala da direita): senta na beirada, olhando para o quarto. */
    val bed = Furniture("bed", 10.6f, 12.95f, 3.55f, 5.45f,
        10.5f, 4.5f, 11.25f, 4.5f, 0.6f, (-PI / 2).toFloat())
    /** Banheira encostada no fundo do banheiro: entra e fica de frente para a câmera. */
    val bath = Furniture("bath", 8.95f, 11.05f, 0.1f, 1.0f,
        10.0f, 1.5f, 10.0f, 0.55f, 0.14f, 0f)
    val all: List<Furniture> = listOf(fridge, sink, bed, bath) + chairs
}

/**
 * Mapa da ilha, usado pela simulação (onde dá para andar) e pelo desenho (onde fica cada coisa).
 * A grade é de 1 m e os índices são os metros do mundo: a célula (i, j) cobre x ∈ [i, i+1), z ∈ [j, j+1).
 */
object HouseMap {
    const val ISLAND_X = 3.6f
    const val ISLAND_Z = 5.4f
    const val ISLAND_RX = 12.2f
    const val ISLAND_RZ = 9.4f
    const val PIER_X = 10.6f
    const val PIER_Z0 = 6.2f
    const val PIER_Z1 = 14.2f
    const val PLATFORM_Z = 15.4f

    /** Primeira célula e tamanho da grade: cobre a ilha, o píer e a plataforma. */
    const val MIN_X = -9
    const val MIN_Z = -4
    const val COLS = 25
    const val ROWS = 21

    fun islandValue(x: Float, z: Float): Float {
        val dx = (x - ISLAND_X) / ISLAND_RX
        val dz = (z - ISLAND_Z) / ISLAND_RZ
        return dx * dx + dz * dz
    }

    /** Chão firme: areia seca (sem chegar na espuma), o píer e a plataforma do fim. */
    fun walkableGround(x: Float, z: Float): Boolean =
        islandValue(x, z) < 0.86f ||
            (x in 10f..11.2f && z in 6f..14.4f) ||
            (x in 9f..12.2f && z in 14.2f..16.6f)

    /** Coqueiros: x, z, altura, inclinação (graus), semente. */
    val palms = arrayOf(
        floatArrayOf(-5.6f, 1.2f, 4.6f, 12f, 0f), floatArrayOf(-6.4f, 4.5f, 4.0f, 18f, 1f),
        floatArrayOf(-1.0f, -1.6f, 5.0f, -8f, 2f), floatArrayOf(9.2f, -1.4f, 4.4f, 15f, 3f),
        floatArrayOf(14.2f, 1.0f, 3.8f, 22f, 4f), floatArrayOf(-5.0f, 8.6f, 3.6f, 25f, 5f),
        floatArrayOf(14.4f, 6.6f, 4.2f, -14f, 6f), floatArrayOf(4.2f, -2.2f, 4.8f, 6f, 7f),
        floatArrayOf(13.4f, 9.6f, 3.4f, -20f, 8f), floatArrayOf(-3.0f, 11.8f, 3.9f, 16f, 9f),
    )

    /** Pedras na areia: x, z, raio. */
    val stones = arrayOf(
        floatArrayOf(-7.4f, 7.0f, 0.7f), floatArrayOf(-6.6f, 7.8f, 0.45f), floatArrayOf(12.4f, 8.2f, 0.6f),
        floatArrayOf(13.0f, 7.6f, 0.4f), floatArrayOf(1.6f, 12.4f, 0.5f), floatArrayOf(-2.0f, 13.0f, 0.65f),
        floatArrayOf(9.5f, -2.2f, 0.8f), floatArrayOf(-7.2f, 1.5f, 0.9f),
    )

    /** Canteiros de flores: x, z, quantidade de flores. */
    val flowerBeds = arrayOf(
        floatArrayOf(-4.7f, 6.3f, 3f), floatArrayOf(-0.6f, 7.0f, 2f), floatArrayOf(-4.9f, 2.0f, 2f),
        floatArrayOf(8.6f, 6.6f, 2f), floatArrayOf(12.7f, 6.5f, 3f),
    )

    fun cellOf(v: Float) = floor(v).toInt()

    /** Células ocupadas fora da casa: piscina, pedras, coqueiros, guarda-sol e espreguiçadeiras. */
    val outdoorBlocked: Set<Pair<Int, Int>> = buildSet {
        for (i in -5..-1) for (j in 2..6) add(i to j)          // piscina e borda
        for (i in -5..-2) add(i to 1)                          // pedras da cascata
        for (p in palms) add(cellOf(p[0]) to cellOf(p[1]))
        for (s in stones) add(cellOf(s[0]) to cellOf(s[1]))
        for (f in flowerBeds) add(cellOf(f[0]) to cellOf(f[1]))
        add(5 to 9)                                            // guarda-sol
        for (i in intArrayOf(4, 6)) for (j in 8..9) add(i to j) // espreguiçadeiras
        add(11 to 15); add(9 to 14)                            // caixa térmica e vaso da plataforma
    }

    /** Móveis da ala nova (banheiro e quarto). */
    val wingBlocked: Set<Pair<Int, Int>> = buildSet {
        add(9 to 0); add(10 to 0)                              // banheira
        add(12 to 0)                                           // vaso
        add(12 to 1)                                           // pia com espelho
        add(8 to 2)                                            // vaso de planta do banheiro
        for (j in 3..5) add(8 to j)                            // guarda-roupa
        for (i in 11..12) for (j in 3..5) add(i to j)          // cama e criados-mudos
    }

    private fun key(i: Int, j: Int): Long = ((i + 1000).toLong() shl 20) or (j + 1000).toLong()

    /** Paredes na fronteira x = i (entre a célula i-1 e a i), na linha j. */
    private val wallsX: Set<Long> = buildSet {
        for (j in 0..5) { add(key(0, j)); add(key(8, j)); add(key(13, j)) }
    }

    /** Paredes na fronteira z = j (entre a célula j-1 e a j), na coluna i. */
    private val wallsZ: Set<Long> = buildSet {
        for (i in 0..12) add(key(i, 0))                         // fundo da casa e da ala
        for (i in intArrayOf(8, 10, 11, 12)) add(key(i, 3))      // banheiro × quarto, porta na coluna 9
    }

    /** Passo ortogonal de uma célula para a vizinha sem atravessar parede. */
    fun open(i: Int, j: Int, ni: Int, nj: Int): Boolean = when {
        ni == i + 1 && nj == j -> key(ni, j) !in wallsX
        ni == i - 1 && nj == j -> key(i, j) !in wallsX
        nj == j + 1 && ni == i -> key(i, nj) !in wallsZ
        nj == j - 1 && ni == i -> key(i, j) !in wallsZ
        else -> false
    }
}
