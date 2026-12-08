// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

plugins {
    alias(libs.plugins.android.application) apply false
    // AGP compiles Kotlin itself; declaring KGP here only pins the Kotlin version it uses.
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
