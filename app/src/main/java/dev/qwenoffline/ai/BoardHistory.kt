package dev.qwenoffline.ai

/**
 * Bounded, in-memory command snapshots for reversible editor operations.
 * The caller supplies immutable document snapshots and owns persistence.
 */
internal class BoardHistory<T>(private val capacity: Int = 40) {
    private val undoStack = mutableListOf<T>()
    private val redoStack = mutableListOf<T>()

    init {
        require(capacity > 0) { "History capacity must be positive." }
    }

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    /** Records the document state before a new edit and invalidates the redo branch. */
    fun record(previous: T) {
        undoStack.add(previous)
        if (undoStack.size > capacity) undoStack.removeAt(0)
        redoStack.clear()
    }

    fun undo(current: T): T? {
        if (!canUndo) return null
        redoStack.add(current)
        if (redoStack.size > capacity) redoStack.removeAt(0)
        return undoStack.removeAt(undoStack.lastIndex)
    }

    fun redo(current: T): T? {
        if (!canRedo) return null
        undoStack.add(current)
        if (undoStack.size > capacity) undoStack.removeAt(0)
        return redoStack.removeAt(redoStack.lastIndex)
    }
}
