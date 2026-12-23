package dev.marzahn.gloriana.ui.state

typealias ListChange<T> = (List<T>) -> List<T>

fun <T> List<T>.changedBy(change: ListChange<T>): List<T>? = change(this).takeIf { it != this }
