package com.krish.splitly.data

import android.content.Context
import androidx.room.withTransaction
import com.krish.splitly.data.local.*
import com.krish.splitly.data.sync.SyncWorker
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID

const val BASE = "http://10.0.2.2:8000"
const val WS_BASE = "ws://10.0.2.2:8000"
val JSON_MT = "application/json".toMediaType()

class Repository(
    private val appContext: Context,
    val db: AppDatabase,
    val http: OkHttpClient,
    private val prefs: android.content.SharedPreferences
) {
    private val dao = db.dao()

    var userId: String?
        get() = prefs.getString("user_id", null)
        set(v) = prefs.edit().putString("user_id", v).apply()

    // ---------- reads: UI only ever observes Room ----------
    fun observeGroups() = dao.observeGroups()
    fun observeMembers(g: String) = dao.observeMembers(g)
    fun observeExpenses(g: String) = dao.observeExpenses(g)
    fun observeSplits(g: String) = dao.observeSplits(g)

//    fun login(name: String, email: String): Boolean {
//        val body = buildJsonObject { put("name", name); put("email", email) }.toString()
//        val req = Request.Builder().url("$BASE/users").post(body.toRequestBody(JSON_MT)).build()
//        http.newCall(req).execute().use { r ->
//            if (!r.isSuccessful) return false
//            userId = json.decodeFromString<UserDto>(r.body!!.string()).id
//            return true
//        }
//    }

    fun login(name: String, email: String): Boolean {
        return try {
            val body = buildJsonObject { put("name", name); put("email", email) }.toString()
            val req = Request.Builder().url("$BASE/users").post(body.toRequestBody(JSON_MT)).build()
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return false
                userId = json.decodeFromString<UserDto>(r.body!!.string()).id
                return true
            }
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun refreshGroups() {
        val req = Request.Builder().url("$BASE/groups").build()
        http.newCall(req).execute().use { r ->
            if (r.isSuccessful) dao.upsertGroups(
                json.decodeFromString<List<GroupDto>>(r.body!!.string())
                    .map { GroupEntity(it.id, it.name) })
        }
    }

    suspend fun refreshGroup(groupId: String) {
        val req = Request.Builder().url("$BASE/groups/$groupId").build()
        http.newCall(req).execute().use { r ->
            if (r.isSuccessful) {
                val d = json.decodeFromString<GroupDetailDto>(r.body!!.string())
                dao.upsertMembers(d.members.map { MemberEntity(groupId, it.id, it.name) })
            }
        }
    }

    // ---------- offline-capable writes ----------
    suspend fun addExpense(groupId: String, payerId: String, amount: Long,
                           description: String, among: List<String>) {
        val id = UUID.randomUUID().toString()
        val shares = splitEqual(amount, among)
        dao.applyExpense(
            ExpenseEntity(id, groupId, payerId, amount, "INR", description,
                version = 0, deleted = false, pending = true,
                createdAt = System.currentTimeMillis()),
            shares.map { SplitEntity(id, it.key, it.value) }
        )
        val body = buildJsonObject {
            put("id", id); put("payer_id", payerId); put("amount_minor", amount)
            put("currency", "INR"); put("description", description)
            put("split_among", JsonArray(among.map { JsonPrimitive(it) }))
        }.toString()
        dao.insertOutbox(OutboxEntity(method = "POST", path = "/groups/$groupId/expenses", body = body))
        SyncWorker.enqueue(appContext)
    }

    suspend fun deleteExpense(groupId: String, expenseId: String) {
        val e = dao.getExpense(expenseId) ?: return
        dao.upsertExpense(e.copy(deleted = true, pending = true))
        dao.insertOutbox(OutboxEntity(method = "DELETE",
            path = "/groups/$groupId/expenses/$expenseId", body = null))
        SyncWorker.enqueue(appContext)
    }

    // ---------- applying server changes (used by pull AND websocket) ----------
    suspend fun applyChange(groupId: String, c: ChangeDto) = db.withTransaction {
        if (c.seq <= (dao.getSeq(groupId) ?: 0L)) return@withTransaction   // already applied
        if (c.entity == "expense") {
            val d = json.decodeFromJsonElement<ExpenseDto>(c.payload)
            val local = dao.getExpense(d.id)
            if (local == null || d.version >= local.version) {
                dao.applyExpense(
                    ExpenseEntity(d.id, d.groupId, d.payerId, d.amountMinor, d.currency,
                        d.description, d.version, d.deleted, pending = false, createdAt = d.createdMs),
                    d.splits.map { SplitEntity(d.id, it.userId, it.shareMinor) })
            }
        }
        // "settlement" changes: add a settlements table and handle it the same way
        dao.setSeq(SyncStateEntity(groupId, c.seq))
    }

    suspend fun lastSeq(groupId: String) = dao.getSeq(groupId) ?: 0L
    suspend fun pendingOutbox() = dao.pendingOutbox()
    suspend fun removeOutbox(id: Long) = dao.deleteOutbox(id)
    suspend fun groupIds() = dao.groupIds()
}