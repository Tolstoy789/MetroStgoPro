package com.metrostgo.app.alert

import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Lo que Ajustes muestra de la detección de paradas: si hay sensor y el último registro. */
@Singleton
class MotionTestInfo @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    val isSensorAvailable: Boolean by lazy { MotionStopSource.isAvailable(context) }

    fun lastSummary(): String? = MotionTestLog.summary(context)

    fun shareIntent(): Intent? = runCatching { MotionTestLog.shareIntent(context) }.getOrNull()
}
