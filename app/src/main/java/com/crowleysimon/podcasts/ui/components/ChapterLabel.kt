package com.crowleysimon.podcasts.ui.components

/**
 * Chapter titles, which read as an ordered list rather than a set of shortcuts.
 * The cap still applies: a chapter past the ninth keeps its title and loses the
 * ordinal, so nothing in the row ever looks like a two-key shortcut.
 */
internal fun chapterLabel(position: Int, title: String): String =
    if (position in 0..8) "${position + 1}. $title" else title
