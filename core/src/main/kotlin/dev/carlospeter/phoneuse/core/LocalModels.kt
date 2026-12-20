package dev.carlospeter.phoneuse.core

/** What the phone can do, as measured by the app. */
data class DeviceProfile(val ramMb: Long, val freeStorageMb: Long, val cores: Int, val sdk: Int, val chip: String = "") {
    val tier: String get() = when {
        ramMb >= 14_000 -> "flagship"
        ramMb >= 10_000 -> "high"
        ramMb >= 7_000 -> "upper middle"
        ramMb >= 5_000 -> "middle"
        else -> "entry"
    }
}

/** A model that can be downloaded and run on the phone. Sizes are what the publisher lists; the download checks the real size. */
data class LocalModel(
    val id: String,
    val name: String,
    /** Direct https address of the file. */
    val url: String,
    val file: String,
    val sizeMb: Long,
    val minRamMb: Long,
    val vision: Boolean,
    val tools: Boolean,
    val license: String,
    val note: String,
    /** The page where a licence must be accepted first, when there is one. */
    val gatedPage: String = ""
) {
    companion object {
        fun fromList(m: Map<String, Any?>): LocalModel? {
            val url = m.str("url")
            val file = m.str("file").takeIf { it.isNotBlank() && it.none { c -> c == '/' || c == '\\' } && it.length < 120 } ?: return null
            if (!url.startsWith("https://huggingface.co/") && !url.startsWith("https://github.com/")) return null
            if (Urls.checkBase(url) != null) return null
            return LocalModel(
                m.str("id").take(60), m.str("name").take(80), url, file, m.long("sizeMb"), m.long("minRamMb"),
                m.bool("vision"), m.bool("tools", true), m.str("license").take(40), m.str("note").take(200), m.str("gatedPage").take(200)
            )
        }
    }
}

object LocalModels {
    /** Built in so it works offline; the online list can replace or extend it. */
    val builtIn = listOf(
        LocalModel(
            "gemma-4-e2b", "Gemma 4 E2B (LiteRT-LM)",
            "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm", "gemma-4-E2B-it.litertlm",
            2583, 6_000, vision = true, tools = true, license = "Apache-2.0", note = "Small, sees images, runs on most phones with 6 GB or more."
        ),
        LocalModel(
            "gemma-4-e4b", "Gemma 4 E4B (LiteRT-LM)",
            "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it.litertlm", "gemma-4-E4B-it.litertlm",
            3700, 10_000, vision = true, tools = true, license = "Apache-2.0", note = "Smarter and slower; for phones with 10 GB or more."
        ),
        LocalModel(
            "qwen25-1-5b", "Qwen 2.5 1.5B Instruct (LiteRT-LM)",
            "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
            "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
            1600, 4_000, vision = false, tools = true, license = "Apache-2.0", note = "Small and quick, text only. Good for simple tasks on phones with 4 GB or more."
        ),
        LocalModel(
            "phi4-mini", "Phi-4 mini Instruct (LiteRT-LM)",
            "https://huggingface.co/litert-community/Phi-4-mini-instruct/resolve/main/Phi-4-mini-instruct_multi-prefill-seq_q8_ekv4096.litertlm",
            "Phi-4-mini-instruct_multi-prefill-seq_q8_ekv4096.litertlm",
            3910, 8_000, vision = false, tools = true, license = "MIT", note = "Stronger reasoning, text only, large. For phones with 8 GB or more."
        ),
        LocalModel(
            "gemma3-1b", "Gemma 3 1B Instruct, 4-bit (LiteRT-LM)",
            "https://huggingface.co/litert-community/Gemma3-1B-IT/resolve/main/gemma3-1b-it-int4.litertlm", "gemma3-1b-it-int4.litertlm",
            584, 3_000, vision = false, tools = true, license = "Gemma terms", note = "Very small. Needs a free Hugging Face account to accept Google's licence, which PhoneUse cannot do for you yet.",
            gatedPage = "https://huggingface.co/litert-community/Gemma3-1B-IT"
        ),
        LocalModel(
            "gemma3-270m", "Gemma 3 270M Instruct (LiteRT-LM)",
            "https://huggingface.co/litert-community/gemma-3-270m-it/resolve/main/gemma3-270m-it-q8.litertlm", "gemma3-270m-it-q8.litertlm",
            304, 2_000, vision = false, tools = true, license = "Gemma terms", note = "Tiny and weak; only for trying things out. Licence must be accepted on Hugging Face first.",
            gatedPage = "https://huggingface.co/litert-community/gemma-3-270m-it"
        )
    )

    sealed class Advice(val text: String) {
        class Suggest(val model: LocalModel, text: String) : Advice(text)
        class Online(text: String) : Advice(text)
    }

    /** The best model this phone can run, or honest advice to use an online one instead. Small models are weaker at long tasks. */
    fun recommend(device: DeviceProfile, models: List<LocalModel> = builtIn, needVision: Boolean = true): Advice {
        // Leave room for Android and the app: the model must fit comfortably, not barely.
        val fits = models.filter { it.gatedPage.isBlank() && it.minRamMb <= device.ramMb && it.sizeMb * 12 / 10 <= device.freeStorageMb && (!needVision || it.vision) && it.tools }
        val best = fits.maxByOrNull { it.minRamMb }
        return when {
            best != null -> Advice.Suggest(best, "${best.name} suits this phone (${device.ramMb / 1000} GB memory, ${device.freeStorageMb / 1000} GB free). " +
                "It will be slower and less reliable than an online model on long tasks, but nothing leaves the phone.")
            device.ramMb < 6_000 -> Advice.Online("This phone has ${device.ramMb / 1000} GB of memory, which is too little for a local model that can operate apps. The free online models work better here.")
            else -> Advice.Online("There is not enough free storage for the local model (it needs about ${(models.minOfOrNull { it.sizeMb } ?: 0) * 12 / 10 / 1000} GB). Free some space, or use the online models.")
        }
    }
}
