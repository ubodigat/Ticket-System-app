package com.ubodigat.ticketsystem.core.di

import com.ubodigat.ticketsystem.core.branding.CompanyLogoRepository
import com.ubodigat.ticketsystem.core.datastore.AppPreferences
import com.ubodigat.ticketsystem.core.network.ApiClientFactory
import com.ubodigat.ticketsystem.core.security.AppLock
import com.ubodigat.ticketsystem.core.session.SessionManager
import com.ubodigat.ticketsystem.data.DeviceRepository
import com.ubodigat.ticketsystem.data.NotificationRepository
import com.ubodigat.ticketsystem.data.PersonalAppearanceRepository
import com.ubodigat.ticketsystem.data.TicketRepository
import com.ubodigat.ticketsystem.data.UploadRepository
import com.ubodigat.ticketsystem.data.WorkRepository
import org.koin.dsl.module

/**
 * Plattformneutrale Bausteine. Benoetigt zusaetzlich das Plattformmodul
 * (androidPlatformModule bzw. iosPlatformModule) mit SecretStore, HttpEngineFactory, DataStore usw.
 */
val coreModule = module {
    single { AppPreferences(get()) }
    single { ApiClientFactory(get(), get(), get()) }
    single { SessionManager(get(), get(), get(), get()) }
    single { AppLock(get(), get()) }
    single { CompanyLogoRepository(get(), get(), get(), get()) }
    single { PersonalAppearanceRepository(get()) }
    single { TicketRepository(get()) }
    single { DeviceRepository(get()) }
    single { WorkRepository(get<SessionManager>(), get()) }
    single { NotificationRepository(get()) }
    single { UploadRepository(get()) }
}
