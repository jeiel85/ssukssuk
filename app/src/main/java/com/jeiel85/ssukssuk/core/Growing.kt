package com.jeiel85.ssukssuk.core

import kotlin.random.Random

/** One thing sliding at a push: thing [id] of [size] goes from cell [from] to cell [to], and [into] is the thing it becomes one with there, or -1. */
class Slide(val id: Int, val size: Int, val from: Int, val to: Int, val into: Int)

/**
 * What a push did: the [slides] of everything that was on the patch (also of what stayed where it was), the things [grown] by two meeting
 * (each as its new id, its cell and its size), the seed or sprout that came up ([sown]: id, cell, size), and, when nothing could move after that,
 * the cells the wind [swept] bare and the size of the things it took from them ([sweptSize], 0 when it did not come).
 */
class Pushed(val way: Int, val slides: List<Slide>, val grown: List<Triple<Int, Int, Int>>, val sown: Triple<Int, Int, Int>?, val swept: List<Int>, val sweptSize: Int)

/** One patch being played: the pushes made so far. [log] is an earlier [Growing.log]: one letter a push, u r d l. */
class Growing(val patch: Patch, log: String = "") {
    private val side = patch.side
    /** The size of the thing on every cell: 0 for none, [ROCK] for the rock. */
    private val size = IntArray(patch.cells)
    /** The number of the thing on every cell, or -1: every thing that comes up or grows gets a new one. */
    private val ids = IntArray(patch.cells)
    private var next = 0
    private val pushes = StringBuilder()
    /** How often the wind swept the smallest things away because nothing could move. */
    var winds = 0; private set

    init {
        reset()
        if (!log.all { letter -> Patch.LETTERS.indexOf(letter).let { it >= 0 && push(it) != null } }) reset()
    }

    fun at(cell: Int) = size[cell]
    fun id(cell: Int) = ids[cell]
    val log get() = pushes.toString()
    val count get() = pushes.length
    /** The largest thing on the patch. */
    val best get() = size.maxOf { if (it == ROCK) 0 else it }
    val done get() = best >= patch.goal

    /** The cells of each line in the order things slide along it when pushed [way]: the first is where they come to rest. */
    private fun lines(way: Int) = (0 until side).map { k -> (0 until side).map { i -> when (way) { Patch.UP -> i * side + k; Patch.DOWN -> (side - 1 - i) * side + k; Patch.LEFT -> k * side + i; else -> k * side + side - 1 - i } } }

    /** Whether a push [way] would move anything. */
    fun can(way: Int): Boolean {
        if (done || way !in Patch.UP..Patch.LEFT) return false
        for (line in lines(way)) for (i in 1 until line.size) {
            val s = size[line[i]]; if (s == 0 || s == ROCK) continue
            val before = size[line[i - 1]]
            if (before == 0 || (before == s && s < Patch.TOP)) return true
        }
        return false
    }

    /** Pushes everything [way]. Null when nothing would move, or the patch is done. */
    fun push(way: Int): Pushed? {
        if (!can(way)) return null
        val slides = ArrayList<Slide>(); val grown = ArrayList<Triple<Int, Int, Int>>()
        for (line in lines(way)) {
            // Along the line from the side things rest against: [rest] is the next free cell, [last] the cell of the last thing set down, if it can still take one of its kind.
            var rest = 0; var last = -1
            val was = line.map { size[it] to ids[it] }
            for (cell in line) { if (size[cell] != ROCK) { size[cell] = 0; ids[cell] = -1 } }
            for ((i, cell) in line.withIndex()) {
                val (s, id) = was[i]
                if (s == 0) continue
                // Nothing slides past the rock: what comes after it rests against it.
                if (s == ROCK) { rest = i + 1; last = -1; continue }
                if (last >= 0 && size[line[last]] == s && s < Patch.TOP) {
                    val made = next++; slides += Slide(id, s, cell, line[last], made)
                    // The one that lay there already is part of the new thing too.
                    val k = slides.indexOfFirst { it.to == line[last] && it.into < 0 && it.id == ids[line[last]] }; slides[k] = slides[k].let { Slide(it.id, it.size, it.from, it.to, made) }
                    size[line[last]] = s + 1; ids[line[last]] = made; grown += Triple(made, line[last], s + 1); last = -1
                } else { size[line[rest]] = s; ids[line[rest]] = id; slides += Slide(id, s, cell, line[rest], -1); last = rest; rest++ }
            }
        }
        pushes.append(Patch.LETTERS[way])
        val sown = if (done) null else sow()
        // When the patch is full and no two neighbours are alike, the wind takes the smallest things, so that there is always a push to make.
        val swept = ArrayList<Int>(); var sweptSize = 0
        if (!done && (Patch.UP..Patch.LEFT).none { can(it) }) {
            winds++
            val least = size.filter { it in 1 until ROCK }.min()
            sweptSize = least
            for (cell in size.indices) if (size[cell] == least) { size[cell] = 0; ids[cell] = -1; swept += cell }
        }
        return Pushed(way, slides, grown, sown, swept, sweptSize)
    }

