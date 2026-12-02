/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.browser.playlist

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.database.repository.PlaylistItemInput
import app.gyrolet.mpvrx.database.repository.PlaylistRepository
import app.gyrolet.mpvrx.domain.media.model.Video
import app.gyrolet.mpvrx.ui.components.AppToast as Toast
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** Maps selected videos to the [PlaylistItemInput] entries Watch Later stores. */
fun List<Video>.toWatchLaterInputs(): List<PlaylistItemInput> =
  map { PlaylistItemInput(filePath = it.path, fileName = it.displayName) }

/**
 * Shared Watch Later toggle for the selection bottom bars (media library, video list, music).
 * Toggles the given items in the built-in Watch Later playlist, shows a toast confirming
 * whether they were saved or removed, then runs [onDone] (call sites use it to clear the
 * selection). Mirrors the "Add to Playlist" flow, which clears the selection on success.
 */
@Composable
fun rememberToggleWatchLater(): (List<PlaylistItemInput>, Boolean, () -> Unit) -> Unit {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val repository = koinInject<PlaylistRepository>()
  return remember(context, scope, repository) {
    { items, isAudio, onDone ->
      if (items.isNotEmpty()) {
        scope.launch {
          val added = repository.toggleWatchLater(items, isAudio)
          Toast.makeText(
            context,
            if (added) R.string.watch_later_added else R.string.watch_later_removed,
            Toast.LENGTH_SHORT,
          ).show()
          onDone()
        }
      }
    }
  }
}
