/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.update

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.gyrolet.mpvrx.BuildConfig
import app.gyrolet.mpvrx.domain.update.AppUpdateChannel
import app.gyrolet.mpvrx.domain.update.Asset
import app.gyrolet.mpvrx.domain.update.Release
import app.gyrolet.mpvrx.domain.update.UpdateCheckError
import app.gyrolet.mpvrx.domain.update.UpdateManager
import app.gyrolet.mpvrx.domain.update.UpdateInstaller
import app.gyrolet.mpvrx.domain.update.UpdateStage
import app.gyrolet.mpvrx.domain.update.UpdateTaskState
import app.gyrolet.mpvrx.domain.update.UpdateWork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One state keeps the download sheet mounted while checking, downloading and installing. */
data class UpdateUiState(
  val visible: Boolean = false,
  val release: Release? = null,
  val asset: Asset? = null,
  val checking: Boolean = false,
  val checkError: Boolean = false,
  /** The last check failed because the update service rate-limited us (HTTP 403/429). */
  val checkErrorRateLimited: Boolean = false,
  val noUpdate: Boolean = false,
  val selecting: Boolean = false,
  val isDownloading: Boolean = false,
  val progress: Float = 0f,
  val readyToInstall: Boolean = false,
  val downloadError: Boolean = false,
  val installError: Boolean = false,
  val installPermissionRequired: Boolean = false,
  val isInstalling: Boolean = false,
  val awaitingApproval: Boolean = false,
  val queued: Boolean = false,
)

class UpdateViewModel(application: Application) : AndroidViewModel(application) {
  private val updateManager = UpdateManager(application)
  private val prefs = application.getSharedPreferences("mpvrx_prefs", Context.MODE_PRIVATE)
  private val _isAutoUpdateEnabled = MutableStateFlow(
    BuildConfig.ENABLE_UPDATE_FEATURE && prefs.getBoolean("auto_update", false),
  )
  val isAutoUpdateEnabled = _isAutoUpdateEnabled.asStateFlow()
  private val _isAutoInstallEnabled = MutableStateFlow(UpdateWork.automaticEnabled(application))
  val isAutoInstallEnabled = _isAutoInstallEnabled.asStateFlow()

  private val _updateChannel = MutableStateFlow(
    prefs.getString(UPDATE_CHANNEL_KEY, null)?.let(AppUpdateChannel::fromStoredValue)
      ?: when {
        // Experimental has no mpvmx feed, so experimental builds fall back to
        // Stable: a newer stable is still a valid upgrade path for them.
        BuildConfig.IS_PREVIEW_BUILD -> AppUpdateChannel.PREVIEW
        else -> AppUpdateChannel.STABLE
      },
  )
  val updateChannel = _updateChannel.asStateFlow()
  // True when a newer release is available. Drives the dot on the Home
  // top-bar update button; set only by silent/manual checks, never by
  // showing the sheet. A failed check leaves the last known value alone.
  private val _hasUpdateAvailable = MutableStateFlow(false)
  val hasUpdateAvailable = _hasUpdateAvailable.asStateFlow()
  private val _uiState = MutableStateFlow(UpdateUiState())
  val uiState = _uiState.asStateFlow()
  private var checkJob: Job? = null
  private var badgeCheckJob: Job? = null
  private var selectionJob: Job? = null

  init {
    if (BuildConfig.ENABLE_UPDATE_FEATURE) {
      viewModelScope.launch {
        UpdateWork.state(application).collect { task -> applyTask(task) }
      }
    }
    if (BuildConfig.ENABLE_UPDATE_FEATURE && _isAutoUpdateEnabled.value) {
      viewModelScope.launch {
        delay(UPDATE_CHECK_STARTUP_DELAY_MS)
        if (_isAutoUpdateEnabled.value) checkForUpdate()
      }
    }
  }

  fun setUpdateChannel(channel: AppUpdateChannel) {
    // Experimental is not selectable: it has no mpvmx feed.
    if (!channel.isSelectable) return
    if (!BuildConfig.ENABLE_UPDATE_FEATURE || busy() || _uiState.value.awaitingApproval || channel == _updateChannel.value) return
    stopChecking()
    prefs.edit().putString(UPDATE_CHANNEL_KEY, channel.name).apply()
    _updateChannel.value = channel
    viewModelScope.launch {
      withContext(Dispatchers.IO) {
        UpdateWork.cancelAutomatic(getApplication())
        UpdateWork.update(getApplication()) { UpdateTaskState() }
      }
      _uiState.value = UpdateUiState(visible = _uiState.value.visible)
      checkForUpdate(manual = true)
    }
  }

