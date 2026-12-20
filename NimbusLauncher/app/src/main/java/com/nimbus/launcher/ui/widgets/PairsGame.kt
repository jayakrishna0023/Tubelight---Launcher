package com.nimbus.launcher.ui.widgets

/** A fresh eight-card memory game for each widget. */
internal class PairsGame {
    private val cards = (0..7).map { it / 2 }.toMutableList()
    private val matched = mutableSetOf<Int>()
    private var first = -1
    private var second = -1
    var turns = 0
        private set
    val mismatch get() = second != -1
    val finished get() = matched.size == cards.size

    init { reset() }

    fun reset() {
        cards.shuffle()
        matched.clear()
        turns = 0
        conceal()
    }

    fun visible(index: Int): Int? = if (index in matched || first == index || second == index) cards[index] else null

    fun conceal() { first = -1; second = -1 }

    fun flip(index: Int) {
        if (index !in cards.indices || mismatch || visible(index) != null) return
        if (first == -1) { first = index; return }
        turns++
        second = index
        if (cards[first] == cards[second]) {
            matched.add(first)
            matched.add(second)
            conceal()
        }
    }
}
