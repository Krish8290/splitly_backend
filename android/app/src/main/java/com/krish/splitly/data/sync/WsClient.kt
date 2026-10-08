package com.krish.splitly.data.sync

import com.krish.splitly.data.*
import kotlinx.coroutines.*
import okhttp3.*

class WsClient(private val repo: Repository) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var socket: WebSocket? = null
    private var wanted: String? = null

    fun connect(groupId: String) {
        wanted = groupId
        scope.launch {
            val since = repo.lastSeq(groupId)           // replay-on-reconnect
            val url = "$WS_BASE/groups/$groupId/stream?user_id=${repo.userId}&since=$since"
            socket = repo.http.newWebSocket(Request.Builder().url(url).build(),
                object : WebSocketListener() {
                    override fun onMessage(webSocket: WebSocket, text: String) {
                        scope.launch {
                            runCatching { repo.applyChange(groupId, json.decodeFromString<ChangeDto>(text)) }
                        }
                    }
                    override fun onFailure(webSocket: WebSocket, t: Throwable, r: Response?) = retry(groupId)
                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = retry(groupId)
                })
        }
    }

    private fun retry(groupId: String) {
        if (wanted != groupId) return                   // screen closed; don't reconnect
        scope.launch { delay(3000); if (wanted == groupId) connect(groupId) }
    }

    fun disconnect() {
        wanted = null
        socket?.close(1000, null)
        socket = null
    }
}