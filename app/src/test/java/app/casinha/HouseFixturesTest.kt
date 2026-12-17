package app.casinha

import app.casinha.data.AvatarTone
import app.casinha.data.Member
import app.casinha.feature.house.HouseActivity
import app.casinha.feature.house.HouseFixtures
import app.casinha.feature.house.HouseSim
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class HouseFixturesTest {
    private class Clock(val house: HouseSim) {
        private var now = 1_000_000_000L
        init { house.tick(now) }
        fun frame() { now += 16_666_667L; house.tick(now) }
        fun advance(seconds: Float) { repeat((seconds * 60).toInt()) { frame() } }
        fun until(condition: () -> Boolean) {
            repeat(1500) { if (condition()) return; frame() }
            fail("Interaction did not reach the expected state")
        }
    }

    @Test fun everyFixtureHasAnUnblockedApproach() {
        val house = HouseSim()
        HouseFixtures.all.forEach {
            assertFalse(it.id, house.isBlocked(it.approachX.toInt(), it.approachZ.toInt()))
        }
    }

    @Test fun fridgeOpensOnlyAfterArrivalAndClosesWhenInterrupted() {
        val house = HouseSim(); val clock = Clock(house)
        house.tapFixture("fridge")
        assertNull(house.activity)
        assertEquals(0f, house.fridgeDoor.x, 0f)
        clock.until { house.activity == HouseActivity.LookFridge }
        clock.advance(0.5f)
        assertTrue(house.fridgeDoor.x > 0.7f)
        house.tapFloor(3.5f, 5.5f)
        assertNull(house.activity)
        clock.advance(0.7f)
        assertTrue(house.fridgeDoor.x < 0.15f)
        assertFalse(house.reservesFixture("fridge"))
    }

    @Test fun washingUsesTheSinkThenTurnsOffAndReleasesIt() {
        val house = HouseSim(); val clock = Clock(house)
        house.tapFixture("sink")
        assertFalse(house.washingDishes)
        clock.until { house.activity == HouseActivity.WashDishes }
        assertTrue(house.washingDishes)
        assertEquals(2.3f, house.x, 0.01f)
        clock.until { house.activity == null }
        assertFalse(house.washingDishes)
        assertFalse(house.reservesFixture("sink"))
    }

    @Test fun eachChairCanBeReachedSeatedAndExited() {
        for (chair in HouseFixtures.chairs) {
            val house = HouseSim(); val clock = Clock(house)
            house.tapFixture(chair.id)
            clock.until {
                house.activity == HouseActivity.SitChair && house.sitting &&
                    abs(house.x - chair.spotX) < 0.01f && abs(house.z - chair.spotZ) < 0.01f
            }
            clock.advance(0.2f)
            assertEquals(chair.spotY, house.y, 0.02f)
            house.tapFloor(3.5f, 5.5f)
            clock.until { !house.reservesFixture(chair.id) }
            assertFalse(house.sitting)
            assertEquals(0f, house.y, 0.01f)
        }
    }

    @Test fun walksFromTheLivingRoomToTheBathAndTheBedAroundTheWalls() {
        for ((id, activity) in listOf("bath" to HouseActivity.Bath, "bed" to HouseActivity.Rest)) {
            val house = HouseSim(); val clock = Clock(house)
            house.tapFixture(id)
            clock.until { house.activity == activity && house.sitting }
            assertTrue(house.x > 8f)
        }
    }

    @Test fun walksOutToTheEndOfThePierButNotIntoTheSea() {
        val house = HouseSim(); val clock = Clock(house)
        house.tapFloor(10.5f, 15.5f)
        clock.until { house.z > 15f }
        house.tapFloor(20.5f, 2.5f)
        clock.advance(1f)
        assertTrue(house.z > 15f)
    }

    @Test fun aReservedObjectCannotBeUsedByAnotherResident() {
        val house = HouseSim()
        house.setMembers(listOf(Member("jo", "Jo", AvatarTone.Blue), Member("ana", "Ana", AvatarTone.Peach)), "jo")
        house.tapFixture("sink")
        val other = house.residents[1]
        other.tapFixture("sink")
        assertTrue(house.reservesFixture("sink"))
        assertFalse(other.reservesFixture("sink"))
        house.tapFloor(3.5f, 5.5f)
        other.tapFixture("sink")
        assertTrue(other.reservesFixture("sink"))
    }

    @Test fun canMoveBetweenChairAndSofaWithoutLosingTheSeatReservation() {
        val house = HouseSim(); val clock = Clock(house)
        house.tapFixture("chair-0")
        clock.until { house.activity == HouseActivity.SitChair && abs(house.y - 0.54f) < 0.01f }
        clock.advance(0.5f)
        house.tapSofa()
        clock.until { house.sitting && house.x > 7f && abs(house.y - 0.56f) < 0.01f }
        assertNotNull(house.sofaSlot)
        house.tapFixture("chair-1")
        clock.until { house.activity == HouseActivity.SitChair && house.x < 3f }
        assertNull(house.sofaSlot)
    }
}
