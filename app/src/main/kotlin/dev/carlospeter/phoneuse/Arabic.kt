package dev.carlospeter.phoneuse

/** Arabic for the app's screens, keyed by the English text. Split so no one method grows past the JVM's limit. */
object Arabic {
    private fun part0() = mapOf(
        "Passed: the server answered through the public address." to
            "نجح: أجاب الخادم عبر العنوان العام.",
        "Wireless debugging" to
            "تصحيح الأخطاء اللاسلكي",
        "Needs Android 11 or later." to
            "يتطلب Android 11 أو أحدث.",
        "Status" to
            "الحالة",
        "Paired" to
            "تم الإقران",
        "Not paired" to
            "غير مقترن",
        "Developer options: %s · Wireless debugging: %s" to
            "خيارات المطوّر: %s · تصحيح الأخطاء اللاسلكي: %s",
        "Connection: %s" to "الاتصال: %s",
        "Allow notifications for Phone Use in Android's settings, then tap Start pairing again." to
            "اسمح بإشعارات Phone Use من إعدادات Android، ثم اضغط «بدء الاقتران» مرة أخرى.",
        "Phone Use stays connected while Wireless debugging is on. The AI uses it only when this is switched on." to
            "يظل Phone Use متصلًا ما دام تصحيح الأخطاء اللاسلكي مفعّلًا. ولا يستخدمه الذكاء الاصطناعي إلا عند تفعيل هذا الخيار.",
        "Test connection" to
            "اختبار الاتصال",
        "Testing…" to
            "جارٍ الاختبار…",
        "Pair again" to
            "الإقران من جديد",
        "Pair" to
            "الإقران",
        "1.  In Developer options switch on Wireless debugging.\n2.  Tap Start pairing here.\n3.  In Wireless debugging tap \"Pair device with pairing code\" and type the code into Phone Use's notification." to
            "1.  في خيارات المطوّر فعّل تصحيح الأخطاء اللاسلكي.\n2.  اضغط «بدء الإقران» هنا.\n3.  في تصحيح الأخطاء اللاسلكي اضغط «إقران الجهاز باستخدام رمز» واكتب الرمز في إشعار Phone Use.",
        "Developer options are off: in About phone, tap Build number seven times." to
            "خيارات المطوّر متوقفة: من «حول الهاتف» اضغط «رقم الإصدار» سبع مرات.",
        "Open Developer options" to
            "فتح خيارات المطوّر",
        "Start pairing" to
            "بدء الإقران",
        "What the AI may do" to
            "ما يُسمح للذكاء الاصطناعي به",
        "Let the AI use it" to
            "السماح للذكاء الاصطناعي باستخدامه",
        "A virtual display, and fixed file and app queries (those also need Full control). No free shell. Reading other apps' folders asks you first." to
            "شاشة افتراضية، واستعلامات ثابتة عن الملفات والتطبيقات (وتلك تحتاج أيضًا إلى التحكم الكامل). بلا سطر أوامر حر. قراءة مجلدات التطبيقات الأخرى تستأذنك أولًا.",
        "Watch or control the virtual screen" to
            "مشاهدة الشاشة الافتراضية أو التحكم فيها",
        "Forget pairing and delete the key" to
            "نسيان الإقران وحذف المفتاح",
        "To remove it from Android too, open Wireless debugging and forget Phone Use." to
            "لإزالته من Android أيضًا، افتح تصحيح الأخطاء اللاسلكي واحذف Phone Use.",
        "Virtual screen" to
            "الشاشة الافتراضية",
        "Starting…" to
            "جارٍ التشغيل…",
        "Nothing is open there. Open an app, or let the AI use it." to
            "لا شيء مفتوح هناك. افتح تطبيقًا، أو دع الذكاء الاصطناعي يستخدمها.",
        "Type into the focused field" to
            "اكتب في الحقل المحدد",
        "Send" to
            "إرسال",
        "Open an app" to
            "فتح تطبيق",
        "Back" to
            "رجوع",
        "Close screen" to
            "إغلاق الشاشة",
        "Show floating window" to
            "إظهار النافذة العائمة",
        "Set up Wireless debugging" to
            "إعداد تصحيح الأخطاء اللاسلكي",
        "Cancel" to
            "إلغاء",
        "deleting files and folders" to
            "حذف الملفات والمجلدات",
        "replacing files" to
            "استبدال الملفات",
        "installing app files" to
            "تثبيت ملفات التطبيقات",
        "uninstalling apps" to
            "إلغاء تثبيت التطبيقات",
        "sharing text and files" to
            "مشاركة النصوص والملفات",
        "replying from notifications" to
            "الرد من الإشعارات",
        "risky notification buttons" to
            "أزرار الإشعارات الخطرة",
        "reading other apps' folders over Wireless debugging" to
            "قراءة مجلدات التطبيقات الأخرى عبر تصحيح الأخطاء اللاسلكي",
        "changing files over Wireless debugging" to
            "تغيير الملفات عبر تصحيح الأخطاء اللاسلكي",
        "Linux commands" to
            "أوامر Linux",
        "Approvals" to
            "الموافقات",
        "Ask shows a card on the phone. No answer in 15 seconds means no." to
            "«اسأل» تعرض بطاقة على الهاتف. عدم الرد خلال 15 ثانية يعني الرفض.",
        "Allow" to
            "سماح",
        "Ask" to
            "اسأل",
        "Never" to
            "أبدًا",
        "Reset to defaults" to
            "استعادة الافتراضي",
        "An AI client you already use can read your screen and tap, type, swipe and open apps." to
            "يستطيع تطبيق ذكاء اصطناعي تستخدمه بالفعل أن يقرأ شاشتك ويضغط ويكتب ويمرّر ويفتح التطبيقات.",
        "With full control it can also manage your files and use a Linux system." to
            "مع التحكم الكامل يستطيع أيضًا إدارة ملفاتك واستخدام نظام Linux.",
        "Free: no domain, account or computer needed. No Termux." to
            "مجاني: لا يحتاج إلى نطاق أو حساب أو كمبيوتر. ولا Termux.",
        "You see when a session runs, can stop it at once, and get a sound when a task finishes." to
            "ترى متى تعمل الجلسة، وتستطيع إيقافها فورًا، وتسمع صوتًا عند انتهاء المهمة.",
        "The address is not permanent. It changes when the session stops, the app is killed or the phone restarts. You then delete the old connector in your AI app and add a new one. This is expected, not a bug." to
            "العنوان ليس دائمًا. يتغير عند توقف الجلسة أو إغلاق التطبيق قسرًا أو إعادة تشغيل الهاتف. عندها تحذف الموصّل القديم من تطبيق الذكاء الاصطناعي وتضيف واحدًا جديدًا. هذا متوقع وليس خللًا.",
        "The free Cloudflare tunnel has no uptime guarantee, and some work or public networks block it." to
            "نفق Cloudflare المجاني لا يضمن استمرار الخدمة، وبعض شبكات العمل أو الشبكات العامة تحجبه.",
        "It needs Android's Accessibility service and a visible, ongoing session." to
            "يحتاج إلى خدمة إمكانية الوصول في Android وإلى جلسة ظاهرة ومستمرة.",
        "It cannot run forever: Android or your phone's battery manager can stop it." to
            "لا يمكنه العمل إلى الأبد: قد يوقفه Android أو مدير البطارية في هاتفك.",
        "Each AI app has its own rules: Claude allows one custom connector even on the free plan, ChatGPT may not offer custom servers on every free account, Gemini is limited to the US. ChatGPT and Gemini are added on their websites." to
            "لكل تطبيق ذكاء اصطناعي قواعده: Claude يسمح بموصّل مخصص واحد حتى في الخطة المجانية، وقد لا يتيح ChatGPT الخوادم المخصصة لكل حساب مجاني، وGemini مقصور على الولايات المتحدة. يُضاف ChatGPT وGemini من موقعيهما.",
        "Without root it cannot reach other apps' private data or change protected system parts." to
            "بدون روت لا يمكنه الوصول إلى البيانات الخاصة للتطبيقات الأخرى أو تغيير أجزاء النظام المحمية.",
        "Actions such as send, pay, delete or install ask you on the phone first, unless your rules say otherwise. The check reads button labels and can miss some, so watch important tasks." to
            "إجراءات مثل الإرسال أو الدفع أو الحذف أو التثبيت تسألك على الهاتف أولًا، ما لم تقل قواعدك غير ذلك. الفحص يقرأ أسماء الأزرار وقد يفوته بعضها، فراقب المهام المهمة.",
        "It is distributed outside Google Play, so Android may warn you while installing. Keep Play Protect on." to
            "يُوزَّع خارج Google Play، لذا قد يحذّرك Android أثناء التثبيت. أبقِ Play Protect مفعّلًا.",
        "You press Stop and then Start." to
            "عندما تضغط «إيقاف» ثم «بدء».",
        "The app is killed: swiped away on some phones, force stopped, or closed by the battery saver or low memory." to
            "إغلاق التطبيق قسرًا: بسحبه في بعض الهواتف، أو الإيقاف القسري، أو بسبب موفر البطارية أو قلة الذاكرة.",
        "The phone restarts, switches off or the battery dies. The session does not start by itself." to
            "إعادة تشغيل الهاتف أو إطفاؤه أو نفاد البطارية. لا تبدأ الجلسة من تلقاء نفسها.",
        "Phone Use is updated or reinstalled. Reinstalling or clearing data also removes your password." to
            "تحديث Phone Use أو إعادة تثبيته. إعادة التثبيت أو مسح البيانات يحذف كلمة المرور أيضًا.",
        "The tunnel program stops or Cloudflare drops the tunnel. The app retries and gets a new address." to
            "توقف برنامج النفق أو قطع Cloudflare له. يعيد التطبيق المحاولة ويحصل على عنوان جديد.",
        "Internet lost, or switching between Wi-Fi and mobile data: the tunnel reconnects by itself. Nothing works until it does. If Test still fails with internet back, press Stop, Start and add a new connector." to
            "انقطاع الإنترنت أو التنقل بين Wi-Fi وبيانات الهاتف: يعيد النفق الاتصال وحده، ولا يعمل شيء حتى ذلك الحين. إذا ظل الاختبار يفشل بعد عودة الإنترنت فاضغط «إيقاف» ثم «بدء» وأضف موصّلًا جديدًا.",
        "Screen off or phone locked: the session goes on, unless the battery saver closes it." to
            "إطفاء الشاشة أو قفل الهاتف: تستمر الجلسة، ما لم يغلقها موفر البطارية.",
        "Pause, or Android switching screen control off: resume, or switch it on again." to
            "الإيقاف المؤقت، أو إيقاف Android للتحكم في الشاشة: استأنف، أو فعّله مرة أخرى.",
        "Open Phone Use. If it shows Stopped, tap Start session." to
            "افتح Phone Use. إذا ظهر «متوقف» فاضغط «بدء الجلسة».",
        "On Connect, wait for the address and copy it." to
            "في شاشة «ربط» انتظر العنوان وانسخه.",
        "In your AI app, delete the old Phone Use connector." to
            "في تطبيق الذكاء الاصطناعي احذف موصّل Phone Use القديم.",
        "Add a new one with the new address and type your password." to
            "أضف موصّلًا جديدًا بالعنوان الجديد واكتب كلمة المرور.",
        "Tap Test, then ask your AI what is on the screen." to
            "اضغط «اختبار»، ثم اسأل الذكاء الاصطناعي عمّا على الشاشة.",
        "Lock" to
            "القفل",
        "lock the screen, ask you to unlock, then resume" to
            "قفل الشاشة، وطلب فتحها منك، ثم المتابعة",
        "Notifications, sound, brightness" to
            "الإشعارات والصوت والسطوع",
        "only after you grant each one" to
            "فقط بعد أن تمنح كل إذن",
        "Screen" to
            "الشاشة",
        "read it, screenshot, tap, swipe, type, system keys" to
            "قراءتها، لقطة شاشة، ضغط، تمرير، كتابة، أزرار النظام",
        "Apps" to
            "التطبيقات",
        "list, open, open links and settings pages" to
            "عرضها وفتحها وفتح الروابط وصفحات الإعدادات"
    )

