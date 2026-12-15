package app.casinha.feature.house

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class HouseActivity { LookFridge, WashDishes, SitChair }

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
    val all: List<Furniture> = listOf(fridge, sink) + chairs
}
