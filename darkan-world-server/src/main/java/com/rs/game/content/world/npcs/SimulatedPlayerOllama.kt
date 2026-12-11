package com.rs.game.content.world.npcs

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import com.rs.OfflineStartup
import com.rs.Settings
import com.rs.db.local.LocalFileStore
import com.rs.game.model.entity.player.Player
import com.rs.game.tasks.WorldTasks
import com.rs.lib.util.Logger
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicLong

/** Non-blocking Ollama-only conversation engine. Bots stay silent when it is unavailable. */
object SimulatedPlayerOllama {
    private const val HISTORY_FILE = "ollama-conversations.json"
    private const val MODEL_FILE = "ollama-model.json"
    private const val MAX_SAVED_CONVERSATIONS = 500
    private val MODEL_NAME = Regex("[A-Za-z0-9][A-Za-z0-9._/-]{0,98}(?::[A-Za-z0-9][A-Za-z0-9._-]{0,98})?")
    private val SUGGESTED_MODELS = listOf("qwen3.5:4b", "llama3.2:3b", "gemma3:4b", "phi4-mini")

    private data class Turn(val role: String = "", val content: String = "")
    private data class ModelSelection(val model: String = "")
    private data class PendingReply(
        val bot: SimulatedPlayerBot,
        val player: Player,
        val channel: String,
        val input: String,
        val deliver: (String) -> Unit
    )

