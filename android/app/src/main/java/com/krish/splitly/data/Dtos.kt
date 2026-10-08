package com.krish.splitly.data

import kotlinx.serialization.*
import kotlinx.serialization.json.*

val json = Json { ignoreUnknownKeys = true }

@Serializable data class UserDto(val id: String, val name: String, val email: String)
@Serializable data class GroupDto(val id: String, val name: String)
@Serializable data class GroupDetailDto(val id: String, val name: String, val members: List<UserDto>)

@Serializable data class SplitDto(
    @SerialName("user_id") val userId: String,
    @SerialName("share_minor") val shareMinor: Long)

@Serializable data class ExpenseDto(
    val id: String,
    @SerialName("group_id") val groupId: String,
    @SerialName("payer_id") val payerId: String,
    @SerialName("amount_minor") val amountMinor: Long,
    val currency: String,
    val description: String,
    val version: Int,
    val deleted: Boolean,
    @SerialName("created_ms") val createdMs: Long,
    val splits: List<SplitDto>)

@Serializable data class ChangeDto(
    val seq: Long,
    val entity: String,
    @SerialName("entity_id") val entityId: String,
    val payload: JsonElement)

// Must match the backend's split_equal exactly
fun splitEqual(amount: Long, userIds: List<String>): Map<String, Long> {
    val ids = userIds.sorted()
    val base = amount / ids.size
    val rem = (amount % ids.size).toInt()
    return ids.mapIndexed { i, id -> id to base + if (i < rem) 1 else 0 }.toMap()
}

// positive = is owed money
fun computeNet(
    expenses: List<com.krish.splitly.data.local.ExpenseEntity>,
    splits: List<com.krish.splitly.data.local.SplitEntity>
): Map<String, Long> {
    val net = mutableMapOf<String, Long>()
    expenses.forEach { net.merge(it.payerId, it.amountMinor, Long::plus) }
    splits.forEach { net.merge(it.userId, -it.shareMinor, Long::plus) }
    return net
}