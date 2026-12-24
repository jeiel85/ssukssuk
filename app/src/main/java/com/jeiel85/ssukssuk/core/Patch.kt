package com.jeiel85.ssukssuk.core

/**
 * Flower patch [number]: a square of cells on which things grow. Everything slides one way at a push, and two of the same that meet
 * become one of the next size: seed, sprout, leaf, bud, flower, fruit, tree, great tree. The patch is done when the thing it asks for has grown.
 * From the eighth patch some have a rock that never moves, and some are five cells across.
 */
class Patch(val number: Int) {
    val side = if (number >= 12 && number % 4 == 0) 5 else 4
    val cells get() = side * side
    /** The size that has to grow: 4 is a bud, 8 a great tree. */
    val goal = when { number <= 1 -> 4; number <= 3 -> 5; number <= 7 -> 6; number <= 14 -> 7; else -> if (number % 2 == 0 || side == 5) 8 else 7 }
    /** The cell a rock lies on, or -1: never a corner, where the largest things like to sit. */
    val rock = if (number >= 8 && number % 3 == 2) kotlin.random.Random(number * 7919L + 11).let { r -> (0 until cells).filter { it % side in 1..side - 2 || it / side in 1..side - 2 }.let { it[r.nextInt(it.size)] } } else -1

    companion object { const val UP = 0; const val RIGHT = 1; const val DOWN = 2; const val LEFT = 3; const val TOP = 8; val LETTERS = "urdl" }
}
