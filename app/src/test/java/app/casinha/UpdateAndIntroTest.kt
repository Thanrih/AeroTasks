package app.casinha

import app.casinha.data.update.GhAsset
import app.casinha.data.update.GhRelease
import app.casinha.data.update.UpdateChecker
import app.casinha.feature.intro.pose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateAndIntroTest {
    private fun rel(tag: String, draft: Boolean = false) = GhRelease(
        tag, page = "https://example.test/$tag", draft = draft,
        assets = listOf(GhAsset("AeroTasks-${tag.removePrefix("v")}.apk", "https://example.test/$tag.apk", 11_000_000)),
    )

    @Test fun readsBuildNumbers() {
        assertEquals(8, UpdateChecker.buildOf("v0.2.0-build.8"))
        assertEquals(12, UpdateChecker.buildOf("0.2.0-build.12"))
        assertNull(UpdateChecker.buildOf("0.2.0"))
    }

    @Test fun picksHighestPublishedBuild() {
        val u = UpdateChecker.pickLatest(listOf(rel("v0.2.0-build.8"), rel("v0.2.0-build.10", draft = true), rel("v0.2.0-build.9"), rel("nightly")))!!
        assertEquals(9, u.build)
        assertEquals("0.2.0-build.9", u.version)
        assertTrue(u.apkUrl!!.endsWith(".apk"))
        assertNull(UpdateChecker.pickLatest(emptyList()))
    }

    @Test fun introHopsInAndSettlesInTheCenter() {
        val start = pose(0f, 500f)
        assertEquals(500f, start.x, 0.01f)
        assertTrue(pose(250f + 260f, 500f).lift > 100f)      // alto no meio do 1º pulo
        val end = pose(3700f, 500f)
        assertEquals(0f, end.x, 0.01f)
        assertEquals(0f, end.lift, 0.01f)
        assertEquals(1f, end.sy, 0.01f)                        // já assentou
        assertTrue(pose(2060f, 500f).sy < 0.85f)               // amasso no pouso
    }
}
