/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package app.gyrolet.mpvrx.ui.preferences

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.gyrolet.mpvrx.presentation.Screen
import app.gyrolet.mpvrx.ui.utils.LocalBackStack
import app.gyrolet.mpvrx.ui.utils.popSafely
import app.gyrolet.mpvrx.utils.clipboard.SafeClipboard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.net.URL

private const val SUPPORT_WALLET = "0x33D54Fe1bb30657De7214B0581cA6D8fC9e65b8D"
private const val TELEGRAM_CHANNEL = "https://t.me/mpvmx"
private const val TELEGRAM_GROUP = "https://t.me/mpvmxofficial"
private const val TELEGRAM_CONTACT = "https://t.me/xyz9825"
private const val GITHUB_PROFILE = "https://github.com/mmishad6-design"
private const val GITHUB_AVATAR = "https://avatars.githubusercontent.com/u/271561859?v=4"

@Serializable
object SupportScreen : Screen {
  @Composable
  override fun Content() {
    val context = LocalContext.current
    val backstack = LocalBackStack.current
    val colors = MaterialTheme.colorScheme
    val githubAvatar = produceState<Bitmap?>(initialValue = null, GITHUB_AVATAR) {
      value = withContext(Dispatchers.IO) {
        runCatching {
          val connection = URL(GITHUB_AVATAR).openConnection().apply {
            connectTimeout = 5_000
            readTimeout = 5_000
            setRequestProperty("User-Agent", "mpvmx-android")
          }
          connection.getInputStream().use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
      }
    }.value

    Scaffold(
      topBar = {
        SettingsTopAppBar(
          title = "Support",
          onBack = { backstack.popSafely() },
        )
      },
    ) { padding ->
      Column(
        modifier = Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        PreferenceCard {
          Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Treat Me a Coffee", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text("Support the development of mpvmx with a voluntary crypto donation.")
            Spacer(Modifier.height(12.dp))
            Text("Network", style = MaterialTheme.typography.labelLarge, color = colors.primary)
            Text("BNB Smart Chain (BEP-20)", fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Text("Wallet address", style = MaterialTheme.typography.labelLarge, color = colors.primary)
            Text(SUPPORT_WALLET, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            Button(
              onClick = { SafeClipboard.copyPlainText(context, "mpvmx BEP-20 support address", SUPPORT_WALLET) },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text("Copy Address")
            }
            Spacer(Modifier.height(8.dp))
            Text(
              "Important: Send only on BNB Smart Chain (BEP-20). Sending through another network may result in permanent loss. No transaction is initiated by this app.",
              style = MaterialTheme.typography.bodySmall,
              color = colors.error,
            )
          }
        }

        PreferenceCard {
          Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Community", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            SupportLink("Telegram Channel", "@mpvmx — release updates and announcements", TELEGRAM_CHANNEL) {
              context.startActivity(Intent(Intent.ACTION_VIEW, TELEGRAM_CHANNEL.toUri()))
            }
            Spacer(Modifier.height(12.dp))
            SupportLink("Telegram Group", "@mpvmxofficial — discussions and community support", TELEGRAM_GROUP) {
              context.startActivity(Intent(Intent.ACTION_VIEW, TELEGRAM_GROUP.toUri()))
            }
            Spacer(Modifier.height(12.dp))
            SupportLink("Contact Mishad on Telegram", "@xyz9825 — direct Telegram contact", TELEGRAM_CONTACT) {
              context.startActivity(Intent(Intent.ACTION_VIEW, TELEGRAM_CONTACT.toUri()))
            }
          }
        }

        PreferenceCard {
          Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("GitHub", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Row(
              modifier = Modifier.fillMaxWidth().clickable {
                context.startActivity(Intent(Intent.ACTION_VIEW, GITHUB_PROFILE.toUri()))
              },
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
              if (githubAvatar != null) {
                Image(
                  bitmap = githubAvatar.asImageBitmap(),
                  contentDescription = "Mishad GitHub profile avatar",
                  modifier = Modifier.size(76.dp).clip(CircleShape),
                )
              } else {
                Surface(
                  modifier = Modifier.size(76.dp),
                  shape = CircleShape,
                  color = colors.secondaryContainer,
                ) {
                  androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                    Text("M", style = MaterialTheme.typography.headlineLarge, color = colors.onSecondaryContainer)
                  }
                }
              }
              Column(modifier = Modifier.weight(1f)) {
                Text("Mishad", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Text("@mmishad6-design", color = colors.primary, style = MaterialTheme.typography.bodyMedium)
                Text(
                  if (githubAvatar != null) "GitHub profile avatar loaded" else "Avatar unavailable offline — tap to open GitHub",
                  style = MaterialTheme.typography.bodySmall,
                  color = colors.onSurfaceVariant,
                )
              }
            }
            Spacer(Modifier.height(12.dp))
            Text("Developer and maintainer of mpvmx (MISHAD EDITION).")
            Spacer(Modifier.height(12.dp))
            Button(
              onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, GITHUB_PROFILE.toUri())) },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text("View GitHub Profile")
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SupportLink(
  title: String,
  description: String,
  url: String,
  onClick: () -> Unit,
) {
  Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
  }
}
