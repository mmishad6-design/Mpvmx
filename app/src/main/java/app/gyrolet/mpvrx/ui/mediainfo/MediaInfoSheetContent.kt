// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.ui.mediainfo

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.AppearancePreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.controls.components.MediaFormatBadges
import app.gyrolet.mpvrx.ui.player.resolveLocalPath
import app.gyrolet.mpvrx.utils.media.MediaInfoOps
import org.koin.compose.koinInject

/**
 * Slimmed in-player rendering of a [MediaInfoOps.Report].
 *
 * Upstream renders the same report with the full tabbed MediaInfoDetails
 * (Overview / Video / Audio / Subtitles / Image / Chapters / Other / Raw),
 * which is the whole Media Info screen renderer. Porting that would rewrite
 * mpvmx's Media Info screen onto the Report model, so this sheet instead
 * renders one scrollable column from the same [MediaInfoOps.MediaInfoData]:
 * the logo badge row (PR #3), the four stat cards, per-stream detail rows,
 * file history, chapters and the raw report text. Everything the upstream
 * sheet shows is present; only the tab chrome, embedded artwork and the
 * value-detail dialog are left out.
 */
internal object MediaInfoDetails {
  @Composable
  fun LoadingContent() {
    Box(
      modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
      contentAlignment = Alignment.Center,
    ) {
      Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator()
        Text(
          text = stringResource(R.string.ui_analyzing_media_file),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }

  @Composable
  fun ErrorContent(errorMessage: String) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(
        imageVector = Icons.RoundedFilled.Info,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(32.dp),
      )
      Text(
        text = errorMessage,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }

  @Composable
  fun Content(
    report: MediaInfoOps.Report,
    fileName: String,
    fileUri: Uri?,
    inPlayer: Boolean = false,
    playbackSnapshot: Boolean = false,
  ) {
    // inPlayer only records that this content came from the player rather
    // than the Media Info screen; the sheet always renders the same layout.
    val context = LocalContext.current
    val data = report.data
    val appearancePreferences = koinInject<AppearancePreferences>()
    val colorizeBadges by appearancePreferences.colorizeMediaFormatBadges.collectAsState()
    val formatBadges = remember(data, fileName) { data.overviewBadges(fileName) }
    val filePath = remember(fileUri) { fileUri?.let { uri -> uri.resolveLocalPath(context) ?: uri.toString() } }
    val fileHistory by produceState(emptyList<Pair<String, String>>(), fileUri) {
      value = fileUri?.let { loadMediaFileHistory(context, it) }.orEmpty()
    }
    val chapters = remember(report.rawText) { parseMenuChapters(report.rawText) }
    val primaryVideo = data.videoStreams.firstOrNull()
    val (resolutionLabel, resolutionValue) = remember(primaryVideo) { resolutionStat(primaryVideo) }

    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      if (playbackSnapshot) {
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
        ) {
          Text(
            text = stringResource(R.string.media_info_playback_snapshot),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
          )
        }
      }

      // Hero: container badge + file name.
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (data.general.format.isNotBlank()) {
          Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
            contentColor = MaterialTheme.colorScheme.primary,
          ) {
            Text(
              text = data.general.format.uppercase(),
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }
        Text(
          text = fileName,
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }

      // Logo badge row: the same badges the player strip and the Media Info
      // Overview tab show (source, resolution, codec, HDR/SDR, audio, channels).
      if (formatBadges.isNotEmpty()) {
        val badgeBackground = MaterialTheme.colorScheme.surfaceContainerLow
        Surface(shape = MaterialTheme.shapes.large, color = badgeBackground) {
          MediaFormatBadges(
            badges = formatBadges,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            background = badgeBackground,
            colorize = colorizeBadges,
            rowSpacing = 8.dp,
          )
        }
      }

      // Quick stats grid.
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          StatTile(
            title = stringResource(R.string.ui_resolution),
            value = resolutionValue,
            subtitle = resolutionLabel,
            modifier = Modifier.weight(1f),
          )
          StatTile(
            title = stringResource(R.string.ui_file_size),
            value = data.general.fileSize.ifBlank { "Unknown" },
            modifier = Modifier.weight(1f),
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          StatTile(
            title = stringResource(R.string.ui_duration),
            value = data.general.duration.ifBlank { "Unknown" },
            modifier = Modifier.weight(1f),
          )
          StatTile(
            title = stringResource(R.string.ui_bitrate),
            value = data.general.overallBitRate.ifBlank { "Unknown" },
            modifier = Modifier.weight(1f),
          )
        }
      }

      // General + file history.
      DetailSection(title = stringResource(R.string.media_info_tab_overview)) {
        propertyRow("Format", data.general.format)
        propertyRow("File size", data.general.fileSize)
        propertyRow("Duration", data.general.duration)
        propertyRow("Overall bit rate", data.general.overallBitRate)
        propertyRow("Title", data.general.title)
        filePath?.takeIf(String::isNotBlank)?.let { propertyRow(stringResource(R.string.media_info_file_path), it) }
        fileHistory.forEach { (label, value) -> propertyRow(label, value) }
      }

      data.videoStreams.forEachIndexed { index, stream ->
        DetailSection(title = "${stringResource(R.string.media_info_tab_video)} ${index + 1}") {
          propertyRow("Format", stream.format)
          propertyRow("Format info", stream.formatInfo)
          propertyRow("Format profile", stream.formatProfile)
          propertyRow("Codec ID", stream.codecId)
          propertyRow("Width", stream.width)
          propertyRow("Height", stream.height)
          propertyRow("Frame rate", stream.frameRate)
          propertyRow("HDR format", stream.hdrFormat)
          propertyRow("Bit depth", stream.bitDepth)
          propertyRow("Bit rate", stream.bitRate)
          propertyRow("Color space", stream.colorSpace)
        }
      }

      data.audioStreams.forEachIndexed { index, stream ->
        DetailSection(title = "${stringResource(R.string.media_info_tab_audio)} ${index + 1}") {
          propertyRow("Format", stream.format)
          propertyRow("Format info", stream.formatInfo)
          propertyRow("Format profile", stream.formatProfile)
          propertyRow("Codec ID", stream.codecId)
          propertyRow("Channels", stream.channels)
          propertyRow("Channel layout", stream.channelLayout)
          propertyRow("Sampling rate", stream.samplingRate)
          propertyRow("Bit depth", stream.bitDepth)
          propertyRow("Bit rate", stream.bitRate)
          propertyRow("Title", stream.title)
          propertyRow("Language", stream.language)
        }
      }

      data.textStreams.forEachIndexed { index, stream ->
        DetailSection(title = "${stringResource(R.string.media_info_tab_subtitles)} ${index + 1}") {
          propertyRow("Format", stream.format)
          propertyRow("Codec ID", stream.codecId)
          propertyRow("Title", stream.title)
          propertyRow("Language", stream.language)
          if (stream.hearingImpaired) propertyRow("Accessibility", "CC / SDH")
        }
      }

      if (chapters.isNotEmpty()) {
        DetailSection(title = stringResource(R.string.media_info_tab_chapters)) {
          chapters.forEach { (time, title) -> propertyRow(time, title) }
        }
      }

      // Raw report text (also what "Copy all" copies).
      DetailSection(title = stringResource(R.string.media_info_tab_raw)) {
        SelectionContainer {
          Text(
            text = report.rawText,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Spacer(Modifier.height(8.dp))
    }
  }

  @Composable
  private fun StatTile(
    title: String,
    value: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
  ) {
    Surface(
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surfaceContainerLow,
      modifier = modifier,
    ) {
      Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(
          text = title,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = value,
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        subtitle?.takeIf(String::isNotBlank)?.let {
          Text(
            text = it,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }

  @Composable
  private fun DetailSection(
    title: String,
    content: @Composable () -> Unit,
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.primary,
      )
      Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
      ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
          content()
        }
      }
    }
  }

  @Composable
  private fun propertyRow(label: String, value: String) {
    if (value.isBlank()) return
    Row(
      modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.weight(0.4f),
      )
      Text(
        text = value,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.weight(0.6f),
      )
    }
  }

  /** Chapters come from the "Menu" section of the formatted report text. */
  private fun parseMenuChapters(rawText: String): List<Pair<String, String>> {
    val lines = rawText.lineSequence().toList()
    val menuIndex = lines.indexOfFirst { it.trim().equals("Menu", ignoreCase = true) }
    if (menuIndex < 0) return emptyList()
    return lines
      .drop(menuIndex + 1)
      .takeWhile { it.isNotBlank() }
      .mapNotNull { line ->
        val parts = line.split(" : ", limit = 2)
        if (parts.size == 2) parts[0].trim() to parts[1].trim() else null
      }
  }

  private fun resolutionStat(video: MediaInfoOps.VideoStreamInfo?): Pair<String, String> {
    if (video == null) return "" to "No Video"
    val w = video.width.filter(Char::isDigit)
    val h = video.height.filter(Char::isDigit)
    val label =
      when {
        h == "2160" || w == "3840" -> "4K UHD"
        h == "1440" || w == "2560" -> "2K QHD"
        h == "1080" -> "1080p FHD"
        h == "720" -> "720p HD"
        else -> ""
      }
    val value =
      if (w.isNotEmpty() && h.isNotEmpty()) {
        "${w}x$h"
      } else {
        "Unknown"
      }
    return label to value
  }
}