    private fun part1() = mapOf(
        "Task memory" to
            "ذاكرة المهمة",
        "keeps the goal and the steps done, and reports what was only partly done" to
            "تحتفظ بالهدف والخطوات المنجزة، وتخبرك بما لم يكتمل",
        "Second screen" to
            "الشاشة الثانية",
        "work on a virtual display while you use the phone (paired Wireless debugging)" to
            "العمل على شاشة افتراضية بينما تستخدم الهاتف (مع إقران تصحيح الأخطاء اللاسلكي)",
        "fixed file and app queries Android hides from apps" to
            "استعلامات ثابتة عن ملفات وتطبيقات يخفيها Android عن التطبيقات",
        "Files (full control)" to
            "الملفات (تحكم كامل)",
        "list, search, read, write, move, copy, delete, open" to
            "عرض وبحث وقراءة وكتابة ونقل ونسخ وحذف وفتح",
        "Install (full control)" to
            "التثبيت (تحكم كامل)",
        "install or uninstall an app through Android's own screens" to
            "تثبيت تطبيق أو إزالته من خلال شاشات Android نفسها",
        "Linux (full control)" to
            "Linux (تحكم كامل)",
        "run commands, add programs, run scripts that drive the phone" to
            "تشغيل الأوامر وإضافة البرامج وتشغيل سكربتات تتحكم في الهاتف",
        "Report" to
            "التقرير",
        "tells you the task ended" to
            "يخبرك بأن المهمة انتهت",
        "What works well" to
            "ما يعمل جيدًا",
        "Set up" to
            "الإعداد",
        "Ready" to
            "جاهز",
        "Phone Use lets an AI app, such as Gemini on the web, operate this phone when you ask it to." to
            "يتيح Phone Use لتطبيق ذكاء اصطناعي، مثل Gemini على الويب، أن يشغّل هذا الهاتف عندما تطلب منه.",
        "It is not a chatbot and has no AI of its own. It gives your AI client a set of actions, over a standard called MCP, within what you allow." to
            "ليس روبوت محادثة وليس فيه ذكاء اصطناعي خاص به. إنه يمنح تطبيقك مجموعة إجراءات، عبر معيار يسمى MCP، في حدود ما تسمح به.",
        "It is not hidden remote control: a session is always visible and stops when you say." to
            "ليس تحكمًا خفيًا عن بُعد: الجلسة ظاهرة دائمًا وتتوقف عندما تقول.",
        "Real limitations" to
            "القيود الحقيقية",
        "1.  Set a connection password." to
            "1.  عيّن كلمة مرور للاتصال.",
        "2.  Turn on screen control in Accessibility settings. The app shows how, including the \"restricted settings\" step." to
            "2.  فعّل التحكم في الشاشة من إعدادات إمكانية الوصول. يوضح التطبيق الطريقة، ومنها خطوة «الإعدادات المقيّدة».",
        "3.  Allow notifications, so you hear when a task is done." to
            "3.  اسمح بالإشعارات لتسمع عند انتهاء المهمة.",
        "4.  Start a session and copy the address." to
            "4.  ابدأ جلسة وانسخ العنوان.",
        "5.  Add it as a custom connector in your AI app, then type the password." to
            "5.  أضفه موصّلًا مخصصًا في تطبيق الذكاء الاصطناعي، ثم اكتب كلمة المرور.",
        "The Home screen walks through each step. You can read all of this again in Settings, Help and guides." to
            "تمر بك الشاشة الرئيسية على كل خطوة. ويمكنك قراءة هذا مجددًا من الإعدادات ثم «المساعدة والأدلة».",
        "Start setup" to
            "بدء الإعداد",
        "Next" to
            "التالي",
        "Skip" to
            "تخطي",
        "Collapse" to
            "طي",
        "Expand" to
            "توسيع",
        "Getting Started" to
            "البداية",
        "Phone Use lets an AI app you already use operate this phone when you ask it to. It has no AI of its own." to
            "يتيح Phone Use لتطبيق ذكاء اصطناعي تستخدمه بالفعل أن يشغّل هذا الهاتف عندما تطلب. ليس فيه ذكاء اصطناعي خاص به.",
        "Connecting Your AI" to
            "ربط الذكاء الاصطناعي",
        "Adding a new connector" to
            "إضافة موصّل جديد",
        "Open Connect" to
            "فتح شاشة الربط",
        "Permissions & Full Access" to
            "الأذونات والتحكم الكامل",
        "Screen control reads and taps. Everything else (files, apps, Linux, notifications, brightness) is off until you allow it." to
            "التحكم في الشاشة يقرأ ويضغط. كل ما عدا ذلك (الملفات والتطبيقات وLinux والإشعارات والسطوع) متوقف حتى تسمح به.",
        "Virtual Display & Background Tasks" to
            "الشاشة الافتراضية ومهام الخلفية",
        "A virtual display is a second screen only Phone Use draws. The AI can work there while you keep using your phone. " to
            "الشاشة الافتراضية شاشة ثانية لا يرسمها إلا Phone Use. يستطيع الذكاء الاصطناعي العمل عليها بينما تستمر أنت في استخدام هاتفك. ",
        "It needs Android 12 or later and paired Wireless debugging." to
            "تتطلب Android 12 أو أحدث وإقران تصحيح الأخطاء اللاسلكي.",
        "While it is in use a small floating window shows it, even with Phone Use closed. Closing the window does not stop the AI." to
            "أثناء استخدامها تعرضها نافذة عائمة صغيرة، حتى وPhone Use مغلق. إغلاق النافذة لا يوقف الذكاء الاصطناعي.",
        "Settings, AI and screen chooses whether the AI picks the screen, or uses only one." to
            "من الإعدادات ثم «الذكاء الاصطناعي والشاشة» تختار: هل يحدد الذكاء الاصطناعي الشاشة أم يستخدم واحدة فقط.",
        "An app can be on one screen at a time, so opening it there may move it off your screen." to
            "يكون التطبيق على شاشة واحدة في كل مرة، لذا قد يؤدي فتحه هناك إلى نقله من شاشتك.",
        "Some phones move the keyboard or focus while the AI types there, and typing there uses the clipboard." to
            "بعض الهواتف تنقل لوحة المفاتيح أو التركيز أثناء كتابة الذكاء الاصطناعي هناك، والكتابة هناك تستخدم الحافظة.",
        "Banking and protected apps may show a black picture. Links and the Home key work only on your own screen." to
            "قد تظهر تطبيقات البنوك والتطبيقات المحمية بصورة سوداء. الروابط وزر الشاشة الرئيسية تعمل على شاشتك أنت فقط.",
        "Without it, the AI still does files, notifications, volume and Linux work without taking over your screen." to
            "بدونها يظل الذكاء الاصطناعي ينجز أعمال الملفات والإشعارات والصوت وLinux دون الاستيلاء على شاشتك.",
        "Wireless Debugging" to
            "تصحيح الأخطاء اللاسلكي",
        "Optional. Android's own developer feature, paired once with a six-digit code. It adds the virtual display and lets the AI list folders Android hides from apps." to
            "اختياري. ميزة المطوّرين في Android نفسه، تُقرن مرة واحدة برمز من ستة أرقام. تضيف الشاشة الافتراضية وتتيح للذكاء الاصطناعي عرض مجلدات يخفيها Android عن التطبيقات.",
        "Needs Android 11 or later, Developer options and Wi-Fi." to
            "يتطلب Android 11 أو أحدث وخيارات المطوّر وWi-Fi.",
        "Android switches Wireless debugging off after a restart or a network change. Switch it on again; pairing is kept." to
            "يوقف Android تصحيح الأخطاء اللاسلكي بعد إعادة التشغيل أو تغيّر الشبكة. فعّله مجددًا؛ الإقران محفوظ.",
        "Anyone holding a paired key has wide control of a phone. Phone Use keeps its key encrypted, offers the AI only fixed commands, and you can delete it with Forget." to
            "من يملك مفتاحًا مقترنًا يتحكم في الهاتف تحكمًا واسعًا. يحفظ Phone Use مفتاحه مشفرًا، ولا يتيح للذكاء الاصطناعي إلا أوامر ثابتة، ويمكنك حذفه بزر «نسيان».",
        "Using Phone Use" to
            "استخدام Phone Use",
        "Keep using your phone while the AI helps. It works with the app in front, and stops a touch aimed at a screen that changed under it." to
            "استمر في استخدام هاتفك بينما يساعدك الذكاء الاصطناعي. يعمل على التطبيق الظاهر، ويوقف أي لمسة موجهة إلى شاشة تغيرت.",
        "Only one of you can use the same screen at a time. Pause on Home stops the AI at once." to
            "لا يستخدم الشاشة نفسها إلا طرف واحد في كل مرة. «إيقاف مؤقت» في الرئيسية يوقف الذكاء الاصطناعي فورًا.",
        "For easy, known controls the AI can send several taps and swipes at once, each with its own wait. It stops if another app comes to the front." to
            "للعناصر السهلة المعروفة يستطيع الذكاء الاصطناعي إرسال عدة ضغطات وتمريرات دفعة واحدة، لكل منها مهلة انتظار. ويتوقف إذا ظهر تطبيق آخر.",
        "When the AI says a task is done, the phone notifies and says \"Task finished\", with Phone Use open or closed, while a session is running." to
            "عندما يقول الذكاء الاصطناعي إن المهمة تمت، يرسل الهاتف إشعارًا ويقول «Task finished»، سواء كان Phone Use مفتوحًا أم مغلقًا، ما دامت الجلسة تعمل.",
        "AI Capabilities" to
            "قدرات الذكاء الاصطناعي",
        "Your AI app sees one tool, \"Phone Use\". It picks the action inside it." to
            "يرى تطبيق الذكاء الاصطناعي أداة واحدة هي «Phone Use»، ويختار الإجراء بداخلها.",
        "Approvals & Security" to
            "الموافقات والأمان",
        "Settings, Approvals sets Allow, Ask or Never for each kind of action." to
            "من الإعدادات ثم «الموافقات» تحدد لكل نوع إجراء: سماح أو اسأل أو أبدًا.",
        "Installing safely" to
            "التثبيت الآمن",
        "Download only from github.com/CarlosPeterDev/phone-use releases and compare the SHA-256 in SHA256SUMS.txt. Never turn off Play Protect. If it flags the app, report it in the repository's issues." to
            "نزّل فقط من إصدارات github.com/CarlosPeterDev/phone-use وقارن بصمة SHA-256 في SHA256SUMS.txt. لا توقف Play Protect أبدًا. إذا أشار إلى التطبيق فأبلغ عن ذلك في صفحة المشكلات بالمستودع.",
        "Troubleshooting" to
            "حل المشكلات",
        "Check screen control without an AI" to
            "فحص التحكم في الشاشة دون ذكاء اصطناعي",
        "Press Home" to
            "زر الرئيسية",
        "Notifications" to
            "الإشعارات",
        "Recent apps" to
            "التطبيقات الأخيرة",
        "You need a new connector when" to
            "تحتاج إلى موصّل جديد عندما",
        "You keep the same connector when" to
            "تحتفظ بالموصّل نفسه عندما",
        "FAQ" to
            "أسئلة شائعة",
        "Is it free?" to
            "هل هو مجاني؟",
        "Yes. No account, domain or computer is needed, and the code is open (MIT)." to
            "نعم. لا يحتاج إلى حساب أو نطاق أو كمبيوتر، والشيفرة مفتوحة (MIT).",
        "Can it unlock my phone?" to
            "هل يستطيع فتح قفل هاتفي؟",
        "No. It asks you to unlock, and never sees or types your PIN." to
            "لا. يطلب منك فتحه، ولا يرى رمزك أو يكتبه أبدًا.",
        "Can it read my passwords?" to
            "هل يستطيع قراءة كلمات المرور؟",
        "No. Password fields are not read or typed into." to
            "لا. حقول كلمات المرور لا تُقرأ ولا يُكتب فيها.",
        "Does it need root?" to
            "هل يحتاج إلى روت؟",
        "No. Without root it cannot reach other apps' private data." to
            "لا. وبدون روت لا يصل إلى البيانات الخاصة للتطبيقات الأخرى.",
        "Why did the address change?" to
            "لماذا تغير العنوان؟"
    )

