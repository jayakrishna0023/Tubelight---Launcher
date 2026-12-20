package com.nimbus.launcher.model

/** Compose a front page from reusable built-in widgets. All existing items stay in the layout. */
enum class HomePreset(val title: String, val kinds: List<String>, val prefs: Map<String, String> = emptyMap()) {
    ZPIC("Zpic style", listOf(Widgets.STYLECLOCK, Widgets.AGENDA, Widgets.VINYL, Widgets.SEARCH), mapOf("clock_style" to "thin")),
    MINIMAL("Minimal", listOf(Widgets.STYLECLOCK, Widgets.PINNED, Widgets.SEARCH), mapOf("clock_style" to "thin", "pinned_show" to "names")),
    DAYLIGHT("Daylight", listOf("minimal_clock", Widgets.AGENDA, Widgets.VINYL, "minimal_search")),
    ESSENTIALS("Essentials", listOf(Widgets.GLANCE, Widgets.PINNED, Widgets.MUSIC, Widgets.ACTIONS)),
    QUIET("Quiet", listOf(Widgets.INTENTION, Widgets.STYLECLOCK, Widgets.PINNED)),
    PAYMENTS("Payments", listOf(Widgets.MONEY, Widgets.PAY, Widgets.ACTIONS, Widgets.SEARCH)),
    PRODUCTIVE("Plan the day", listOf(Widgets.INTENTION, Widgets.CALENDAR, Widgets.CHECKLIST, Widgets.ACTIONS));

    data class Piece(val kind: String, val sx: Int, val sy: Int)

    /** The widgets and their sizes for this grid. On fewer rows they get slimmer instead of spilling onto another page. */
    fun plan(cols: Int, rows: Int): List<Piece> = when (this) {
        ZPIC -> zpic(cols, rows)
        MINIMAL -> minimal(cols, rows)
        DAYLIGHT -> {
            val vinylRows = if (rows >= 6) 2 else 1
            listOf(
                Piece("minimal_clock", cols, (rows - 2 - vinylRows).coerceIn(1, 4)),
                Piece(Widgets.AGENDA, cols, 1),
                Piece(Widgets.VINYL, cols, vinylRows),
                Piece("minimal_search", cols, 1)
            )
        }
        else -> kinds.map { kind ->
            val size = when (kind) {
                Widgets.GLANCE, Widgets.INTENTION, Widgets.ACTIONS, Widgets.SEARCH -> 4 to 1
                else -> 2 to 2
            }
            Piece(kind, size.first.coerceAtMost(cols), size.second.coerceAtMost(rows))
        }
    }

    private fun zpic(w: Int, rows: Int): List<Piece> {
        val clock = Piece(Widgets.STYLECLOCK, w, 2)
        val agenda = Piece(Widgets.AGENDA, w, 1)
        val vinyl = Piece(Widgets.VINYL, w, 2)
        val search = Piece(Widgets.SEARCH, w, 1)
        // Two widgets side by side; on grids with an even number of columns they must start on an even one
        val left = 2
        val right = w - left
        return listOfNotNull(
            // Taller grids: a calm gap under the clock
            if (rows >= 7) listOf(clock, Piece(Widgets.SPACER, w, (rows - 6).coerceAtMost(2)), agenda, vinyl, search) else null,
            listOf(clock, agenda, vinyl, search),
            if (w >= 4) listOf(clock, vinyl, agenda.copy(sx = left), search.copy(sx = right)) else null,
            if (w >= 4) listOf(clock, vinyl.copy(sx = left), agenda.copy(sx = right), search.copy(sx = right)) else null,
            listOf(clock.copy(sy = 1), agenda, search)
        ).first { fits(it, w, rows) || rows < 3 }
    }

    private fun minimal(w: Int, rows: Int): List<Piece> {
        val clock = Piece(Widgets.STYLECLOCK, w, if (rows >= 5) 2 else 1)
        val search = Piece(Widgets.SEARCH, w, 1)
        val names = Piece(Widgets.PINNED, w, (rows - clock.sy - search.sy).coerceIn(1, 4))
        val spare = rows - clock.sy - names.sy - search.sy
        return listOfNotNull(clock, if (spare > 0) Piece(Widgets.SPACER, w, spare.coerceAtMost(2)) else null, names, search)
    }

    private fun fits(plan: List<Piece>, cols: Int, rows: Int) =
        Packer.pack(plan.mapIndexed { i, p -> WidgetItem(i.toLong(), p.kind, p.sx, p.sy) }, cols, rows).overflow.isEmpty()

    fun applyTo(layout: HomeLayout, cols: Int, rows: Int) {
        val front = mutableListOf<Item>()
        for (piece in plan(cols, rows)) {
            val existing = layout.allItems().filterIsInstance<WidgetItem>().firstOrNull { it.kind == piece.kind }
            if (existing != null) layout.remove(existing)
            val widget = existing ?: WidgetItem(Ids.next(), piece.kind, piece.sx, piece.sy)
            widget.sx = piece.sx
            widget.sy = piece.sy
            front.add(widget)
        }
        layout.pages.removeAll { it.isEmpty() }
        layout.pages.add(0, front)
    }
}

/** Decides whether the Home Screen found at start is really a new (or lost) one that needs filling. Pure, for tests. */
object FirstHome {
    /**
     * [hadLayout] a layout was saved; [savedItems] how many things it had on disk; [blankNow] nothing is left
     * of it now; [setupDone] the welcome steps were finished, so an empty Home is the user's own choice;
     * [emptied] the user removed the last item themselves.
     */
    fun needsDefault(hadLayout: Boolean, savedItems: Int, blankNow: Boolean, setupDone: Boolean, emptied: Boolean): Boolean = when {
        !hadLayout -> true
        !blankNow || emptied -> false
        // Everything that was there belongs to apps this phone doesn't have: a layout restored from another phone
        savedItems >= 3 -> true
        else -> !setupDone
    }
}
