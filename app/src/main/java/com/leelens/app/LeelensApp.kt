package com.leelens.app

import android.app.Application
import com.leelens.app.data.PhotoStore

class LeelensApp : Application() {
    val store by lazy { PhotoStore(this) }
}