    private fun part2() = mapOf(
        "The free tunnel gives a new one for every session." to
            "النفق المجاني يعطي عنوانًا جديدًا لكل جلسة.",
        "Help & Guides" to
            "المساعدة والأدلة",
        "Setup needed" to
            "الإعداد مطلوب",
        "Stopped" to
            "متوقف",
        "Paused" to
            "متوقف مؤقتًا",
        "Degraded: screen control is off" to
            "يعمل جزئيًا: التحكم في الشاشة متوقف",
        "Degraded: no network" to
            "يعمل جزئيًا: لا توجد شبكة",
        "Connecting the tunnel…" to
            "جارٍ توصيل النفق…",
        "Checking the address…" to
            "جارٍ فحص العنوان…",
        "Online" to
            "متصل",
        "Connect an AI client" to
            "ربط تطبيق ذكاء اصطناعي",
        "Resume" to
            "استئناف",
        "Pause" to
            "إيقاف مؤقت",
        "Stop" to
            "إيقاف",
        "Start session" to
            "بدء الجلسة",
        "Finish the required steps below to start." to
            "أكمل الخطوات المطلوبة أدناه للبدء.",
        "1. Set a connection password  (required)" to
            "1. عيّن كلمة مرور للاتصال  (مطلوب)",
        "You type this once in the browser when you link your AI client. It stops anyone else who finds the address." to
            "تكتبها مرة واحدة في المتصفح عند ربط تطبيق الذكاء الاصطناعي. تمنع أي شخص آخر يعثر على العنوان.",
        "2. Turn on screen control  (required)" to
            "2. فعّل التحكم في الشاشة  (مطلوب)",
        "It was on before and Android switched it off. Turn it on again." to
            "كان مفعّلًا من قبل وأوقفه Android. فعّله مرة أخرى.",
        "It reads the screen and taps for you. Choose Phone Use in Accessibility settings and switch it on." to
            "يقرأ الشاشة ويضغط نيابة عنك. اختر Phone Use في إعدادات إمكانية الوصول وفعّله.",
        "Android lists it as on but has not connected it. Switch it off and on again." to
            "يعرضه Android مفعّلًا لكنه لم يتصل. أوقفه ثم فعّله مجددًا.",
        "Open Accessibility settings" to
            "فتح إعدادات إمكانية الوصول",
        "Switch greyed out? In App info tap ⋮, choose \"Allow restricted settings\", then try again." to
            "المفتاح باهت؟ في معلومات التطبيق اضغط ⋮ واختر «السماح بالإعدادات المقيّدة»، ثم حاول مجددًا.",
        "Open App info" to
            "فتح معلومات التطبيق",
        "Allow screenshots" to
            "السماح بلقطات الشاشة",
        "Stays on until you switch it off" to
            "يبقى مفعّلًا حتى توقفه بنفسك",
        "Permissions" to
            "الأذونات",
        "Everything is allowed" to
            "كل شيء مسموح",
        "%d not allowed yet" to
            "%d لم يُسمح بها بعد",
        "In use now. Watch it or take over." to
            "قيد الاستخدام الآن. شاهدها أو تولَّ التحكم.",
        "Ready: a second screen for the AI and you" to
            "جاهزة: شاشة ثانية للذكاء الاصطناعي ولك",
        "Needs Wireless debugging. Tap to set it up." to
            "تحتاج إلى تصحيح الأخطاء اللاسلكي. اضغط لإعداده.",
        "Lock recovery" to
            "استعادة بعد القفل",
        "How it works" to
            "كيف تعمل",
        "1.  The AI may lock your phone with lock_device." to
            "1.  قد يقفل الذكاء الاصطناعي هاتفك عبر lock_device.",
        "2.  If it needs the screen while the phone is locked, the action is held and you get an \"Unlock your phone\" notification." to
            "2.  إذا احتاج إلى الشاشة والهاتف مقفل، يُعلَّق الإجراء ويصلك إشعار «افتح قفل هاتفك».",
        "3.  You unlock the normal way. Phone Use never asks for, records or types your PIN, pattern or password." to
            "3.  تفتح القفل بالطريقة المعتادة. لا يطلب Phone Use رمزك أو نقشك أو كلمة مرورك ولا يسجلها ولا يكتبها.",
        "4.  Once Android confirms the unlock, the held action runs. You can cancel it from the notification instead." to
            "4.  بمجرد أن يؤكد Android فتح القفل يُنفَّذ الإجراء المعلّق. ويمكنك إلغاؤه من الإشعار.",
        "Test Lock Recovery" to
            "اختبار الاستعادة بعد القفل",
        "Checks on this phone that locking is noticed and a waiting task resumes." to
            "يتحقق على هذا الهاتف من ملاحظة القفل واستئناف المهمة المنتظرة.",
        "Now lock your phone with the power button." to
            "اقفل هاتفك الآن بزر التشغيل.",
        "Lock detected. Now unlock your phone." to
            "تم رصد القفل. افتح قفل هاتفك الآن.",
        "Passed. %s" to
            "نجح. %s",
        "Failed. %s" to
            "فشل. %s",
        "Cancel test" to
            "إلغاء الاختبار",
        "Limitations" to
            "القيود",
        "Loading picture…" to
            "جارٍ تحميل الصورة…",
        "Picture in the release notes" to
            "الصورة في ملاحظات الإصدار",
        "Picture" to
            "صورة",
        "Home" to
            "الرئيسية",
        "Activity" to
            "النشاط",
        "Settings" to
            "الإعدادات",
        "Password, at least 8 characters" to
            "كلمة المرور، 8 أحرف على الأقل",
        "Hide password" to
            "إخفاء كلمة المرور",
        "Show password" to
            "إظهار كلمة المرور",
        "Save password" to
            "حفظ كلمة المرور",
        "Website or phone app (beta). Free plan allows one custom connector." to
            "الموقع أو تطبيق الهاتف (تجريبي). الخطة المجانية تسمح بموصّل مخصص واحد.",
        "Website only. Personal account, age 18+, in the US, History on, English." to
            "الموقع فقط. حساب شخصي، 18 عامًا فأكثر، داخل الولايات المتحدة، السجل مفعّل، بالإنجليزية.",
        "Website only. May work on a free account; OpenAI lists paid plans, so yours may differ." to
            "الموقع فقط. قد يعمل على حساب مجاني؛ OpenAI تذكر الخطط المدفوعة فقد يختلف حسابك.",
        "Connect" to
            "ربط",
        "Your connector address" to
            "عنوان الموصّل",
        "Waiting for the tunnel…" to
            "في انتظار النفق…",
        "Start a session on Home first." to
            "ابدأ جلسة من الرئيسية أولًا.",
        "This address is temporary. If the session stops, the app is killed or the phone restarts, you get a new one and must add the connector again." to
            "هذا العنوان مؤقت. إذا توقفت الجلسة أو أُغلق التطبيق قسرًا أو أعيد تشغيل الهاتف، تحصل على عنوان جديد ويجب إضافة الموصّل من جديد.",
        "Copy" to
            "نسخ",
        "Share" to
            "مشاركة",
        "Test" to
            "اختبار",
        "When does it change?" to
            "متى يتغير؟",
        "New connector or the same one" to
            "موصّل جديد أم نفسه",
        "Add it to your AI app" to
            "أضفه إلى تطبيق الذكاء الاصطناعي",
        "Open copies your address and opens that app's connector page in the browser. The rules differ, so read the steps the first time." to
            "«فتح» ينسخ العنوان ويفتح صفحة الموصّلات لذلك التطبيق في المتصفح. القواعد تختلف، فاقرأ الخطوات أول مرة.",
        "Open %s" to
            "فتح %s",
        "Steps" to
            "الخطوات",
        "Linked: %s" to
            "المرتبطة: %s",
        "Other clients (bearer token)" to
            "تطبيقات أخرى (رمز الوصول)",
        "For tools that let you set a header: Authorization: Bearer <token>. Treat the token like a password." to
            "للأدوات التي تتيح ضبط ترويسة: Authorization: Bearer <token>. عامل الرمز كأنه كلمة مرور.",
        "Hide" to
            "إخفاء",
        "Show" to
            "إظهار",
        "Copy token" to
            "نسخ الرمز"
    )

