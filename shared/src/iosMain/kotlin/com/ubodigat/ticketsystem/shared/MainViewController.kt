package com.ubodigat.ticketsystem.shared

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

/** Einstieg fuer die iOS-App (iosApp/Sources/ContentView.swift). */
fun MainViewController(): UIViewController = ComposeUIViewController { App() }
