package dev.carlospeter.phoneuse.core

enum class Decision { ALLOW, ASK, NEVER }

/** What the user grants or withholds. Every tool call maps to one or more of these. */
enum class ActionKind(val label: String, val detail: String) {
    VIEW_APPS("See installed apps", "The names of apps on this phone"),
    OPEN_APP("Open apps", "Start an app or a web link"),
    READ_SCREEN("Read the screen", "Text and controls of the app in front"),
    SCREENSHOT("Take screenshots", "Pictures of the screen, sent to your AI provider"),
    INTERACT("Tap and scroll", "Ordinary touches and navigation keys"),
    TYPE("Type text", "Write into text fields"),
    SENSITIVE("Sensitive taps", "Send, delete, buy, pay, post, confirm, submit, or a tap on something unreadable"),
    READ_FILES("Read files", "List, search and read inside folders you shared"),
    CHANGE_FILES("Change files", "Create, copy, move, rename, compress and extract in storage you opened up"),
    DELETE_FILES("Delete files", "Move files to the trash, or empty it"),
    FILE_CONTENT("Send file contents to the AI", "The text inside a file leaves the phone, unless the model runs on it"),
    WEB("Fetch web pages", "Download a web address the agent chose. The address itself is sent to that site, so it is always asked"),
    ADB("Use the ADB shell", "Fixed storage commands over Wireless debugging"),
    APP_DATA("Change app data", "Files in another app's folder under Android/data, obb or media. Always asked.")
}

enum class Profile(val label: String, val summary: String) {
    STRICT("Strict", "Asks before almost everything"),
    BALANCED("Balanced", "Does ordinary things, asks before sensitive ones"),
    AUTONOMOUS("Autonomous", "Does not ask, except where you say so")
}

fun defaultRules(profile: Profile): Map<ActionKind, Decision> = ActionKind.entries.associateWith { kind ->
    when (profile) {
        Profile.STRICT -> if (kind == ActionKind.VIEW_APPS) Decision.ALLOW else Decision.ASK
        Profile.BALANCED -> when (kind) {
            ActionKind.SENSITIVE, ActionKind.DELETE_FILES, ActionKind.SCREENSHOT,
            ActionKind.FILE_CONTENT, ActionKind.ADB, ActionKind.APP_DATA, ActionKind.WEB -> Decision.ASK
            else -> Decision.ALLOW
        }
        Profile.AUTONOMOUS -> when (kind) {
            ActionKind.DELETE_FILES, ActionKind.FILE_CONTENT, ActionKind.APP_DATA, ActionKind.WEB -> Decision.ASK
            else -> Decision.ALLOW
        }
    }
}

/**
 * [neverActions] and [neverApps] are kept apart from the profiles, so switching or editing a profile
 * can never lift a prohibition. A profile itself only chooses between ALLOW and ASK, or adds NEVER.
 */
data class PermissionSettings(
    val active: Profile = Profile.BALANCED,
    val custom: Map<Profile, Map<ActionKind, Decision>> = emptyMap(),
    val neverActions: Set<ActionKind> = emptySet(),
    val neverApps: Set<String> = emptySet(),
    /** Apps that are always asked about, whatever the profile says. */
    val askApps: Set<String> = emptySet()
) {
    fun rule(profile: Profile, kind: ActionKind): Decision = custom[profile]?.get(kind) ?: defaultRules(profile).getValue(kind)

    /** The strictest answer over all the kinds an action involves. */
    fun decide(kinds: Set<ActionKind>, app: String?): Decision {
        if (app != null && app in neverApps) return Decision.NEVER
        if (kinds.any { it in neverActions }) return Decision.NEVER
        val decisions = kinds.map { rule(active, it) }.toMutableList()
        if (app != null && app in askApps) decisions.add(Decision.ASK)
        // Another app's files are never changed without a yes, whatever a profile was edited to say.
        if (ActionKind.APP_DATA in kinds) decisions.add(Decision.ASK)
        return decisions.maxOrNull() ?: Decision.ASK
    }

    fun toMap() = mapOf(
        "active" to active.name,
        "custom" to custom.entries.associate { (p, r) -> p.name to r.entries.associate { it.key.name to it.value.name } },
        "neverActions" to neverActions.map { it.name },
        "neverApps" to neverApps.toList(),
        "askApps" to askApps.toList()
    )

    companion object {
        fun from(m: Map<String, Any?>) = PermissionSettings(
            Profile.entries.firstOrNull { it.name == m.str("active") } ?: Profile.BALANCED,
            m["custom"].asMap().entries.mapNotNull { (p, rules) ->
                val profile = Profile.entries.firstOrNull { it.name == p } ?: return@mapNotNull null
                profile to rules.asMap().entries.mapNotNull { (k, d) ->
                    val kind = ActionKind.entries.firstOrNull { it.name == k }
                    val decision = Decision.entries.firstOrNull { it.name == d }
                    if (kind != null && decision != null) kind to decision else null
                }.toMap()
            }.toMap(),
            m["neverActions"].asList().mapNotNull { n -> ActionKind.entries.firstOrNull { it.name == n } }.toSet(),
            m["neverApps"].asList().filterIsInstance<String>().toSet(),
            m["askApps"].asList().filterIsInstance<String>().toSet()
        )
    }
}

object Safety {
    /**
     * The agent may never touch these: its own screens (so nothing it reads can make it change its own
     * permissions), Android's permission dialogs and the package installer.
     */
    fun isProtected(app: String, ownPackage: String): Boolean =
        app == ownPackage || app.endsWith(".permissioncontroller") || app.endsWith(".packageinstaller") || app == "com.android.keychain"

    private val sensitiveWords = Regex(
        "\\b(send|delete|remove|erase|pay|buy|purchase|order|transfer|confirm|submit|post|publish|share|uninstall|" +
            "reset|format|sign ?out|log ?out|block|report|call|allow|agree|accept|install|subscribe|donate)\\b|" +
            "إرسال|ارسال|أرسل|ارسل|حذف|إزالة|ازالة|دفع|شراء|اشتر|تحويل|تأكيد|تاكيد|نشر|مشاركة|اتصال|حظر|موافق|السماح|تثبيت|اشتراك",
        RegexOption.IGNORE_CASE
    )

    /** An element with no readable label counts as sensitive: what cannot be read cannot be judged safe. */
    fun looksSensitive(label: String): Boolean = label.isBlank() || sensitiveWords.containsMatchIn(label)
}
