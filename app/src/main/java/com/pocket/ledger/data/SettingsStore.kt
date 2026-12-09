package com.pocket.ledger.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pocket.ledger.data.model.RecurringRule
import com.pocket.ledger.data.model.TxType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "ledger_settings")

data class AppSettings(
    /** 背景图在应用私有目录里的绝对路径；null 表示用默认渐变 */
    val backgroundPath: String? = null,
    /** 背景压暗程度 0f..0.85f，越大字越清楚 */
    val backgroundDim: Float = 0.35f,
    /** 是否对背景图做模糊 */
    val blurBackground: Boolean = false,
    /** 首次启动引导是否已经看过 */
    val guideSeen: Boolean = false,
    /** 自动抓取总开关 */
    val autoCaptureEnabled: Boolean = true,
    /** 抓到就直接入账（false = 金额>0 也进待确认列表） */
    val autoConfirm: Boolean = true,
    /** 分类月度预算：key 为 "bookId|分类名" */
    val categoryBudgets: Map<String, Double> = emptyMap(),
    /** 周期记账规则 */
    val recurringRules: List<RecurringRule> = emptyList(),
    /** 当前账本 */
    val currentBookId: Long = 1L,
    /** 各账本的期初余额：bookId → 金额（余额 = 期初 + 收入 − 支出） */
    val openingBalances: Map<Long, Double> = emptyMap(),
    /** 商户学习记忆：通知特征 → 商户名（用户改过一次就记住） */
    val merchantMemory: Map<String, String> = emptyMap(),
    /** 抓取成功时是否也发一条实时卡片（液体云/常驻通知） */
    val liveCaptureCard: Boolean = true,
    /** 可选：前台服务常驻后台（会挂一条静音通知） */
    val keepAlive: Boolean = false,
    /** 每日记账提醒 */
    val reminderEnabled: Boolean = false,
    val reminderHour: Int = 21,
    val reminderMinute: Int = 0,
    /** 简洁模式：关壁纸/视频，纯色深底 */
    val simpleMode: Boolean = false,
    /** 动态背景视频路径（应用私有目录），null 表示不用视频 */
    val videoPath: String? = null,
    /** 视频裁剪框（归一化 0..1）：left/top/width/height */
    val videoCropL: Float = 0f,
    val videoCropT: Float = 0f,
    val videoCropW: Float = 1f,
    val videoCropH: Float = 1f,
) {
    /** 取当前账本的分类预算，key 已经去掉 bookId 前缀 */
    fun budgetsFor(bookId: Long): Map<String, Double> {
        val prefix = "$bookId|"
        return categoryBudgets.mapNotNull { (key, value) ->
            if (key.startsWith(prefix)) key.removePrefix(prefix) to value else null
        }.toMap()
    }

    fun openingFor(bookId: Long): Double = openingBalances[bookId] ?: 0.0
}

class SettingsStore(private val context: Context) {