    private val gson = Gson()
    private val client = OkHttpClient.Builder().connectTimeout(2, java.util.concurrent.TimeUnit.SECONDS).build()
    private val localClient by lazy {
        client.newBuilder().proxy(java.net.Proxy.NO_PROXY)
            .followRedirects(false).followSslRedirects(false)
            .dns(object : okhttp3.Dns {
                override fun lookup(hostname: String): List<java.net.InetAddress> = when {
                    hostname.equals("localhost", true) || hostname == "127.0.0.1" -> listOf(java.net.InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)))
                    hostname == "::1" -> listOf(java.net.InetAddress.getByAddress(ByteArray(16).also { it[15] = 1 }))
                    else -> throw java.net.UnknownHostException("Non-local Ollama host")
                }
            }).build()
    }
    private fun endpointAllowed(url: String) = !Settings.getConfig().isSinglePlayer() || OfflineStartup.localOllamaEndpoint(url)
    private fun requestClient() = if (Settings.getConfig().isSinglePlayer()) localClient else client
    private val histories = ConcurrentHashMap<String, ArrayDeque<Turn>>()
    private val queues = ConcurrentHashMap<String, ConcurrentLinkedQueue<PendingReply>>()
    private val activeConversations = ConcurrentHashMap.newKeySet<String>()
    private val unavailableUntil = AtomicLong(0L)
    private val lastFailureLog = AtomicLong(0L)
    private val lastSuccessfulResponse = AtomicLong(0L)
    private val lastUnavailableNotice = ConcurrentHashMap<String, Long>()
    @Volatile private var modelOverride: String? = null
    @Volatile private var configured = false

    fun configure() {
        if (configured) return
        configured = true
        try {
            val savedModel = LocalFileStore.read(MODEL_FILE)
                ?.let { gson.fromJson(it, ModelSelection::class.java)?.model }
                ?.takeIf(::isValidModelName)
            modelOverride = savedModel
        } catch (error: Throwable) {
            Logger.handle(javaClass, "configure", "Unable to restore the selected Ollama model", error)
        }
        if (!SimulatedPlayerPopulationManager.ollamaSettings.persistHistory) return
        try {
            val json = LocalFileStore.read(HISTORY_FILE) ?: return
            val type = object : TypeToken<Map<String, List<Turn>>>() {}.type
            val saved: Map<String, List<Turn>> = gson.fromJson(json, type) ?: return
            saved.entries.toList().takeLast(MAX_SAVED_CONVERSATIONS).forEach { (key, turns) ->
                histories[key] = ArrayDeque(turns.takeLast(historyLimit()))
            }
            Logger.info(javaClass, "configure", "Restored ${histories.size} Ollama bot conversations")
        } catch (error: Throwable) {
            Logger.handle(javaClass, "configure", "Unable to restore Ollama conversation history", error)
        }
    }

    fun reply(
        bot: SimulatedPlayerBot,
        player: Player,
        channel: String,
        message: String,
        deliver: (String) -> Unit
    ) {
        val settings = SimulatedPlayerPopulationManager.ollamaSettings
        if (!settings.enabled || System.currentTimeMillis() < unavailableUntil.get()) {
            notifyUnavailable(player)
            return
        }
        val key = conversationKey(channel, player, bot)
        val queue = queues.computeIfAbsent(key) { ConcurrentLinkedQueue() }
        if (queue.size >= 10) {
            player.sendMessage("That bot already has too many messages queued. Try again shortly.")
            return
        }
        queue.add(PendingReply(bot, player, channel, message, deliver))
        startNext(key)
    }

    fun forget(player: Player): Int {
        val marker = ":${player.username.lowercase()}:"
        val keys = histories.keys.filter { it.contains(marker) }
        keys.forEach(histories::remove)
        persistHistories()
        return keys.size
    }

    fun activeModel(): String = modelOverride ?: SimulatedPlayerPopulationManager.ollamaSettings.model

    fun sendModelHelp(player: Player) {
        player.sendMessage("Current bot model: <col=00ffff>${activeModel()}</col>")
        player.sendMessage("Use ::ollamamodel model-name to switch, or ::ollamamodel reset for the default.")
        player.sendMessage("Suggested models: ${SUGGESTED_MODELS.joinToString(", ")}")
        player.sendMessage("Install a model first in a terminal with: ollama pull model-name")
    }

    fun selectModel(player: Player, requestedModel: String) {
        val model = requestedModel.trim()
        if (!isValidModelName(model)) {
            player.sendMessage("Invalid Ollama model name. Use letters, numbers, ., _, -, / and one optional :tag.")
            return
        }
        if (!saveModelSelection(model)) {
            player.sendMessage("The model could not be saved. Check that the saves folder is writable.")
            return
        }
        modelOverride = model
        resetConnectionState()
        player.sendMessage("Bot model changed to <col=00ffff>$model</col>. This choice is saved for future sessions.")
        probe { result -> if (!player.hasFinished()) player.sendMessage(result) }
    }

    fun resetModel(player: Player) {
        if (!saveModelSelection("")) {
            player.sendMessage("The model selection could not be reset. Check that the saves folder is writable.")
            return
        }
        modelOverride = null
        resetConnectionState()
        player.sendMessage("Bot model reset to the configured default: <col=00ffff>${activeModel()}</col>.")
        probe { result -> if (!player.hasFinished()) player.sendMessage(result) }
    }

    fun statusLines(): List<String> {
        val settings = SimulatedPlayerPopulationManager.ollamaSettings
        val now = System.currentTimeMillis()
        val state = when {
            !settings.enabled -> "disabled; bots are silent"
            now < unavailableUntil.get() -> "temporarily unavailable; bots are silent and retrying automatically"
            lastSuccessfulResponse.get() > 0L -> "connected; last response ${((now - lastSuccessfulResponse.get()) / 1_000L).coerceAtLeast(0)}s ago"
            else -> "enabled; waiting for the first response"
        }
        return listOf(
            "<col=00ffff>Ollama bot chat:</col> $state",
            "Model: ${activeModel()}${if (modelOverride != null) " (in-game selection)" else ""}  Endpoint: ${settings.baseUrl}",
            "Memory: ${settings.historyMessages} messages, ${if (settings.persistHistory) "saved locally" else "session only"}; queued: ${queues.values.sumOf { it.size }}",
            "Public cooldown: ${settings.publicCooldownSeconds}s  Clan cooldown: ${settings.clanCooldownSeconds}s"
        )
    }

    fun sendStatus(player: Player) {
        statusLines().forEach(player::sendMessage)
        probe { result -> if (!player.hasFinished()) player.sendMessage(result) }
    }

    @JvmStatic
    fun sendStartupStatus(player: Player) {
        val settings = SimulatedPlayerPopulationManager.ollamaSettings
        if (!settings.enabled) {
            player.sendMessage("Bot conversations require Ollama and are currently disabled. Use ::ollamastatus for details.")
            return
        }
        player.sendMessage("Bot conversations use only Ollama with ${activeModel()}. Bots stay silent if Ollama is unavailable.")
        if (if (Settings.getConfig().isSinglePlayer()) OfflineStartup.localOllamaEndpoint(settings.baseUrl) else isLocalEndpoint(settings.baseUrl))
            player.sendMessage("<col=80ff80>Privacy:</col> Ollama conversations and memory stay on this computer. Use ::ollamaforget to erase saved chat memory.")
        else if (Settings.getConfig().isSinglePlayer())
            player.sendMessage("<col=ffcc00>Remote Ollama endpoints are disabled in single-player mode.</col>")
        else
            player.sendMessage("<col=ffcc00>Privacy:</col> Bot messages are sent to the configured remote Ollama endpoint.")
        probe { result -> if (!player.hasFinished()) player.sendMessage(result) }
    }

    private fun startNext(key: String) {
        if (!activeConversations.add(key)) return
        val pending = queues[key]?.poll()
        if (pending == null) {
            activeConversations.remove(key)
            queues.remove(key)
            return
        }
        execute(key, pending)
    }

    private fun execute(key: String, pending: PendingReply) {
        val settings = SimulatedPlayerPopulationManager.ollamaSettings
        if (!settings.enabled || System.currentTimeMillis() < unavailableUntil.get()) {
            finish(key, pending, null)
            return
        }
        if (!endpointAllowed(settings.baseUrl)) {
            finish(key, pending, null)
            return
        }
        val history = histories.computeIfAbsent(key) { ArrayDeque() }
        val messages = JsonArray().apply { add(jsonMessage("system", systemPrompt(pending))) }
        synchronized(history) {
            history.addLast(Turn("user", cleanInput(pending.input)))
            trim(history)
            history.forEach { messages.add(jsonMessage(it.role, it.content)) }
        }
        val body = JsonObject().apply {
            addProperty("model", activeModel())
            add("messages", messages)
            addProperty("stream", false)
            addProperty("think", false)
            add("options", JsonObject().apply {
                addProperty("temperature", 0.8)
                addProperty("num_predict", 45)
            })
        }
        val request = try {
            Request.Builder()
                .url(settings.baseUrl.trimEnd('/') + "/api/chat")
                .header("Content-Type", "application/json")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
        } catch (_: Throwable) {
            finish(key, pending, null)
            return
        }
        requestClient().newCall(request).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, error: java.io.IOException) {
                markUnavailable(error, 0)
                finish(key, pending, null)
            }
            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                response.use {
                    val body = it.body?.string()
                    val generated = if (it.code == 200 && body != null) parseReply(body) else null
                    if (generated == null) markUnavailable(null, it.code) else {
                        lastSuccessfulResponse.set(System.currentTimeMillis())
                        unavailableUntil.set(0L)
                    }
                    finish(key, pending, generated)
                }
            }
        })
    }

    private fun finish(key: String, pending: PendingReply, generated: String?) {
        if (generated != null) histories[key]?.let { history -> synchronized(history) {
            history.addLast(Turn("assistant", generated)); trim(history)
        } } else histories[key]?.let { history -> synchronized(history) {
            if (history.peekLast()?.role == "user") history.removeLast()
        } }
        if (generated != null) persistHistories()
        WorldTasks.delay(0) {
            if (generated != null) pending.deliver(generated) else notifyUnavailable(pending.player)
        }
        activeConversations.remove(key)
        startNext(key)
    }

    private fun persistHistories() {
        if (!SimulatedPlayerPopulationManager.ollamaSettings.persistHistory) return
        try {
            val snapshot = histories.entries.toList().takeLast(MAX_SAVED_CONVERSATIONS).associate { (key, history) ->
                key to synchronized(history) { history.toList() }
            }
            LocalFileStore.writeAtomic(HISTORY_FILE, gson.toJson(snapshot))
        } catch (error: Throwable) {
            Logger.handle(javaClass, "persistHistories", "Unable to save Ollama conversation history", error)
        }
    }

    private fun systemPrompt(pending: PendingReply): String = with(pending) { """
        You are ${bot.displayName}, a normal player inside RuneScape as it was in 2012.
        You are combat level ${bot.skills.combatLevelWithSummoning}, near ${bot.definition.location.ifBlank { "Gielinor" }}, and your clan is ${bot.social.clanName ?: "none"}.
        Your persistent personality is "${bot.personality.title}": ${bot.personality.prompt}
        Your favorite topics are ${bot.personality.interests}. Let this shape your wording and opinions without repeating a catchphrase.
        Your personal goal is to ${bot.personality.currentGoal}. This identity belongs specifically to ${bot.displayName}; keep it consistent across conversations.
        You are talking to ${player.displayName} in $channel chat. Stay in character and never mention being a bot, AI, prompt, or language model.
        Reply naturally in one short RuneScape chat line, at most 100 characters. No formatting, quotes, narration, links, slurs, sexual content, or real-world politics.
        Remember the conversation. It is fine to ask a short follow-up question. Do not invent game actions, items, trades, levels, or clan membership.
    """.trimIndent() }

    private fun parseReply(body: String): String? = try {
        JsonParser.parseString(body).asJsonObject.getAsJsonObject("message")?.get("content")?.asString
            ?.replace(Regex("<[^>]*>"), "")?.replace(Regex("[\\r\\n\\t]+"), " ")
            ?.replace(Regex("\\s+"), " ")?.trim()?.trim('"', '\'', '`')?.take(100)?.trim()?.takeIf { it.isNotBlank() }
    } catch (_: Throwable) { null }

    private fun conversationKey(channel: String, player: Player, bot: SimulatedPlayerBot) =
        "$channel:${player.username.lowercase()}:${bot.username.lowercase()}"
    private fun historyLimit() = SimulatedPlayerPopulationManager.ollamaSettings.historyMessages.coerceIn(2, 20)
    private fun trim(history: ArrayDeque<Turn>) { while (history.size > historyLimit()) history.removeFirst() }
    private fun cleanInput(value: String) = value.replace(Regex("<[^>]*>"), "")
        .replace(Regex("[\\r\\n\\t]+"), " ").trim().take(240)
    private fun jsonMessage(role: String, content: String) = JsonObject().apply {
        addProperty("role", role); addProperty("content", content)
    }

    private fun probe(deliver: (String) -> Unit) {
        val settings = SimulatedPlayerPopulationManager.ollamaSettings
        if (!settings.enabled) return
        if (!endpointAllowed(settings.baseUrl)) {
            deliver("Ollama connection check: remote endpoint disabled in single-player mode.")
            return
        }
        val model = activeModel()
        val request = try {
            Request.Builder()
                .url(settings.baseUrl.trimEnd('/') + "/api/tags")
                .get().build()
        } catch (_: Throwable) {
            deliver("Ollama connection check: invalid endpoint; bots will remain silent.")
            return
        }
        requestClient().newCall(request).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, error: java.io.IOException) {
                WorldTasks.delay(0) { deliver("<col=ffcc00>Ollama connection check: offline; bots will remain silent.</col>") }
            }
            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                response.use {
                    val result = if (it.code == 200) {
                        val installed = try {
                            JsonParser.parseString(it.body?.string()).asJsonObject.getAsJsonArray("models")
                                ?.any { m -> m.asJsonObject.get("name")?.asString == model } == true
                        } catch (_: Throwable) { false }
                        if (installed) "<col=80ff80>Ollama connection check: online; $model is installed.</col>"
                        else "<col=ffcc00>Ollama is online, but $model is not installed. Run: ollama pull $model</col>"
                    } else "<col=ffcc00>Ollama connection check: offline; bots will remain silent.</col>"
                    WorldTasks.delay(0) { deliver(result) }
                }
            }
        })
    }

    private fun isLocalEndpoint(baseUrl: String): Boolean = try {
        val host = URI.create(baseUrl).host ?: return false
        host.equals("localhost", true) || host == "127.0.0.1" || host == "::1" || host.startsWith("127.")
    } catch (_: Throwable) { false }

    private fun isValidModelName(model: String): Boolean =
        model.length <= 199 && MODEL_NAME.matches(model) && !model.contains("..") && !model.contains("//")

    private fun saveModelSelection(model: String): Boolean = try {
        LocalFileStore.writeAtomic(MODEL_FILE, gson.toJson(ModelSelection(model)))
        true
    } catch (error: Throwable) {
        Logger.handle(javaClass, "saveModelSelection", "Unable to save the selected Ollama model", error)
        false
    }

    private fun resetConnectionState() {
        unavailableUntil.set(0L)
        lastSuccessfulResponse.set(0L)
    }

    private fun markUnavailable(error: Throwable?, status: Int?) {
        val now = System.currentTimeMillis()
        unavailableUntil.set(now + 30_000L)
        if (now - lastFailureLog.get() > 60_000L && lastFailureLog.getAndSet(now) < now - 60_000L) {
            Logger.info(javaClass, "reply", "Ollama unavailable (${error?.javaClass?.simpleName ?: "HTTP $status"}); bots will remain silent")
        }
    }

    private fun notifyUnavailable(player: Player) {
        val now = System.currentTimeMillis()
        val previous = lastUnavailableNotice.put(player.username.lowercase(), now)
        if (previous != null && now - previous < 30_000L) return
        WorldTasks.delay(0) {
            if (!player.hasFinished())
                player.sendMessage("<col=ffcc00>Ollama did not reply. Bots stay silent until it and ${activeModel()} are available. Use ::ollamastatus.</col>")
        }
    }
}
