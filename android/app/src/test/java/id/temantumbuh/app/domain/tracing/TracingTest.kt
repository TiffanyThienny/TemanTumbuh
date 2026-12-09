package id.temantumbuh.app.domain.tracing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TracingTest {
    private val levels = TraceLevel.ALL

    @Test
    fun everyFigureIsInsideTheSquareAndHasUniqueId() {
        val all = Figures.ALL
        assertEquals(10 + 10 + 10 + 26 + 10, all.size)
        // TT-043: every level has at least 10 drawings.
        TraceCategory.entries.forEach { c -> assertTrue(c.name, Figures.of(c).size >= 10) }
        assertEquals(all.size, all.map { it.id }.toSet().size)
        all.forEach { f ->
            f.strokes.flatten().forEach { p -> assertTrue("${f.id} $p", p.x in 0.05f..0.95f && p.y in 0.05f..0.95f) }
            f.strokes.forEach { assertTrue(f.id, it.size >= 2) }
        }
        Figures.PICTURES.forEach { assertTrue(it.id, it.strokes.size >= 2) }
    }

    @Test
    fun resampleKeepsEndsAndEvenSpacing() {
        val r = resample(listOf(P(0f, 0f), P(1f, 0f)), 0.1f)
        assertEquals(11, r.size)
        assertEquals(P(1f, 0f), r.last())
        r.zipWithNext().forEach { (a, b) -> assertEquals(0.1f, dist(a, b), 1e-4f) }
    }

    @Test
    fun tracingTheGuideExactlyScoresFullMarksAtEveryLevel() {
        Figures.ALL.forEach { f ->
            levels.forEach { lvl ->
                val s = scoreTrace(f, f.strokes, lvl)
                assertEquals("${f.id} L${lvl.number}", 100, s.total)
                assertEquals(3, s.stars)
            }
        }
    }

    @Test
    fun aTraceBesideTheLinePassesOnlyAtEasyLevels() {
        val f = Figures.LINES.first { it.id == "line_horizontal" }
        // Drawn a little below the line all the way: fine at level 1, not at level 5.
        val beside = f.strokes.map { s -> s.map { p -> P(p.x, p.y + 0.08f) } }
        scoreTrace(f, beside, TraceLevel.of(1)).let { assertTrue("L1 $it", it.total >= 85) }
        scoreTrace(f, beside, TraceLevel.of(5)).let { assertTrue("L5 $it", it.total < 65) }
    }

    @Test
    fun halfTracedGivesAboutHalfCoverage() {
        val f = Figures.LINES.first { it.id == "line_horizontal" }
        val half = listOf(listOf(P(0.15f, 0.5f), P(0.5f, 0.5f)))
        val s = scoreTrace(f, half, TraceLevel.of(2))
        assertTrue("half $s", s.coverage in 45..65)
        assertEquals(100, s.accuracy)
        assertEquals(TraceAspect.COVERAGE, s.weakest)
    }

    @Test
    fun scribblingFarFromTheLineScoresLow() {
        val f = Figures.LETTERS.first { it.id == "L" }
        val scribble = listOf(listOf(P(0.8f, 0.2f), P(0.9f, 0.3f), P(0.8f, 0.4f)))
        val s = scoreTrace(f, scribble, TraceLevel.of(1))
        assertEquals(0, s.coverage)
        assertEquals(0, s.accuracy)
        assertEquals(1, s.stars)
    }

    @Test
    fun directionIsJudgedFromLevelThreeAndIgnoredForClosedShapes() {
        val f = Figures.LINES.first { it.id == "line_vertical" }
        val backwards = f.strokes.map { it.reversed() }
        assertNull(scoreTrace(f, backwards, TraceLevel.of(2)).direction)
        assertEquals(0, scoreTrace(f, backwards, TraceLevel.of(3)).direction)
        assertTrue(scoreTrace(f, backwards, TraceLevel.of(3)).total < 85)
        val circle = Figures.SHAPES.first { it.id == "shape_circle" }
        assertEquals(100, scoreTrace(circle, circle.strokes.map { it.reversed() }, TraceLevel.of(5)).direction)
    }

    @Test
    fun strokeOrderIsJudgedFromLevelFour() {
        val t = Figures.LETTERS.first { it.id == "T" }
        val swapped = t.strokes.reversed()
        assertNull(scoreTrace(t, swapped, TraceLevel.of(3)).order)
        assertEquals(0, scoreTrace(t, swapped, TraceLevel.of(4)).order)
        assertEquals(100, scoreTrace(t, t.strokes, TraceLevel.of(4)).order)
        val house = Figures.PICTURES.first { it.id == "pic_house" }
        assertEquals(0, scoreTrace(house, house.strokes.reversed(), TraceLevel.of(5)).order)
    }

    @Test
    fun fiveLevelsEachWithTheirOwnContentAndStricterRules() {
        assertEquals(5, TraceLevel.MAX)
        assertEquals(TraceCategory.entries.toList(), TraceLevel.ALL.map { it.category })
        TraceLevel.ALL.zipWithNext().forEach { (a, b) ->
            assertTrue("L${b.number} tolerance", b.tolerance <= a.tolerance)
            assertTrue(!a.judgeDirection || b.judgeDirection)
            assertTrue(!a.judgeOrder || b.judgeOrder)
            assertTrue(a.magnet || !b.magnet)
        }
        assertEquals(TraceLevel.of(5), TraceLevel.forCategory(TraceCategory.PICTURES))
        assertEquals(5, TraceLevel.of(99).number)
    }

    @Test
    fun aLevelOpensOnlyWhenEveryEarlierLevelIsFinished() {
        assertTrue(TraceLevel.isUnlocked(1) { false })
        assertTrue(!TraceLevel.isUnlocked(2) { false })
        assertTrue(TraceLevel.isUnlocked(2) { it == 1 })
        // Level 3 needs levels 1 and 2 finished; level 5 needs all four before it.
        assertTrue(!TraceLevel.isUnlocked(3) { it == 1 })
        assertTrue(TraceLevel.isUnlocked(3) { it <= 2 })
        assertTrue(!TraceLevel.isUnlocked(5) { it != 3 })
        assertTrue(TraceLevel.isUnlocked(5) { true })
    }

    @Test
    fun liveCoverageGrowsWithInk() {
        val f = Figures.LETTERS.first { it.id == "H" }
        assertEquals(0f, coverage(f, emptyList(), 0.07f))
        val one = coverage(f, f.strokes.take(1), 0.07f)
        assertTrue(one in 0.2f..0.5f)
        assertEquals(1f, coverage(f, f.strokes, 0.07f))
    }

    @Test
    fun magnetPullsNearInkOnlyAtLevelOne() {
        val f = Figures.LINES.first { it.id == "line_horizontal" }
        val p = P(0.5f, 0.56f)
        val pulled = magnetize(f, p, TraceLevel.of(1))
        assertEquals(0.53f, pulled.y, 0.005f)
        assertEquals(p, magnetize(f, p, TraceLevel.of(2)))
        assertEquals(p, magnetize(f, p, TraceLevel.of(4)))
        assertEquals(P(0.5f, 0.9f), magnetize(f, P(0.5f, 0.9f), TraceLevel.of(1)))
    }

    @Test
    fun levelAdviceFollowsRecentScores() {
        assertEquals(LevelAdvice.SUGGEST_NEXT, levelAdvice(2, listOf(40, 90, 88, 86)))
        assertEquals(LevelAdvice.STAY, levelAdvice(5, listOf(95, 95, 95)))
        assertEquals(LevelAdvice.STAY, levelAdvice(2, listOf(90, 90)))
        assertEquals(LevelAdvice.SUGGEST_PREVIOUS, levelAdvice(3, listOf(80, 45, 30)))
        assertEquals(LevelAdvice.STAY, levelAdvice(1, listOf(30, 20)))
    }
}