    private fun part3() = mapOf(
        "New token and unlink all clients" to
            "رمز جديد وفك ربط كل التطبيقات",
        "Nothing yet. Each AI task will be listed here with what it did and how it ended." to
            "لا شيء بعد. ستظهر هنا كل مهمة للذكاء الاصطناعي وما فعلته وكيف انتهت.",
        "Running" to
            "قيد التنفيذ",
        "Completed" to
            "اكتملت",
        "Finished (no report from the AI)" to
            "انتهت (دون تقرير من الذكاء الاصطناعي)",
        "Partly done" to
            "اكتملت جزئيًا",
        "Failed" to
            "فشلت",
        "Blocked" to
            "محجوبة",
        "%s · %d actions" to
            "%s · %d إجراء",
        "The AI's note: %s" to
            "ملاحظة الذكاء الاصطناعي: %s",
        "Hide actions" to
            "إخفاء الإجراءات",
        "Show actions" to
            "عرض الإجراءات",
        "Hide diagnostics" to
            "إخفاء التشخيص",
        "Diagnostics" to
            "التشخيص",
        "Tunnel engine: bundled cloudflared. Tokens and screen contents are never logged." to
            "محرك النفق: cloudflared المدمج. لا تُسجَّل الرموز ولا محتوى الشاشة أبدًا.",
        "Screen control" to
            "التحكم في الشاشة",
        "Reads the screen and taps (Accessibility)" to
            "يقرأ الشاشة ويضغط (إمكانية الوصول)",
        "Tells you when the AI has finished" to
            "يخبرك عندما ينتهي الذكاء الاصطناعي",
        "Unrestricted battery" to
            "بطارية بلا قيود",
        "Keeps the session alive with the screen off" to
            "يُبقي الجلسة تعمل والشاشة مطفأة",
        "All files" to
            "كل الملفات",
        "For file actions and Linux" to
            "لإجراءات الملفات وLinux",
        "Installing apps" to
            "تثبيت التطبيقات",
        "For install_app" to
            "لإجراء install_app",
        "Notification access" to
            "الوصول إلى الإشعارات",
        "Lets the AI read and answer notifications" to
            "يتيح للذكاء الاصطناعي قراءة الإشعارات والرد عليها",
        "Change brightness" to
            "تغيير السطوع",
        "Android calls it \"Modify system settings\"" to
            "يسميه Android «تعديل إعدادات النظام»",
        "Only screen control is required. Allow the others when you want what they do." to
            "التحكم في الشاشة وحده مطلوب. اسمح بالباقي عندما تريد ما يفعله.",
        "Allowed" to
            "مسموح",
        "AI" to
            "الذكاء الاصطناعي",
        "AI and screen" to
            "الذكاء الاصطناعي والشاشة",
        "Which screen it uses, screenshots, full control" to
            "أي شاشة يستخدم، لقطات الشاشة، التحكم الكامل",
        "Allow, Ask or Never for each action" to
            "لكل إجراء: سماح أو اسأل أو أبدًا",
        "risky delete send pay install" to
            "خطر حذف إرسال دفع تثبيت موافقة",
        "Pair once to get the virtual screen" to
            "اقرن مرة واحدة لتحصل على الشاشة الافتراضية",
        "adb developer pairing" to
            "مطور إقران لاسلكي",
        "Watch it, touch it, open apps on it" to
            "شاهدها والمسها وافتح تطبيقات عليها",
        "second display background" to
            "شاشة ثانية خلفية وهمية",
        "Phone" to
            "الهاتف",
        "Everything Android has to allow, in one place" to
            "كل ما يجب أن يسمح به Android في مكان واحد",
        "accessibility battery files notification brightness install" to
            "بطارية ملفات إشعارات سطوع تثبيت إمكانية",
        "Connection password" to
            "كلمة مرور الاتصال",
        "Asked once when you link an AI client" to
            "تُطلب مرة واحدة عند ربط تطبيق الذكاء الاصطناعي",
        "change password unlink" to
            "تغيير كلمة المرور فك الربط",
        "What happens when the phone is locked" to
            "ماذا يحدث والهاتف مقفل",
        "unlock pin" to
            "فتح القفل الرمز",
        "App" to
            "التطبيق",
        "Notifications and voice" to
            "الإشعارات والصوت",
        "What you hear when a task finishes" to
            "ما تسمعه عند انتهاء المهمة",
        "sound speech spoken task finished idle" to
            "صوت نطق انتهت المهمة خمول",
        "Look and language" to
            "المظهر واللغة",
        "Theme and language" to
            "السمة واللغة",
        "dark light arabic english العربية" to
            "داكن فاتح عربي إنجليزي لغة",
        "Updates" to
            "التحديثات",
        "New versions and what changed" to
            "الإصدارات الجديدة وما تغيّر",
        "release check automatically" to
            "إصدار تحقق تلقائي",
        "Help and guides" to
            "المساعدة والأدلة",
        "How to connect each AI, troubleshooting" to
            "كيف تربط كل ذكاء اصطناعي، وحل المشكلات",
        "tutorial faq claude gemini chatgpt" to
            "شرح أسئلة مساعدة",
        "Screen the AI works on" to
            "الشاشة التي يعمل عليها الذكاء الاصطناعي",
        "virtual phone choice" to
            "افتراضية هاتف اختيار",
        "Floating window" to
            "النافذة العائمة",
        "popup pop-up overlay" to
            "نافذة منبثقة عائمة",
        "Screenshots" to
            "لقطات الشاشة",
        "Full control" to
            "التحكم الكامل",
        "linux files install" to
            "ملفات تثبيت",
        "Theme" to
            "السمة",
        "dark light mode color" to
            "داكن فاتح ألوان",
        "Language" to
            "اللغة",
        "arabic english" to
            "عربي إنجليزي",
        "Search settings" to
            "ابحث في الإعدادات",
        "No setting matches." to
            "لا يوجد إعداد مطابق.",
        "Phone Use %s · open source (MIT)" to
            "Phone Use %s · مفتوح المصدر (MIT)",
        "Let the AI choose" to
            "دع الذكاء الاصطناعي يختار",
        "Virtual screen only" to
            "الشاشة الافتراضية فقط",
        "My screen only" to
            "شاشتي فقط",
        "The virtual screen is not set up, so the AI cannot work on any screen until it is." to
            "الشاشة الافتراضية غير معدّة، لذا لا يستطيع الذكاء الاصطناعي العمل على أي شاشة حتى تُعدّها.",
        "Shows the virtual screen on top of other apps while it is in use. Closing it does not stop the AI." to
            "تعرض الشاشة الافتراضية فوق التطبيقات الأخرى أثناء استخدامها. إغلاقها لا يوقف الذكاء الاصطناعي.",
        "Watch or control it" to
            "مشاهدتها أو التحكم فيها"
    )

