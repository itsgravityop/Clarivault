package app.clarivault.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "clarivault_settings")

class SettingsStore(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme")
        val AI_SAVE_MODE = stringPreferencesKey("ai_save_mode")
        val FONT_SIZE = floatPreferencesKey("font_size")
        val LINE_HEIGHT = floatPreferencesKey("line_height")
        val VAULT_TREE_URI = stringPreferencesKey("vault_tree_uri")
        val MODEL_URI = stringPreferencesKey("model_uri")
        val MODEL_DISPLAY_NAME = stringPreferencesKey("model_display_name")
        val USE_MMAP = booleanPreferencesKey("use_mmap")
        val MODEL_KEEP_ALIVE_MIN = intPreferencesKey("model_keep_alive_min")
        val USER_NICKNAME = stringPreferencesKey("user_nickname")
        val AI_CHAT_PROMPT = stringPreferencesKey("ai_chat_system_prompt")
        val AI_WRITE_PROMPT = stringPreferencesKey("ai_write_system_prompt")
        val AI_TEMPLATE_PROMPT = stringPreferencesKey("ai_template_system_prompt")
        val SWIPE_RIGHT_DELETE = booleanPreferencesKey("swipe_right_delete")
        val LONG_PRESS_DELETE = booleanPreferencesKey("long_press_delete")
        val CONTEXT_TOKENS = intPreferencesKey("context_tokens")
        val PIN_ENABLED = booleanPreferencesKey("pin_enabled")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_SALT = stringPreferencesKey("pin_salt")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            theme = p[Keys.THEME]?.let { runCatching { CalmTheme.valueOf(it) }.getOrNull() } ?: CalmTheme.NIGHT_INK,
            aiSaveMode = p[Keys.AI_SAVE_MODE]?.let { runCatching { AiSaveMode.valueOf(it) }.getOrNull() } ?: AiSaveMode.CONFIRM_FIRST,
            fontSizeSp = p[Keys.FONT_SIZE] ?: 15f,
            lineHeightMultiplier = p[Keys.LINE_HEIGHT] ?: 1.72f,
            vaultTreeUri = p[Keys.VAULT_TREE_URI],
            modelUri = p[Keys.MODEL_URI],
            modelDisplayName = p[Keys.MODEL_DISPLAY_NAME] ?: "No model selected",
            useMmap = p[Keys.USE_MMAP] ?: true,
            modelKeepAliveMinutes = p[Keys.MODEL_KEEP_ALIVE_MIN] ?: 0,
            userNickname = p[Keys.USER_NICKNAME] ?: "",
            aiChatSystemPrompt = p[Keys.AI_CHAT_PROMPT] ?: "",
            aiWriteSystemPrompt = p[Keys.AI_WRITE_PROMPT] ?: "",
            aiTemplateSystemPrompt = p[Keys.AI_TEMPLATE_PROMPT] ?: "",
            swipeRightToDelete = p[Keys.SWIPE_RIGHT_DELETE] ?: true,
            longPressToDelete = p[Keys.LONG_PRESS_DELETE] ?: true,
            contextTokens = p[Keys.CONTEXT_TOKENS] ?: 4096,
            pinEnabled = p[Keys.PIN_ENABLED] ?: false,
            pinHash = p[Keys.PIN_HASH],
            pinSalt = p[Keys.PIN_SALT]
        )
    }

    suspend fun setTheme(theme: CalmTheme) = context.dataStore.edit { it[Keys.THEME] = theme.name }
    suspend fun setAiSaveMode(mode: AiSaveMode) = context.dataStore.edit { it[Keys.AI_SAVE_MODE] = mode.name }
    suspend fun setFontSize(sizeSp: Float) = context.dataStore.edit { it[Keys.FONT_SIZE] = sizeSp }
    suspend fun setLineHeight(mult: Float) = context.dataStore.edit { it[Keys.LINE_HEIGHT] = mult }
    suspend fun setVaultTreeUri(uri: String?) = context.dataStore.edit {
        if (uri == null) it.remove(Keys.VAULT_TREE_URI) else it[Keys.VAULT_TREE_URI] = uri
    }
    suspend fun setModel(uri: String?, name: String) = context.dataStore.edit {
        if (uri == null) it.remove(Keys.MODEL_URI) else it[Keys.MODEL_URI] = uri
        it[Keys.MODEL_DISPLAY_NAME] = name
    }
    suspend fun setUseMmap(enabled: Boolean) = context.dataStore.edit { it[Keys.USE_MMAP] = enabled }
    suspend fun setModelKeepAliveMinutes(minutes: Int) = context.dataStore.edit { it[Keys.MODEL_KEEP_ALIVE_MIN] = minutes }
    suspend fun setUserNickname(name: String) = context.dataStore.edit { it[Keys.USER_NICKNAME] = name.trim() }
    suspend fun setAiChatSystemPrompt(prompt: String) = context.dataStore.edit {
        val clean = prompt.trim()
        if (clean.isEmpty()) it.remove(Keys.AI_CHAT_PROMPT) else it[Keys.AI_CHAT_PROMPT] = clean
    }
    suspend fun setAiWriteSystemPrompt(prompt: String) = context.dataStore.edit {
        val clean = prompt.trim()
        if (clean.isEmpty()) it.remove(Keys.AI_WRITE_PROMPT) else it[Keys.AI_WRITE_PROMPT] = clean
    }
    suspend fun setAiTemplateSystemPrompt(prompt: String) = context.dataStore.edit {
        val clean = prompt.trim()
        if (clean.isEmpty()) it.remove(Keys.AI_TEMPLATE_PROMPT) else it[Keys.AI_TEMPLATE_PROMPT] = clean
    }
    suspend fun setSwipeRightToDelete(enabled: Boolean) = context.dataStore.edit { it[Keys.SWIPE_RIGHT_DELETE] = enabled }
    suspend fun setLongPressToDelete(enabled: Boolean) = context.dataStore.edit { it[Keys.LONG_PRESS_DELETE] = enabled }
    suspend fun setContextTokens(tokens: Int) = context.dataStore.edit { it[Keys.CONTEXT_TOKENS] = tokens }

    suspend fun enablePin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val saltStr = Base64.getEncoder().encodeToString(salt)
        val hash = hashPin(pin, saltStr)
        context.dataStore.edit {
            it[Keys.PIN_ENABLED] = true
            it[Keys.PIN_SALT] = saltStr
            it[Keys.PIN_HASH] = hash
        }
    }

    suspend fun disablePin() {
        context.dataStore.edit {
            it[Keys.PIN_ENABLED] = false
            it.remove(Keys.PIN_HASH)
            it.remove(Keys.PIN_SALT)
        }
    }

    fun verifyPin(pin: String, settings: AppSettings): Boolean {
        val salt = settings.pinSalt ?: return false
        val expected = settings.pinHash ?: return false
        return MessageDigest.isEqual(
            hashPin(pin, salt).toByteArray(),
            expected.toByteArray()
        )
    }

    private fun hashPin(pin: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest("$salt:$pin".toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(bytes)
    }
}
