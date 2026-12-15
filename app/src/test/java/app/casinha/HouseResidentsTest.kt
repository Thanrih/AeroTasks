package app.casinha

import app.casinha.data.AvatarTone
import app.casinha.data.Member
import app.casinha.feature.house.HouseSim
import org.junit.Assert.*
import org.junit.Test

class HouseResidentsTest {
    private val me = Member("jo", "Jo", AvatarTone.Blue)
    private val ana = Member("ana", "Ana", AvatarTone.Peach)
    private val leo = Member("leo", "Léo", AvatarTone.Mint)

    @Test fun rosterControlsCountAndPreservesExistingCharacters() {
        val house = HouseSim()
        house.setMembers(listOf(me, ana, leo, ana), me.id)
        assertEquals(3, house.residents.size)
        assertSame(house, house.residents.first())
        val anaActor = house.residents[1]
        val leoActor = house.residents[2]
        assertNotEquals(anaActor.color, leoActor.color)
        assertEquals(3, house.residents.map { it.x to it.z }.distinct().size)
        house.residents.forEach { assertFalse(it.isBlocked(it.x.toInt(), it.z.toInt())) }

        house.setMembers(listOf(me, ana), me.id)
        assertEquals(2, house.residents.size)
        assertSame(anaActor, house.residents[1])
        house.setMembers(emptyList(), me.id)
        assertTrue(house.residents.isEmpty())
    }

    @Test fun companionsMoveIndependentlyAndReactToTouches() {
        val house = HouseSim()
        house.setMembers(listOf(me, ana, leo), me.id)
        val companion = house.residents[1]
        val start = companion.x to companion.z
        repeat(300) { house.tick(1_000_000_000L + it * 16_666_667L) }
        assertNotEquals(start, companion.x to companion.z)
        companion.tapCharacter()
        house.tick(6_100_000_000L)
        assertTrue(companion.happy)
        assertFalse(house.happy)
    }
}
