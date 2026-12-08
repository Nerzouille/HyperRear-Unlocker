// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.nerzouille.hyperrear.R
import io.github.nerzouille.hyperrear.ui.components.SettingsScaffold
import io.github.nerzouille.hyperrear.ui.components.SwitchItem
import io.github.nerzouille.hyperrear.ui.components.groupShape

@Composable
fun AppsScreen(
    onBack: () -> Unit,
    viewModel: AppsViewModel = viewModel(),
) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()

    SettingsScaffold(
        title = stringResource(R.string.apps_title),
        onBack = onBack,
        header = {
            OutlinedTextField(
                value = query,
                onValueChange = { viewModel.query.value = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text(stringResource(R.string.apps_search)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.query.value = "" }) {
                            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.apps_clear_search))
                        }
                    }
                },
                singleLine = true,
                shape = CircleShape,
            )
        },
    ) {
        val list = rows ?: return@SettingsScaffold
        if (list.isEmpty()) {
            item(key = "empty") {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.apps_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            return@SettingsScaffold
        }
        itemsIndexed(list, key = { _, row -> row.app.packageName }) { index, row ->
            SwitchItem(
                title = row.app.label,
                summary = if (row.app.native) stringResource(R.string.apps_native_tag) else row.app.packageName,
                checked = row.enabled,
                onCheckedChange = { viewModel.setEnabled(row.app.packageName, it) },
                shape = groupShape(index, list.size),
                modifier = Modifier.animateItem(),
                leading = {
                    val icon = row.app.icon
                    if (icon != null) {
                        Image(icon, contentDescription = null, modifier = Modifier.size(40.dp))
                    } else {
                        Icon(painterResource(R.drawable.ic_music_note), contentDescription = null, modifier = Modifier.size(40.dp))
                    }
                },
            )
        }
    }
}
