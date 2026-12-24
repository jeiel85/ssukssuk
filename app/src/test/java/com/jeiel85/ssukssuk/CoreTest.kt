package com.jeiel85.ssukssuk

import com.jeiel85.ssukssuk.core.Growing
import com.jeiel85.ssukssuk.core.Patch
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class CoreTest {
    private val patches = (1..30).map { Patch(it) }
    private fun Growing.lying() = IntArray(patch.cells) { at(it) }
    private val rock = Growing.ROCK

    /**
     * One line pushed toward its first cell, worked out here without the game's help: runs between rocks close up, and from the resting side on
     * two of a size that come to lie together become one of the next, each thing only once.
     */
    private fun pushed(line: List<Int>): List<Int> {
        val out = ArrayList<Int>(); var run = ArrayList<Int>()
        fun close(length: Int) { val made = ArrayList<Int>(); var i = 0
            while (i < run.size) { if (i + 1 < run.size && run[i] == run[i + 1] && run[i] < Patch.TOP) { made += run[i] + 1; i += 2 } else { made += run[i]; i++ } }
            out += made; repeat(length - made.size) { out += 0 }; run = ArrayList() }
        var length = 0
        for (s in line) { if (s == rock) { close(length); out += rock; length = 0 } else { length++; if (s != 0) run += s } }
        close(length)
        return out
    }
    private fun lines(side: Int, way: Int) = (0 until side).map { k -> (0 until side).map { i -> when (way) { Patch.UP -> i * side + k; Patch.DOWN -> (side - 1 - i) * side + k; Patch.LEFT -> k * side + i; else -> k * side + side - 1 - i } } }

    @Test fun `every patch starts with two seeds, asks for more as the numbers go up, and is the same each time`() {
        for (patch in patches) {
            val g = Growing(patch); val lying = g.lying()
            assertEquals(2, lying.count { it == 1 }); assertEquals(if (patch.rock >= 0) 1 else 0, lying.count { it == rock }); assertEquals(patch.cells - 2 - (if (patch.rock >= 0) 1 else 0), lying.count { it == 0 })
            assertArrayEquals(lying, Growing(Patch(patch.number)).lying()); assertEquals(0, g.count); assertFalse(g.done); assertEquals(1, g.best)
            assertTrue(patch.goal in 4..Patch.TOP); assertTrue(patch.side in 4..5)
            if (patch.rock >= 0) { assertEquals(rock, g.at(patch.rock)); val x = patch.rock % patch.side; val y = patch.rock / patch.side; assertFalse("a rock in a corner", (x == 0 || x == patch.side - 1) && (y == 0 || y == patch.side - 1)) }
            if (patch.number < 8) assertEquals(-1, patch.rock)
        }
        assertEquals(4, patches[0].goal); assertTrue(patches.zipWithNext().take(14).all { (a, b) -> a.goal <= b.goal }); assertEquals(Patch.TOP, patches.maxOf { it.goal })
        assertTrue(patches.any { it.side == 5 }); assertTrue(patches.count { it.rock >= 0 } >= 5)
    }

    @Test fun `a push slides every line to rest and joins two of a size once`() {
        var pushes = 0; var refused = 0; var joined = 0
        for (patch in patches.filter { it.number % 3 != 1 }) {
            val g = Growing(patch); val random = Random(patch.number)
            repeat(260) {
                if (g.done) return@repeat
                val way = random.nextInt(4); val was = g.lying(); val count = g.count
                // What the patch should look like before the new seed comes up.
                val want = was.copyOf(); for (line in lines(patch.side, way)) { val made = pushed(line.map { was[it] }); for ((i, cell) in line.withIndex()) want[cell] = made[i] }
                val moves = !want.contentEquals(was); assertEquals("patch ${patch.number} push $way", moves, g.can(way))
                val made = g.push(way)
                if (!moves) { refused++; assertNull(made); assertArrayEquals(was, g.lying()); assertEquals(count, g.count); return@repeat }
                pushes++; assertEquals(count + 1, g.count); assertEquals(way, made!!.way); joined += made.grown.size
                // Every thing that was there has its slide, from its cell, and those that became one share where they went.
                assertEquals(was.indices.filter { was[it] in 1 until rock }.toSet(), made.slides.map { it.from }.toSet()); assertEquals(made.slides.size, made.slides.map { it.id }.toSet().size)
                for (s in made.slides) { assertEquals(was[s.from], s.size); if (s.into < 0) assertEquals(s.size, want[s.to]) else { assertEquals(s.size + 1, want[s.to]); assertEquals(2, made.slides.count { it.into == s.into && it.to == s.to }) } }
                for ((id, cell, size) in made.grown) { assertEquals(size, want[cell]); assertEquals(2, made.slides.count { it.into == id }) }
                // Then one seed or sprout on a cell that was empty, unless the patch was done; and the wind only when nothing could move.
                val now = want.copyOf(); made.sown?.let { (_, cell, size) -> assertEquals(0, want[cell]); assertTrue(size in 1..2); now[cell] = size }
                if (g.done) assertNull(made.sown) else assertNotNull(made.sown)
                if (made.swept.isNotEmpty()) { val least = now.filter { it in 1 until rock }.min(); assertEquals(now.indices.filter { now[it] == least }, made.swept); assertEquals(least, made.sweptSize); for (cell in made.swept) now[cell] = 0 } else assertEquals(0, made.sweptSize)
                assertArrayEquals("patch ${patch.number} after push $way", now, g.lying())
                if (!g.done) assertTrue("nothing can move", (0..3).any { g.can(it) })
            }
            assertNull(g.push(-1)); assertNull(g.push(4))
        }
        assertTrue("$pushes pushes, $refused refused, $joined joined", pushes > 2000 && refused > 100 && joined > 800)
    }

    @Test fun `the rock never moves and nothing slides past it`() {
        for (patch in patches.filter { it.rock >= 0 }) {
            val g = Growing(patch); val random = Random(5L + patch.number)
            repeat(200) { if (!g.done) { val made = g.push(random.nextInt(4)); assertEquals(rock, g.at(patch.rock)); assertEquals(-1, g.id(patch.rock))
                if (made != null) for (s in made.slides) { val a = minOf(s.from, s.to); val b = maxOf(s.from, s.to); val step = if (b - a < patch.side && a / patch.side == b / patch.side) 1 else patch.side; assertTrue((a..b step step).none { it == patch.rock }) } } }
        }
    }

    @Test fun `when nothing can move the wind takes the smallest things, and there is always a push to make`() {
        var winds = 0
        for (patch in patches) {
            // Pushing two ways only fills a patch quickly.
            val g = Growing(patch); var turn = 0
            while (!g.done && turn < 3000) {
                val made = g.push(if (turn % 2 == 0) Patch.DOWN else Patch.LEFT) ?: g.push(Patch.RIGHT) ?: g.push(Patch.UP)
                assertNotNull("patch ${patch.number} turn $turn: no push moves anything", made); turn++
                if (made!!.swept.isNotEmpty()) { winds++; assertTrue(made.swept.all { g.at(it) == 0 }) }
            }
            assertEquals(g.winds, Growing(patch, g.log).winds)
        }
        assertTrue("the wind came $winds times", winds >= 5)
    }

    @Test fun `help grows what every patch asks for`() {
        val told = StringBuilder()
        for (patch in patches) {
            val g = Growing(patch)
            while (!g.done && g.count < 1500) { val way = g.hint()!!; assertTrue(g.can(way)); assertNotNull(g.push(way)) }
            told.append("${patch.number}:${patch.side}/${patch.goal}${if (patch.rock >= 0) "r" else ""} ${g.count}p ${g.winds}w; ")
            assertTrue("patch ${patch.number}: after ${g.count} pushes the largest is ${g.best} of ${patch.goal}", g.done); assertEquals(patch.goal, g.best)
            assertNull(g.hint()); for (way in 0..3) { assertFalse(g.can(way)); assertNull(g.push(way)) }
        }
        println(told)
    }

    @Test fun `taking back returns the patch push by push`() {
        val patch = patches[8]; val g = Growing(patch); val seen = ArrayList<Pair<List<Int>, String>>()
        assertFalse(g.undo())
        repeat(40) { seen += g.lying().toList() to g.log; g.push(g.hint()!!) }
        for (was in seen.reversed()) { assertTrue(g.undo()); assertEquals(was, g.lying().toList() to g.log) }
        assertFalse(g.undo()); assertEquals(0, g.count)
    }

    @Test fun `a patch comes back from its log, and a log that could not have been played is not used`() {
        val patch = patches[4]; val g = Growing(patch)
        repeat(30) { g.push(g.hint()!!) }
        val back = Growing(patch, g.log)
        assertEquals(g.log, back.log); assertArrayEquals(g.lying(), back.lying()); assertEquals(30, back.count); assertEquals((0 until patch.cells).map { g.id(it) }, (0 until patch.cells).map { back.id(it) })
        assertTrue(g.log.all { it in "urdl" })
        val fresh = Growing(patch); val still = (0..3).firstOrNull { !fresh.can(it) }
        for (bad in listOfNotNull("x", "U", "u,d", "${g.log}q", " ", still?.let { "${Patch.LETTERS[it]}" })) { val made = Growing(patch, bad); assertEquals("log $bad", "", made.log); assertArrayEquals(fresh.lying(), made.lying()) }
        val whole = Growing(patch); while (!whole.done) whole.push(whole.hint()!!)
        assertTrue(Growing(patch, whole.log).done); assertEquals("", Growing(patch, whole.log + "u").log)
    }
}
