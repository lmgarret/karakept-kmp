package com.karakept.app.ui.screens.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.karakept.app.ui.icons.AppIcons
import com.karakept.app.domain.ServerVersionCheck
import com.karakept.app.ui.components.InsecureUrlWarning
import com.karakept.app.ui.components.ServerVersionWarning
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import com.karakept.app.ui.navigation.LocalNavigator
import com.karakept.app.ui.navigation.currentOrThrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.karakept.app.ui.screens.main.MainScreen

@Serializable
@SerialName("com.karakept.app.ui.screens.LoginScreen")
class LoginScreen(val serverUrl: String? = null) : NavKey {
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val screenModel = koinViewModel<LoginScreenModel>()

        var url by remember { mutableStateOf(serverUrl ?: "") }
        var apiKey by remember { mutableStateOf("") }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (serverUrl != null) "Re-authenticate" else "Authenticate") },
                    navigationIcon = {
                        if (navigator.canPop) {
                            IconButton(onClick = { navigator.pop() }) {
                                Icon(AppIcons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        }
                    }
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                var isPasswordVisible by remember { mutableStateOf(false) }
                var connectionStatus by remember { mutableStateOf<Boolean?>(null) }
                var serverVersion by remember { mutableStateOf<ServerVersionCheck?>(null) }
                var isTesting by remember { mutableStateOf(false) }

                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Server URL") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                InsecureUrlWarning(url, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = if (isPasswordVisible) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    trailingIcon = {
                        val image = if (isPasswordVisible)
                            AppIcons.Filled.Visibility
                        else
                            AppIcons.Filled.VisibilityOff

                        IconButton(onClick = { isPasswordVisible = !isPasswordVisible }) {
                            Icon(imageVector = image, contentDescription = if (isPasswordVisible) "Hide password" else "Show password")
                        }
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            isTesting = true
                            connectionStatus = null
                            serverVersion = null
                            screenModel.testConnection(url, apiKey) { success, version ->
                                isTesting = false
                                connectionStatus = success
                                serverVersion = version
                            }
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !isTesting && url.isNotBlank() && apiKey.isNotBlank()
                    ) {
                        if (isTesting) {
                            androidx.compose.material3.CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Text("Test")
                        }
                    }

                    Button(
                        onClick = {
                            screenModel.addServer(url, apiKey) {
                                navigator.replaceAll(MainScreen)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !isTesting && url.isNotBlank() && apiKey.isNotBlank()
                    ) {
                        Text("Connect")
                    }
                }

                if (connectionStatus != null) {
                    Text(
                        text = if (connectionStatus == true) "Connection Successful" else "Connection Failed",
                        color = if (connectionStatus == true) androidx.compose.ui.graphics.Color.Green else androidx.compose.ui.graphics.Color.Red,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    ServerVersionWarning(serverVersion, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
