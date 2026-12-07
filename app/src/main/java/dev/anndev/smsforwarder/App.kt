package dev.anndev.smsforwarder

import android.app.Application
import android.content.Context
import dev.anndev.smsforwarder.callerid.CallerIdentifier
import dev.anndev.smsforwarder.data.ActivityLog
import dev.anndev.smsforwarder.data.LabelStore
import dev.anndev.smsforwarder.data.Settings
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
    }
}

/** Process-wide singletons. Receivers, workers and the call screener all run in this process. */
object Graph {
    lateinit var settings: Settings; private set
    lateinit var labels: LabelStore; private set
    lateinit var log: ActivityLog; private set
    lateinit var identifier: CallerIdentifier; private set

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    fun init(context: Context) {
        val app = context.applicationContext
        settings = Settings(app)
        labels = LabelStore(app.filesDir)
        log = ActivityLog(app.filesDir)
        // Extra CallerIdProviders (e.g. the planned cloud lookup server) get registered here.
        identifier = CallerIdentifier(app, labels, providers = emptyList())
    }
}
