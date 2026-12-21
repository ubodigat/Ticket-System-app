# Ticket System & Device Management Implementation Plan

This plan outlines the architecture, features, and verification strategy for the Android Ticket System application. The app enables technicians and operators to connect to a self-hosted server backend, authenticate, manage support/maintenance tickets, view device inventory, and report device defects directly into new tickets.

## User Review Required

> [!IMPORTANT]
> - **Self-Hosted Backend URL & Auth**: The app provides a Settings screen to configure the base URL for the self-hosted server instance and authenticate via API token or credentials (username/password).
> - **Core Modules**: Restricted to two primary modules: **Ticket Management** and **Device Management** with "Report Defect" integration.
> - **Navigation 3 & Material 3 Expressive**: Utilizing Jetpack Navigation 3 (`androidx.navigation3`) with serializable NavKeys, Material 3 design tokens, adaptive layouts (`ListDetailPaneScaffold`), and full Edge-to-Edge display support.

## Open Questions

- None at this stage. API contracts for tickets and inventory devices follow standard REST patterns (GET/POST/PUT) adaptable to any self-hosted ticket backend (e.g., GLPI, Snipe-IT, custom REST APIs).

## Proposed Changes

### 1. Data Layer & Network (`com.example.ticket_system.data`)
- **[NEW] [NetworkModule.kt](file:///C:/Users/Bodig/AndroidStudioProjects/ticketsystem/app/src/main/java/com/example/ticket_system/data/network/NetworkModule.kt)**: Dynamic Retrofit client configured with OkHttp and Auth Interceptor retrieving the base URL and auth token from DataStore/EncryptedSharedPreferences.
- **[NEW] [AuthPreferences.kt](file:///C:/Users/Bodig/AndroidStudioProjects/ticketsystem/app/src/main/java/com/example/ticket_system/data/local/AuthPreferences.kt)**: Secure local storage for server URL, auth tokens, and session state using Jetpack DataStore / EncryptedSharedPreferences.
- **[NEW] [ApiService.kt](file:///C:/Users/Bodig/AndroidStudioProjects/ticketsystem/app/src/main/java/com/example/ticket_system/data/network/ApiService.kt)**: Retrofit service interface defining endpoints for authentication, tickets, and device inventory.
- **[NEW] [TicketRepository.kt](file:///C:/Users/Bodig/AndroidStudioProjects/ticketsystem/app/src/main/java/com/example/ticket_system/data/repository/TicketRepository.kt)**: Repository handling data sync and local caching for tickets and devices.

### 2. Domain & Models (`com.example.ticket_system.model`)
- **[NEW] [Models.kt](file:///C:/Users/Bodig/AndroidStudioProjects/ticketsystem/app/src/main/java/com/example/ticket_system/model/Models.kt)**: Data classes (`Ticket`, `Device`, `AuthCredentials`, `CreateTicketRequest`) annotated with `@Serializable` and Moshi adapters.

### 3. UI Layer & Navigation (`com.example.ticket_system.ui`)
- **[NEW] [Navigation.kt](file:///C:/Users/Bodig/AndroidStudioProjects/ticketsystem/app/src/main/java/com/example/ticket_system/ui/navigation/Navigation.kt)**: Jetpack Navigation 3 setup using `@Serializable` NavKeys (`SettingsRoute`, `HomeRoute`, `TicketListRoute`, `TicketCreateRoute`, `DeviceListRoute`, `DeviceDetailRoute`).
- **[NEW] [SettingsScreen.kt](file:///C:/Users/Bodig/AndroidStudioProjects/ticketsystem/app/src/main/java/com/example/ticket_system/ui/settings/SettingsScreen.kt)**: Self-Hosted Server URL configuration and credential/token login interface.
- **[NEW] [HomeScreen.kt](file:///C:/Users/Bodig/AndroidStudioProjects/ticketsystem/app/src/main/java/com/example/ticket_system/ui/home/HomeScreen.kt)**: Dashboard with modules for Ticket Management and Device Management.
- **[NEW] [TicketScreens.kt](file:///C:/Users/Bodig/AndroidStudioProjects/ticketsystem/app/src/main/java/com/example/ticket_system/ui/ticket/TicketScreens.kt)**: Ticket list view and ticket creation screen (with priority, category, description fields).
- **[NEW] [DeviceScreens.kt](file:///C:/Users/Bodig/AndroidStudioProjects/ticketsystem/app/src/main/java/com/example/ticket_system/ui/device/DeviceScreens.kt)**: Device inventory list, device details view, and "Report Defect" action button that pre-fills and submits a new ticket.
- **[MODIFY] [MainActivity.kt](file:///C:/Users/Bodig/AndroidStudioProjects/ticketsystem/app/src/main/java/com/example/ticket_system/MainActivity.kt)**: Entry point hosting edge-to-edge layout, theme, and Nav3 display.

## Verification Plan

### Automated Tests
- Unit tests for ViewModels (`AuthViewModel`, `TicketViewModel`, `DeviceViewModel`) verifying state updates and repository calls.
- Room/DataStore preference storage tests.

### Manual Verification
- Deploy to emulator/device, configure self-hosted server URL and authenticate.
- Verify dashboard navigation between Ticket Management and Device Management.
- Create a new ticket with priority, category, and description.
- View inventory devices, inspect device details, and trigger "Report Defect" to create a defect ticket pre-populated with device info.
