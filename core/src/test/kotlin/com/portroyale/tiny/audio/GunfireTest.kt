package com.portroyale.tiny.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Other people's guns: nearer is louder, and no ship is heard more often than she could load. */
class GunfireTest {

    private val gunfire = Gunfire().also { it.update(10f) }

    /** One broadside every [everySeconds] of real time for a minute; answers how many were heard. */
    private fun heard(everySeconds: Float): Int {
        var count = 0
        repeat((60f / everySeconds).toInt()) {
            if (gunfire.volumeOf("the Raven", 100f) > 0f) count++
            gunfire.update(everySeconds)
        }
        return count
    }

    @Test
    fun `nearer is louder, and far enough off there is nothing`() {
        val volumes = listOf(0f, 60f, 150f, 300f, 399f).map { gunfire.volumeOf(it, it).also { gunfire.update(1f) } }
        assertEquals(volumes[0], volumes[1], "near enough is near enough")
        for ((near, far) in volumes.drop(1).zipWithNext()) assertTrue(near > far && far > 0f, "$volumes")
        assertEquals(0f, gunfire.volumeOf("far off", 400f))
        assertTrue(volumes[0] < 1f, "louder than the player's own")
    }

    @Test
    fun `at ordinary speed every broadside is heard, at twice the speed every other, at five times one in five`() {
        assertEquals(15, heard(4f))
        assertEquals(15, heard(2f))
        assertEquals(15, heard(0.8f))
    }

    @Test
    fun `two ships are heard one after the other, but not on top of each other`() {
        assertTrue(gunfire.volumeOf("the Raven", 50f) > 0f)
        assertEquals(0f, gunfire.volumeOf("the Lion", 50f))
        gunfire.update(0.2f)
        assertTrue(gunfire.volumeOf("the Lion", 50f) > 0f)
    }
}
