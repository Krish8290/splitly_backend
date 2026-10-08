package com.krish.splitly.uii

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.krish.splitly.data.Repository
import com.krish.splitly.data.computeNet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class GroupViewModel(private val repo: Repository, val groupId: String) : ViewModel() {
    private val keep = SharingStarted.WhileSubscribed(5000)

    val expenses = repo.observeExpenses(groupId).stateIn(viewModelScope, keep, emptyList())
    val members = repo.observeMembers(groupId).stateIn(viewModelScope, keep, emptyList())
    val balances = combine(repo.observeExpenses(groupId), repo.observeSplits(groupId)) { e, s ->
        computeNet(e, s)
    }.stateIn(viewModelScope, keep, emptyMap())

//    fun add(amountMinor: Long, description: String, payerId: String, among: List<String>) =
//        viewModelScope.launch { repo.addExpense(groupId, payerId, amountMinor, description, among) }
//
//    fun delete(id: String) = viewModelScope.launch { repo.deleteExpense(groupId, id) }
//    fun refresh() = viewModelScope.launch { repo.refreshGroup(groupId) }

    fun add(amountMinor: Long, description: String, payerId: String, among: List<String>) =
        viewModelScope.launch(Dispatchers.IO) { // Shift to background thread
            try {
                repo.addExpense(groupId, payerId, amountMinor, description, among)
            } catch (e: Exception) { e.printStackTrace() }
        }

    fun delete(id: String) =
        viewModelScope.launch(Dispatchers.IO) { // Shift to background thread
            try {
                repo.deleteExpense(groupId, id)
            } catch (e: Exception) { e.printStackTrace() }
        }

    fun refresh() =
        viewModelScope.launch(Dispatchers.IO) { // Shift to background thread
            try {
                repo.refreshGroup(groupId)
            } catch (e: Exception) {
                // If offline, silently fail. The UI will just read from the local Room database!
                e.printStackTrace()
            }
        }
}