package com.letscode.buddy.ai

import android.util.Log
import com.letscode.buddy.BuildConfig
import com.letscode.buddy.core.CallReason
import com.letscode.buddy.core.CallRequest
import com.letscode.buddy.core.RuntimePrefs
import com.letscode.buddy.core.TimeFmt
import com.letscode.buddy.data.AppSettings
import com.letscode.buddy.data.SettingsStore
import com.letscode.buddy.data.db.AppDatabase
import com.letscode.buddy.data.db.ChunkEntity
import com.letscode.buddy.data.db.DocumentEntity
import com.letscode.buddy.net.CloudClient
import com.letscode.buddy.net.CloudResult
import com.letscode.buddy.net.prettyModelName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.time.temporal.ChronoUnit

data class BuddyAnswer(val text: String, val citations: List<Int>, val engine: String = "")

/**
 * High-level "brain": retrieval-augmented answers, spoken call briefings and checklist
 * extraction.
 *
 * Hybrid engine: when the Cloudflare Buddy Control Room Worker is connected (Settings →
 * Control Room), questions/briefings/checklists go to a large Workers AI instruct model
 * (Llama 3.3 70B by default, with Mistral / Llama 4 Scout / Gemma-family fallbacks) and
 * fall back seamlessly to the on-device Qwen model offline. Either way, answers are grounded
 * in the user's own document excerpts, citations are verified against the supplied pages,
 * repetition is trimmed and ungrounded answers are rejected with an honest "couldn't find".
 */
