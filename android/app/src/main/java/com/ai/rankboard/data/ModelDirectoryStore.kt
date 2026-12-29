package com.ai.rankboard.data

import android.content.Context
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class ModelDirectoryStore(private val context: Context) {
    private val mutex = Mutex()
    @Volatile
    private var cached: ModelDirectory? = null

    suspend fun get(): ModelDirectory? {
        cached?.let { return it }
        return mutex.withLock {
            cached ?: withContext(Dispatchers.IO) {
                runCatching {
                    context.assets.open("chronicle-models-dev.json").bufferedReader().use {
                        Gson().fromJson(it, ModelDirectory::class.java)
                    }
                }.getOrNull()
            }.also { cached = it }
        }
    }
}
