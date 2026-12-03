/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.whatsnew

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.presentation.components.AppAlertDialog as AlertDialog
import app.gyrolet.mpvrx.presentation.components.AppDialogTextButton as TextButton

/**
 * What's New content, keyed by version name.
 *
 * Add a new entry here when a release ships user-facing changes. Versions
 * without an entry never show the dialog, so a version bump with nothing
 * to announce stays silent.
 */
object WhatsNewContent {
  /**
   * Base version without the build-type suffix preview, experimental and
   * debug builds carry (e.g. "3.0.2.5-beta.r79" -> "3.0.2.5"), so What's
   * New works — and can be tested — on preview builds too. Stable builds
   * have no suffix and pass through unchanged.
   */
  fun baseVersionName(versionName: String): String =
    versionName.replace(Regex("-(beta\\.r\\d+|exp\\.r\\d+|\\d+)$"), "")

  /** Bullet-point string resources for [versionName], or null when there is nothing to show. */
  fun highlightsFor(versionName: String): List<Int>? =
    when (versionName) {
      "3.0.2.5" ->
        listOf(
          R.string.whats_new_3_0_2_5_badge_strip,
          R.string.whats_new_3_0_2_5_media_info_badges,
          R.string.whats_new_3_0_2_5_media_info_player,
          R.string.whats_new_3_0_2_5_watch_later,
          R.string.whats_new_3_0_2_5_tv_remote,
          R.string.whats_new_3_0_2_5_readme,
        )
      "3.0.2.6" ->
        listOf(
          R.string.whats_new_3_0_2_6_share,
          R.string.whats_new_3_0_2_6_vp9_fix,
        )
      else -> null
    }
}

/**
 * One-time "What's New" dialog, shown after an update to a version that has
 * highlights. Dismissing it — Got it, View full changelog, back press or
 * tapping outside — records the version as seen, so it never appears twice
 * for the same version.
 */
@Composable
fun WhatsNewDialog(
  versionName: String,
  highlights: List<Int>,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val releaseUrl = "${stringResource(R.string.github_repo_url)}/releases/tag/$versionName"
  val scrollState = rememberScrollState()
  AlertDialog(
    onDismissRequest = onDismiss,
    modifier = modifier,
    title = { Text(stringResource(R.string.whats_new_title, versionName)) },
    text = {
      Column(
        modifier = Modifier.verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        highlights.forEach { highlight ->
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(text = "•", style = MaterialTheme.typography.bodyLarge)
            Text(
              text = stringResource(highlight),
              modifier = Modifier.weight(1f),
              style = MaterialTheme.typography.bodyLarge,
            )
          }
        }
      }
    },
    dismissButton = {
      TextButton(
        onClick = {
          context.startActivity(Intent(Intent.ACTION_VIEW, releaseUrl.toUri()))
          onDismiss()
        },
      ) {
        Text(stringResource(R.string.whats_new_view_changelog))
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.got_it))
      }
    },
  )
}