class BuddyEngine(
    private val db: AppDatabase,
    private val llm: Llm,
    private val settings: SettingsStore,
    private val cloud: CloudClient? = null,
) {
    private val chunkDao = db.chunkDao()

    private data class CloudTarget(val base: String, val code: String)

    private data class Selection(val chunks: List<TextChunk>, val noMatch: Boolean = false)

    private data class Grounding(val page: Int, val coverage: Double, val hits: Int)

    /** True when the cloud Worker is configured and cloud AI is enabled in settings. */
    fun cloudAiConfigured(): Boolean = cloudTarget() != null

    /** True when Buddy can answer through either the cloud Worker or an installed on-device model. */
    fun aiAvailable(): Boolean = llm.ready || cloudTarget() != null

    /** True when Buddy can answer a general (non-handbook) question. Alias of [aiAvailable] for clarity. */
    fun generalAvailable(): Boolean = aiAvailable()

    private fun cloudTarget(): CloudTarget? {
        if (cloud == null || !RuntimePrefs.cloudAiEnabled()) return null
        if (!RuntimePrefs.cloudConfigured()) return null
        val base = cloud.normalizeBase(RuntimePrefs.workerUrl())
        val deviceId = cloud.normalizeCode(RuntimePrefs.deviceId())
        if (base.isBlank() || !cloud.validCode(deviceId)) return null
        return CloudTarget(base, deviceId)
    }

    // ------------------------------------------------------------------ Q&A

    /** Grounded Q&A: retrieve -> (cloud LLM, else on-device LLM) -> verify citations -> done. */
    suspend fun ask(
        doc: DocumentEntity,
        question: String,
        history: List<Pair<String, String>>,
        onDelta: (String) -> Unit,
    ): BuddyAnswer {
        val chunks = chunkDao.forDoc(doc.id).map { TextChunk(it.page, it.ord, it.text) }
        if (chunks.isEmpty()) throw IllegalStateException("This document has no readable text.")
        val s = settings.get()
        val cloudT = cloudTarget()
        val selection = selectContext(question, chunks, cloud = cloudT != null)
        if (selection.noMatch) {
            if (BuildConfig.DEBUG) Log.d("BuddyEngine", "ASK no match for question: '${question.take(80)}'")
            return notFound()
        }

        if (cloudT != null) {
            val system = buildCloudAskSystem(doc, s)
            val user = "HANDBOOK EXCERPTS:\n${buildContext(selection.chunks)}\n\nQuestion: ${question.trim().take(400)}"
            val res = cloud!!.aiAnswer(
                base = cloudT.base,
                code = cloudT.code,
                system = system,
                prompt = user,
                maxTokens = 520,
                temperature = 0.2,
                timeoutMs = 30_000,
            )
            if (res is CloudResult.Ok) {
                val engine = "${prettyModelName(res.value.model)} · Cloudflare Workers AI"
                if (BuildConfig.DEBUG) {
                    Log.d("BuddyEngine", "CLOUD answer model=${res.value.model} ms=${res.value.ms} pages=${selection.chunks.map { it.page }}")
                }
                streamText(res.value.text, onDelta)
                return finalizeAnswer(res.value.text, selection.chunks, engine, strictGrounding = false)
            }
            val cloudErr = (res as CloudResult.Err).message
            if (BuildConfig.DEBUG) Log.d("BuddyEngine", "CLOUD ask failed: $cloudErr")
            if (!llm.ready) {
                throw IllegalStateException(
                    "Cloud AI couldn't be reached ($cloudErr) and no on-device model is installed. Check your connection or download a model in Settings.",
                )
            }
        }
        if (!llm.ready) throw ModelNotReadyException()

        val context = "HANDBOOK EXCERPTS:\n" + buildContext(selection.chunks)
        val instructions = buildString {
            append("You are Buddy, the friendly on-device assistant for ${s.eventName.ifBlank { "the hackathon" }}. ")
            append("Answer the question using ONLY the excerpts from the official document \"${doc.title}\" below. ")
            append("Cite the page of every fact in square brackets like [p.3]. ")
            append("Copy days, dates and times exactly as written in the excerpt. ")
            append("If two excerpts sound similar, pick the one that answers exactly what was asked. ")
            append("If the excerpts do not contain the answer, say you couldn't find it in the document and name the section to check. ")
            append("Be warm, direct and concise: 1-3 short sentences, or a tight markdown list (\"- \" lines, up to 7 items) when the question asks for items, steps or criteria. ")
            append("Put the citation right after each fact; when a whole list comes from one page, one citation at the end is enough. ")
            append("When the excerpts contain a list that answers the question, include every item from it.")
        }
        // Chat history is deliberately not sent: small on-device models tend to copy lines
        // from the previous assistant answer, and retrieval finds the right section from the
        // new question on its own. (The cloud model does not need it either for this task.)
        val prompt = Prompting.userPrompt(instructions, context, emptyList(), question.take(280))
        if (BuildConfig.DEBUG) {
            Log.d("BuddyEngine", "ASK pages=${selection.chunks.map { it.page }} excerptChars=${context.length} promptChars=${prompt.length}")
        }
        val raw = try {
            llm.generate(prompt, onDelta)
        } catch (c: CancellationException) {
            throw c
        }
        if (BuildConfig.DEBUG) Log.d("BuddyEngine", "RAW<<<${raw.take(1200)}>>>")
        val localSpec = BuddyModels.byId(RuntimePrefs.activeModelId())
        return finalizeAnswer(raw, selection.chunks, "${localSpec.shortName} · on-device", strictGrounding = true)
    }

    // ------------------------------------------------------------------ general knowledge Q&A

    /**
     * General-knowledge Q&A that is not tied to any handbook: "what is HTML?", "explain APIs
     * simply", "give me demo ideas", or any everyday question. The on-device model is used
     * first when it is installed (so basic questions work fully offline and privately); cloud
     * AI is the fallback when no local model is available. Answers never carry page citations.
     */
    suspend fun answerGeneral(
        question: String,
        history: List<Pair<String, String>> = emptyList(),
        spoken: Boolean = false,
        onDelta: (String) -> Unit = {},
    ): BuddyAnswer {
        val q = question.trim().take(500)
        if (q.isEmpty()) throw IllegalArgumentException("Ask me anything.")
        val s = settings.get()
        val local = BuddyModels.byId(RuntimePrefs.activeModelId())
        if (llm.ready) {
            val prompt = Prompting.userPrompt(generalInstructions(s, spoken), "", history, q)
            if (BuildConfig.DEBUG) Log.d("BuddyEngine", "GENERAL local model=${local.id} promptChars=${prompt.length}")
            val raw: String? = try {
                llm.generate(prompt, onDelta)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                if (BuildConfig.DEBUG) Log.d("BuddyEngine", "GENERAL local failed: ${t.message}")
                if (cloudTarget() == null) throw t else null
            }
            if (raw != null) {
                val base = finishGeneral(raw).ifBlank { "I'm here! Ask me a short question and I'll do my best." }
                val text = withHandbookNote(base, spoken)
                // The disclaimer is part of the answer too: stream it after the body for local answers.
                if (!raw.contains("not from your handbook", ignoreCase = true)) {
                    onDelta(if (spoken) " " + SPOKEN_NOTE else "\n\n" + CHAT_NOTE)
                }
                return BuddyAnswer(text, emptyList(), "${local.shortName} \u00b7 on-device")
            }
        }
        val cloudT = cloudTarget() ?: throw ModelNotReadyException()
        val res = cloud!!.aiAnswer(
            base = cloudT.base,
            code = cloudT.code,
            system = generalInstructions(s, spoken),
            prompt = "Question: $q",
            maxTokens = 420,
            temperature = 0.5,
            timeoutMs = 25_000,
        )
        if (res is CloudResult.Ok) {
            val engine = "${prettyModelName(res.value.model)} \u00b7 Cloudflare Workers AI"
            val base = finishGeneral(res.value.text)
            if (base.isNotBlank()) {
                val text = withHandbookNote(base, spoken)
                if (BuildConfig.DEBUG) Log.d("BuddyEngine", "GENERAL cloud model=${res.value.model} ms=${res.value.ms}")
                streamText(text, onDelta)
                return BuddyAnswer(text, emptyList(), engine)
            }
        }
        val cloudErr = (res as CloudResult.Err).message
        throw IllegalStateException(
            "Cloud AI couldn't be reached ($cloudErr) and no on-device model is installed. Check your connection or download a model in Settings.",
        )
    }

    /**
     * General-purpose completion for the first-timer coach screens (MVP plan, pitch pack, judge
     * roleplay, error explainer, crash course, README). Uses the on-device model first when it is
     * installed and falls back to cloud AI; the caller labels the output as a general AI answer.
     */
    suspend fun complete(
        system: String,
        prompt: String,
        maxTokens: Int = 800,
        temperature: Double = 0.4,
        onDelta: (String) -> Unit = {},
    ): BuddyAnswer {
        if (prompt.isBlank()) throw IllegalArgumentException("Missing coach prompt.")
        val local = BuddyModels.byId(RuntimePrefs.activeModelId())
        if (llm.ready) {
            val localPrompt = system.trim() + "\n\n" + prompt.trim()
            val raw: String? = try {
                llm.generate(localPrompt, onDelta)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                if (BuildConfig.DEBUG) Log.d("BuddyEngine", "COACH local failed: ${t.message}")
                if (cloudTarget() == null) throw t else null
            }
            if (raw != null) {
                val text = TextGuard.trim(Prompting.cleanOutput(raw)).ifBlank { "I couldn't put that into words. Try again or tap the built-in plan." }
                return BuddyAnswer(text, emptyList(), "${local.shortName} \u00b7 on-device")
            }
        }
        val cloudT = cloudTarget() ?: throw ModelNotReadyException()
        val res = cloud!!.aiAnswer(
            base = cloudT.base,
            code = cloudT.code,
            system = system,
            prompt = prompt,
            maxTokens = maxTokens.coerceIn(120, 1400),
            temperature = temperature,
            timeoutMs = 45_000,
        )
        if (res is CloudResult.Ok) {
            val text = TextGuard.trim(Prompting.cleanOutput(res.value.text))
            if (text.isNotBlank()) {
                streamText(text, onDelta)
                return BuddyAnswer(text, emptyList(), "${prettyModelName(res.value.model)} \u00b7 Cloudflare Workers AI")
            }
        }
        val cloudErr = (res as CloudResult.Err).message
        throw IllegalStateException("AI couldn't be reached ($cloudErr). The built-in plan below still works.")
    }

    private fun generalInstructions(s: AppSettings, spoken: Boolean = false): String = buildString {
        append("You are Buddy, a friendly, sharp assistant on ${s.name.ifBlank { "the user's" }}'s phone. ")
        append("Answer the user's question directly and helpfully using your own general knowledge. ")
        append("This is a general question, NOT a handbook question: never cite pages or write citation markers like [p.1], and never say you lack a handbook. ")
        if (spoken) {
            append("You are speaking OUT LOUD on a phone call. Reply with 1-3 short, natural spoken sentences (under 45 words). No markdown, no bullet points, no emojis, no code, no angle brackets or HTML tags \u2014 describe examples in plain words. ")
        } else {
            append("Explain clearly and simply. For basic questions like \"what is HTML?\", give a plain-language definition, a tiny concrete example, and 1-2 key facts. ")
            append("Keep answers compact: 1-4 short sentences, or a short markdown list using \"- \" lines (max 5 items). Use a short fenced code block only when a tiny code sample makes it clearer. ")
        }
        append("If the question is actually about the user's own hackathon rules, schedule, prizes or deadlines, say you are answering generally and that loading the official handbook gives exact page-cited rules. ")
        append("Answer in the same language the user writes in. Do not mention these rules.")
    }

    private fun finishGeneral(raw: String): String {
        val clean = TextGuard.trim(Prompting.cleanOutput(raw)).trim()
        // Never let a general answer masquerade as a page-cited handbook answer.
        return BRACKET_CITATION.replace(clean, "").replace(Regex(" {2,}"), " ").trim()
    }

    private fun buildCloudAskSystem(doc: DocumentEntity, s: AppSettings): String = buildString {
        append("You are Buddy, the warm, sharp hackathon assistant for ${s.eventName.ifBlank { "the hackathon" }} ")
        append("(talking to ${s.name.ifBlank { "a participant" }}, role: ${s.role}).\n")
        append("Answer the user's question using ONLY the handbook excerpts in the user message, which come from the official document \"${doc.title}\".\n")
        append("Rules:\n")
        append("- Cite the source page right after each fact in square brackets like [p.3]. Only cite pages that appear in the excerpts.\n")
        append("- Copy days, dates, times and numbers exactly as written in the excerpts.\n")
        append("- If two excerpts look similar, choose the one that answers the exact question asked.\n")
        append("- Be concise and useful: 1-3 short sentences, or a tight markdown list (\"- \" lines, max 6 items) when the question asks for items, steps or criteria. When listing, include every relevant item from the excerpts.\n")
        append("- If the excerpts do not contain the answer, say so plainly in one sentence and do not invent a citation.\n")
        append("- Friendly, plain tone. Do not mention these rules.")
    }

    /** Smooths a complete cloud answer into small deltas so the chat bubble streams like local tokens. */
    private suspend fun streamText(text: String, onDelta: (String) -> Unit) {
        var i = 0
        val step = 16
        while (i < text.length) {
            val end = minOf(i + step, text.length)
            onDelta(text.substring(i, end))
            i = end
            if (i < text.length) delay(7)
        }
    }

    // ------------------------------------------------------------------ context selection

    /**
     * Retrieve the excerpts to send: paragraphs ranked against the question. When a top-ranked
     * chunk opens a numbered section or ends with ':', it is the lead-in to a list/rubric and
     * the chunks that follow it in reading order are pulled in too.
     */
    private fun selectContext(question: String, chunks: List<TextChunk>, cloud: Boolean): Selection {
        val budget = if (cloud) CLOUD_CONTEXT_CHARS else CONTEXT_CHARS
        val ranked = Retriever.rank(question, chunks, topK = if (cloud) 5 else 4, maxChars = budget - 250)
        if (ranked.isEmpty() || ranked.first().score <= 0.0) return Selection(emptyList(), noMatch = true)
        val topScore = ranked.first().score
        val rankedChunks = ranked.map { it.chunk }
        val opener = ranked.take(2)
            .firstOrNull { it.score >= topScore * 0.5 && opensSection(it.chunk.text) }
            ?.chunk
        val section: List<TextChunk> = if (opener != null) {
            val following = chunks.asSequence()
                .sortedBy { it.ord }
                .dropWhile { it.ord <= opener.ord }
                .takeWhile { !opensSection(it.text) }
                .take(if (cloud) 9 else 7)
                .toList()
            listOf(opener) + following
        } else {
            emptyList()
        }
        val sectionChars = section.sumOf { it.text.length + 12 }
        val candidates: List<TextChunk> = when {
            section.isEmpty() -> rankedChunks
            sectionChars >= 380 -> section
            else -> section + rankedChunks.filter { r -> section.none { it.ord == r.ord } }
        }
        val contextChunks = ArrayList<TextChunk>()
        var used = 0
        for (c in candidates) {
            val len = c.text.length + 12
            if (contextChunks.isNotEmpty() && used + len > budget) continue
            contextChunks += c
            used += len
            if (contextChunks.size >= 10) break
        }
        if (contextChunks.isEmpty()) contextChunks += chunks.first()
        return Selection(contextChunks)
    }

    /** True for a chunk that starts a numbered section or introduces a list with a colon. */
    private fun opensSection(text: String): Boolean =
        Regex("^\\s*\\d{1,2}\\.\\s+\\S").containsMatchIn(text) || text.trimEnd().endsWith(":")

    // ------------------------------------------------------------------ answer cleanup & grounding

    /**
     * Clean the model output, trim repetition, verify citations and enforce grounding.
     *
     * Citations: the model is asked to cite pages like `[p.3]`. Any cited page that was not
     * among the supplied excerpts is remapped to the excerpt that best overlaps the answer;
     * a missing citation is added from the best-overlapping excerpt. If the model says it
     * couldn't find the answer, the message stays citation-free.
     *
     * Grounding: with [strictGrounding] (small on-device models) an uncited answer must have
     * most of its content words in the excerpts, otherwise we answer honestly that the
     * handbook doesn't cover it. For cloud answers we only require a real overlap.
     */
    private fun finalizeAnswer(
        raw: String,
        excerpts: List<TextChunk>,
        engine: String,
        strictGrounding: Boolean,
    ): BuddyAnswer {
        val clean = unwrapNonCitationBrackets(
            TextGuard.trim(Prompting.cleanOutput(raw)).replace(STRAY_NUMBER_BRACKET, ""),
        ).trim()
        if (clean.isBlank()) return notFound()
        if (excerpts.isEmpty()) return BuddyAnswer(clean, emptyList(), engine)
        val retrievedPages = excerpts.map { it.page }.toSet()
        val cited = Prompting.citationsIn(clean)
        val match = bestMatch(clean, excerpts)
        val hasValidCitation = cited.any { it in retrievedPages }

        if (!hasValidCitation && looksLikeNotFound(clean)) {
            // Honest "I couldn't find it" — keep the wording, never attach a citation to it.
            val text = BRACKET_CITATION.replace(clean, "").trim()
            return BuddyAnswer(text, emptyList(), engine)
        }
        if (!hasValidCitation) {
            val grounded = if (strictGrounding) {
                match.coverage >= 0.55
            } else {
                match.hits >= 1
            }
            if (!grounded) return notFound()
        }
        if (cited.isEmpty()) {
            val text = if (BRACKET_CITATION.containsMatchIn(clean)) clean else "${clean.trimEnd()} [p.${match.page}]"
            return BuddyAnswer(text, listOf(match.page), engine)
        }
        val mapping = cited.associateWith { page -> if (page in retrievedPages) page else match.page }
        val text = BRACKET_CITATION.replace(clean) { m ->
            val num = m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.toIntOrNull()
                ?: return@replace m.value
            "[p.${mapping[num] ?: num}]"
        }
        val pages = mapping.values.distinct().sorted()
        return BuddyAnswer(text, pages, engine)
    }

    private fun notFound(): BuddyAnswer = BuddyAnswer(
        "I couldn't find that in the handbook, and my general AI isn't available right now. Check the full document for exact rules, or try again when you're online or the offline model is ready.",
        emptyList(),
    )

    private fun looksLikeNotFound(text: String): Boolean = NOT_FOUND.containsMatchIn(text)

    /**
     * Small models often wrap their own labels in square brackets ("[1. Impact and
     * Usefulness] ..."). Unwrap those so they read as plain text while keeping real page
     * citations like [p.4] intact.
     */
    private fun unwrapNonCitationBrackets(text: String): String =
        BRACKETED_LABEL.replace(text) { m ->
            val inner = m.groupValues[1]
            if (BRACKET_CITATION.matches(m.value)) m.value else inner.trim()
        }

    /**
     * Grounding of an answer against the supplied excerpts: [Grounding.coverage] is the share
     * of the answer's informative tokens that appear in at least one excerpt, [Grounding.hits]
     * is the number of shared content words with the best single excerpt, and [Grounding.page]
     * is that excerpt's page (ties keep the top-ranked excerpt).
     */
    private fun bestMatch(answer: String, excerpts: List<TextChunk>): Grounding {
        val answerTokens = Retriever.tokenize(
            BRACKET_CITATION.replace(answer, " ").replace(PAGE_CITATION, " "),
        ).toSet()
        if (answerTokens.isEmpty()) return Grounding(excerpts.first().page, 0.0, 0)
        val excerptTokenSets = excerpts.map { Retriever.tokenize(it.text).toSet() }
        val union = HashSet<String>()
        for (set in excerptTokenSets) union += set
        val covered = answerTokens.count { it in union }
        var bestPage = excerpts.first().page
        var bestHits = 0
        excerptTokenSets.forEachIndexed { i, set ->
            val hits = set.count { it in answerTokens }
            if (hits > bestHits) {
                bestHits = hits
                bestPage = excerpts[i].page
            }
        }
        return Grounding(bestPage, covered.toDouble() / answerTokens.size, bestHits)
    }

    // ------------------------------------------------------------------ briefing (voice calls)

    /** Spoken briefing for an incoming call. Plain sentences, no markdown, no page numbers. */
    suspend fun briefing(request: CallRequest, doc: DocumentEntity?): String {
        val s = settings.get()
        val (situation, query) = situationFor(request, s)
        val chunks = doc?.let { chunkDao.forDoc(it.id) }.orEmpty().map { TextChunk(it.page, it.ord, it.text) }
        val cloudT = cloudTarget()

        if (cloudT != null) {
            val ranked = if (chunks.isNotEmpty() && query.isNotBlank()) {
                Retriever.rank(query, chunks, topK = 4, maxChars = 2800)
            } else {
                emptyList()
            }
            val system = buildString {
                append("You are Buddy, a warm, upbeat voice assistant calling ${s.name.ifBlank { "a participant" }} (${s.role}) about ${s.eventName}. ")
                append("You are speaking OUT LOUD on a phone call. Reply with 2 or 3 short, natural spoken sentences, under 55 words. ")
                append("No markdown, no bullet points, no emojis, no page numbers, no bracketed citations. ")
                if (ranked.isNotEmpty()) {
                    append("Use only facts from the handbook excerpts in the user message; never invent a fact, date or time that is not there.")
                } else {
                    append("No handbook excerpts are available for this call, so give a short, genuinely useful general briefing for the situation. Never say you lack a handbook, and invite them to ask anything.")
                }
            }
            val user = buildString {
                if (ranked.isNotEmpty()) {
                    append("HANDBOOK EXCERPTS:\n").append(buildContext(ranked.map { it.chunk }, withPages = false)).append("\n\n")
                }
                append("Situation: ").append(situation)
            }
            val res = cloud!!.aiAnswer(cloudT.base, cloudT.code, system, user, maxTokens = 190, temperature = 0.4, timeoutMs = 20_000)
            if (res is CloudResult.Ok) {
                val text = Prompting.stripForSpeech(Prompting.cleanOutput(TextGuard.trim(res.value.text)))
                if (text.isNotBlank()) {
                    if (BuildConfig.DEBUG) Log.d("BuddyEngine", "BRIEF cloud model=${res.value.model} ms=${res.value.ms}")
                    return text
                }
            }
            if (!llm.ready) throw ModelNotReadyException()
        }
        if (!llm.ready) throw ModelNotReadyException()

        val ranked = if (chunks.isNotEmpty() && query.isNotBlank()) {
            Retriever.rank(query, chunks, topK = 4, maxChars = 1600)
        } else {
            emptyList()
        }
        val instructions = buildString {
            append("You are Buddy, a warm, upbeat voice buddy calling ${s.name.ifBlank { "a participant" }} (${s.role}) about ${s.eventName}. ")
            append("You are speaking OUT LOUD on a phone call. Reply with 2 or 3 short spoken sentences, under 55 words. ")
            append("No markdown, no bullet points, no emojis, no page numbers. ")
            if (ranked.isNotEmpty()) {
                append("Use only facts from the handbook excerpts below; never invent a fact that is not there.")
            } else {
                append("No handbook excerpts are available for this call, so give a short, genuinely useful general briefing for the situation. Never say you lack a handbook, and invite them to ask anything.")
            }
        }
        val context = if (ranked.isEmpty()) "" else "HANDBOOK EXCERPTS:\n" + buildContext(ranked.map { it.chunk }, withPages = false)
        val prompt = Prompting.userPrompt(instructions, context, emptyList(), "Situation: $situation")
        if (BuildConfig.DEBUG) Log.d("BuddyEngine", "BRIEF pages=${ranked.map { it.chunk.page }} promptChars=${prompt.length}")
        val raw = llm.generate(prompt, onDelta = {})
        if (BuildConfig.DEBUG) Log.d("BuddyEngine", "BRIEF_RAW<<<${raw.take(900)}>>>")
        return Prompting.stripForSpeech(Prompting.cleanOutput(TextGuard.trim(raw)))
    }

    private fun situationFor(request: CallRequest, s: AppSettings): Pair<String, String> {
        val now = System.currentTimeMillis()
        val today = TimeFmt.zdt(now).toLocalDate()
        val startDate = if (s.startAt > 0) TimeFmt.zdt(s.startAt).toLocalDate() else today
        val dayNo = (ChronoUnit.DAYS.between(startDate, today).toInt() + 1).coerceAtLeast(1)
        val deadlineText = if (s.deadlineAt > 0) "${TimeFmt.formatWeekday(s.deadlineAt)} ${TimeFmt.formatClock(s.deadlineAt)}" else "the deadline"
        return when (request.reason) {
            CallReason.EVENT_START -> (
                "It is ${TimeFmt.formatDateTime(now)}. ${s.eventName} has officially just started. HACKNITE is a 24-hour online buildathon for Gen AI agents. " +
                    "Give the kickoff briefing: that participants choose a specific testable freewill problem, that Checkpoint 1 is at 23:00 UTC (one full task by itself), " +
                    "that submissions close Sunday 20 December at 20:00 UTC with repository link, demo link and a short build note, and that teams have up to 4 people. Keep it under 30 seconds."
                ) to "kickoff 24-hour buildathon gen ai agents freewill problem statement checkpoint 1 23:00 utc submission repository demo build note prize tracks teams rules schedule"
            CallReason.DEADLINE_6H -> (
                "Six hours remain before the submission form closes at $deadlineText. Remind them of the three things HACKNITE asks for: repository link, demo link and a short build note, " +
                    "and to check README, run instructions and that the build note is honest about templates and unfinished parts. Point them to Submission Pack."
                ) to "what to submit submission build note build note repository link demo link README templates judge access form closes"
            CallReason.DEADLINE_2H -> (
                "Only two hours remain before the submission form closes at $deadlineText. This is panic mode: stop adding features, fix the missing submission items " +
                    "and submit the repository link, demo link and short build note before the hard deadline. No late entries."
                ) to "what to submit submission form closes demo link repository link build note incomplete deadline hard deadline"
            CallReason.DEADLINE_30M -> (
                "Thirty minutes left before the HACKNITE submission form closes at $deadlineText. Give a rapid final checklist: submit the form NOW with repository link, demo link and build note, " +
                    "open links in a private window, screenshot the confirmation. The form timestamp is the official record and late entries are not reviewed."
                ) to "submission checklist before the deadline required items repository link demo link build note form timestamp no late entries"
            CallReason.DAILY_BRIEF -> (
                "Today is ${TimeFmt.formatDate(now)}, day $dayNo of ${s.eventName}. Give the morning briefing for today: the official checkpoints in UTC and local time " +
                    "(Checkpoint 1 23:00 UTC, Checkpoint 2 02:00 UTC, halfway 08:00 UTC, final hour 19:00 UTC, submissions close Sunday 20:00 UTC), " +
                    "what to focus on today, and the next deadline. Keep it under 30 seconds."
                ) to "key dates times schedule checkpoints halfway final hour submission deadline repository demo build note today"
            CallReason.TEST -> (
                "This is a short test call to check the phone line. Say hello, mention this is a test call, " +
                    "and remind them that Buddy will call when the hackathon starts."
                ) to ""
            CallReason.CLOUD_CALL -> (
                "${request.title}. ${request.subtitle} ${request.note}".trim()
                ) to "today schedule deadline rules checklist"
            else -> (
                "${request.title}. ${request.subtitle} ${request.note}".trim()
                ) to "${request.title} ${request.subtitle} ${request.note}"
        }
    }

    // ------------------------------------------------------------------ checklist extraction

    /** Ask the model to pull concrete action items out of the active document. */
    suspend fun extractChecklist(doc: DocumentEntity): List<ExtractedTask> {
        val chunks = chunkDao.forDoc(doc.id)
        if (chunks.isEmpty()) return emptyList()
        val cloudT = cloudTarget()
        if (cloudT != null) {
            val picks = pickChecklistChunks(chunks, 10)
            val excerptText = picks.joinToString("\n---\n") { it.text }.take(5200)
            val system = "You turn a hackathon handbook into a participant's to-do list. " +
                "Pick the 5 to 8 most important actions the participant must take, in time order. " +
                "Output ONLY one action per line in this exact format:\nAction | When | Detail\n" +
                "Rules: Action is a short imperative (max 8 words, start with a verb); When is a day/time from the handbook or \"anytime\"; " +
                "Detail is a short note (max 14 words). No numbering, no bullets, no intro, no markdown, no extra commentary. " +
                "Use the handbook's own words for times and names."
            val user = "HANDBOOK EXCERPTS:\n$excerptText\n\nWrite the to-do list now."
            val res = cloud!!.aiAnswer(cloudT.base, cloudT.code, system, user, maxTokens = 380, temperature = 0.1, timeoutMs = 25_000)
            if (res is CloudResult.Ok) {
                val cleaned = Prompting.cleanOutput(res.value.text)
                val pipe = Prompting.extractTasks(cleaned)
                val parsed = if (pipe.isNotEmpty()) pipe else Prompting.extractTasksLoose(cleaned)
                if (BuildConfig.DEBUG) Log.d("BuddyEngine", "CHECKLIST cloud model=${res.value.model} tasks=${parsed.size}")
                if (parsed.isNotEmpty()) return parsed.take(8)
            }
            if (!llm.ready) return emptyList()
        }
        if (!llm.ready) throw ModelNotReadyException()

        val picks = pickChecklistChunks(chunks, 7)
        val excerptText = picks.joinToString("\n---\n") { it.text }.take(2600)
        val instructions = buildString {
            append("You read a hackathon handbook and write the participant's to-do list. ")
            append("From the excerpts below, pick the 5 to 7 most important actions a participant must take, in time order. ")
            append("Write each action on its own line with exactly two | characters, like these examples:\n")
            append("Get one full task working | Sat 23:00 UTC | Checkpoint 1, agent finishes one task by itself\n")
            append("Submit repository, demo and build note | Sun 20:00 UTC | HACKNITE form closes, hard deadline\n")
            append("Keep each action short and start it with a verb. Do not number the lines. No bullets, no intro, no markdown.")
        }
        val prompt = Prompting.userPrompt(instructions, "HANDBOOK EXCERPTS:\n$excerptText", emptyList(), "Write the to-do list now.")
        if (BuildConfig.DEBUG) {
            Log.d("BuddyEngine", "CHECKLIST picks=${picks.map { it.page to it.ord }} promptChars=${prompt.length}")
        }
        val raw = llm.generate(prompt, onDelta = {})
        if (BuildConfig.DEBUG) Log.d("BuddyEngine", "CHECKLIST_RAW<<<${raw.take(900)}>>>")
        val cleaned = Prompting.cleanOutput(raw)
        val parsed = Prompting.extractTasks(cleaned)
        return (if (parsed.isNotEmpty()) parsed else Prompting.extractTasksLoose(cleaned)).take(8)
    }

    private fun buildContext(chunks: List<TextChunk>, withPages: Boolean = true): String =
        chunks.joinToString("\n\n") { c ->
            if (withPages) "[p.${c.page}] ${c.text}" else c.text
        }

    private fun pickChecklistChunks(chunks: List<ChunkEntity>, limit: Int): List<ChunkEntity> {
        val keywords = listOf(
            "deadline", "must", "submit", "close", "closes", "before", "register", "required", "check-in",
            "friday", "saturday", "sunday", "by ", "need", "remember", "don't forget", "upload", "attach",
            "portal", "team", "rules", "eligib", "readme", "video", "demo", "disqualif", "checklist",
            "kickoff", "doors open", "closes", "closing", "ceremony", "mandatory",
        )
        val scored = chunks.map { c ->
            val lower = c.text.lowercase()
            var score = 0
            for (k in keywords) if (lower.contains(k)) score += if (k == "must" || k == "deadline" || k == "submit" || k == "close" || k == "closes") 3 else 1
            if (Regex("\\b\\d{1,2}[:.]\\d{2}\\b").containsMatchIn(lower)) score += 2
            score to c
        }
        val picked = scored.sortedByDescending { it.first }.map { it.second }.take(limit).toMutableList()
        if (picked.isEmpty()) picked += chunks.take(limit)
        return picked.sortedBy { it.ord }
    }

    companion object {
        /** Prompt-side context budget (chars) for the on-device chat prompt (LiteRT-LM gets 3072 tokens; the 0.5B `.task` still fits). */
        const val CONTEXT_CHARS = 2600

        /** Cloud models have huge context windows, so they get more excerpts for better recall. */
        const val CLOUD_CONTEXT_CHARS = 3400

        private val BRACKET_CITATION =
            Regex("\\[(?:p\\.?|page|pg\\.?)\\s*(\\d+)\\]|\\(p\\.?\\s*(\\d+)\\)", RegexOption.IGNORE_CASE)
        private val PAGE_CITATION = Regex("\\bpage\\s+(\\d+)\\b", RegexOption.IGNORE_CASE)
        private val STRAY_NUMBER_BRACKET = Regex("\\[\\d{1,3}\\]")
        private val BRACKETED_LABEL = Regex("\\[([^\\[\\]\\n]{1,90})\\]")
        private val NOT_FOUND = Regex(
            "(?i)(couldn'?t|could\\s+not|cannot|can'?t|unable\\s+to|not\\s+able\\s+to|didn'?t|did\\s+not|doesn'?t|does\\s+not|don'?t|do\\s+not|no\\s+information|no\\s+mention|nothing\\s+about)" +
                ".{0,90}(find|answer|contain|mention|cover|include|provide|state|say|specify|know|appear|address|list)" +
                "|\\bnot\\s+(found|mentioned|covered|included|stated|specified|available|present)\\b" +
                "|\\bno\\s+(info|information|details?|mention|answer)\\b",
        )

        fun suggestions(docTitle: String?): List<String> = listOf(
            "What is the submission deadline?",
            "What do I need to submit?",
            "How are projects judged?",
            "What are the team rules?",
            "What prizes can I win?",
        )

        /** Starter questions for general knowledge (work without a handbook). */
        val generalSuggestions: List<String> = listOf(
            "What is HTML?",
            "Explain APIs simply",
            "Give me 3 demo ideas",
            "How do I pitch in 60 seconds?",
        )

        /** End-of-answer note for general (non-handbook) answers in Chat / async notifications. */
        const val CHAT_NOTE = "_Not from your handbook \u2014 this is a general AI answer._"

        /** End-of-answer note for general answers spoken on a live call. */
        const val SPOKEN_NOTE = "This is not from your handbook."

        /**
         * Appends the explicit end-of-answer note that this answer did not come from the handbook.
         * Chat/async answers use a short italic markdown line; spoken call answers end with a plain
         * sentence so the participant hears it too. Idempotent: never adds the note twice.
         */
        fun withHandbookNote(text: String, spoken: Boolean = false): String {
            val body = text.trim().trimEnd()
            if (body.isEmpty()) return body
            if (body.contains("not from your handbook", ignoreCase = true)) return body
            return if (spoken) {
                val last = body.lastOrNull()
                val period = if (last == '.' || last == '!' || last == '?') "" else "."
                "$body$period $SPOKEN_NOTE"
            } else {
                "$body\n\n$CHAT_NOTE"
            }
        }
    }
}
