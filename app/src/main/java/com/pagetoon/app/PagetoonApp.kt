package com.pagetoon.app

import android.app.Application
import com.pagetoon.app.data.PhotoStore

class PagetoonApp : Application() {
    val store by lazy { PhotoStore(this) }
}
