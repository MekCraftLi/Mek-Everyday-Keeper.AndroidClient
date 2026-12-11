package com.mekcraft.everydaykeeper.core.category

data class AppCategory(
    val key: String,
    val label: String,
    val colorHex: Long,
)

object AppClassifier {
    val CODING = AppCategory("coding", "开发工程", 0xFF1B5E4B)
    val MEDIA = AppCategory("media", "影音娱乐", 0xFFC26D1F)
    val SOCIAL = AppCategory("social", "社交通讯", 0xFF2F5D8C)
    val READING = AppCategory("reading", "阅读资讯", 0xFF0E7490)
    val BROWSING = AppCategory("browsing", "网页浏览", 0xFF475569)
    val GAMING = AppCategory("gaming", "游戏互动", 0xFFB9382C)
    val UTILITY = AppCategory("utility", "工具系统", 0xFF78716C)
    val OTHER = AppCategory("other", "其他应用", 0xFFA8A29E)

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
