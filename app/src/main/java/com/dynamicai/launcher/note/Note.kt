package com.dynamicai.launcher.note

/** Справа всередині нотатки. */
data class NoteItem(val text: String, val done: Boolean = false)

data class Note(
    val id: String,
    val text: String,
    val createdAt: Long,
    val done: Boolean = false,
    val reminderAt: Long? = null,
    val items: List<NoteItem> = emptyList()
)
