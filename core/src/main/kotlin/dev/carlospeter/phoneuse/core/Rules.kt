package dev.carlospeter.phoneuse.core

/** What the owner decided about one kind of action. */
enum class Decision { ALLOW, ASK, NEVER }

object Rules {
    /**
     * [saved] is the owner's own rule for this kind of action, if any, and always wins. Without one, [fallback]
     * applies, and switching "ask before risky actions" off turns a fallback of asking into allowing.
     */
    fun decide(saved: Decision?, askFirst: Boolean, fallback: Decision = Decision.ASK): Decision =
        saved ?: if (fallback == Decision.ASK && !askFirst) Decision.ALLOW else fallback
}