  fun toggleAutoInstall(enabled: Boolean) {
    if (!BuildConfig.ENABLE_UPDATE_FEATURE) return
    _isAutoInstallEnabled.value = enabled
    viewModelScope.launch { UpdateWork.setAutomatic(getApplication(), enabled) }
  }

  fun toggleAutoUpdate(enabled: Boolean) {
    if (!BuildConfig.ENABLE_UPDATE_FEATURE) return
    prefs.edit().putBoolean("auto_update", enabled).apply()
    _isAutoUpdateEnabled.value = enabled
    if (enabled) checkForUpdate() else checkJob?.cancel()
  }

  fun retryCheck() = checkForUpdate(manual = true)

  fun showPendingUpdate() {
    applyTask(UpdateWork.state(getApplication()).value)
    if (_uiState.value.release != null) _uiState.update { it.copy(visible = true) }
    else checkForUpdate(manual = true)
  }

  /**
   * Silent check for the Home top-bar dot: never opens the sheet, never
   * reports "no update" — it only flips [hasUpdateAvailable]. A manual tap
   * on the button still goes through [checkForUpdate] with the sheet.
   */
  fun refreshUpdateAvailable() {
    if (!BuildConfig.ENABLE_UPDATE_FEATURE) return
    // Don't re-fetch the badge within 15 minutes of a successful check: the
    // feed is cached that long server-side anyway, and it keeps a shared-IP
    // rate limit from being spent on silent checks.
    if (System.currentTimeMillis() - prefs.getLong(LAST_SUCCESSFUL_CHECK_KEY, 0L) < BADGE_CHECK_DEDUPE_MS) return
    badgeCheckJob?.cancel()
    val channel = _updateChannel.value
    badgeCheckJob = viewModelScope.launch {
      try {
        val release = updateManager.checkForUpdate(channel, forceShow = false)
        ensureActive()
        if (channel != _updateChannel.value) return@launch
        recordSuccessfulCheck()
        _hasUpdateAvailable.value = release != null && updateManager.selectUpdateAsset(release) != null
      } catch (cancellation: CancellationException) {
        throw cancellation
      } catch (_: Exception) {
        // Transient failure (e.g. no network): keep the last known value.
      }
    }
  }

  fun checkForUpdate(manual: Boolean = false) {
    if (!BuildConfig.ENABLE_UPDATE_FEATURE) return
    if (busy() || _uiState.value.awaitingApproval || _uiState.value.selecting) {
      if (manual) _uiState.update { it.copy(visible = true) }
      return
    }
    if (!manual && _uiState.value.visible) return
    checkJob?.cancel()
    val channel = _updateChannel.value
    if (manual) _uiState.update { it.copy(visible = true, checking = true, checkError = false, checkErrorRateLimited = false, noUpdate = false) }
    checkJob = viewModelScope.launch {
      try {
        val release = updateManager.checkForUpdate(channel, forceShow = manual)
        ensureActive()
        if (channel != _updateChannel.value || busy()) return@launch
        val asset = release?.let(updateManager::selectUpdateAsset)
        if (release != null && asset != null) {
          recordSuccessfulCheck()
          _hasUpdateAvailable.value = true
          _uiState.value = UpdateUiState(visible = true, release = release, asset = asset, selecting = true)
          val file = updateManager.getApkFile(release)
          ensureActive()
          _uiState.update { it.copy(readyToInstall = file != null, selecting = false) }
        } else if (manual) {
          recordSuccessfulCheck()
          _hasUpdateAvailable.value = false
          _uiState.update { it.copy(checking = false, noUpdate = true, checkErrorRateLimited = false) }
        }
      } catch (cancellation: CancellationException) {
        throw cancellation
      } catch (rateLimited: UpdateCheckError.RateLimited) {
        // Retrying right away would fail the same way; say so instead of the generic error.
        if (manual) _uiState.update { it.copy(checking = false, selecting = false, checkError = true, checkErrorRateLimited = true) }
        else _uiState.update { it.copy(selecting = false) }
      } catch (_: Exception) {
        if (manual) _uiState.update { it.copy(checking = false, selecting = false, checkError = true) }
        else _uiState.update { it.copy(selecting = false) }
      }
    }
  }

