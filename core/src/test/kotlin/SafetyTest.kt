import dev.carlospeter.phoneuse.core.*

/** Finding apps and controls by name, and the judgements that decide when the owner is asked. */
fun safety(check: (Boolean, String) -> Unit) {
    val apps = listOf("Gmail" to "g.mail", "Mail" to "o.mail", "Google Maps" to "g.maps", "Play Music" to "p.music",
        "Play Store" to "p.store", "YouTube" to "g.youtube")
    check(Matching.app(apps, "mail") == Match.One(1), "the exact name beats a longer one")
    check(Matching.app(apps, "g.maps") == Match.One(2), "by package")
    check(Matching.app(apps, "maps") == Match.One(2), "by a word in the name")
    check(Matching.app(apps, "you tube") == Match.One(5), "spacing does not matter")
    check(Matching.app(apps, "play") == Match.Many(listOf(3, 4)), "two equal matches are not guessed between")
    check(Matching.app(apps, "  ") == Match.None && Matching.app(apps, "zzz") == Match.None, "nothing for an empty or unknown name")

    val labels = listOf("Network", "Network & internet", "Send", "Send", "About phone")
    val press = listOf(false, true, false, true, true)
    check(Matching.control(labels, press, "network") == Match.One(0), "the exact label wins")
    check(Matching.control(labels, press, "send") == Match.One(3), "of two equal labels the pressable one is meant")
    check(Matching.control(labels, List(5) { true }, "send") == Match.Many(listOf(2, 3)), "two pressable ones are ambiguous")
    check(Matching.control(labels, press, "about") == Match.One(4), "a prefix")

    check(ScreenText.idWords("com.app:id/sendButton_2") == "send Button 2", "id as words")
    check(Sensitive.needsConfirmation(ScreenText.idWords("com.app:id/btnDelete")), "an unlabelled delete button is noticed")
    for (label in listOf("Withdraw", "Log out", "Sign out", "Submit", "Wipe data", "Clear app data", "Clear storage", "تسجيل الخروج")) {
        check(Sensitive.needsConfirmation(label), "asks before $label")
    }
    for (label in listOf("Network", "Display", "Signal", "About phone", "Resend code later")) {
        check(!Sensitive.needsConfirmation(label), "does not ask for $label")
    }

    check(ScreenText.sameControl("Inbox (3)", "Inbox (4)") && ScreenText.sameControl("Chats, 2 unread", "Chats, 5 unread") && ScreenText.sameControl("Pause 0:41", "Pause 0:42"), "counters are not a change")
    check(!ScreenText.sameControl("Archive", "Delete"), "another label is a change")
    check(!ScreenText.sameControl("Call +1-555-0101", "Call +1-555-0102") && !ScreenText.sameControl("Item 1", "Item 2") &&
        !ScreenText.sameControl("Pay 10.00", "Pay 90.00"), "numbers that identify a row are a change")
    check(ScreenText.isSearchBox("Search or type URL", "com.android.chrome:id/url_bar", null), "address bar")
    check(ScreenText.isSearchBox(null, "a:id/searchField", null) && ScreenText.isSearchBox("بحث", null, null), "search boxes")
    check(!ScreenText.isSearchBox("Email address", "a:id/address", null) && !ScreenText.isSearchBox("Message", null, null), "an e-mail address is not a search")
    check(ScreenText.isPress(3f, 4f, 24f) && !ScreenText.isPress(0f, 300f, 24f), "a tiny swipe is a press")
    check(ScreenText.preview("short") == "short", "short text is whole")
    val long = "a".repeat(400) + "; rm -rf /sdcard/x"
    check(ScreenText.preview(long).let { "rm -rf /sdcard/x" in it && "characters not shown" in it && it.length < 360 }, "the end of a long command is shown")
    check("482913" !in ScreenText.hideCodes("Your code is 482913") && ScreenText.hideCodes("Meet at 1800") == "Meet at 1800", "codes hidden")
    check("915372" !in ScreenText.hideCodes("915372", codeAround = true), "digits on their own line, next to a code, are hidden")
    check(ScreenText.hideCodes("12:45", codeAround = true) == "12:45", "a clock is not taken for a code")

    for (command in listOf("sed -i 's/a/b/' /sdcard/notes.txt", "perl -pi -e 1 /sdcard/a", ": > /sdcard/notes.txt", "cp /tmp/x /sdcard/notes.txt", "echo a | tee /sdcard/a", "cd /sdcard && echo x > notes.txt", "rm -rf /sdcard/DCIM", "cd /sdcard && find . -name x -delete", "mv /storage/emulated/0/a /tmp")) {
        check(ShellPolicy.deletesShared(command), "deletes in storage: $command")
    }
    for (command in listOf("cp /tmp/x \"/sdcard/my notes.txt\"", "cp -t /sdcard /tmp/x", "cp --target-directory=/sdcard/Download /tmp/x", "cp /tmp/x '/sdcard/my notes.txt' 2>/dev/null",
        "cp /tmp/x /sdcard/my\\ notes.txt", "mv /tmp/x \"/sdcard/a b\"", "cp /tmp/x /sdcard/\"my notes\" 2>&1; true")) {
        check(ShellPolicy.deletesShared(command), "quoted storage target: $command")
    }
    check(!ShellPolicy.deletesShared("cp \"/sdcard/my notes.txt\" /tmp/x"), "copying out of storage is no delete")
    val row = listOf("Alex" to false, "Send to Alex" to true)
    check(ScreenText.pressedName(row) { "Send" in it } == "Send to Alex", "a risky control around a text is asked about")
    check(ScreenText.pressedName(row) { false } == "Alex", "otherwise the text itself names the press")
    for (command in listOf("sed -n 1p /sdcard/a-list.txt", "cp /sdcard/a.txt /tmp/a", "echo x >> /sdcard/log", "cat /sdcard/a > /tmp/b", "rm -rf /tmp/build", "cat /sdcard/Download/a.txt", "apk add python3")) {
        check(!ShellPolicy.deletesShared(command), "no storage delete: $command")
    }
    for (command in listOf("wm dismiss-keyguard", "locksettings clear", "input tap 1 1")) {
        check(ShellPolicy.refusal(command) != null, "refused: $command")
    }
    for (command in listOf("service call statusbar 1", "content delete --uri x", "appops set p CAMERA allow", "sh /sdcard/x.sh",
        "echo cm0= | base64 -d | sh", "wm size 1x1")) {
        check(ShellPolicy.destructive(command), "treated as changing: $command")
    }
    for (command in listOf("wm size", "dumpsys battery", "content query --uri x", "ls /sdcard", "getprop | grep ssh")) {
        check(!ShellPolicy.destructive(command), "treated as reading: $command")
    }
}
