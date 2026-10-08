package com.krish.splitly

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.*
import com.krish.splitly.data.sync.SyncWorker
import com.krish.splitly.uii.GroupScreen
import com.krish.splitly.uii.GroupViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = application as SplitlyApp

        setContent {
            MaterialTheme {
                val navController = rememberNavController()
                val startDest = if (app.repo.userId == null) "login" else "groups"

                NavHost(navController = navController, startDestination = startDest) {

                    composable("login") {
                        var name by remember { mutableStateOf("") }
                        var email by remember { mutableStateOf("") }
                        val scope = rememberCoroutineScope()

                        Column(Modifier.padding(16.dp)) {
                            Text("Welcome to Splitly", style = MaterialTheme.typography.headlineMedium)
                            OutlinedTextField(name, { name = it }, label = { Text("Name") }, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(email, { email = it }, label = { Text("Email") }, modifier = Modifier.fillMaxWidth())

                            Button(onClick = {
                                scope.launch {
                                    // CRITICAL: Network I/O must run on Dispatchers.IO
                                    val success = withContext(Dispatchers.IO) {
                                        app.repo.login(name, email)
                                    }
                                    if (success) {
                                        navController.navigate("groups") { popUpTo("login") { inclusive = true } }
                                    }
                                }
                            }, modifier = Modifier.padding(top = 16.dp)) {
                                Text("Login")
                            }
                        }
                    }

                    composable("groups") {
                        val groups by app.repo.observeGroups().collectAsState(initial = emptyList())
                        val scope = rememberCoroutineScope()

                        LaunchedEffect(Unit) {
                            scope.launch {
                                // CRITICAL: Network I/O must run on Dispatchers.IO
                                withContext(Dispatchers.IO) {
                                    try { app.repo.refreshGroups() } catch (e: Exception) { /* Handle offline */ }
                                }
                            }
                        }

                        Column(Modifier.padding(16.dp)) {
                            Text("Your Groups", style = MaterialTheme.typography.headlineMedium)
                            Text("Use Swagger to create new groups for this test.", style = MaterialTheme.typography.bodySmall)

                            LazyColumn(Modifier.padding(top = 16.dp)) {
                                items(groups, key = { it.id }) { g ->
                                    ListItem(
                                        headlineContent = { Text(g.name) },
                                        modifier = Modifier.clickable { navController.navigate("group/${g.id}") }
                                    )
                                }
                            }
                        }
                    }

                    composable("group/{id}") { backStackEntry ->
                        val groupId = backStackEntry.arguments?.getString("id") ?: return@composable

                        // Build the ViewModel manually to inject the repo and groupId
                        val vm: GroupViewModel = viewModel(
                            factory = viewModelFactory {
                                initializer { GroupViewModel(app.repo, groupId) }
                            }
                        )

                        GroupScreen(
                            vm = vm,
                            myUserId = app.repo.userId!!,
                            onStartLive = {
                                app.ws.connect(groupId)
                                SyncWorker.enqueue(app)
                            },
                            onStopLive = {
                                app.ws.disconnect()
                            }
                        )
                    }
                }
            }
        }
    }
}