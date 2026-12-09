package com.pocket.ledger.ui.util

/** 分类名 → emoji，找不到就给个通用图标 */
object Emoji {
    private val map = mapOf(
        "餐饮" to "🍜",
        "交通" to "🚇",
        "购物" to "🛍️",
        "学习" to "📚",
        "娱乐" to "🎮",
        "转账" to "💸",
        "其他" to "✨",
        "生活费" to "🎁",
        "兼职" to "💼",
        "红包" to "🧧",
        "工资" to "💼",
        "医疗" to "💊",
        "住房" to "🏠",
        "话费" to "📱",
        "旅行" to "✈️",
    )

    fun of(name: String): String {
        map[name]?.let { return it }
        return when {
            name.contains("餐") || name.contains("食") || name.contains("饭") -> "🍜"
            name.contains("交通") || name.contains("车") -> "🚇"
            name.contains("购") || name.contains("买") -> "🛍️"
            name.contains("学") || name.contains("书") -> "📚"
            name.contains("玩") || name.contains("乐") -> "🎮"
            name.contains("生活") -> "🎁"
            name.contains("红包") -> "🧧"
            else -> "✨"
        }
    }
}
