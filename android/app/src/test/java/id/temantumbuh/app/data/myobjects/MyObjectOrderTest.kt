package id.temantumbuh.app.data.myobjects

import id.temantumbuh.app.domain.detection.MyObjectRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MyObjectOrderTest {
    private fun o(id: String, at: Long) = MyObject(id, id, emptyList(), at)

    @Test
    fun galleryShowsNewestAddedFirst() {
        val stored = listOf(o("a", 100), o("b", 300), o("c", 200))
        assertEquals(listOf("b", "c", "a"), newestFirst(stored).map { it.id })
    }

    @Test
    fun equalTimesKeepTheLaterAddedOneFirst() {
        // Objects saved before createdAt was read have 0: the store order (oldest first) decides.
        val stored = listOf(o("old", 0), o("new", 0))
        assertEquals(listOf("new", "old"), newestFirst(stored).map { it.id })
    }

    @Test
    fun moreThanTwentyObjectsAreAllowed() {
        assertTrue(MyObjectRules.MAX_OBJECTS > 20)
    }
}