    private fun part4() = mapOf(
        "Open apps on it yourself too" to
            "وافتح التطبيقات عليها بنفسك أيضًا",
        "Lets the AI see the screen as a picture. Stays on until you switch it off." to
            "يتيح للذكاء الاصطناعي رؤية الشاشة كصورة. يبقى مفعّلًا حتى توقفه.",
        "Your files, installing apps, a Linux system that runs commands, and screenshots." to
            "ملفاتك وتثبيت التطبيقات ونظام Linux يشغّل الأوامر ولقطات الشاشة.",
        "Commands in Linux can change or delete files in your storage without asking. Text the AI reads could try to trick it, so watch what it does." to
            "أوامر Linux يمكنها تغيير ملفات في ذاكرتك أو حذفها دون سؤال. وقد يحاول نص يقرؤه الذكاء الاصطناعي خداعه، فراقب ما يفعل.",
        "Ask me before risky actions" to
            "اسألني قبل الإجراءات الخطرة",
        "Send, pay, delete, install and system settings wait for your answer. It does not cover what a Linux command does." to
            "الإرسال والدفع والحذف والتثبيت وإعدادات النظام تنتظر ردك. لا يشمل ذلك ما يفعله أمر Linux.",
        "Kinds of action you set to Never or Ask still follow your rule." to
            "أنواع الإجراءات التي ضبطتها على «أبدًا» أو «اسأل» تظل تتبع قاعدتك.",
        "When a task finishes" to
            "عند انتهاء المهمة",
        "Sound" to
            "الصوت",
        "A notification sound. Do Not Disturb silences it." to
            "صوت إشعار. يكتمه وضع «عدم الإزعاج».",
        "Spoken" to
            "النطق",
        "Says \"Task finished\" or \"Task failed\" at media volume. Never reads the AI's words." to
            "يقول «Task finished» أو «Task failed» بمستوى صوت الوسائط. لا يقرأ كلام الذكاء الاصطناعي أبدًا.",
        "Hear it now" to
            "اسمعه الآن",
        "For AI clients that do not report the end: wait %ds after the last action." to
            "للتطبيقات التي لا تبلّغ عن النهاية: انتظر %d ثانية بعد آخر إجراء.",
        "Saving a new password unlinks every AI client." to
            "حفظ كلمة مرور جديدة يفك ربط كل تطبيقات الذكاء الاصطناعي.",
        "Saved. Linked clients must connect again." to
            "تم الحفظ. يجب ربط التطبيقات من جديد.",
        "Same as the phone" to
            "مثل الهاتف",
        "Dark" to
            "داكن",
        "Light" to
            "فاتح",
        "First setup" to
            "الإعداد الأول",
        "Password, screen control, first session" to
            "كلمة المرور والتحكم في الشاشة وأول جلسة",
        "On Home, set a connection password of 8 characters or more. The eye shows what you typed." to
            "في الرئيسية عيّن كلمة مرور من 8 أحرف أو أكثر. رمز العين يُظهر ما كتبت.",
        "Tap Open Accessibility settings and choose Phone Use. It may be under \"Downloaded apps\" or \"Installed apps\"." to
            "اضغط «فتح إعدادات إمكانية الوصول» واختر Phone Use. قد تجده تحت «التطبيقات التي تم تنزيلها» أو «التطبيقات المثبتة».",
        "Switch it on." to
            "فعّله.",
        "Read Android's warning and allow it. If the switch is greyed out: App info, ⋮, Allow restricted settings, then try again." to
            "اقرأ تحذير Android واسمح. إذا كان المفتاح باهتًا: معلومات التطبيق ثم ⋮ ثم «السماح بالإعدادات المقيّدة»، وحاول مجددًا.",
        "Allow notifications, then tap Start session." to
            "اسمح بالإشعارات ثم اضغط «بدء الجلسة».",
        "Connect Claude" to
            "ربط Claude",
        "Website or phone app, free plan too" to
            "الموقع أو تطبيق الهاتف، حتى بالخطة المجانية",
        "Start a session, open Connect and wait until Test passes." to
            "ابدأ جلسة، وافتح شاشة «ربط» وانتظر حتى ينجح الاختبار.",
        "Tap Open Claude. Your address is copied and the Connectors page opens." to
            "اضغط «فتح Claude». يُنسخ العنوان وتفتح صفحة Connectors.",
        "Tap \"Add custom connector\" (it may be under \"+\"). Name it Phone Use and paste the address ending in /mcp as the MCP server URL." to
            "اضغط «Add custom connector» (قد يكون تحت «+»). سمّه Phone Use والصق العنوان المنتهي بـ /mcp في خانة MCP server URL.",
        "Choose: Authentication \"Sign in now\", OAuth client \"Register automatically\". Do not choose \"Claude's published identity\" or \"No sign-in\". If you see one screen with \"Advanced settings\", leave those empty. Leave Transport as it is. Tap Add." to
            "اختر: Authentication ‏«Sign in now»، و OAuth client ‏«Register automatically». لا تختر «Claude's published identity» ولا «No sign-in». إذا ظهرت شاشة واحدة فيها «Advanced settings» فاتركها فارغة. اترك Transport كما هو. اضغط Add.",
        "On the Phone Use page, type your connection password and tap Allow." to
            "في صفحة Phone Use اكتب كلمة مرور الاتصال واضغط Allow.",
        "In a chat, turn Phone Use on under Connectors and ask: \"What is on my phone screen?\" When Claude asks to use the tool, you can allow it always." to
            "في محادثة فعّل Phone Use من Connectors واسأل: «What is on my phone screen?» وعندما يطلب Claude استخدام الأداة يمكنك السماح دائمًا.",
        "You can add it on claude.ai or inside the Claude phone app (adding from the phone is in beta). ChatGPT and Gemini must be added on their websites." to
            "يمكنك إضافته على claude.ai أو من داخل تطبيق Claude على الهاتف (الإضافة من الهاتف تجريبية). أما ChatGPT وGemini فيُضافان من موقعيهما.",
        "On Team or Enterprise, an Owner adds the connector first." to
            "في خطط Team أو Enterprise يضيف المالك الموصّل أولًا.",
        "Connect Gemini" to
            "ربط Gemini",
        "US accounts only for now" to
            "لحسابات الولايات المتحدة فقط حاليًا",
        "Add it on the website, not in the Gemini app. Google's rules: age 18+, in the US, a personal Google account, History on, English. Work and school accounts cannot add custom apps." to
            "أضفه من الموقع لا من تطبيق Gemini. شروط Google: العمر 18 فأكثر، داخل الولايات المتحدة، حساب Google شخصي، السجل مفعّل، بالإنجليزية. حسابات العمل والدراسة لا تستطيع إضافة تطبيقات مخصصة.",
        "Tap Open Gemini. Your address is copied and Connected Apps opens. If you do not see it: Settings, Personal Intelligence, Connected Apps." to
            "اضغط «فتح Gemini». يُنسخ العنوان وتفتح صفحة Connected Apps. إن لم ترها: Settings ثم Personal Intelligence ثم Connected Apps.",
        "Under Custom apps choose Add a custom app, paste the address ending in /mcp and tap Next. Choose nothing else: do not open \"Show more\" or type a client ID or secret. On a phone you may need \"Desktop site\"." to
            "تحت Custom apps اختر Add a custom app، والصق العنوان المنتهي بـ /mcp واضغط Next. لا تختر شيئًا آخر: لا تفتح «Show more» ولا تكتب client ID أو secret. على الهاتف قد تحتاج إلى «Desktop site».",
        "In a new chat ask: \"Use Phone Use to tell me what is on my screen.\"" to
            "في محادثة جديدة اسأل: «Use Phone Use to tell me what is on my screen.»",
        "Connect ChatGPT" to
            "ربط ChatGPT",
        "Set up on the website" to
            "الإعداد من الموقع",
        "Add it on chatgpt.com in a browser, not in the ChatGPT app. It may work on a free account. OpenAI's own pages list paid plans, so some accounts may not have it, or may only read." to
            "أضفه من chatgpt.com في المتصفح لا من تطبيق ChatGPT. قد يعمل على حساب مجاني. صفحات OpenAI تذكر الخطط المدفوعة، فقد لا يتوفر لبعض الحسابات أو يقتصر على القراءة.",
        "If you do not see \"Add custom MCP server\" in the next steps, turn on Developer mode: Settings, Security and sign-in." to
            "إن لم تر «Add custom MCP server» في الخطوات التالية ففعّل وضع المطوّر: Settings ثم Security and sign-in.",
        "Tap Open ChatGPT. Your address is copied and Plugins opens." to
            "اضغط «فتح ChatGPT». يُنسخ العنوان وتفتح صفحة Plugins.",
        "Tap \"+\", then \"Add custom MCP server\". Give it the name Phone Use and paste the address ending in /mcp as the Server URL." to
            "اضغط «+» ثم «Add custom MCP server». سمّه Phone Use والصق العنوان المنتهي بـ /mcp في خانة Server URL.",
        "Authentication: choose OAuth, not \"No authentication\". Leave client ID and secret empty; if asked how to register, choose Dynamic Client Registration (DCR). Accept the risk notice, then \"Create as a plugin\"." to
            "Authentication: اختر OAuth لا «No authentication». اترك client ID و secret فارغين؛ وإن سُئلت عن طريقة التسجيل فاختر Dynamic Client Registration (DCR). وافق على تنبيه المخاطر ثم «Create as a plugin».",
        "Type your connection password on the Phone Use page and tap Allow." to
            "اكتب كلمة مرور الاتصال في صفحة Phone Use واضغط Allow.",
        "Install the plugin, then use it in a chat. ChatGPT asks you to confirm actions; you can remember the answer for that chat." to
            "ثبّت الإضافة ثم استخدمها في محادثة. يطلب ChatGPT تأكيد الإجراءات، ويمكنك حفظ الإجابة لتلك المحادثة.",
        "When the connector stops working" to
            "عندما يتوقف الموصّل عن العمل",
        "New connector or same one?" to
            "موصّل جديد أم نفسه؟",
        "You need a new connector when:" to
            "تحتاج إلى موصّل جديد عندما:",
        "You keep the same connector when:" to
            "تحتفظ بالموصّل نفسه عندما:",
        "Allow, Ask or Never" to
            "سماح أو اسأل أو أبدًا",
        "You stay in charge" to
            "القرار لك دائمًا",
        "Before sending, paying, deleting, installing and the like, a card appears. No answer in 15 seconds means no." to
            "قبل الإرسال أو الدفع أو الحذف أو التثبيت وما شابه تظهر بطاقة. عدم الرد خلال 15 ثانية يعني الرفض.",
        "Allow once: only this time. Always allow: do not ask again for that kind of action. Deny: stop this one. Never allow: refuse that kind of action from now on." to
            "«السماح مرة»: هذه المرة فقط. «السماح دائمًا»: لا تسأل مجددًا عن هذا النوع. «رفض»: أوقف هذا الإجراء. «عدم السماح أبدًا»: ارفض هذا النوع من الآن.",
        "Change your mind in Settings, Approvals: pick Allow, Ask or Never next to any item." to
            "غيّر رأيك من الإعدادات ثم «الموافقات»: اختر سماح أو اسأل أو أبدًا بجوار أي عنصر.",
        "The check reads button labels, so it can miss some, and commands in Linux are not asked about. Watch important tasks." to
            "الفحص يقرأ أسماء الأزرار فقد يفوته بعضها، ولا يُسأل عن أوامر Linux. راقب المهام المهمة.",
        "Files, apps and Linux" to
            "الملفات والتطبيقات وLinux",
        "Full control, only if you want it" to
            "التحكم الكامل، إن أردت فقط",
        "In Settings, AI and screen, switch on Full control." to
            "من الإعدادات ثم «الذكاء الاصطناعي والشاشة» فعّل «التحكم الكامل».",
        "In Settings, Permissions, allow All files." to
            "من الإعدادات ثم «الأذونات» اسمح بـ«كل الملفات».",
        "Ask things like \"Sort my Download folder by file type\" or \"Find the biggest files on my phone\"." to
            "اطلب مثلًا «رتّب مجلد التنزيلات حسب نوع الملف» أو «ابحث عن أكبر الملفات في هاتفي».",
        "The AI also has its own Alpine Linux that sees your files at /sdcard: \"Use Linux to zip my DCIM folder\"." to
            "للذكاء الاصطناعي أيضًا نظام Alpine Linux خاص يرى ملفاتك في /sdcard: «استخدم Linux لضغط مجلد DCIM».",
        "Keep a backup of anything you cannot lose." to
            "احتفظ بنسخة احتياطية من أي شيء لا يمكنك فقده.",
        "Notifications, sound and brightness" to
            "الإشعارات والصوت والسطوع",
        "Extra permissions" to
            "أذونات إضافية",
        "In Settings, Permissions, allow Notification access so the AI can read and answer notifications." to
            "من الإعدادات ثم «الأذونات» اسمح بالوصول إلى الإشعارات ليقرأها الذكاء الاصطناعي ويرد عليها.",
        "Allow Change brightness if you want the AI to set it. Volume needs nothing." to
            "اسمح بتغيير السطوع إن أردت أن يضبطه الذكاء الاصطناعي. الصوت لا يحتاج إلى إذن.",
        "Ask: \"Read my new notifications and tell me what matters.\" One-time codes are hidden." to
            "اطلب: «اقرأ إشعاراتي الجديدة وأخبرني بالمهم». رموز المرة الواحدة مخفية.",
        "Locked phone" to
            "الهاتف المقفل",
        "Unlock yourself, then it continues" to
            "افتح القفل بنفسك ثم يتابع",
        "If the AI needs the screen while the phone is locked, you get an \"Unlock your phone\" notification." to
            "إذا احتاج الذكاء الاصطناعي إلى الشاشة والهاتف مقفل، يصلك إشعار «افتح قفل هاتفك».",
        "Unlock as usual. Phone Use never sees or types your PIN. Then the held action runs." to
            "افتح القفل كالمعتاد. لا يرى Phone Use رمزك ولا يكتبه. ثم يُنفَّذ الإجراء المعلّق.",
        "Try it in Settings, Lock recovery." to
            "جرّبها من الإعدادات ثم «استعادة بعد القفل».",
        "When something fails" to
            "عندما يتعطل شيء",
        "Quick fixes" to
            "حلول سريعة"
    )

