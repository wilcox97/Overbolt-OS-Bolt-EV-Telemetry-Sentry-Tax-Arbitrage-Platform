package com.example.overbolt.ui.components

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.overbolt.ui.OverBoltViewModel

/** Connect to a WiCAN (or other ELM327 Wi-Fi adapter) by IP, and run the read-only charging check. */
@Composable
fun WifiAdapterCard(viewModel: OverBoltViewModel, statusDetail: String) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val prefs = remember { context.getSharedPreferences("wifi_adapter", Context.MODE_PRIVATE) }
    var endpoint by remember { mutableStateOf(prefs.getString("endpoint", "").orEmpty()) }
    val lines by viewModel.chargeCheckLines.collectAsStateWithLifecycle()

    CockpitCard {
        Text("Wi-Fi adapter (WiCAN)", style = MaterialTheme.typography.titleMedium)
        Text(statusDetail, style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(
            value = endpoint,
            onValueChange = { endpoint = it },
            label = { Text("IP address (port 35000 if left off)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("wifi_endpoint_field")
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    prefs.edit().putString("endpoint", endpoint.trim()).apply()
                    viewModel.connectWifiAdapter(endpoint)
                },
                modifier = Modifier.weight(1f).testTag("wifi_connect_button")
            ) { Text("Connect") }
            OutlinedButton(onClick = { viewModel.disconnectVgate() }) { Text("Disconnect") }
        }
        OutlinedButton(
            onClick = { viewModel.runChargeCheck() },
            modifier = Modifier.fillMaxWidth().testTag("charge_check_button")
        ) { Text("Charging check (read-only)") }
        if (lines.isNotEmpty()) {
            SelectionContainer {
                Text(lines.joinToString("\n"), style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = { clipboard.setText(AnnotatedString(lines.joinToString("\n"))) }) {
                Text("Copy results")
            }
        }
    }
}
