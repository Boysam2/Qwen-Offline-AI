package dev.qwenoffline.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardHistoryTest {
    @Test fun undoAndRedoRestorePreviousSnapshots() {
        val history = BoardHistory<List<String>>()
        val empty = emptyList<String>()
        val first = listOf("stroke-1")
        val second = listOf("stroke-1", "stroke-2")

        history.record(empty)
        assertEquals(empty, history.undo(first))
        assertTrue(history.canRedo)
        assertEquals(first, history.redo(empty))

        history.record(first)
        assertEquals(first, history.undo(second))
        assertEquals(second, history.redo(first))
        assertFalse(history.canRedo)
    }

    @Test fun newEditAfterUndoClearsRedoBranch() {
        val history = BoardHistory<List<String>>()
        val first = listOf("one")
        val second = listOf("one", "two")

        history.record(emptyList())
        assertEquals(emptyList<String>(), history.undo(first))
        history.record(listOf("replacement"))
        assertFalse(history.canRedo)
        assertNull(history.redo(listOf("replacement", "next")))
        assertEquals(second, listOf("one", "two"))
    }

    @Test fun historyIsBoundedToConfiguredCapacity() {
        val history = BoardHistory<Int>(capacity = 2)
        history.record(0)
        history.record(1)
        history.record(2)

        assertEquals(2, history.undo(3))
        assertEquals(1, history.undo(2))
        assertNull(history.undo(1))
    }

    @Test fun clearCanBeUndoneAndRedoneLikeAnyOtherEdit() {
        val history = BoardHistory<List<String>>()
        val document = listOf("line-a", "line-b")
        history.record(document)

        assertEquals(document, history.undo(emptyList()))
        assertEquals(emptyList<String>(), history.redo(document))
    }

    @Test(expected = IllegalArgumentException::class)
    fun capacityMustBePositive() {
        BoardHistory<Int>(capacity = 0)
    }
}
