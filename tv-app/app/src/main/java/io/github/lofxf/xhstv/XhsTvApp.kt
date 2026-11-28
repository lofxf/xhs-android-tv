package io.github.lofxf.xhstv

import android.app.Application
import io.github.lofxf.tvsource.xhs.XhsApi

class XhsTvApp : Application() {

    lateinit var api: XhsApi
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        // Starts the hidden WebView on www.xiaohongshu.com that executes all API calls.
        api = XhsApi(this)
    }

    companion object {
        lateinit var instance: XhsTvApp
            private set

        val api: XhsApi get() = instance.api
    }
}
