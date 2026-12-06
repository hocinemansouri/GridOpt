package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.i18n.LocalAppStrings
import com.example.server.HostSecurity
import com.example.server.HostServerState
import com.example.ui.components.ErrorBanner
import com.example.ui.config.UiConfig
import com.example.ui.theme.EmeraldGrade
import com.example.ui.theme.JetBrainsMonoFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HostScreen(
    hostState: HostServerState,
    quizCount: Int,
    resultCount: Int,
    onStartHost: (Int, Boolean, String) -> Unit,
    onStopHost: () -> Unit,
    onUpdatePin: (Boolean, String) -> Unit,
    onRefreshInterfaces: () -> Unit,
    onShowMessage: (String) -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (onBack != null) {
        BackHandler { onBack() }
    }
    val s = LocalAppStrings.current
    val context = LocalContext.current
    var portInput by rememberSaveable { mutableStateOf(hostState.port.toString()) }
    var pinEnabled by rememberSaveable { mutableStateOf(hostState.pinEnabled) }
    var pinCode by rememberSaveable { mutableStateOf(hostState.pinCode) }

    LaunchedEffect(hostState.port) {
        portInput = hostState.port.toString()
    }
    LaunchedEffect(hostState.pinEnabled, hostState.pinCode) {
        pinEnabled = hostState.pinEnabled
        pinCode = hostState.pinCode
    }

    val primaryLan = remember(hostState.interfaces) {
        hostState.interfaces.firstOrNull { !it.isLoopback } ?: hostState.interfaces.firstOrNull()
    }
    val primaryUrl = remember(primaryLan, hostState.boundPort, hostState.isRunning) {
        val ip = primaryLan?.ipAddress ?: "127.0.0.1"
        val port = if (hostState.isRunning) hostState.boundPort else (portInput.toIntOrNull() ?: UiConfig.Host.DefaultPort)
        "http://$ip:$port"
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(UiConfig.Layout.ScreenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.SectionGap)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (onBack != null) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("host_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = s.close)
                    }
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(s.hostHeading, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        s.hostSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        hostState.errorMessage?.let { err ->
            item {
                ErrorBanner(message = err)
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    1.dp,
                    if (hostState.isRunning) EmeraldGrade.copy(alpha = 0.6f)
                    else MaterialTheme.colorScheme.outlineVariant
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (hostState.isRunning) EmeraldGrade.copy(alpha = 0.14f)
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WifiTethering,
                                    contentDescription = s.hostHeading,
                                    tint = if (hostState.isRunning) EmeraldGrade else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column {
                                Text(
                                    text = if (hostState.isRunning) "${s.hostingActivePrefix} :${hostState.boundPort}" else s.hostOfflineTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "$quizCount ${s.navQuizzes} • $resultCount ${s.gradedUnit}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Surface(
                            color = if (hostState.isRunning) EmeraldGrade.copy(alpha = 0.15f)
                            else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = if (hostState.isRunning) s.hostLive else s.hostOff,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (hostState.isRunning) EmeraldGrade else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = s.browserUrlLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = primaryUrl,
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = {
                                    copyToClipboard(context, primaryUrl)
                                    onShowMessage("Copied $primaryUrl")
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("copy_primary_url_button")
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy host URL")
                            }
                            IconButton(
                                onClick = { shareUrl(context, primaryUrl) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("share_primary_url_button")
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share host URL")
                            }
                        }
                    }

                    Button(
                        onClick = {
                            if (hostState.isRunning) {
                                onStopHost()
                            } else {
                                val parsedPort = (portInput.toIntOrNull() ?: UiConfig.Host.DefaultPort)
                                    .coerceIn(UiConfig.Host.MinPort, UiConfig.Host.MaxPort)
                                portInput = parsedPort.toString()
                                onStartHost(parsedPort, pinEnabled, pinCode)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (hostState.isRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        ),
                        shape = RoundedCornerShape(UiConfig.Shapes.ButtonPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(UiConfig.Spacing.PrimaryCtaHeight)
                            .testTag("toggle_host_button")
                    ) {
                        Icon(
                            imageVector = if (hostState.isRunning) Icons.Rounded.StopCircle else Icons.Rounded.PowerSettingsNew,
                            contentDescription = null
                        )
                        Spacer(Modifier.width(UiConfig.Spacing.Sm))
                        Text(
                            text = if (hostState.isRunning) s.stopHostBtn else s.startHostBtn,
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(UiConfig.Borders.Thin, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(UiConfig.Shapes.CardMedium),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(UiConfig.Spacing.Lg),
                    verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Md)
                ) {
                    Text(s.portSecurityTitle, style = MaterialTheme.typography.titleMedium)

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm),
                        verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Xs)
                    ) {
                        UiConfig.Host.PortPresets.forEach { preset ->
                            FilterChip(
                                selected = portInput == preset.toString(),
                                onClick = { portInput = preset.toString() },
                                label = { Text(":$preset") }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = portInput,
                        onValueChange = { raw ->
                            portInput = raw.filter { it.isDigit() }.take(UiConfig.Inputs.MaxPortDigits)
                        },
                        label = { Text(s.customPortLabel) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("host_port_input")
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text(s.requirePinTitle, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    s.requirePinSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = pinEnabled,
                            onCheckedChange = { enabled ->
                                pinEnabled = enabled
                                onUpdatePin(enabled, pinCode)
                            },
                            modifier = Modifier.testTag("host_pin_switch")
                        )
                    }

                    if (pinEnabled) {
                        OutlinedTextField(
                            value = pinCode,
                            onValueChange = { raw ->
                                val filtered = raw.filter { it.isDigit() }.take(UiConfig.Inputs.MaxPinDigits)
                                pinCode = filtered
                                if (filtered.isNotBlank()) onUpdatePin(pinEnabled, filtered)
                            },
                            label = { Text(s.browserPinLabel) },
                            isError = pinCode.length < HostSecurity.MIN_PIN_LENGTH,
                            supportingText = if (pinCode.length < HostSecurity.MIN_PIN_LENGTH) {
                                { Text(s.pinTooShortHint) }
                            } else {
                                null
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("host_pin_input")
                        )
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Computer, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(s.deviceAddressesTitle, style = MaterialTheme.typography.titleMedium)
                        }
                        OutlinedButton(
                            onClick = onRefreshInterfaces,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("refresh_ip_button")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(s.refreshBtn)
                        }
                    }

                    val activePort = if (hostState.isRunning) hostState.boundPort else (portInput.toIntOrNull() ?: 8080)
                    hostState.interfaces.forEach { iface ->
                        val url = "http://${iface.ipAddress}:$activePort"
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(iface.displayLabel, style = MaterialTheme.typography.labelMedium)
                                    Text(
                                        text = url,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        copyToClipboard(context, url)
                                        onShowMessage("Copied $url")
                                    },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy $url")
                                }
                            }
                        }
                    }

                    Text(
                        text = s.hostNetworkTip,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Dns, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            "${s.liveActivityTitle} (${hostState.requestsServed})",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    if (hostState.recentLogs.isEmpty()) {
                        Text(
                            text = s.noRequestsYet,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        items(hostState.recentLogs) { log ->
            val timeStr = remember(log.timestampMillis) {
                SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(log.timestampMillis))
            }
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${log.method} ${log.path}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace)
                        )
                        Text(
                            text = "$timeStr • ${log.clientIp}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        color = if (log.statusCode in 200..299) EmeraldGrade.copy(alpha = 0.14f)
                        else MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = log.statusCode.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (log.statusCode in 200..299) EmeraldGrade else MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("OptiGrade URL", text))
}

private fun shareUrl(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "OptiGrade Local Computer Portal")
        putExtra(Intent.EXTRA_TEXT, "Open OptiGrade on your computer browser: $url")
    }
    context.startActivity(Intent.createChooser(intent, "Share OptiGrade Host URL"))
}
