package com.munumaJlu3m.linux3hp.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.munumaJlu3m.linux3hp.R
import com.munumaJlu3m.linux3hp.core.InstalledInstance
import com.munumaJlu3m.linux3hp.core.PackageInstallerBridge
import com.munumaJlu3m.linux3hp.core.PendingPackageInstall
import com.munumaJlu3m.linux3hp.ui.theme.LocalMonoPalette

@Composable
fun PackageInstallDialog(
    pending: PendingPackageInstall,
    instances: List<InstalledInstance>,
    onSelectInstance: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalMonoPalette.current
    val linuxReady = instances.filter { it.isReady && !it.family.isBsd }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textSecondary,
        title = {
            Text(text = stringResource(R.string.pkg_wizard_title))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${pending.fileName} · ${pending.kind.label}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textPrimary
                )
                if (linuxReady.isEmpty()) {
                    Text(
                        text = stringResource(R.string.pkg_no_container),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                } else {
                    linuxReady.forEach { item ->
                        val ok = PackageInstallerBridge.isCompatible(pending.kind, item)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.surfaceElevated)
                                .border(1.dp, if (ok) palette.textPrimary else palette.border, RoundedCornerShape(14.dp))
                                .clickable { onSelectInstance(item.instanceId) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = item.family.name + if (!ok) " · warning" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textSecondary
                                )
                            }
                            Text(
                                text = stringResource(R.string.action_install),
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.textPrimary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel), color = palette.textPrimary)
            }
        }
    )
}
