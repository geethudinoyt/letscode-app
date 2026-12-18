package com.letscode.buddy.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.letscode.buddy.ai.CoachPrompts
import com.letscode.buddy.core.CoachLogic
import com.letscode.buddy.core.SubmissionPack
import com.letscode.buddy.ui.AppViewModel
import com.letscode.buddy.ui.ShareUtils
import com.letscode.buddy.ui.components.BuddyMarkdown
import com.letscode.buddy.ui.components.BuddyTextField
import com.letscode.buddy.ui.components.GhostButton
import com.letscode.buddy.ui.components.IconTile
import com.letscode.buddy.ui.components.Pill
import com.letscode.buddy.ui.components.PrimaryButton
import com.letscode.buddy.ui.components.SurfaceCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val JUDGE_DRILL = listOf(
    "In one sentence, what specific problem does your agent solve, and who has that problem?",
    "What does the agent finish end to end by itself — and what part still needs a human?",
    "How do you know it works? Walk me through the exact example you ran.",
    "What did you build during the 24-hour window, and which templates or boilerplate did you use?",
    "How will I run the demo or read the repository right now?",
    "What is the one thing that is not finished yet?",
)

private fun drillReply(previousAnswer: String, turn: Int): String {
    val feedback = if (previousAnswer.isBlank()) "\u2014" else when (turn % 3) {
        0 -> "Good start — name the user and the concrete result so the problem sounds testable."
        1 -> "Specific answer — now point at the one working example a judge can see."
        else -> "Honest and clear. Keep it under 25 seconds and finish on what already works."
    }
    return "Feedback: $feedback\nJudge: ${JUDGE_DRILL[turn % JUDGE_DRILL.size]}"
}

