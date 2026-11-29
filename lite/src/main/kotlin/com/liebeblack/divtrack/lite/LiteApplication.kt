package com.liebeblack.divtrack.lite

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/** Application de DivTrack Lite. Sin WorkManager propio: no hay sincronización programada. */
@HiltAndroidApp
class LiteApplication : Application()