  fun downloadUpdate() {
    val state = _uiState.value
    if (!BuildConfig.ENABLE_UPDATE_FEATURE || busy() || state.selecting || state.checking) return
    val release = state.release ?: return
    if (state.asset == null) return
    checkJob?.cancel()
    // Guard synchronously, before launching: repeated taps must never start parallel writers.
    _uiState.update { it.copy(isDownloading = true, checking = false, progress = 0f, downloadError = false) }
    viewModelScope.launch {
      try {
        if (!UpdateWork.enqueue(getApplication(), release)) {
          applyTask(UpdateWork.state(getApplication()).value)
        }
      } catch (cancellation: CancellationException) {
        throw cancellation
      } catch (_: Exception) {
        _uiState.update { it.copy(isDownloading = false, readyToInstall = false, downloadError = true) }
      }
    }
  }

  fun cancelDownload() {
    if (!_uiState.value.isDownloading) return
    viewModelScope.launch { UpdateWork.cancelDownload(getApplication()) }
  }

  fun installUpdate() {
    val state = _uiState.value
    if (!BuildConfig.ENABLE_UPDATE_FEATURE || busy() || state.selecting || !state.readyToInstall) return
    val release = state.release ?: return
    _uiState.update { it.copy(selecting = true, installError = false, installPermissionRequired = false) }
    selectionJob = viewModelScope.launch {
      try {
        val file = updateManager.getApkFile(release)
        ensureActive()
        if (file == null) {
          _uiState.update { it.copy(readyToInstall = false, downloadError = true) }
          return@launch
        }
        withContext(Dispatchers.IO) {
          if (UpdateWork.state(getApplication()).value.release?.updateKey != release.updateKey) {
            UpdateWork.update(getApplication()) { UpdateTaskState(release = release, stage = UpdateStage.READY) }
          }
          UpdateInstaller.requestUserInstall(getApplication(), release)
        }
      } catch (cancellation: CancellationException) {
        throw cancellation
      } catch (_: Exception) {
        _uiState.update { it.copy(installError = true) }
      } finally {
        _uiState.update { it.copy(selecting = false) }
      }
    }
  }

  fun dismiss() {
    if (busy()) return
    stopChecking()
    // Retain verified APKs and partials when closing; the next download prunes other versions.
    _uiState.update { it.copy(visible = false, checking = false, selecting = false) }
  }

  fun ignoreVersion() {
    if (busy() || _uiState.value.awaitingApproval) return
    _uiState.value.release?.let { updateManager.ignoreVersion(it.updateKey, _updateChannel.value) }
    _hasUpdateAvailable.value = false
    dismiss()
  }

  private fun stopChecking() {
    checkJob?.cancel()
    selectionJob?.cancel()
  }

  private fun busy() = _uiState.value.isDownloading || _uiState.value.isInstalling

  private fun recordSuccessfulCheck() {
    prefs.edit().putLong(LAST_SUCCESSFUL_CHECK_KEY, System.currentTimeMillis()).apply()
  }

  private fun applyTask(task: UpdateTaskState) {
    if (task.stage == UpdateStage.COMPLETE) {
      _hasUpdateAvailable.value = false
      _uiState.value = UpdateUiState()
      return
    }
    val release = task.release ?: return
    _hasUpdateAvailable.value = true
    _uiState.update { current ->
      current.copy(
        visible = current.visible || !task.automatic,
        release = release,
        asset = updateManager.selectUpdateAsset(release),
        checking = false,
        checkError = false,
        noUpdate = false,
        isDownloading = task.stage == UpdateStage.DOWNLOADING || task.stage == UpdateStage.QUEUED,
        isInstalling = task.stage == UpdateStage.INSTALLING,
        awaitingApproval = task.stage == UpdateStage.APPROVAL,
        queued = task.stage == UpdateStage.QUEUED,
        progress = task.progress,
        readyToInstall = task.stage in setOf(UpdateStage.READY, UpdateStage.APPROVAL, UpdateStage.PERMISSION) ||
          (task.stage == UpdateStage.FAILED && !task.downloadError),
        downloadError = task.stage == UpdateStage.FAILED && task.downloadError,
        installError = task.stage == UpdateStage.FAILED && !task.downloadError,
        installPermissionRequired = task.stage == UpdateStage.PERMISSION,
      )
    }
  }

  private companion object {
    const val UPDATE_CHECK_STARTUP_DELAY_MS = 1500L
    const val UPDATE_CHANNEL_KEY = "app_update_channel"
    const val LAST_SUCCESSFUL_CHECK_KEY = "last_successful_update_check_at"
    const val BADGE_CHECK_DEDUPE_MS = 15 * 60 * 1000L
  }
}
