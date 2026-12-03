package com.mekcraft.everydaykeeper.core.category

data class AppCategory(
    val key: String,
    val label: String,
    val colorHex: Long,
)

object AppClassifier {
    val CODING = AppCategory("coding", "开发工程", 0xFF6366F1)
    val MEDIA = AppCategory("media", "影音娱乐", 0xFFF59E0B)
    val SOCIAL = AppCategory("social", "社交通讯", 0xFF10B981)
    val READING = AppCategory("reading", "阅读资讯", 0xFF06B6D4)
    val BROWSING = AppCategory("browsing", "网页浏览", 0xFF3B82F6)
    val GAMING = AppCategory("gaming", "游戏互动", 0xFFEC4899)
    val UTILITY = AppCategory("utility", "工具系统", 0xFF64748B)
    val OTHER = AppCategory("other", "其他应用", 0xFF94A3B8)

    fun classify(processName: String, appLabel: String = ""): AppCategory {
        val hay = "${processName.lowercase()} ${appLabel.lowercase()}"
        fun has(vararg kws: String) = kws.any { hay.contains(it) }

        return when {
            has("termux", "github", "gitlab", "vscode", "code", "studio", "ssh") -> CODING
            has("danmaku.bili", "bilibili", "哔哩哔哩", "youtube", "douyin", "tiktok", "music", "spotify", "iqiyi", "youku", "vlc") -> MEDIA
            has("tencent.mm", "weixin", "wechat", "微信", "mobileqq", "qq", "telegram", "discord", "feishu", "dingtalk", "whatsapp") -> SOCIAL
            has("jiaohua_browser", "jmcomic", "weread", "kindle", "obsidian", "notion", "zhihu", "reddit", "reader", "book") -> READING
            has("genshin", "starrail", "minecraft", "yuanshen", "game", "steam") -> GAMING
            has("emmx", "chrome", "firefox", "edge", "browser", "quark", "via") -> BROWSING
            has("settings", "clash", "tailscale", "everydaykeeper", "wallet", "permission", "appdetail", "ota", "launcher", "systemui", "shizuku", "设置", "钱包") -> UTILITY
            else -> OTHER
        }
    }
}
