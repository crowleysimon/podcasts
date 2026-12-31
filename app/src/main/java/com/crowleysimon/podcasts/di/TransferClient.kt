package com.crowleysimon.podcasts.di

import javax.inject.Qualifier

/** HTTP client for long-lived audio transfers rather than bounded metadata requests. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class TransferClient