/** Pitch coach: 60-second demo script + 3-slide outline + AI judge roleplay. */
@Composable
fun PitchCoachScreen(appVm: AppViewModel, onBack: () -> Unit) {
    val settings by appVm.settings.collectAsStateWithLifecycle()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    val scope = rememberCoroutineScope()
    var title by rememberSaveable { mutableStateOf(settings.submissionTitle) }
    var problem by rememberSaveable { mutableStateOf(settings.submissionProblem) }
    var notes by rememberSaveable { mutableStateOf(settings.projectNotes) }
    var stack by rememberSaveable { mutableStateOf(settings.projectStack.ifBlank { settings.interests }) }
    var pack by rememberSaveable { mutableStateOf("") }
    var packEngine by rememberSaveable { mutableStateOf("") }
    var packAi by rememberSaveable { mutableStateOf(false) }
    var packPending by rememberSaveable { mutableStateOf(false) }
    var packNote by rememberSaveable { mutableStateOf("") }

    val messages = remember { mutableStateListOf<Pair<String, String>>() }
    var judgeInput by rememberSaveable { mutableStateOf("") }
    var judgePending by rememberSaveable { mutableStateOf(false) }
    var judgeError by rememberSaveable { mutableStateOf("") }
    var judgeHasAi by rememberSaveable { mutableStateOf(false) }
    var judgeEngine by rememberSaveable { mutableStateOf("") }

    val hours = availableBuildMs(settings.startAt, settings.deadlineAt, now) / 3_600_000.0

    fun snapshot() = settings.copy(
        submissionTitle = title.trim(),
        submissionProblem = problem.trim(),
        projectNotes = notes.trim(),
        projectStack = stack.trim(),
    )

    fun buildPack() {
        appVm.savePitchFacts(title, problem, notes)
        val snap = snapshot()
        // Built-in version appears immediately, then AI replaces it if available.
        pack = CoachLogic.pitchMarkdown(title, problem, settings.submissionPitch, notes, stack, snap.track)
        packAi = false
        packEngine = ""
        packNote = ""
        packPending = true
        scope.launch {
            runCatching { appVm.askCoach(CoachPrompts.pitch(snap, hours)) }
                .onSuccess {
                    pack = it.text
                    packEngine = it.engine
                    packAi = true
                }
                .onFailure {
                    packNote = "AI is unavailable right now (${it.message?.take(120) ?: "no connection"}). Showing the built-in pitch pack."
                }
            packPending = false
        }
    }

    fun transcriptText(): String = messages.joinToString("\n") { (role, text) ->
        if (role == "You") "Participant: ${text.replace("\n", " ")}" else "Judge: ${text.replace("\n", " ")}"
    }

    fun startJudge() {
        if (judgePending) return
        appVm.savePitchFacts(title, problem, notes)
        messages.clear()
        judgeError = ""
        judgeHasAi = false
        judgeEngine = ""
        val fallback = drillReply("", 0)
        messages.add("Judge" to fallback)
        judgePending = true
        scope.launch {
            runCatching { appVm.askCoach(CoachPrompts.judgeStart(snapshot(), hours)) }
                .onSuccess { res ->
                    if (messages.isNotEmpty()) messages[0] = "Judge" to res.text
                    judgeHasAi = true
                    judgeEngine = res.engine
                }
                .onFailure {
                    judgeError = "AI judge unavailable (${it.message?.take(120) ?: "no connection"}). Using the built-in judge drill."
                }
            judgePending = false
        }
    }

    fun sendToJudge() {
        val answer = judgeInput.trim()
        if (answer.isEmpty() || judgePending) return
        val completingDrill = messages.isEmpty()
        if (completingDrill) {
            startJudge()
            return
        }
        messages.add("You" to answer)
        judgeInput = ""
        judgeError = ""
        judgePending = true
        val turns = messages.count { it.first == "You" }
        val history = transcriptText()
        scope.launch {
            runCatching { appVm.askCoach(CoachPrompts.judgeTurn(snapshot(), hours, history)) }
                .onSuccess { res ->
                    messages.add("Judge" to res.text)
                    judgeHasAi = true
                    judgeEngine = res.engine
                }
                .onFailure {
                    messages.add("Judge" to drillReply(answer, turns))
                    judgeError = "AI judge unavailable (${it.message?.take(120) ?: "no connection"}). The built-in judge drill continued."
                }
            judgePending = false
        }
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    CoachScaffold(title = "Pitch coach", overline = "HACKATHON HQ \u00b7 DEMO COACH", onBack = onBack) {
        CoachSegmentedTabs(listOf("Pitch pack", "Practice"), tab, { tab = it })
        if (tab == 0) {
            CoachHint("The demo is the scariest five minutes. Turn your own notes into a 60-second script, a 3-slide outline and judge answers — then practice against a judge who asks the awkward questions.")
            SurfaceCard(padding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconTile(Icons.Rounded.Psychology, tint = MaterialTheme.colorScheme.secondary, size = 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text("Your project facts", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        CoachHint("Filled from your Submission Pack. Keep them honest — the coach only uses what you write here.")
                    }
                    Pill(
                        text = when {
                            hours <= 0.0 -> "CLOSED"
                            else -> "${CoachLogic.fmtHours(hours)} left"
                        },
                        tint = MaterialTheme.colorScheme.secondary,
                        container = MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f),
                    )
                }
                Spacer(Modifier.height(10.dp))
                BuddyTextField(
                    value = title,
                    onValueChange = { title = it.take(80) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = "Project title",
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                BuddyTextField(
                    value = problem,
                    onValueChange = { problem = it.take(300) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = "Specific, testable problem: who needs what result?",
                    singleLine = false,
                    minLines = 2,
                    maxLines = 4,
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                BuddyTextField(
                    value = notes,
                    onValueChange = { notes = it.take(700) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = "What works right now? e.g. agent reads 3 receipts and outputs a sorted table",
                    singleLine = false,
                    minLines = 2,
                    maxLines = 5,
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                BuddyTextField(
                    value = stack,
                    onValueChange = { stack = it.take(120) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = "Stack you will mention (e.g. Python, Gemini API, Streamlit)",
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                PrimaryButton(
                    text = if (packPending) "Building your pitch pack…" else "Build my pitch pack",
                    onClick = { buildPack() },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = problem.trim().length >= 10 && !packPending,
                    loading = packPending,
                )
                if (problem.trim().length < 10) {
                    Spacer(Modifier.height(6.dp))
                    CoachHint("Write a problem statement first (at least 10 characters) — it is the first thing judges score.")
                }
            }

            if (packNote.isNotBlank()) CoachErrorCard(packNote)
            CoachResultCard(
                text = pack,
                engine = packEngine,
                isAi = packAi,
                pending = packPending && pack.isNotBlank(),
                pendingLabel = "Buddy is writing a sharper pitch pack… the built-in version is below.",
                footerLabel = "Built-in pitch pack from your own notes · works offline, no AI needed.",
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton(
                    text = if (messages.isEmpty()) "Practice with AI judge \u2192" else "Continue practice \u2192",
                    onClick = { tab = 1 },
                    modifier = Modifier.fillMaxWidth(),
                    tint = MaterialTheme.colorScheme.secondary,
                    container = MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f),
                    icon = Icons.Rounded.Psychology,
                )
            }
        }
        if (tab == 1) {
            CoachHint("Answer each question like it is the real 3-minute pitch Q&A. The judge gives one line of feedback, then asks the next question on problem, agent behaviour, execution, originality or proof.")

            // ------------------------------------------------------------ judge roleplay
            Spacer(Modifier.height(4.dp))
            Text("Practice against the AI judge", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            CoachHint("Answer each question like you're in the 3-minute pitch Q&A. The judge gives one line of feedback, then asks the next question about problem, agent behaviour, technical execution, originality or proof.")
            if (messages.isEmpty()) {
                PrimaryButton(
                    text = if (judgePending) "Judge is joining…" else "Start mock pitch Q&A",
                    onClick = { startJudge() },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !judgePending,
                    loading = judgePending,
                )
            } else {
                messages.forEachIndexed { idx, (role, text) ->
                    SurfaceCard(
                        padding = PaddingValues(13.dp),
                        borderColor = (if (role == "Judge") MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary).copy(alpha = 0.4f),
                    ) {
                        Text(
                            if (role == "Judge") "JUDGE" else "YOU",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (role == "Judge") MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(4.dp))
                        if (role == "Judge") {
                            BuddyMarkdown(text, color = MaterialTheme.colorScheme.onSurface, textStyle = MaterialTheme.typography.bodyMedium)
                        } else {
                            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                        }
                        if (role == "Judge" && idx == messages.lastIndex) {
                            Spacer(Modifier.height(6.dp))
                            if (judgeHasAi) {
                                GeneralAiFooter(judgeEngine)
                            } else {
                                FallbackFooter("Built-in judge drill \u00b7 offline fallback, not AI.")
                            }
                        }
                    }
                }
                if (judgePending) {
                    Text("Judge is thinking…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                }
                if (judgeError.isNotBlank()) CoachErrorCard(judgeError)
                BuddyTextField(
                    value = judgeInput,
                    onValueChange = { judgeInput = it.take(600) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = "Answer the judge in 2–3 sentences…",
                    singleLine = false,
                    minLines = 2,
                    maxLines = 5,
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton(
                        text = "Restart",
                        onClick = {
                            messages.clear()
                            judgeError = ""
                            judgeHasAi = false
                            judgeInput = ""
                        },
                        modifier = Modifier.weight(1f),
                        tint = MaterialTheme.colorScheme.onSurface,
                        enabled = !judgePending,
                    )
                    PrimaryButton(
                        text = if (judgePending) "Sending…" else "Answer the judge",
                        onClick = { sendToJudge() },
                        modifier = Modifier.weight(1.6f),
                        enabled = judgeInput.trim().length >= 2 && !judgePending,
                        loading = judgePending,
                    )
                }
            }
        }
    }
}


/** README + 100-word description drafter that can fill the Submission Pack from the participant's notes. */
@Composable
fun ReadmeCoachScreen(appVm: AppViewModel, onBack: () -> Unit) {
    val settings by appVm.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var title by rememberSaveable { mutableStateOf(settings.submissionTitle) }
    var problem by rememberSaveable { mutableStateOf(settings.submissionProblem) }
    var notes by rememberSaveable { mutableStateOf(settings.projectNotes) }
    var stack by rememberSaveable { mutableStateOf(settings.projectStack.ifBlank { settings.interests }) }
    var repo by rememberSaveable { mutableStateOf(settings.submissionRepo) }
    var demo by rememberSaveable { mutableStateOf(settings.submissionVideo) }
    var build by rememberSaveable { mutableStateOf(settings.submissionBuild) }
    var result by rememberSaveable { mutableStateOf(if (settings.readmeDraft.isNotBlank()) settings.readmeDraft else "") }
    var engine by rememberSaveable { mutableStateOf("") }
    var isAi by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf(false) }
    var note by rememberSaveable { mutableStateOf("") }
    var savedMsg by rememberSaveable { mutableStateOf("") }

    fun snapshot() = settings.copy(
        submissionTitle = title.trim(),
        submissionProblem = problem.trim(),
        projectNotes = notes.trim(),
        projectStack = stack.trim(),
        submissionRepo = repo.trim(),
        submissionVideo = demo.trim(),
        submissionBuild = build.trim(),
    )

    fun draft() {
        val snap = snapshot()
        appVm.savePitchFacts(title, problem, notes)
        val shortPitch = if (settings.submissionPitch.isNotBlank()) settings.submissionPitch else CoachLogic.localShortPitch(title, problem, notes)
        val local = "### 100-word description\n$shortPitch\n\n### README.md\n" + CoachLogic.localReadme(
            title, shortPitch, problem, notes, stack, repo, demo, build, settings.name,
        )
        result = local
        isAi = false
        engine = ""
        note = ""
        savedMsg = ""
        pending = true
        scope.launch {
            runCatching { appVm.askCoach(CoachPrompts.drafter(snap)) }
                .onSuccess {
                    result = it.text
                    engine = it.engine
                    isAi = true
                }
                .onFailure {
                    note = "AI is unavailable right now (${it.message?.take(120) ?: "no connection"}). Showing the built-in draft."
                }
            pending = false
        }
    }

    fun saveToPack() {
        val (pitchPart, readmePart) = CoachLogic.splitDrafter(result)
        val usePitch = pitchPart.takeIf { it.isNotBlank() && SubmissionPack.wordCount(it) <= SubmissionPack.MAX_PITCH_WORDS }
            ?: settings.submissionPitch.ifBlank { CoachLogic.localShortPitch(title, problem, notes) }
        val useReadme = readmePart.ifBlank { result }
        appVm.updateSubmission(
            title = title,
            pitch = usePitch,
            repo = repo,
            video = demo,
            build = build,
            readme = true,
            judge = settings.submissionJudgeAccess,
            problem = problem,
            notes = notes,
            readmeDraft = useReadme,
        )
        savedMsg = "Saved to Submission Pack: description filled (${SubmissionPack.wordCount(usePitch)}/100 words) and README marked ready."
    }

    CoachScaffold(title = "Explain my project", overline = "HACKATHON HQ · SUBMISSION DRAFTER", onBack = onBack) {
        CoachHint("Paste your rough facts. Buddy drafts a 100-word submission description and a README a judge can follow — only from what you wrote. Nothing is filled with invented links or results.")
        SurfaceCard(padding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconTile(Icons.Rounded.Description, tint = MaterialTheme.colorScheme.primary, size = 40.dp)
                Column(Modifier.weight(1f)) {
                    Text("Project facts", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    CoachHint("Empty fields become clear [placeholders] you can replace later.")
                }
            }
            Spacer(Modifier.height(10.dp))
            BuddyTextField(title, { title = it.take(80) }, Modifier.fillMaxWidth(), placeholder = "Project title", textStyle = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            BuddyTextField(
                problem, { problem = it.take(400) }, Modifier.fillMaxWidth(),
                placeholder = "Specific, testable problem statement",
                singleLine = false, minLines = 2, maxLines = 4, textStyle = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            BuddyTextField(
                notes, { notes = it.take(1000) }, Modifier.fillMaxWidth(),
                placeholder = "What works right now, what you built, what is not finished",
                singleLine = false, minLines = 3, maxLines = 6, textStyle = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            BuddyTextField(stack, { stack = it.take(120) }, Modifier.fillMaxWidth(), placeholder = "Stack / models / APIs used", textStyle = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            BuddyTextField(repo, { repo = it.take(300) }, Modifier.fillMaxWidth(), placeholder = "Repository link (optional here)", textStyle = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            BuddyTextField(demo, { demo = it.take(300) }, Modifier.fillMaxWidth(), placeholder = "Demo video / live demo link (optional here)", textStyle = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            BuddyTextField(build, { build = it.take(300) }, Modifier.fillMaxWidth(), placeholder = "Run command or deployed URL", textStyle = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                text = if (pending) "Drafting…" else if (result.isBlank()) "Draft my README + description" else "Redraft with AI",
                onClick = { draft() },
                modifier = Modifier.fillMaxWidth(),
                enabled = problem.trim().length >= 10 || notes.trim().length >= 10,
                loading = pending,
            )
            if (problem.trim().length < 10 && notes.trim().length < 10) {
                Spacer(Modifier.height(6.dp))
                CoachHint("Add at least a problem statement or a few notes about what works.")
            }
        }
        if (note.isNotBlank()) CoachErrorCard(note)
        if (savedMsg.isNotBlank()) {
            SurfaceCard(padding = PaddingValues(12.dp), borderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)) {
                Text(savedMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
            }
        }
        CoachResultCard(
            text = result,
            engine = engine,
            isAi = isAi,
            pending = pending && result.isNotBlank(),
            pendingLabel = "Buddy is drafting… your built-in draft is below.",
            footerLabel = "Built-in draft from your notes · works offline, no AI needed.",
        )
        if (result.isNotBlank()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton(
                    text = "Copy all",
                    onClick = {
                        clipboard.setText(AnnotatedString(result))
                        Toast.makeText(context, "Copied draft", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
                GhostButton(
                    text = "Share",
                    onClick = { ShareUtils.shareText(context, "README draft · ${title.ifBlank { "My project" }}", result, "Share draft") },
                    modifier = Modifier.weight(1f),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            PrimaryButton(
                text = "Save to Submission Pack & mark README ready",
                onClick = { saveToPack() },
                modifier = Modifier.fillMaxWidth(),
                enabled = !pending,
            )
            CoachHint("Copy the README into your repository before you tick it off. The description is only saved if it is 100 words or fewer.")
        }
    }
}
