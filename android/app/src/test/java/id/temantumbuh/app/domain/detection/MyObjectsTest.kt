package id.temantumbuh.app.domain.detection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** TT-035: prototype, matching, stability and naming rules of "Benda Kesayanganku". */
class MyObjectsTest {
    private val cup = ObjectPrototype("cup", "Gelas Biru", floatArrayOf(1f, 0f, 0f))
    private val doll = ObjectPrototype("doll", "Boneka", floatArrayOf(0f, 1f, 0f))

    @Test fun prototypeIsTheNormalisedMeanOfNormalisedEmbeddings() {
        val p = prototypeOf(listOf(floatArrayOf(2f, 0f), floatArrayOf(0f, 4f)))
        assertNotNull(p)
        p!!
        assertEquals(0.7071f, p[0], 1e-3f)
        assertEquals(0.7071f, p[1], 1e-3f)
        assertNull(prototypeOf(emptyList()))
        assertNull(prototypeOf(listOf(floatArrayOf(1f), floatArrayOf(1f, 2f))))
    }

    @Test fun cosineHandlesZeroAndMismatchedVectors() {
        assertEquals(1f, cosineSimilarity(floatArrayOf(3f, 0f), floatArrayOf(1f, 0f)), 1e-6f)
        assertEquals(0f, cosineSimilarity(floatArrayOf(0f, 0f), floatArrayOf(1f, 0f)), 1e-6f)
        assertEquals(0f, cosineSimilarity(floatArrayOf(1f), floatArrayOf(1f, 0f)), 1e-6f)
    }

    @Test fun matchNeedsThresholdAndMargin() {
        val clear = matchObject(floatArrayOf(0.95f, 0.1f, 0f), listOf(cup, doll))
        assertEquals("cup", clear.id)
        assertEquals("Gelas Biru", clear.name)
        // Halfway between the two objects: above the threshold for neither / no margin.
        assertNull(matchObject(floatArrayOf(1f, 1f, 0f), listOf(cup, doll)).id)
        // Far from everything.
        assertNull(matchObject(floatArrayOf(0f, 0f, 1f), listOf(cup, doll)).id)
        assertNull(matchObject(floatArrayOf(1f, 0f, 0f), emptyList()).id)
        // One taught object: only the threshold applies.
        assertEquals("cup", matchObject(floatArrayOf(1f, 0.2f, 0f), listOf(cup)).id)
    }

    @Test fun announcesAfterStableTimeOnceAndAgainAfterALongUnknownGap() {
        val s = StableMatchAnnouncement()
        s.observe("cup", 0)
        s.observe("cup", 399)
        assertNull(s.pending)
        s.observe("cup", 400)
        assertEquals("cup", s.pending)
        s.spoken("cup")
        s.observe("cup", 600)
        assertNull(s.pending)
        // A short unknown flicker does not make it speak again.
        s.observe(null, 700)
        s.observe("cup", 900)
        s.observe("cup", 1_400)
        assertNull(s.pending)
        // Unknown for 1.5 s, then back: spoken again.
        s.observe(null, 1_500)
        s.observe(null, 2_200)
        s.observe(null, 3_000)
        s.observe("cup", 3_100)
        s.observe("cup", 3_500)
        assertEquals("cup", s.pending)
    }

    @Test fun unknownIsNeverAnnounced() {
        val s = StableMatchAnnouncement()
        s.observe(null, 0)
        s.observe(null, 5_000)
        assertNull(s.pending)
    }

    @Test fun nameRules() {
        assertEquals(MyObjectRules.NameError.EMPTY, MyObjectRules.nameError("  ", emptyList()))
        assertEquals(MyObjectRules.NameError.TOO_LONG, MyObjectRules.nameError("x".repeat(31), emptyList()))
        assertEquals(MyObjectRules.NameError.DUPLICATE, MyObjectRules.nameError("boneka ", listOf("Boneka")))
        assertNull(MyObjectRules.nameError("Boneka Kelinci", listOf("Boneka")))
    }

    @Test fun childFriendlyLines() {
        assertEquals("Wah, ini Boneka Kelinci!", myObjectAnnouncement(" Boneka Kelinci ", "id"))
        assertEquals("Look, it's Teddy!", myObjectAnnouncement("Teddy", "en"))
    }
}
