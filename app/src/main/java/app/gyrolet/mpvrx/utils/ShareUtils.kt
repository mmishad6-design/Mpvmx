/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.utils

import android.content.Context
import android.content.Intent
import app.gyrolet.mpvrx.R

/**
 * Shares mpvmx itself (the app link) and what is currently playing, through
 * Android's standard share sheet. Text only — no new screens.
 */
object ShareUtils {

  /** "Share the app" text: the mpvmx website (download) plus the GitHub repo. */
  fun shareAppText(context: Context): String =
    context.getString(
      R.string.share_app_text,
      context.getString(R.string.mpvmx_website_url),
      context.getString(R.string.github_repo_url),
    )

  /** "Share what's playing" text: the playing title plus the mpvmx links. */
  fun shareNowPlayingText(context: Context, title: String): String =
    context.getString(
      R.string.share_now_playing_text,
      title.ifBlank { context.getString(R.string.app_name) },
      context.getString(R.string.mpvmx_website_url),
      context.getString(R.string.github_repo_url),
    )

  /** Opens the system share sheet with the app link, so people can download mpvmx. */
  fun shareApp(context: Context) {
    shareText(context, context.getString(R.string.share_mpvmx), shareAppText(context))
  }

  /** Opens the system share sheet with the currently playing title and the mpvmx links. */
  fun shareNowPlaying(context: Context, title: String) {
    shareText(context, context.getString(R.string.share_now_playing), shareNowPlayingText(context, title))
  }

  private fun shareText(context: Context, chooserTitle: String, text: String) {
    val sendIntent =
      Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
      }
    context.startActivity(Intent.createChooser(sendIntent, chooserTitle))
  }
}
