package com.kapalens.app

import android.app.Application
import com.kapalens.app.data.PhotoStore

class KapalensApp : Application() {
    val store by lazy { PhotoStore(this) }
}
