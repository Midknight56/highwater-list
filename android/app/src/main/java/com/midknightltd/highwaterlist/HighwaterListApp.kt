package com.midknightltd.highwaterlist

import android.app.Application
import com.midknightltd.highwaterlist.logic.Shared

class HighwaterListApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Shared.reader = { path -> assets.open("shared/$path").use { it.readBytes().toString(Charsets.UTF_8) } }
    }
}
