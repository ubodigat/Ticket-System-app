# Project Plan

Create an Android app for the Ticket-System-web (https://github.com/ubodigat/Ticket-System-web). The app must support:
1. Device Management: Inventory listing, filtering, viewing device details, lifecycle status, custom fields, and a "Report Defect" feature that instantly creates a support ticket linked to the device.
2. Ticket Creation & Management: Creating new tickets, setting priorities, categories, descriptions, viewing existing tickets, and status tracking.
3. Authentication / Server Settings: Configuring connection to the Ticket-System-web backend (API / Base URL / Authentication).
4. Responsive & Adaptive UI: Built with Jetpack Compose, supporting phones and tablets with adaptive/responsive layouts.

## Project Brief

# Project Brief: Ticket-System Android App (MVP)

## Features
1. **Device Management & Defect Reporting**: Inventory listing, filtering, viewing device details, lifecycle status, custom fields, and a "Report Defect" feature that instantly creates a support ticket linked to the device.
2. **Ticket Creation & Tracking**: Creating new tickets, setting priorities, categories, descriptions, viewing existing tickets, and status tracking.
3. **Backend Configuration & Authentication**: Configuring connection settings (API Base URL and authentication) to integrate with the Ticket-System-web backend.
4. **Responsive & Adaptive UI**: Seamless multi-device support optimized for both phones and tablets using adaptive layouts.

## High-Level Tech Stack
- **Language**: Kotlin
- **UI Framework**: Jetpack Compose, Material 3
- **Navigation**: Jetpack Navigation 3 (state-driven navigation)
- **Adaptive Strategy**: Compose Material Adaptive library
- **Architecture**: MVVM (Model-View-ViewModel) with Kotlin Coroutines and Flow
- **Networking**: Retrofit / Ktor for REST API communication with the Ticket-System-web backend

## Implementation Steps

