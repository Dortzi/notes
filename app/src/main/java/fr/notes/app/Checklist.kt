package fr.notes.app

// Une tâche est une ligne du texte qui commence par un marqueur suivi d'une espace.
const val TODO = "○ "
const val DONE = "● "

/** Texte, mise en forme (un code par caractère) et position du curseur. */
data class Edit(val text: String, val format: List<Int>, val cursor: Int)

fun lineStart(text: String, pos: Int) = text.lastIndexOf('\n', pos - 1).let { if (pos <= 0) 0 else it + 1 }

fun isTaskAt(text: String, start: Int) = text.startsWith(TODO, start) || text.startsWith(DONE, start)

private fun Edit.insert(at: Int, s: String, code: Int) = Edit(
    text.substring(0, at) + s + text.substring(at),
    format.take(at) + List(s.length) { code } + format.drop(at),
    if (cursor >= at) cursor + s.length else cursor,
)

private fun Edit.remove(from: Int, to: Int) = Edit(
    text.removeRange(from, to),
    format.take(from) + format.drop(to),
    when {
        cursor >= to -> cursor - (to - from)
        cursor > from -> from
        else -> cursor
    },
)

/** Bouton « tâche » : ajoute ou retire le marqueur sur la ligne du curseur. */
fun toggleTaskLine(edit: Edit, code: Int): Edit {
    val start = lineStart(edit.text, edit.cursor)
    return if (isTaskAt(edit.text, start)) edit.remove(start, start + TODO.length)
    else edit.insert(start, TODO, code)
}

/** Coche ou décoche la tâche qui commence à [start]. La longueur du texte ne change pas. */
fun toggleChecked(text: String, start: Int): String {
    if (!isTaskAt(text, start)) return text
    val marker = if (text.startsWith(TODO, start)) DONE else TODO
    return text.replaceRange(start, start + marker.length, marker)
}

/** Ajuste une saisie : Entrée continue ou termine la liste, Retour arrière retire le marqueur. */
fun continueList(old: String, edit: Edit, code: Int): Edit {
    val c = edit.cursor
    val text = edit.text
    if (text.length == old.length + 1 && c > 0 && text[c - 1] == '\n') {
        val previous = lineStart(text, c - 1)
        if (!isTaskAt(text, previous)) return edit
        // Entrée sur une tâche vide : on sort de la liste.
        return if (c - 1 == previous + TODO.length) edit.remove(previous, c)
        else edit.insert(c, TODO, code)
    }
    if (text.length == old.length - 1 && c > 0 && old.getOrNull(c) == ' ') {
        val start = lineStart(old, c)
        if (c == start + 1 && isTaskAt(old, start)) return edit.remove(start, c)
    }
    return edit
}

/** Empêche le curseur de se placer avant ou dans le marqueur. */
fun snapCursor(text: String, cursor: Int): Int {
    val start = lineStart(text, cursor)
    return if (isTaskAt(text, start) && cursor < start + TODO.length) start + TODO.length else cursor
}

/** Dans la liste (lignes de tâches consécutives) contenant [at], place les tâches cochées en bas. */
fun sinkDone(edit: Edit, at: Int): Edit {
    val starts = mutableListOf(0)
    edit.text.forEachIndexed { i, c -> if (c == '\n') starts.add(i + 1) }
    fun end(i: Int) = if (i + 1 < starts.size) starts[i + 1] - 1 else edit.text.length
    fun task(i: Int) = isTaskAt(edit.text, starts[i])

    var first = starts.indexOf(lineStart(edit.text, at))
    if (first < 0 || !task(first)) return edit
    var last = first
    while (first > 0 && task(first - 1)) first--
    while (last + 1 < starts.size && task(last + 1)) last++

    val (done, todo) = (first..last).partition { edit.text.startsWith(DONE, starts[it]) }
    val order = todo + done
    val text = StringBuilder(edit.text.substring(0, starts[first]))
    val format = edit.format.take(starts[first]).toMutableList()
    var cursor = edit.cursor
    order.forEachIndexed { position, line ->
        // Le curseur suit sa ligne.
        if (edit.cursor in starts[line]..end(line)) cursor = text.length + edit.cursor - starts[line]
        text.append(edit.text, starts[line], end(line))
        format.addAll(edit.format.subList(starts[line], end(line)))
        if (position < order.lastIndex) {
            // Les sauts de ligne gardent leur place.
            val newline = end(first + position)
            text.append('\n')
            format.add(edit.format[newline])
        }
    }
    text.append(edit.text, end(last), edit.text.length)
    format.addAll(edit.format.drop(end(last)))
    return Edit(text.toString(), format, cursor)
}
