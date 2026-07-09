package cc.cppdesigns.ripples

import android.app.Application
import cc.cppdesigns.ripples.di.AppContainer

/** Owns the app-wide [AppContainer]. */
class RipplesApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
