// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.nerzouille.hyperrear.ui.theme.HyperRearTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            HyperRearTheme {
                val nav = rememberNavController()
                NavHost(navController = nav, startDestination = "home") {
                    composable("home") {
                        HomeScreen(
                            onOpenApps = { nav.navigate("apps") },
                            onOpenPermissions = { nav.navigate("permissions") },
                            onOpenAbout = { nav.navigate("about") },
                        )
                    }
                    composable("apps") { AppsScreen(onBack = { nav.popBackStack() }) }
                    composable("permissions") { PermissionsScreen(onBack = { nav.popBackStack() }) }
                    composable("about") { AboutScreen(onBack = { nav.popBackStack() }) }
                }
            }
        }
    }
}
