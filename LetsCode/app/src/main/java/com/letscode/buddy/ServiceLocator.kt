package com.letscode.buddy

import android.content.Context
import com.letscode.buddy.ai.BuddyEngine
import com.letscode.buddy.ai.BuddyModels
import com.letscode.buddy.ai.LlmEngine
import com.letscode.buddy.ai.ModelManager
import com.letscode.buddy.bridge.AiBridgeController
import com.letscode.buddy.calls.CallScheduler
import com.letscode.buddy.calls.CloudSync
import com.letscode.buddy.core.RuntimePrefs
import com.letscode.buddy.data.SettingsStore
import com.letscode.buddy.data.db.AppDatabase
import com.letscode.buddy.docs.DocumentImporter
import com.letscode.buddy.net.CloudClient
import com.letscode.buddy.voice.CloudVoicePlayer

/** Hand-rolled service graph: small app, no DI framework needed. */
object ServiceLocator {
    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
            RuntimePrefs.init(context)
        }
    }

    private val ctx: Context
        get() = appContext ?: error("ServiceLocator.init() was not called")

    val database: AppDatabase by lazy { AppDatabase.build(ctx) }
    val settings: SettingsStore by lazy { SettingsStore(ctx) }
    val modelManager: ModelManager by lazy { ModelManager.get(ctx) }
    val cloudClient: CloudClient by lazy { CloudClient() }
    val cloudVoicePlayer: CloudVoicePlayer by lazy { CloudVoicePlayer(ctx) }

    /** On-device LLM; the active model file is resolved from the runtime settings mirror. */
    val llm: LlmEngine by lazy {
        LlmEngine(ctx) { modelManager.fileFor(BuddyModels.byId(RuntimePrefs.activeModelId())) }
    }

    val buddy: BuddyEngine by lazy { BuddyEngine(database, llm, settings, cloudClient) }
    val scheduler: CallScheduler by lazy { CallScheduler(ctx, database) }
    val cloudSync: CloudSync by lazy { CloudSync(ctx, database, settings, scheduler, cloudClient) }
    val importer: DocumentImporter by lazy { DocumentImporter(ctx) }
    val bridge: AiBridgeController by lazy { AiBridgeController(ctx) }
}
