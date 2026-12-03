package com.crowleysimon.podcasts.ui.screens.addurl

/**
 * What the add-feed screen should say, as data rather than as English.
 *
 * A ViewModel has no Context and cannot resolve string resources, so the wording
 * is chosen here and resolved in AddUrlScreen. This is the same shape
 * HomeViewModel.subtitle uses.
 */
sealed interface AddUrlStatus {
    /** A transient note while the feed is being fetched. */
    data object Fetching : AddUrlStatus

    /** The submitted URL was rejected before any network call. */
    data object HttpsRequired : AddUrlStatus

    /** The feed could not be discovered or parsed. */
    data object LoadFailed : AddUrlStatus
}
