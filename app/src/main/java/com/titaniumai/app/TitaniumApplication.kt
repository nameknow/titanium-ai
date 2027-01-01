package com.titaniumai.app

import android.app.Application

class TitaniumApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
