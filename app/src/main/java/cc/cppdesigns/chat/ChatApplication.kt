package cc.cppdesigns.chat

import android.app.Application
import cc.cppdesigns.chat.di.AppContainer

/** Owns the app-wide [AppContainer]. */
class ChatApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