    /** A seed, or now and then a sprout, comes up on an empty cell: which one follows from the patch and the pushes made, so the same pushes always give the same patch. */
    private fun sow(): Triple<Int, Int, Int>? {
        val empty = size.indices.filter { size[it] == 0 }; if (empty.isEmpty()) return null
        val random = Random(patch.number * 7919L + pushes.length * 31L + 7)
        val cell = empty[random.nextInt(empty.size)]; val s = if (random.nextInt(10) == 0) 2 else 1
        size[cell] = s; ids[cell] = next++
        return Triple(ids[cell], cell, s)
    }

    /** Takes the last push back, by playing the patch again from its start without it; false when none was made. */
    fun undo(): Boolean {
        if (pushes.isEmpty()) return false
        val kept = pushes.dropLast(1).toString(); reset(); for (letter in kept) push(Patch.LETTERS.indexOf(letter))
        return true
    }

    fun reset() {
        size.fill(0); ids.fill(-1); next = 0; pushes.clear(); winds = 0
        if (patch.rock >= 0) size[patch.rock] = ROCK
        // Two seeds to begin with.
        val random = Random(patch.number * 7919L + 3); val empty = size.indices.filter { size[it] == 0 }.shuffled(random)
        for (cell in empty.take(2)) { size[cell] = 1; ids[cell] = next++ }
    }

    /**
     * The push that leaves the patch looking best, tried one push ahead and then the best answer to it: room to move counts most,
     * then things of a kind lying side by side, and the largest thing resting in a corner. Null when the patch is done.
     */
    fun hint(): Int? = suggest(patch, log)

    private fun worth(): Int {
        var worth = 0
        for (cell in size.indices) {
            val s = size[cell]
            if (s == 0) { worth += 30; continue }
            if (s == ROCK) continue
            worth += s * s * 2
            val x = cell % side; val y = cell / side
            // Alike beside each other can meet at the next push; very unlike beside each other are in each other's way.
            for (other in listOf(if (x + 1 < side) cell + 1 else -1, if (y + 1 < side) cell + side else -1)) {
                if (other < 0) continue; val o = size[other]; if (o == 0 || o == ROCK) continue
                worth += if (o == s) 12 * s else -3 * kotlin.math.abs(o - s)
            }
        }
        // The largest thing in the bottom left corner, and the bottom row falling away from it.
        val corner = (side - 1) * side; if (size[corner] == best) worth += 40 * best
        for (x in 0 until side - 1) { val a = size[corner + x]; val b = size[corner + x + 1]; if (a != ROCK && b != ROCK && a >= b && a > 0) worth += 6 * a }
        return worth - winds * 200
    }

    companion object {
        const val ROCK = 99

        /** The push [Growing.hint] gives for the patch played as [log]. It touches no game in play, so it can be worked out away from the screen. */
        fun suggest(patch: Patch, log: String): Int? {
            if (Growing(patch, log).done) return null
            var best = -1; var most = Int.MIN_VALUE
            for (way in listOf(Patch.DOWN, Patch.LEFT, Patch.RIGHT, Patch.UP)) {
                val first = Growing(patch, log); if (first.push(way) == null) continue
                var worth = first.worth()
                if (!first.done) worth += (Patch.UP..Patch.LEFT).maxOf { w -> Growing(patch, first.log).let { if (it.push(w) == null) Int.MIN_VALUE / 2 else it.worth() } } / 2 else worth += 100_000
                if (worth > most) { most = worth; best = way }
            }
            return if (best < 0) null else best
        }
    }
}
