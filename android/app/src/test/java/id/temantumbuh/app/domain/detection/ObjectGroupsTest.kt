package id.temantumbuh.app.domain.detection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObjectGroupsTest {
    @Test
    fun everyModelLabelIsInExactlyOneGroup() {
        assertEquals(80, CocoLabels.all.size)
        CocoLabels.all.forEach { assertNotNull(it.english, ObjectGroups.groupOf(it)) }
        val grouped = ObjectGroups.grouped()
        assertEquals(80, grouped.sumOf { it.second.size })
        assertEquals(CocoLabels.all.toSet(), grouped.flatMap { it.second }.toSet())
        assertTrue(grouped.all { it.second.isNotEmpty() })
    }
}
