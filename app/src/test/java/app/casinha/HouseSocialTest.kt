package app.casinha

import app.casinha.data.AvatarTone
import app.casinha.data.Member
import app.casinha.feature.house.HouseSim
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class HouseSocialTest {
    private val members = listOf(
        Member("jo", "Jo", AvatarTone.Blue),
        Member("ana", "Ana", AvatarTone.Peach),
        Member("leo", "Léo", AvatarTone.Mint),
    )
    private class Clock(val house: HouseSim) {
        private var now = 1_000_000_000L
        init { house.tick(now) }
        fun frame() { now += 16_666_667L; house.tick(now) }
        fun advance(seconds: Float) { repeat((seconds * 60).toInt()) { frame() } }
        fun until(condition: () -> Boolean) {
            repeat(1500) { if (condition()) return; frame() }
            fail("Simulation did not reach the expected state")
        }
    }
    private fun house() = HouseSim().apply { setMembers(members, "jo") }

    @Test fun sofaConversationUsesTwoSeparateSeatsAndReleasesThem() {
        val house = house(); val clock = Clock(house)
        assertTrue(house.social.start(true))
        clock.until { house.social.chatting }
        val seated = house.residents.filter { it.sofaSlot != null }
        assertEquals(2, seated.size)
        assertEquals(setOf(0, 1), seated.map { it.sofaSlot }.toSet())
        assertTrue(seated.all { it.sitting && abs(it.y - 0.56f) < 0.01f })
        assertTrue(abs(seated[0].z - seated[1].z) > 1f)
        assertEquals(1, seated.count { it.speaking })
        assertTrue(seated.any { it.bubbleEmoji in 0..11 })
        clock.until { !house.social.active }
        clock.advance(1.2f)
        assertTrue(house.residents.all { it.sofaSlot == null && !it.socialBusy })
    }

    @Test fun standingConversationAlternatesSpeakersWithinOneTopic() {
        val house = house(); val clock = Clock(house)
        assertTrue(house.social.start(false))
        clock.until { house.social.chatting }
        val firstSpeaker = house.residents.single { it.speaking }
        val topic = firstSpeaker.bubbleEmoji / 3
        assertTrue(house.residents.all { it.sofaSlot == null })
        clock.advance(1.9f)
        val nextSpeaker = house.residents.single { it.speaking }
        assertNotSame(firstSpeaker, nextSpeaker)
        assertEquals(topic, nextSpeaker.bubbleEmoji / 3)
        assertSame(nextSpeaker, firstSpeaker.socialPartner)
    }

    @Test fun walkingCommandInterruptsConversationAndRespectsCooldown() {
        val house = house(); val clock = Clock(house)
        house.social.start(false)
        clock.until { house.social.chatting }
        house.residents.first { it.socialBusy }.tapFloor(3.5f, 5.5f)
        assertFalse(house.social.active)
        assertTrue(house.residents.none { it.speaking || it.socialBusy })
        clock.advance(7f)
        assertFalse(house.social.active)
    }

    @Test fun rosterChangeCancelsConversationAndSingleResidentNeverTalksAlone() {
        val house = house(); val clock = Clock(house)
        house.social.start(true)
        clock.until { house.social.chatting }
        house.setMembers(members.take(1), "jo")
        assertFalse(house.social.active)
        clock.advance(40f)
        assertFalse(house.social.active)
        assertEquals(1, house.residents.size)
    }

    @Test fun sofaNeverReservesMoreThanTwoSeats() {
        val house = house()
        house.residents.forEach { it.tapSofa() }
        assertEquals(2, house.residents.count { it.sofaSlot != null })
        assertEquals(2, house.residents.mapNotNull { it.sofaSlot }.distinct().size)
    }

    @Test fun interruptingSeatHopDoesNotTeleportTheCharacter() {
        val house = house(); val clock = Clock(house)
        house.social.start(true)
        clock.until { house.residents.any { it.sitting && it.y in 0.05f..0.45f } }
        val actor = house.residents.first { it.sitting && it.y in 0.05f..0.45f }
        val before = floatArrayOf(actor.x, actor.y, actor.z)
        actor.tapFloor(3.5f, 5.5f)
        clock.frame()
        assertTrue(abs(actor.x - before[0]) < 0.15f)
        assertTrue(abs(actor.y - before[1]) < 0.15f)
        assertTrue(abs(actor.z - before[2]) < 0.15f)
        clock.advance(2f)
        assertNull(actor.sofaSlot)
        assertFalse(house.social.active)
    }
}
