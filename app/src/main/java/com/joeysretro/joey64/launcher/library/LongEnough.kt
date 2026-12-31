package com.joeysretro.joey64.launcher.library

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest

/** True once this has been true for [ms] on end, so a line that would be gone again at once never moves the page. */
@OptIn(ExperimentalCoroutinesApi::class)
fun Flow<Boolean>.lasting(ms: Long): Flow<Boolean> = distinctUntilChanged().transformLatest { on ->
    if (on) delay(ms)
    emit(on)
}.distinctUntilChanged()