    private fun part5() = mapOf(
        "Connector stopped working: after a new session the address changes. Delete the old connector and add the new one." to
            "توقف الموصّل: يتغير العنوان مع كل جلسة جديدة. احذف الموصّل القديم وأضف الجديد.",
        "\"Screen control is off\": Android switched Accessibility off. Turn it on again." to
            "«التحكم في الشاشة متوقف»: أوقف Android خدمة إمكانية الوصول. فعّلها مجددًا.",
        "Session stops by itself: set Phone Use to unrestricted battery use." to
            "الجلسة تتوقف وحدها: اضبط Phone Use على استخدام البطارية بلا قيود.",
        "To see what happened, open Activity and Diagnostics." to
            "لمعرفة ما حدث افتح «النشاط» ثم «التشخيص».",
        "Updates: Settings, Updates. Releases are on github.com/CarlosPeterDev/phone-use." to
            "التحديثات: الإعدادات ثم «التحديثات». الإصدارات على github.com/CarlosPeterDev/phone-use.",
        "Step %d" to
            "الخطوة %d",
        "Pictures are from an Android 14 test device. Your phone may look a little different." to
            "الصور من جهاز اختبار يعمل بـ Android 14. قد يبدو هاتفك مختلفًا قليلًا.",
        "All guides" to
            "كل الأدلة",
        "This release has no description." to
            "هذا الإصدار بلا وصف.",
        "Phone Use %s is available" to
            "Phone Use %s متاح الآن",
        "Released %s" to
            "صدر في %s",
        "See everything that's new" to
            "عرض كل الجديد",
        "Download update" to
            "تنزيل التحديث",
        "Later" to
            "لاحقًا",
        "Installed: %s" to
            "المثبّت: %s",
        "Check automatically" to
            "التحقق تلقائيًا",
        "When you open the app, and twice a day, from the official GitHub releases." to
            "عند فتح التطبيق ومرتين يوميًا، من إصدارات GitHub الرسمية.",
        "Ready to install" to
            "جاهز للتثبيت",
        "Downloaded and verified. Android will ask you to confirm. It stays here until you install or delete it." to
            "تم التنزيل والتحقق. سيطلب Android تأكيدك. يبقى هنا حتى تثبته أو تحذفه.",
        "Install update" to
            "تثبيت التحديث",
        "Delete download" to
            "حذف التنزيل",
        "Downloading" to
            "جارٍ التنزيل",
        "Waiting for a network" to
            "في انتظار الشبكة",
        "Download failed: %s" to
            "فشل التنزيل: %s",
        "You have the newest release." to
            "لديك أحدث إصدار.",
        "Also new in %s" to
            "جديد أيضًا في %s",
        "Check again" to
            "التحقق مجددًا",
        "Checking…" to
            "جارٍ التحقق…",
        "AI screen" to
            "شاشة الذكاء الاصطناعي",
        "Fold window" to
            "طي النافذة",
        "Close window" to
            "إغلاق النافذة",
        "Bigger" to
            "تكبير",
        "Smaller" to
            "تصغير",
        "The phone was not locked within 3 minutes." to
            "لم يُقفل الهاتف خلال 3 دقائق.",
        "Lock detected. Test task held." to
            "تم رصد القفل. مهمة الاختبار معلّقة.",
        "Lock detected, but no unlock within 3 minutes." to
            "تم رصد القفل، لكن لم يُفتح خلال 3 دقائق.",
        "Cancelled." to
            "أُلغي.",
        "Unlocked, but the test task was not handed back." to
            "تم فتح القفل، لكن مهمة الاختبار لم تُستعَد.",
        "Phone Use never unlocks: you unlock with your PIN, pattern, password or fingerprint on Android's screen." to
            "لا يفتح Phone Use القفل أبدًا: أنت تفتحه برمزك أو نقشك أو كلمة مرورك أو بصمتك على شاشة Android.",
        "A held task is kept for 10 minutes and dropped if you cancel it, pause or stop the session." to
            "تُحفظ المهمة المعلّقة 10 دقائق وتُلغى إذا ألغيتها أو أوقفت الجلسة مؤقتًا أو نهائيًا.",
        "The AI app must call wait_for_unlock to resume; the phone cannot push a message into your chat." to
            "على تطبيق الذكاء الاصطناعي استدعاء wait_for_unlock للاستئناف؛ لا يستطيع الهاتف إرسال رسالة إلى محادثتك.",
        "The AI wants to:" to
            "يريد الذكاء الاصطناعي أن:",
        "Allow once" to
            "السماح مرة",
        "Always allow" to
            "السماح دائمًا",
        "Deny" to
            "رفض",
        "Never allow" to
            "عدم السماح أبدًا",
        "Always and Never cover: %s. You can change it in Settings." to
            "«دائمًا» و«أبدًا» تشملان: %s. يمكنك تغيير ذلك من الإعدادات.",
        "on" to
            "مفعّل",
        "off" to
            "متوقف",
        "unknown" to
            "غير معروف"
    )

