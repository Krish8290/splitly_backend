package com.krish.splitly

import android.app.Application
import androidx.room.Room
import com.krish.splitly.data.Repository
import com.krish.splitly.data.local.AppDatabase
import com.krish.splitly.data.sync.SyncEngine
import com.krish.splitly.data.sync.WsClient
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class SplitlyApp : Application() {
    lateinit var repo: Repository
    lateinit var sync: SyncEngine
    lateinit var ws: WsClient

    override fun onCreate() {
        super.onCreate()
        val prefs = getSharedPreferences("splitly", MODE_PRIVATE)
        val db = Room.databaseBuilder(this, AppDatabase::class.java, "splitly.db").build()
        val http = OkHttpClient.Builder()
            .pingInterval(20, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val uid = prefs.getString("user_id", null)
                val b = chain.request().newBuilder()
                if (uid != null) b.header("X-User-Id", uid)
                chain.proceed(b.build())
            }.build()
        repo = Repository(this, db, http, prefs)
        sync = SyncEngine(repo)
        ws = WsClient(repo)
    }
}