package de.keylio.app

data class Entry(
    val id: Long,
    val title: String,
    val category: String,
    val pinned: Boolean,
    val updatedAt: Long,
    val fileName: String
)