    private fun part6() = mapOf(
        "It gives the AI a second, virtual screen. Do the steps in order; each one shows when it is done." to
            "تمنح الذكاء الاصطناعي شاشة ثانية افتراضية. نفّذ الخطوات بالترتيب، وكل خطوة تُظهر عند اكتمالها.",
        "Step by step, with pictures" to
            "خطوة بخطوة، بالصور",
        "1. Developer options" to
            "1. خيارات المطوّر",
        "Done" to
            "تم",
        "Open About phone and tap \"Build number\" seven times. On Samsung it is under Software information." to
            "افتح «حول الهاتف» واضغط «رقم الإصدار» سبع مرات. في سامسونج تجده تحت «معلومات البرنامج».",
        "Open About phone" to
            "فتح «حول الهاتف»",
        "2. Wireless debugging" to
            "2. تصحيح الأخطاء اللاسلكي",
        "Connect to Wi-Fi, then in Developer options switch on \"Wireless debugging\" and allow it for this network." to
            "اتصل بشبكة Wi-Fi، ثم فعّل «تصحيح الأخطاء اللاسلكي» من خيارات المطوّر واسمح به لهذه الشبكة.",
        "3. Pair with a code" to
            "3. الإقران برمز",
        "Tap Start pairing. Then in Wireless debugging tap \"Pair device with pairing code\" (the address on the main page is not enough) and type the 6 digits into Phone Use's notification." to
            "اضغط «بدء الإقران». ثم في تصحيح الأخطاء اللاسلكي اضغط «إقران الجهاز باستخدام رمز» (العنوان الظاهر في الصفحة الرئيسية لا يكفي) واكتب الأرقام الستة في إشعار Phone Use.",
        "4. Check" to
            "4. التحقق",
        "This phone's address: %s. You never need to type it or the port." to
            "عنوان هذا الهاتف: %s. لن تحتاج أبدًا إلى كتابته أو كتابة المنفذ.",
        "no network" to
            "لا توجد شبكة",
        "After a restart or a Wi-Fi change Android switches Wireless debugging off. Switch it on again; pairing is kept." to
            "بعد إعادة التشغيل أو تغيير شبكة Wi-Fi يوقف أندرويد تصحيح الأخطاء اللاسلكي. فعّله من جديد، فالإقران محفوظ.",
        "What to allow" to
            "ما يجب السماح به",
        "Only screen control is required. Allow the recommended ones now or later from Home." to
            "التحكم في الشاشة وحده مطلوب. اسمح بالموصى بها الآن أو لاحقًا من الرئيسية.",
        "Recommended permissions (%d left)" to
            "الأذونات الموصى بها (بقي %d)",
        "The recommended ones are allowed" to
            "الأذونات الموصى بها مسموحة",
        "ChatGPT through Composio" to
            "ChatGPT عبر Composio",
        "If your address changes often" to
            "إذا كان عنوانك يتغير كثيرًا",
        "Required" to
            "مطلوب",
        "Recommended" to
            "موصى به",
        "Only if you want it" to
            "اختياري حسب رغبتك",
        "Android calls it Accessibility. Without it the AI cannot read the screen, tap, type or open apps. Passwords are never read." to
            "يسميه أندرويد «إمكانية الوصول». بدونه لا يستطيع الذكاء الاصطناعي قراءة الشاشة أو الضغط أو الكتابة أو فتح التطبيقات. كلمات المرور لا تُقرأ أبدًا.",
        "So you know when the AI has finished, when it needs you to unlock, and that a session is running." to
            "لتعرف متى ينتهي الذكاء الاصطناعي، ومتى يحتاج إلى فتح القفل، وأن هناك جلسة تعمل.",
        "Stops Android from closing the session while the screen is off. It uses more battery." to
            "يمنع أندرويد من إغلاق الجلسة والشاشة مطفأة. يستهلك بطارية أكثر.",
        "So the AI can find, sort and edit your files, and Linux can see them. Also needs Full control." to
            "ليتمكن الذكاء الاصطناعي من إيجاد ملفاتك وترتيبها وتعديلها، وليراها Linux. يحتاج أيضًا إلى «التحكم الكامل».",
        "So the AI can read and answer your notifications. One-time codes are hidden." to
            "ليتمكن الذكاء الاصطناعي من قراءة إشعاراتك والرد عليها. رموز التحقق مخفية.",
        "So the AI can open Android's installer for an app file. You still confirm." to
            "ليتمكن الذكاء الاصطناعي من فتح مثبّت أندرويد لملف تطبيق. التأكيد يبقى بيدك.",
        "So the AI can set the screen brightness. Android calls it \"Modify system settings\"." to
            "ليتمكن الذكاء الاصطناعي من ضبط سطوع الشاشة. يسميه أندرويد «تعديل إعدادات النظام».",
        "Change the address without touching ChatGPT" to
            "غيّر العنوان دون لمس ChatGPT",
        "ChatGPT keeps a deleted custom server's name, so a new address is awkward there. With Composio in between, ChatGPT is connected once and only Composio changes. This route is new: we have not tested it with Phone Use." to
            "يحتفظ ChatGPT باسم الخادم المخصص المحذوف، فيصعب استخدام عنوان جديد. مع وجود Composio بينهما تربط ChatGPT مرة واحدة ولا يتغير إلا Composio. هذه الطريقة جديدة ولم نختبرها مع Phone Use.",
        "Composio is another company's service. While linked, it sees what passes between ChatGPT and your phone, including screen contents. Use it only if you accept that." to
            "Composio خدمة من شركة أخرى. أثناء الربط ترى ما يمر بين ChatGPT وهاتفك، بما فيه محتوى الشاشة. لا تستخدمها إلا إذا كنت تقبل ذلك.",
        "In ChatGPT on the web add a custom MCP server with the address https://connect.composio.dev/mcp, choose OAuth and sign in to Composio. You do this once." to
            "في ChatGPT على الويب أضف خادم MCP مخصصًا بالعنوان https://connect.composio.dev/mcp واختر OAuth وسجّل الدخول إلى Composio. تفعل ذلك مرة واحدة.",
        "Start a session in Phone Use and copy your address." to
            "ابدأ جلسة في Phone Use وانسخ عنوانك.",
        "On composio.dev open your dashboard, go to Apps, choose \"Add Custom MCP\", paste the address ending in /mcp, then type your Phone Use password when asked." to
            "في composio.dev افتح لوحة التحكم، ثم Apps، واختر «Add Custom MCP»، والصق العنوان المنتهي بـ /mcp، ثم اكتب كلمة مرور Phone Use عند طلبها.",
        "When your address changes, remove the old server in Composio and add the new one. ChatGPT stays as it is." to
            "عند تغيّر عنوانك احذف الخادم القديم من Composio وأضف الجديد. يبقى ChatGPT كما هو.",
        "Ask ChatGPT what is on your screen. Pictures from screenshots may not arrive through Composio; if so, ask it to read the screen instead." to
            "اسأل ChatGPT عما على شاشتك. قد لا تصل صور لقطات الشاشة عبر Composio؛ عندها اطلب منه قراءة الشاشة.",
        "A second screen for the AI" to
            "شاشة ثانية للذكاء الاصطناعي",
        "Open About phone and tap \"Build number\" seven times, until Android says you are a developer. On Samsung it is under Software information; other phones may name it a little differently." to
            "افتح «حول الهاتف» واضغط «رقم الإصدار» سبع مرات حتى يخبرك أندرويد أنك أصبحت مطوّرًا. في سامسونج تجده تحت «معلومات البرنامج»، وقد تختلف التسمية قليلًا في هواتف أخرى.",
        "Connect to Wi-Fi. Open Developer options (often under System), switch on \"Wireless debugging\" and allow it for this network." to
            "اتصل بشبكة Wi-Fi. افتح خيارات المطوّر (غالبًا تحت «النظام»)، وفعّل «تصحيح الأخطاء اللاسلكي» واسمح به لهذه الشبكة.",
        "In Phone Use tap Start pairing." to
            "في Phone Use اضغط «بدء الإقران».",
        "In Wireless debugging tap \"Pair device with pairing code\". The \"IP address & port\" line on the main page is not for pairing." to
            "في تصحيح الأخطاء اللاسلكي اضغط «إقران الجهاز باستخدام رمز». سطر «عنوان IP والمنفذ» في الصفحة الرئيسية ليس للإقران.",
        "Leave that box open, pull down the notifications, tap Enter code on Phone Use and type the six digits. You do not type any address or port." to
            "اترك المربع مفتوحًا، واسحب الإشعارات، واضغط «إدخال الرمز» في إشعار Phone Use واكتب الأرقام الستة. لا تكتب أي عنوان أو منفذ.",
        "Back in Phone Use tap Test connection, then switch on Let the AI use it." to
            "ارجع إلى Phone Use واضغط «اختبار الاتصال»، ثم فعّل السماح للذكاء الاصطناعي باستخدامه.",
        "After a restart or a Wi-Fi change (on some phones after a while) Android switches Wireless debugging off. Switch it on again when you want the virtual screen. You do not pair again." to
            "بعد إعادة التشغيل أو تغيير شبكة Wi-Fi (وفي بعض الهواتف بعد مدة) يوقف أندرويد تصحيح الأخطاء اللاسلكي. فعّله عندما تريد الشاشة الافتراضية. لا تحتاج إلى الإقران من جديد.",
        "Copy Composio address" to
            "نسخ عنوان Composio",
        "Open Composio" to
            "فتح Composio",
        "Gives the AI a second, virtual screen, so you keep using your phone while it works. Android switches it off after a restart or a Wi-Fi change (on some phones after a while). Switch it on again when you want it; pairing is kept." to
            "تمنح الذكاء الاصطناعي شاشة ثانية افتراضية، فتواصل استخدام هاتفك أثناء عمله. يوقفها أندرويد بعد إعادة التشغيل أو تغيير شبكة Wi-Fi (وفي بعض الهواتف بعد مدة). فعّل التصحيح اللاسلكي عند الحاجة، فالإقران محفوظ."
    )

