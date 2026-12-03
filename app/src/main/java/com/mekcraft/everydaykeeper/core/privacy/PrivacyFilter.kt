package com.mekcraft.everydaykeeper.core.privacy

/**
 * Redacts or drops sensitive Android packages (password managers, banking apps, etc.)
 * before writing events locally or transmitting to the server.
 */
class PrivacyFilter(
    private val ignoredPackages: Set<String> = DEFAULT_IGNORED_PACKAGES,
    private val redactedPackages: Set<String> = DEFAULT_REDACTED_PACKAGES,
) {
    enum class Action { KEEP, REDACT, SKIP }

    fun evaluate(packageName: String): Action {
        val pkg = packageName.lowercase()
        if (pkg in ignoredPackages || LAUNCHER_PACKAGES.contains(pkg)) {
            return Action.SKIP
        }
        if (redactedPackages.any { pkg.contains(it) }) {
            return Action.REDACT
        }
        return Action.KEEP
    }

    companion object {
        val LAUNCHER_PACKAGES = setOf(
            "com.android.launcher",
            "com.android.launcher3",
            "com.oppo.launcher",
            "com.coloros.launcher",
            "com.android.systemui",
        )

        val DEFAULT_IGNORED_PACKAGES = setOf(
            "com.android.settings.password",
        )

        val DEFAULT_REDACTED_PACKAGES = listOf(
            "keepass",
            "bitwarden",
            "1password",
            "lastpass",
            "authenticator",
            "chinamworld",
            "icbc",
            "cmbchina",
            "psbc",
        ).toSet()
    }
}
