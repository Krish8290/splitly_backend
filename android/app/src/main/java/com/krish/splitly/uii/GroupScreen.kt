package com.krish.splitly.uii

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun GroupScreen(vm: GroupViewModel, myUserId: String, onStartLive: () -> Unit, onStopLive: () -> Unit) {
    val expenses by vm.expenses.collectAsState()
    val members by vm.members.collectAsState()
    val balances by vm.balances.collectAsState()
    var desc by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }

    DisposableEffect(vm.groupId) { vm.refresh(); onStartLive(); onDispose { onStopLive() } }

    Column(Modifier.padding(16.dp)) {
        Text("Balances", style = MaterialTheme.typography.titleMedium)
        members.forEach { m ->
            val v = (balances[m.userId] ?: 0L) / 100.0
            Text("${m.name}: ${"%.2f".format(v)}")
        }
        Spacer(Modifier.height(12.dp))
        Row {
            OutlinedTextField(desc, { desc = it }, label = { Text("What for") }, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(amount, { amount = it }, label = { Text("₹") }, modifier = Modifier.width(100.dp))
        }
        Button(onClick = {
            val minor = ((amount.toDoubleOrNull() ?: return@Button) * 100).toLong()
            vm.add(minor, desc, myUserId, members.map { it.userId })
            desc = ""; amount = ""
        }) { Text("Add expense (split equally)") }

        LazyColumn {
            items(expenses, key = { it.id }) { e ->
                ListItem(
                    headlineContent = { Text(e.description) },
                    supportingContent = { Text(if (e.pending) "⏳ pending sync" else "✓ synced") },
                    trailingContent = { Text("₹${"%.2f".format(e.amountMinor / 100.0)}") }
                )
            }
        }
    }
}