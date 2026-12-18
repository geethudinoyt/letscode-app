package com.letscode.buddy.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.letscode.buddy.bridge.AiBridgeState
import com.letscode.buddy.ui.components.CircleIconButton
import com.letscode.buddy.ui.components.GhostButton
import com.letscode.buddy.ui.components.IconTile
import com.letscode.buddy.ui.components.Overline
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SurfaceCard
import com.letscode.buddy.ui.theme.Buddy
import com.letscode.buddy.ui.theme.JetBrainsMono

private val SNIPPETS = listOf("Agent prompt", "cURL", "JavaScript", "Android / ADB")

/**
 * AI Bridge — the core connector that turns this phone into a local OpenAI-compatible endpoint
 * for the app each participant is building. The header stays pinned; only the content scrolls.
 */
@Composable
fun BridgeScreen(
    state: AiBridgeState,
    onBack: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onSignIn: () -> Unit,
    onCancelSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onTest: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var snippetTab by rememberSaveable { mutableStateOf(SNIPPETS.first()) }
    val baseUrl = state.baseUrl
    val key = state.localKey

    fun copy(label: String, value: String) {
        clipboard.setText(AnnotatedString(value))
        Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
    }

    val agentPrompt = remember(baseUrl, key, state.model) {
        """
You are helping me build an application that uses an OpenAI-compatible AI API.

The API bridge is already running on my Android device:
- Base URL: $baseUrl
- API key: $key
- Model: ${state.model}
- Authentication header: Authorization: Bearer <API key>

Available endpoints:
- POST /chat/completions — OpenAI Chat Completions, supports stream: true (SSE)
- GET /models — list available models
- POST /responses — OpenAI Responses-compatible
- POST /messages — Anthropic Messages-compatible (if supported by the upstream)

Please:
1. Use the official OpenAI SDK (or fetch) configured with this base URL, API key, and model.
2. Read the key from an environment variable or local config — never hard-code it in shared source code.
3. Support streaming responses. When the user sends several requests concurrently, let them run in parallel.
4. Handle HTTP 429 and 5xx with a friendly message and one short retry; show the API error message when present.
5. If this is a native Android app that calls 127.0.0.1 directly, allow cleartext traffic for localhost only (network security config or usesCleartextTraffic for debug builds).
6. Test the integration by calling GET /models and then a short chat completion, and tell me what worked.
        """.trimIndent()
    }

    val curlSnippet = remember(baseUrl, key, state.model) {
        """
curl -s $baseUrl/models \
  -H "Authorization: Bearer $key"

curl -N $baseUrl/chat/completions \
  -H "Authorization: Bearer $key" \
  -H "Content-Type: application/json" \
  -d '{"model":"${state.model}","stream":true,"messages":[{"role":"user","content":"Say hello"}]}'
        """.trimIndent()
    }

    val jsSnippet = remember(baseUrl, key, state.model) {
        """
const res = await fetch("$baseUrl/chat/completions", {
  method: "POST",
  headers: {
    "Authorization": "Bearer $key",
    "Content-Type": "application/json",
  },
  body: JSON.stringify({
    model: "${state.model}",
    stream: true,
    messages: [{ role: "user", content: "Say hello" }],
  }),
});
if (!res.ok) throw new Error(await res.text());
const reader = res.body.getReader();
const decoder = new TextDecoder();
while (true) {
  const { done, value } = await reader.read();
  if (done) break;
  processChunks(decoder.decode(value, { stream: true }));
}
        """.trimIndent()
    }

    val adbSnippet = remember(baseUrl, key, state.model) {
        """
# Forward the phone's loopback bridge to this computer (USB or emulator)
adb forward tcp:8787 tcp:8787

# Then laptop apps use the same base URL shown below:
#   $baseUrl
#   API key: $key
#   model: ${state.model}

# Check the bridge from the computer:
curl -s http://127.0.0.1:8787/health
curl -s http://127.0.0.1:8787/v1/models \
  -H "Authorization: Bearer $key"
        """.trimIndent()
    }

    val accent = MaterialTheme.colorScheme.secondary
    val liveTint = Buddy.Mint
    val heroTint = when {
        state.running -> liveTint
        state.starting -> MaterialTheme.colorScheme.primary
        else -> accent
    }
    val stateLabel = when {
        state.running -> "LIVE"
        state.starting -> "STARTING"
        else -> "OFF"
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // ---------------------------------------------------------------- pinned header
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack, size = 44.dp)
            Column(Modifier.weight(1f)) {
                Overline("CONNECTOR FOR YOUR APP", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(1.dp))
                Text(
                    "AI Bridge",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            Pill(
                text = stateLabel,
                tint = heroTint,
                container = heroTint.copy(alpha = 0.15f),
            )
        }

        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 34.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // ---------------------------------------------------------------- hero status
            SurfaceCard(
                padding = PaddingValues(0.dp),
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                borderColor = heroTint.copy(alpha = 0.5f),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    accent.copy(alpha = 0.25f),
                                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0f),
                                    heroTint.copy(alpha = if (state.running) 0.17f else 0.08f),
                                ),
                            ),
                        )
                        .padding(18.dp),
                ) {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            Modifier.size(50.dp).clip(RoundedCornerShape(16.dp)).background(heroTint.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Api, null, tint = heroTint, modifier = Modifier.size(26.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                when {
                                    state.running -> "Your connector is live"
                                    state.starting -> "Starting connector\u2026"
                                    else -> "Connect the app you're building"
                                },
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                when {
                                    state.running -> "Your local OpenAI-compatible endpoint is ready for requests from your app."
                                    state.starting -> "Opening a private endpoint on this phone\u2026"
                                    else -> "Turn this phone into a local OpenAI-compatible endpoint for your project. Start it, copy three values, keep building."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill(
                            text = when {
                                state.signedIn -> "KILO ACCOUNT"
                                state.running -> "GUEST MODE"
                                else -> "READY TO START"
                            },
                            tint = when {
                                state.signedIn -> Buddy.Lime
                                state.running -> liveTint
                                else -> accent
                            },
                            container = (when {
                                state.signedIn -> Buddy.Lime
                                state.running -> liveTint
                                else -> accent
                            }).copy(alpha = 0.14f),
                        )
                        if (state.requestCount > 0) {
                            Pill(text = "${state.requestCount} REQUESTS", tint = MaterialTheme.colorScheme.tertiary, container = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f))
                        } else {
                            Pill(text = if (state.running) "STREAMING READY" else "NO SDK SWAP", tint = MaterialTheme.colorScheme.onSurfaceVariant, container = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        }
                    }
                    if (state.lastError.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Buddy.Coral.copy(alpha = 0.10f))
                                .border(1.dp, Buddy.Coral.copy(alpha = 0.38f), RoundedCornerShape(14.dp))
                                .padding(12.dp),
                        ) {
                            Text(state.lastError, style = MaterialTheme.typography.bodySmall, color = Buddy.Coral)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    if (state.running) {
                        GhostButton(
                            text = "Stop bridge",
                            onClick = onStop,
                            modifier = Modifier.fillMaxWidth(),
                            icon = Icons.Rounded.StopCircle,
                            tint = Buddy.Coral,
                            container = Buddy.Coral.copy(alpha = 0.13f),
                        )
                    } else {
                        PrimaryButton(
                            text = if (state.starting) "Starting\u2026" else "Start bridge",
                            onClick = onStart,
                            modifier = Modifier.fillMaxWidth(),
                            icon = Icons.Rounded.PlayArrow,
                            enabled = !state.starting,
                            loading = state.starting,
                        )
                    }
                }
            }

            // ---------------------------------------------------------------- endpoint details or how-it-works
            if (state.running) {
                SurfaceCard(padding = PaddingValues(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Connection details", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                            Text("Use these three values in your app's OpenAI client.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Pill(text = "READY", tint = liveTint, container = liveTint.copy(alpha = 0.14f))
                    }
                    Spacer(Modifier.height(12.dp))
                    CopyValueRow("Base URL", baseUrl, Icons.Rounded.Link) { copy("Base URL", baseUrl) }
                    Spacer(Modifier.height(8.dp))
                    CopyValueRow("API key", key, Icons.Rounded.Key) { copy("API key", key) }
                    Spacer(Modifier.height(8.dp))
                    CopyValueRow("Model", state.model, Icons.Rounded.Api) { copy("Model", state.model) }
                    Spacer(Modifier.height(12.dp))
                    GhostButton(
                        text = if (state.testRunning) "Testing connector\u2026" else "Send test request",
                        onClick = onTest,
                        modifier = Modifier.fillMaxWidth(),
                        icon = Icons.Rounded.Terminal,
                        enabled = !state.testRunning,
                        tint = MaterialTheme.colorScheme.onSurface,
                        container = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    )
                    if (state.testRunning) {
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                            Text("Calling $baseUrl/chat/completions\u2026", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (state.testResult.isNotBlank()) {
                        val ok = state.testOk == true
                        val tint = if (ok) liveTint else Buddy.Coral
                        Spacer(Modifier.height(10.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(tint.copy(alpha = 0.10f))
                                .border(1.dp, tint.copy(alpha = 0.38f), RoundedCornerShape(14.dp))
                                .padding(12.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.Top) {
                                Icon(
                                    if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = tint,
                                    modifier = Modifier.size(18.dp),
                                )
                                SelectionContainer(Modifier.weight(1f)) {
                                    Text(
                                        state.testResult,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                SurfaceCard(padding = PaddingValues(16.dp)) {
                    Text("How the connector works", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(3.dp))
                    Text("No backend to deploy. No SDK to replace.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    ConnectorStep("1", "Start the bridge", "Buddy opens a private endpoint on 127.0.0.1:8787 inside this phone.")
                    Spacer(Modifier.height(10.dp))
                    ConnectorStep("2", "Paste one snippet", "Hand your coding agent the prompt, or copy cURL, JavaScript or the ADB command.")
                    Spacer(Modifier.height(10.dp))
                    ConnectorStep("3", "Keep building", "Your app calls Buddy's connector with an OpenAI-compatible client. Streaming is supported.")
                }
            }

            // ---------------------------------------------------------------- snippets
            SurfaceCard(padding = PaddingValues(16.dp)) {
                Text("Use it in your app", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                Text(
                    "Paste the agent prompt into your coding agent, or copy a ready-to-run snippet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(11.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SNIPPETS.chunked(2).forEach { rowTabs ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowTabs.forEach { tab ->
                                SnippetTab(
                                    label = tab,
                                    selected = snippetTab == tab,
                                    onClick = { snippetTab = tab },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(11.dp))
                val snippet = when (snippetTab) {
                    "Agent prompt" -> agentPrompt
                    "cURL" -> curlSnippet
                    "JavaScript" -> jsSnippet
                    else -> adbSnippet
                }
                SnippetBlock(snippet)
                Spacer(Modifier.height(10.dp))
                GhostButton(
                    text = "Copy ${snippetTab.lowercase()}",
                    onClick = { copy(snippetTab, snippet) },
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.ContentCopy,
                    tint = MaterialTheme.colorScheme.onSurface,
                    container = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                )
            }

            // ---------------------------------------------------------------- Kilo account
            SurfaceCard(padding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconTile(Icons.Rounded.Key, tint = Buddy.Lime, size = 42.dp)
                    Column(Modifier.weight(1f)) {
                        Text("Kilo account", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            if (state.signedIn) "Connected. Requests use your own Kilo account's free allowance."
                            else "Optional. Sign in once with your own Kilo account; without it the bridge uses Kilo's anonymous free guest route.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))

                if (state.signedIn) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("SIGNED IN", tint = liveTint, container = liveTint.copy(alpha = 0.14f))
                        if (state.lastMode == "guest") Pill("FALLBACK GUEST", tint = Buddy.Coral, container = Buddy.Coral.copy(alpha = 0.12f))
                    }
                    Spacer(Modifier.height(10.dp))
                    GhostButton(
                        text = "Sign out & revoke Kilo access",
                        onClick = onSignOut,
                        modifier = Modifier.fillMaxWidth(),
                        icon = Icons.Rounded.Logout,
                        tint = Buddy.Coral,
                        container = Buddy.Coral.copy(alpha = 0.12f),
                    )
                } else if (state.deviceFlow != null) {
                    val flow = state.deviceFlow!!
                    Text("1. Open Kilo sign-in in your browser", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton(
                        text = "Open Kilo sign-in",
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(flow.verificationUri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        icon = Icons.Rounded.OpenInNew,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("2. Enter this one-time code", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SelectionContainer(Modifier.weight(1f)) {
                            Text(
                                flow.userCode,
                                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold, letterSpacing = 2.sp),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        IconButton(onClick = { copy("Kilo code", flow.userCode) }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy code", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                        Text("Waiting for you to approve in Kilo\u2026 this screen updates automatically.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (state.authError.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(state.authError, style = MaterialTheme.typography.bodySmall, color = Buddy.Coral)
                    }
                    Spacer(Modifier.height(8.dp))
                    GhostButton("Cancel sign-in", onCancelSignIn, Modifier.fillMaxWidth())
                } else {
                    if (state.authError.isNotBlank()) {
                        Text(state.authError, style = MaterialTheme.typography.bodySmall, color = Buddy.Coral)
                        Spacer(Modifier.height(8.dp))
                    }
                    GhostButton(
                        text = if (state.authBusy) "Preparing sign-in\u2026" else "Sign in with Kilo",
                        onClick = onSignIn,
                        modifier = Modifier.fillMaxWidth(),
                        icon = Icons.Rounded.OpenInNew,
                        enabled = !state.authBusy,
                        tint = MaterialTheme.colorScheme.onSurface,
                        container = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "You'll get a one-time code and approve access on Kilo's official sign-in page. The bridge never sees your Kilo password. Guest mode still works if you skip this.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // ---------------------------------------------------------------- notes
            SurfaceCard(padding = PaddingValues(16.dp), borderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)) {
                Text("Good to know", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "\u2022 The bridge listens only on 127.0.0.1:${state.port} and requires the API key shown above.\n" +
                        "\u2022 Keep the app running; Android may stop background work if you force-stop the app or restrict battery usage.\n" +
                        "\u2022 Free models can change or be rate-limited. If a request returns 429, wait briefly or try again.\n" +
                        "\u2022 Free routes may log prompts; never send personal, private, or confidential data.\n" +
                        "\u2022 Native Android apps that call 127.0.0.1 directly must allow cleartext traffic for localhost (debug builds only).\n" +
                        "\u2022 Connects to Kilo AI Gateway. Not affiliated with or endorsed by Kilo Code / Anaconda.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 19.sp,
                )
            }
        }
    }
}

@Composable
private fun SnippetTab(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .border(1.dp, if (selected) Color.Transparent else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ConnectorStep(number: String, title: String, body: String) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(number, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.secondary)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(1.dp))
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CopyValueRow(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onCopy: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.sp)
            SelectionContainer {
                Text(
                    value,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        IconButton(onClick = onCopy) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy $label", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun SnippetBlock(text: String) {
    SelectionContainer {
        Text(
            text,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                .padding(12.dp),
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono, fontSize = 11.sp),
            color = MaterialTheme.colorScheme.onSurface,
            lineHeight = 17.sp,
        )
    }
}