    private fun part7() = mapOf(
        "Hidden. The AI keeps working. Bring it back from the notification." to
            "أُخفيت. يواصل الذكاء الاصطناعي عمله. أعدها من الإشعار.",
        "Hide window" to
            "إخفاء النافذة",
        "Next app" to
            "التطبيق التالي",
        "Show AI screen" to
            "إظهار شاشة الذكاء الاصطناعي"
    )

    private fun part8() = mapOf(
        "What's New" to
            "ما الجديد",
        "Fixed" to
            "الإصلاحات",
        "Release notes are unavailable for this version." to
            "ملاحظات هذا الإصدار غير متاحة.",
        "Nothing listed for this version." to
            "لا شيء مذكور لهذا الإصدار.",
        "Update installed: you are on %s." to
            "تم تثبيت التحديث: أنت على الإصدار %s.",
        "Version %s is downloaded and verified. It stays here until you install or delete it." to
            "تم تنزيل الإصدار %s والتحقق منه. يبقى هنا حتى تثبته أو تحذفه.",
        "Android first needs your permission to install apps from Phone Use. The button below opens that page." to
            "يحتاج Android أولاً إلى إذنك لتثبيت التطبيقات من Phone Use. الزر أدناه يفتح تلك الصفحة.",
        "Not installed yet. If you cancelled Android's installer, you can install it any time." to
            "لم يُثبت بعد. إذا ألغيت مُثبّت Android يمكنك التثبيت في أي وقت.",
        "Paused: waiting for a network. It carries on where it stopped." to
            "متوقف مؤقتاً: في انتظار الشبكة. يُستأنف من حيث توقف.",
        "Verification failed: %s" to
            "فشل التحقق: %s",
        "Open the release page on GitHub" to
            "فتح صفحة الإصدار على GitHub",
        "Free shell commands" to
            "أوامر الصدفة الحرة",
        "The AI writes its own ADB commands. You are asked before they run." to
            "يكتب الذكاء الاصطناعي أوامر ADB بنفسه، وتُسأل قبل تنفيذها.",
        "A virtual display, and fixed file and app queries (those also need Full control). Reading other apps' folders asks you first." to
            "شاشة افتراضية واستعلامات ثابتة عن الملفات والتطبيقات (تحتاج أيضاً إلى التحكم الكامل). قراءة مجلدات التطبيقات الأخرى تستأذنك أولاً.",
        "A shell can do almost anything you can do with a computer connected to this phone, including things your other rules stop. Read each command before you allow it, and think twice about Always allow." to
            "تستطيع الصدفة فعل ما يمكنك فعله تقريباً من حاسوب متصل بالهاتف، ومنه أشياء تمنعها قواعدك الأخرى. اقرأ كل أمر قبل السماح به، وفكّر جيداً قبل السماح دائماً.",
        "Shell commands" to
            "أوامر الصدفة",
        "Stop command" to
            "إيقاف الأمر",
        "Copy diagnostic report" to
            "نسخ تقرير التشخيص",
        "queued" to
            "في الانتظار",
        "running" to
            "قيد التنفيذ",
        "succeeded" to
            "نجح",
        "failed" to
            "فشل",
        "cancelled" to
            "أُلغي",
        "timed out" to
            "انتهت المهلة"
    )

    private fun part9() = mapOf(
        "Phone status" to
            "حالة الهاتف",
        "What works now, and folders you picked" to
            "ما يعمل الآن، والمجلدات التي اخترتها",
        "Connection" to
            "الاتصال",
        "The session is stopped." to
            "الجلسة متوقفة.",
        "The session is paused." to
            "الجلسة متوقفة مؤقتًا.",
        "The session is running." to
            "الجلسة تعمل.",
        "The public address answers." to
            "العنوان العام يستجيب.",
        "No public address is answering now." to
            "لا يوجد عنوان عام يستجيب الآن.",
        "Shell commands: %d running or waiting, %d interrupted" to
            "أوامر الصدفة: %d تعمل أو تنتظر، %d انقطعت",
        "Tasks, commands and diagnostics" to
            "المهام والأوامر والتشخيص",
        "What the AI can use" to
            "ما يمكن للذكاء الاصطناعي استخدامه",
        "Switched off" to
            "متوقف",
        "Needs Android 11" to
            "يحتاج إلى أندرويد 11",
        "Wireless debugging is off" to
            "تصحيح الأخطاء اللاسلكي متوقف",
        "All files access" to
            "الوصول إلى كل الملفات",
        "Folders you picked" to
            "المجلدات التي اخترتها",
        "With Full control on, the AI can read and change files in these folders. It asks before replacing or deleting, unless you allowed that." to
            "عند تشغيل التحكم الكامل يمكن للذكاء الاصطناعي قراءة الملفات في هذه المجلدات وتغييرها. ويسألك قبل الاستبدال أو الحذف ما لم تسمح بذلك.",
        "Remove this folder" to
            "إزالة هذا المجلد",
        "Android did not let Phone Use keep access to that folder." to
            "لم يسمح أندرويد لـ Phone Use بالاحتفاظ بالوصول إلى هذا المجلد.",
        "Add a folder" to
            "إضافة مجلد",
        "interrupted" to
            "انقطع",
    )

    val words: Map<String, String> by lazy { part0() + part1() + part2() + part3() + part4() + part5() + part6() + part7() + part8() + part9() }
}
