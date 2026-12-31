package com.ubodigat.ticketsystem.shared.di

import com.ubodigat.ticketsystem.core.branding.CompanyLogoViewModel
import com.ubodigat.ticketsystem.core.designsystem.UserAvatarViewModel
import com.ubodigat.ticketsystem.feature.auth.LoginViewModel
import com.ubodigat.ticketsystem.feature.devices.DeviceDetailViewModel
import com.ubodigat.ticketsystem.feature.devices.DeviceListViewModel
import com.ubodigat.ticketsystem.feature.devices.InventoryAuditsViewModel
import com.ubodigat.ticketsystem.feature.devices.InventoryAuditViewModel
import com.ubodigat.ticketsystem.feature.devices.DeviceMaintenanceViewModel
import com.ubodigat.ticketsystem.feature.home.HomeViewModel
import com.ubodigat.ticketsystem.feature.onboarding.AddServerViewModel
import com.ubodigat.ticketsystem.feature.profile.KnowledgeViewModel
import com.ubodigat.ticketsystem.feature.profile.ProfileViewModel
import com.ubodigat.ticketsystem.feature.scanner.ScannerViewModel
import com.ubodigat.ticketsystem.feature.tickets.CreateTicketViewModel
import com.ubodigat.ticketsystem.feature.tickets.EditTicketViewModel
import com.ubodigat.ticketsystem.feature.devices.EditDeviceViewModel
import com.ubodigat.ticketsystem.feature.tickets.TicketDetailViewModel
import com.ubodigat.ticketsystem.feature.tickets.TicketListViewModel
import com.ubodigat.ticketsystem.feature.work.NotificationsViewModel
import com.ubodigat.ticketsystem.feature.work.TimerViewModel
import com.ubodigat.ticketsystem.feature.work.TodoDetailViewModel
import com.ubodigat.ticketsystem.feature.work.TodosViewModel
import com.ubodigat.ticketsystem.feature.work.RecurringTodosViewModel
import com.ubodigat.ticketsystem.navigation.ServerConnectivityViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** ViewModels der gemeinsamen Oberflaeche. Parameter (IDs) kommen per `koinViewModel { parametersOf(...) }`. */
val uiModule = module {
    viewModelOf(::CompanyLogoViewModel)
    viewModelOf(::UserAvatarViewModel)
    viewModelOf(::ServerConnectivityViewModel)
    viewModelOf(::LoginViewModel)
    viewModelOf(::AddServerViewModel)
    viewModelOf(::HomeViewModel)
    viewModelOf(::TicketListViewModel)
    viewModel { params -> TicketDetailViewModel(params.get(), get(), get(), get(), get()) }
    viewModel { params -> CreateTicketViewModel(params[0], params[1], get(), get(), get(), get()) }
    viewModel { params -> EditTicketViewModel(params.get(), get(), get()) }
    viewModel { params -> EditDeviceViewModel(params[0], params[1], get(), get()) }
    viewModelOf(::DeviceListViewModel)
    viewModelOf(::InventoryAuditsViewModel)
    viewModel { params -> InventoryAuditViewModel(params.get(), get()) }
    viewModel { params -> DeviceMaintenanceViewModel(params.get(), get()) }
    viewModel { params -> DeviceDetailViewModel(params.get(), get()) }
    viewModelOf(::ScannerViewModel)
    viewModelOf(::TodosViewModel)
    viewModelOf(::RecurringTodosViewModel)
    viewModel { params -> TodoDetailViewModel(params.get(), get(), get()) }
    viewModelOf(::NotificationsViewModel)
    viewModelOf(::TimerViewModel)
    viewModelOf(::KnowledgeViewModel)
    viewModelOf(::ProfileViewModel)
}
