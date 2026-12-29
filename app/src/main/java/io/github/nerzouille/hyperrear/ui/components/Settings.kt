// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.runtime.remember
import io.github.nerzouille.hyperrear.R

/**
 * Screen frame: large collapsing top app bar over a list, on the page background (brand tint and grain). The bar is
 * transparent while expanded, so the tint shows through, and takes the M3 container color once collapsed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScaffold(
    title: String,
    onBack: (() -> Unit)?,
    header: (@Composable () -> Unit)? = null,
    titleFont: FontFamily? = null,
    content: LazyListScope.() -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    // A title font (Home's Doto) applies to both the large and the collapsed title; expanded, it is 38 sp and sits
    // about 92 dp from the top of the screen.
    val typography = MaterialTheme.typography
    val barTypography =
        remember(typography, titleFont) {
            if (titleFont == null) {
                typography
            } else {
                typography.copy(
                    headlineMedium = typography.headlineMedium.copy(fontFamily = titleFont, fontSize = 38.sp, lineHeight = 44.sp),
                    titleLarge = typography.titleLarge.copy(fontFamily = titleFont),
                )
            }
        }
    Box(Modifier.fillMaxSize()) {
        PageBackground()
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            containerColor = Color.Transparent,
            topBar = {
                MaterialTheme(typography = barTypography) {
                    LargeTopAppBar(
                        title = { Text(title) },
                        expandedHeight = if (titleFont == null) TopAppBarDefaults.LargeAppBarExpandedHeight else BRAND_BAR_HEIGHT,
                        colors =
                            TopAppBarDefaults.topAppBarColors(
                                containerColor = Color.Transparent,
                                scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ),
                        navigationIcon = {
                            if (onBack != null) {
                                IconButton(onClick = onBack) {
                                    Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.navigate_back))
                                }
                            }
                        },
                        scrollBehavior = scrollBehavior,
                    )
                }
            },
        ) { padding ->
            Column(Modifier.padding(top = padding.calculateTopPadding())) {
                header?.invoke()
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp + padding.calculateBottomPadding()),
                    verticalArrangement = Arrangement.spacedBy(ROW_GAP),
                    content = content,
                )
            }
        }
    }
}

fun LazyListScope.sectionTitle(
    @StringRes text: Int,
) {
    // Resolved inside the item, a composable: a string read from the Context wouldn't follow configuration changes.
    item(key = "section:$text") {
        Text(
            text = stringResource(text),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp),
        )
    }
}

// Home's expanded bar as tight as its title allows: the large title row grows to fit the 38 sp title, under the 64 dp
// collapsed row, so the title's top lands ~122 dp from the top of the screen whatever height is asked (measured).
private val BRAND_BAR_HEIGHT = TopAppBarDefaults.LargeAppBarCollapsedHeight

/** Gap between the rows of a group. */
val ROW_GAP = 2.dp

/** Items of one group share a surface look: rounded outer corners, small inner ones, 2 dp gaps. */
fun groupShape(
    index: Int,
    count: Int,
): Shape {
    val large = 20.dp
    val small = 4.dp
    return RoundedCornerShape(
        topStart = if (index == 0) large else small,
        topEnd = if (index == 0) large else small,
        bottomStart = if (index == count - 1) large else small,
        bottomEnd = if (index == count - 1) large else small,
    )
}

@Composable
fun SettingsItem(
    title: String,
    shape: Shape,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: Int? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier,
    ) {
        val leadingContent: (@Composable () -> Unit)? =
            leading ?: icon?.let {
                { Icon(painterResource(it), contentDescription = null, tint = iconTint) }
            }
        val supportingContent: (@Composable () -> Unit)? = summary?.let { { Text(it) } }
        val colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        if (onClick != null) {
            ListItem(
                onClick = onClick,
                leadingContent = leadingContent,
                trailingContent = trailing,
                supportingContent = supportingContent,
                colors = colors,
            ) { Text(title) }
        } else {
            ListItem(
                leadingContent = leadingContent,
                trailingContent = trailing,
                supportingContent = supportingContent,
                colors = colors,
            ) { Text(title) }
        }
    }
}

@Composable
fun SwitchItem(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: Int? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    SettingsItem(
        title = title,
        shape = shape,
        modifier = modifier,
        summary = summary,
        icon = icon,
        leading = leading,
        trailing = { Switch(checked = checked, onCheckedChange = onCheckedChange) },
        onClick = { onCheckedChange(!checked) },
    )
}

/** Trailing button of a failing setup row: filled, in the error color. */
@Composable
fun FixButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ),
    ) { Text(stringResource(R.string.setup_fix)) }
}
