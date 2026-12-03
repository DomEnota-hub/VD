package com.domenota.arcanum.security

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException

/** Non-secret progress only. The AccessManager remains the sole authority for access. */
enum class SetupStep { WELCOME, PROTECTION, PERMISSIONS, COMPLETE }

enum class EntryScreen { WELCOME, PROTECTION, UNLOCK, PERMISSIONS, CATALOG, STORAGE_ERROR }

/**
 * Pure entry policy. Neither a completed wizard nor a stale progress record can
 * unlock a configured session or skip initial protection selection.
 */
fun entryScreen(access: AccessState, setup: SetupStep): EntryScreen = when {
    access.persistenceError -> EntryScreen.STORAGE_ERROR
    access.mode == ProtectionMode.UNCONFIGURED ->
        if (setup == SetupStep.WELCOME) EntryScreen.WELCOME else EntryScreen.PROTECTION
    !access.unlocked -> EntryScreen.UNLOCK
    setup != SetupStep.COMPLETE -> EntryScreen.PERMISSIONS
    else -> EntryScreen.CATALOG
}

/**
 * Persist only the wizard checkpoint, separately from credentials.
 * A failed write is reported to the caller; in-memory progress is not advanced.
 * Missing/corrupt progress never authorizes access.
 */
class SetupStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("arcanum_setup", Context.MODE_PRIVATE)
    private val monitor = Any()
    private val mutableStep = MutableStateFlow(readStep())
    val step: StateFlow<SetupStep> = mutableStep.asStateFlow()

    private fun readStep(): SetupStep = runCatching {
        SetupStep.valueOf(preferences.getString("step", SetupStep.WELCOME.name)!!)
    }.getOrDefault(SetupStep.WELCOME)

    suspend fun acceptWelcome() = withContext(Dispatchers.IO) {
        synchronized(monitor) {
            if (step.value == SetupStep.WELCOME) persist(SetupStep.PROTECTION)
        }
    }

    /** Called after AccessManager has successfully configured and unlocked the session. */
    suspend fun protectionConfigured(access: AccessState) = withContext(Dispatchers.IO) {
        synchronized(monitor) {
            requireConfiguredAndUnlocked(access)
            if (step.value != SetupStep.COMPLETE) persist(SetupStep.PERMISSIONS)
        }
    }

    /** Permissions can be declined; completion does not grant any Android permission. */
    suspend fun finishPermissions(access: AccessState) = withContext(Dispatchers.IO) {
        synchronized(monitor) {
            requireConfiguredAndUnlocked(access)
            if (step.value != SetupStep.COMPLETE) persist(SetupStep.COMPLETE)
        }
    }

    private fun requireConfiguredAndUnlocked(access: AccessState) {
        check(!access.persistenceError && access.mode != ProtectionMode.UNCONFIGURED && access.unlocked) {
            "Сначала настройте защиту и подтвердите доступ"
        }
    }

    private fun persist(value: SetupStep) {
        if (!preferences.edit().putString("step", value.name).commit()) {
            throw IOException("Не удалось сохранить этап первоначальной настройки")
        }
        mutableStep.value = value
    }
}
