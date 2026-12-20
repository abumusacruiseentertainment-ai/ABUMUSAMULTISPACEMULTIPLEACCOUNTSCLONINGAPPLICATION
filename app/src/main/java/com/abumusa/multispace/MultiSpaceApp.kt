package com.abumusa.multispace

import android.app.Application
import android.content.Context
import com.abumusa.multispace.di.AppContainer
import com.abumusa.multispace.domain.Severity
import kotlinx.coroutines.launch

class MultiSpaceApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        synchronized(this) {
            instance = this
            container = AppContainer(this)
            container.start()
            installCrashReporter()
        }
    }

    /** Records uncaught crashes in an internal error log only - nothing is sent to a third party. */
    private fun installCrashReporter() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                container.appScope.launch {
                    runCatching {
                        container.admin.reportError(
                            source = "crash:${thread.name}",
                            message = throwable.message ?: throwable::class.java.simpleName,
                            severity = Severity.FATAL,
                            throwable = throwable
                        )
                    }
                    previous?.uncaughtException(thread, throwable)
                }
            }.onFailure { previous?.uncaughtException(thread, throwable) }
            // Give the IO coroutine a brief chance to persist the report before the process dies.
            runCatching { Thread.sleep(400L) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        @Volatile
        private var instance: MultiSpaceApp? = null

        fun containerOrNull(context: Context): AppContainer? {
            val app = context.applicationContext
            if (app is MultiSpaceApp && app::container.isInitialized) return app.container
            return instance?.takeIf { it::container.isInitialized }?.container
        }
    }
}