    private object Keys {
        val BACKGROUND = stringPreferencesKey("background_path")
        val DIM = floatPreferencesKey("background_dim")
        val BLUR = booleanPreferencesKey("background_blur")
        val GUIDE = booleanPreferencesKey("guide_seen")
        val AUTO = booleanPreferencesKey("auto_capture")
        val AUTO_CONFIRM = booleanPreferencesKey("auto_confirm")
        val CATEGORY_BUDGETS = stringPreferencesKey("category_budgets")
        val RECURRING = stringPreferencesKey("recurring_rules")
        val CURRENT_BOOK = longPreferencesKey("current_book_id")
        val OPENING = stringPreferencesKey("opening_balances")
        val MERCHANT_MEMORY = stringPreferencesKey("merchant_memory")
        val LIVE_CAPTURE = booleanPreferencesKey("live_capture_card")
        val KEEP_ALIVE = booleanPreferencesKey("keep_alive")
        val REMINDER_ENABLED = booleanPreferencesKey("reminder_enabled")
        val REMINDER_HOUR = intPreferencesKey("reminder_hour")
        val REMINDER_MINUTE = intPreferencesKey("reminder_minute")
        val SIMPLE_MODE = booleanPreferencesKey("simple_mode")
        val VIDEO_PATH = stringPreferencesKey("video_path")
        val VIDEO_CROP_L = floatPreferencesKey("video_crop_l")
        val VIDEO_CROP_T = floatPreferencesKey("video_crop_t")
        val VIDEO_CROP_W = floatPreferencesKey("video_crop_w")
        val VIDEO_CROP_H = floatPreferencesKey("video_crop_h")
    }

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            backgroundPath = prefs[Keys.BACKGROUND],
            backgroundDim = prefs[Keys.DIM] ?: 0.35f,
            blurBackground = prefs[Keys.BLUR] ?: false,
            guideSeen = prefs[Keys.GUIDE] ?: false,
            autoCaptureEnabled = prefs[Keys.AUTO] ?: true,
            autoConfirm = prefs[Keys.AUTO_CONFIRM] ?: true,
            categoryBudgets = decodeBudgets(prefs[Keys.CATEGORY_BUDGETS]),
            recurringRules = decodeRules(prefs[Keys.RECURRING]),
            currentBookId = prefs[Keys.CURRENT_BOOK] ?: 1L,
            openingBalances = decodeOpening(prefs[Keys.OPENING]),
            merchantMemory = decodeStringMap(prefs[Keys.MERCHANT_MEMORY]),
            liveCaptureCard = prefs[Keys.LIVE_CAPTURE] ?: true,
            keepAlive = prefs[Keys.KEEP_ALIVE] ?: false,
            reminderEnabled = prefs[Keys.REMINDER_ENABLED] ?: false,
            reminderHour = prefs[Keys.REMINDER_HOUR] ?: 21,
            reminderMinute = prefs[Keys.REMINDER_MINUTE] ?: 0,
            simpleMode = prefs[Keys.SIMPLE_MODE] ?: false,
            videoPath = prefs[Keys.VIDEO_PATH],
            videoCropL = prefs[Keys.VIDEO_CROP_L] ?: 0f,
            videoCropT = prefs[Keys.VIDEO_CROP_T] ?: 0f,
            videoCropW = prefs[Keys.VIDEO_CROP_W] ?: 1f,
            videoCropH = prefs[Keys.VIDEO_CROP_H] ?: 1f,
        )
    }

    suspend fun setBackgroundPath(path: String?) {
        context.settingsDataStore.edit { prefs ->
            if (path == null) prefs.remove(Keys.BACKGROUND) else prefs[Keys.BACKGROUND] = path
        }
    }

    suspend fun setBackgroundDim(value: Float) {
        context.settingsDataStore.edit { it[Keys.DIM] = value.coerceIn(0f, 0.85f) }
    }

    suspend fun setBlurBackground(value: Boolean) {
        context.settingsDataStore.edit { it[Keys.BLUR] = value }
    }

    suspend fun setGuideSeen(value: Boolean) {
        context.settingsDataStore.edit { it[Keys.GUIDE] = value }
    }

    suspend fun setAutoCaptureEnabled(value: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO] = value }
    }

    suspend fun setAutoConfirm(value: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_CONFIRM] = value }
    }

    suspend fun setCurrentBookId(bookId: Long) {
        context.settingsDataStore.edit { it[Keys.CURRENT_BOOK] = bookId }
    }

    suspend fun setOpeningBalance(bookId: Long, amount: Double) {
        context.settingsDataStore.edit { prefs ->
            val current = decodeOpening(prefs[Keys.OPENING]).toMutableMap()
            if (amount == 0.0) current.remove(bookId) else current[bookId] = amount
            prefs[Keys.OPENING] = encodeOpening(current)
        }
    }

    // ---------- 商户学习记忆 ----------

    suspend fun rememberMerchant(signature: String, merchant: String) {
        val key = signature.trim()
        val name = merchant.trim().take(24)
        if (key.length < 4 || name.length < 2) return
        context.settingsDataStore.edit { prefs ->
            val current = decodeStringMap(prefs[Keys.MERCHANT_MEMORY]).toMutableMap()
            current[key] = name
            // 最多留 300 条，超了丢最早的（JSONObject 无序，简单按数量裁）
            while (current.size > 300) {
                val first = current.keys.firstOrNull() ?: break
                current.remove(first)
            }
            prefs[Keys.MERCHANT_MEMORY] = encodeStringMap(current)
        }
    }

    suspend fun clearMerchantMemory() {
        context.settingsDataStore.edit { prefs -> prefs.remove(Keys.MERCHANT_MEMORY) }
    }

    suspend fun setLiveCaptureCard(enabled: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.LIVE_CAPTURE] = enabled }
    }

    suspend fun setKeepAlive(enabled: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.KEEP_ALIVE] = enabled }
    }

    suspend fun setReminder(enabled: Boolean, hour: Int, minute: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.REMINDER_ENABLED] = enabled
            prefs[Keys.REMINDER_HOUR] = hour.coerceIn(0, 23)
            prefs[Keys.REMINDER_MINUTE] = minute.coerceIn(0, 59)
        }
    }

    suspend fun setSimpleMode(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.SIMPLE_MODE] = enabled }
    }

    suspend fun setVideo(path: String?) {
        context.settingsDataStore.edit { prefs ->
            if (path == null) prefs.remove(Keys.VIDEO_PATH) else prefs[Keys.VIDEO_PATH] = path
        }
    }

    suspend fun setVideoCrop(left: Float, top: Float, width: Float, height: Float) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.VIDEO_CROP_L] = left.coerceIn(0f, 1f)
            prefs[Keys.VIDEO_CROP_T] = top.coerceIn(0f, 1f)
            prefs[Keys.VIDEO_CROP_W] = width.coerceIn(0.05f, 1f)
            prefs[Keys.VIDEO_CROP_H] = height.coerceIn(0.05f, 1f)
        }
    }

    // ---------- 分类预算（按账本） ----------

    suspend fun setCategoryBudget(bookId: Long, categoryName: String, amount: Double) {
        context.settingsDataStore.edit { prefs ->
            val current = decodeBudgets(prefs[Keys.CATEGORY_BUDGETS]).toMutableMap()
            val key = "$bookId|$categoryName"
            if (amount <= 0.0) current.remove(key) else current[key] = amount
            prefs[Keys.CATEGORY_BUDGETS] = encodeBudgets(current)
        }
    }

    // ---------- 周期记账 ----------

    suspend fun addRecurringRule(rule: RecurringRule) {
        context.settingsDataStore.edit { prefs ->
            val rules = decodeRules(prefs[Keys.RECURRING]).toMutableList()
            rules.add(rule.copy(id = if (rule.id.isBlank()) UUID.randomUUID().toString() else rule.id))
            prefs[Keys.RECURRING] = encodeRules(rules)
        }
    }

    suspend fun removeRecurringRule(id: String) {
        context.settingsDataStore.edit { prefs ->
            val rules = decodeRules(prefs[Keys.RECURRING]).filterNot { it.id == id }
            prefs[Keys.RECURRING] = encodeRules(rules)
        }
    }

    suspend fun markRecurringRan(id: String, monthKey: String) {
        context.settingsDataStore.edit { prefs ->
            val rules = decodeRules(prefs[Keys.RECURRING]).map {
                if (it.id == id) it.copy(lastRunMonth = monthKey) else it
            }
            prefs[Keys.RECURRING] = encodeRules(rules)
        }
    }

    // ---------- 序列化（用 JSON，避免自定义分隔符被备注里的字符破坏） ----------

    private fun encodeBudgets(map: Map<String, Double>): String {
        val obj = JSONObject()
        map.forEach { (name, amount) -> obj.put(name, amount) }
        return obj.toString()
    }

    private fun decodeBudgets(raw: String?): Map<String, Double> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = mutableMapOf<String, Double>()
            obj.keys().forEach { key ->
                // 旧版本没有 bookId 前缀，归到默认账本 1
                val normalized = if (key.contains('|')) key else "1|$key"
                result[normalized] = obj.optDouble(key, 0.0)
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun encodeRules(rules: List<RecurringRule>): String {
        val array = JSONArray()
        rules.forEach { rule ->
            array.put(
                JSONObject().apply {
                    put("id", rule.id)
                    put("amount", rule.amount)
                    put("type", rule.type.name)
                    put("category", rule.categoryName)
                    put("note", rule.note)
                    put("day", rule.dayOfMonth)
                    put("last", rule.lastRunMonth)
                    put("book", rule.bookId)
                },
            )
        }
        return array.toString()
    }

    private fun encodeOpening(map: Map<Long, Double>): String {
        val obj = JSONObject()
        map.forEach { (bookId, amount) -> obj.put(bookId.toString(), amount) }
        return obj.toString()
    }

    private fun encodeStringMap(map: Map<String, String>): String {
        val obj = JSONObject()
        map.forEach { (key, value) -> obj.put(key, value) }
        return obj.toString()
    }

    private fun decodeStringMap(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = mutableMapOf<String, String>()
            obj.keys().forEach { key -> result[key] = obj.optString(key).take(24) }
            result.filterValues { it.isNotBlank() }
        }.getOrDefault(emptyMap())
    }

    private fun decodeOpening(raw: String?): Map<Long, Double> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = mutableMapOf<Long, Double>()
            obj.keys().forEach { key ->
                key.toLongOrNull()?.let { id -> result[id] = obj.optDouble(key, 0.0) }
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun decodeRules(raw: String?): List<RecurringRule> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val obj = array.optJSONObject(index) ?: return@mapNotNull null
                RecurringRule(
                    id = obj.optString("id"),
                    amount = obj.optDouble("amount", 0.0),
                    type = runCatching { TxType.valueOf(obj.optString("type")) }.getOrDefault(TxType.EXPENSE),
                    categoryName = obj.optString("category"),
                    note = obj.optString("note"),
                    dayOfMonth = obj.optInt("day", 1),
                    lastRunMonth = obj.optString("last"),
                    bookId = obj.optLong("book", 1L),
                )
            }
        }.getOrDefault(emptyList())
    }
}
