package com.dynamicai.launcher.llm

/** Правила автокаталогу моделей: що з Hugging Face підходить телефону. Без Android-залежностей, щоб перевіряти окремо. */
object CatalogRules {
    data class RepoFile(val name: String, val size: Long)

    const val MAX_BYTES = 5_600_000_000L
    private const val MIN_BYTES = 200_000_000L

    // Не розмовні моделі, вузькі донавчання й базові версії без режиму діалогу
    private val NOT_CHAT = Regex(
        "embed|rerank|guard|classif|asr|tts|ocr|whisper|audio|voxtral|speech|transcri|translat|-mt\\d|encoder|diffusion|denois|detect|reward|" +
            "-base|_base|math|coder|-jp|medgemma|biomed|retriev|extract|draft|dflash|eagle|mtp|video|t2v|i2v|ti2v|image|music|safety|saferl|prover|" +
            "-vl|vl-|vision|omni|fastvlm|internvl|smolvlm|minicpm-v|reader-lm|websailor|distilled|abliterat|uncensored|heretic|secops|gui|web-|" +
            "weight-space|nemotron-labs|decision|system-?one|(^|[-_])d\\d+[-_]|chart|-rag|pocket|sft|-exp|tensor|npu|kev-", RegexOption.IGNORE_CASE
    )
    private val ACTIVE = Regex("A\\d+(?:\\.\\d+)?B", RegexOption.IGNORE_CASE)
    private val PARAMS = Regex("(?<![\\d.A-Za-z])E?(\\d+(?:[._]\\d+)?)\\s?B(?![a-z])", RegexOption.IGNORE_CASE)

    /** Мільярди параметрів за назвою: «Qwen3.5-4B» → 4.0. */
    fun billions(repo: String): Double? = PARAMS.find(repo.substringAfter('/'))?.groupValues?.get(1)?.replace('_', '.')?.toDoubleOrNull()

    fun fitsPhone(repo: String): Boolean {
        val n = repo.substringAfter('/')
        if (NOT_CHAT.containsMatchIn(n) || ACTIVE.containsMatchIn(n)) return false
        val b = billions(repo) ?: return false
        return b in 0.5..5.0
    }

    /** Позначки автора на Hugging Face: моделі, що не ведуть розмову (вибір із варіантів, вектори, мовлення…). */
    private val NOT_CHAT_TAGS = setOf("decision-model", "system-one", "classification", "text-classification", "sentence-transformers", "sentence-similarity",
        "feature-extraction", "text-ranking", "text-embeddings-inference", "automatic-speech-recognition", "text-to-speech", "translation")
    private val CHAT_TASKS = setOf("text-generation", "image-text-to-text", "any-to-any")
    fun chatByTags(task: String, tags: List<String>): Boolean = (task.isEmpty() || task in CHAT_TASKS) && tags.none { it.lowercase() in NOT_CHAT_TAGS }

    private fun sizeOk(f: RepoFile) = f.size in MIN_BYTES..MAX_BYTES

    /** Найкращі .litertlm: по одному INT4 і INT8, без збірок для Mac, вебу й NPU інших чипів. */
    fun pickLitert(files: List<RepoFile>): List<RepoFile> {
        val bad = Regex("mac|composite|long_?prompt|longtext|f16|fp16|1loop|web|npu|qualcomm|sm\\d{4}|qcs|tensor|mediatek|mt\\d{4}|intel|desktop|google", RegexOption.IGNORE_CASE)
        val ok = files.filter { it.name.endsWith(".litertlm") && '/' !in it.name && sizeOk(it) && !bad.containsMatchIn(it.name) }
        fun best(l: List<RepoFile>) = l.minWithOrNull(compareBy({ "gpu" in it.name.lowercase() }, { !it.name.contains("4096") }, { it.name.length }))
        val int4 = best(ok.filter { Regex("int4|int2|q4|w4", RegexOption.IGNORE_CASE).containsMatchIn(it.name) })
        val int8 = best(ok.filter { it != int4 && Regex("int8|q8|w8", RegexOption.IGNORE_CASE).containsMatchIn(it.name) })
        return listOfNotNull(int4, int8).ifEmpty { listOfNotNull(best(ok)) }
    }

    /** GGUF: швидкий Q4_0 (QAD/QAT, якщо є) і точніший Q4_K_M. */
    fun pickGguf(files: List<RepoFile>): List<RepoFile> {
        val ok = files.filter { it.name.endsWith(".gguf", true) && '/' !in it.name && sizeOk(it) && !Regex("mmproj|mtp|draft|-of-\\d", RegexOption.IGNORE_CASE).containsMatchIn(it.name) }
        val q40 = ok.filter { it.name.endsWith("Q4_0.gguf", true) }.let { l -> l.firstOrNull { Regex("QA[DT]").containsMatchIn(it.name) } ?: l.firstOrNull() }
        return listOfNotNull(q40, ok.firstOrNull { it.name.endsWith("Q4_K_M.gguf", true) })
    }

    /** MNN: уся папка, якщо вона повна; інакше порожньо. */
    fun pickMnn(files: List<RepoFile>): List<RepoFile> {
        val use = files.filter { f -> f.size > 0 && '/' !in f.name && !f.name.startsWith(".") && !f.name.endsWith(".md", true) && !f.name.endsWith(".png", true) }
        val names = use.map { it.name }.toSet()
        val complete = listOf("config.json", "llm_config.json", "llm.mnn", "llm.mnn.weight").all { it in names } && names.any { it.startsWith("tokenizer.") }
        return if (complete && use.sumOf { it.size } in MIN_BYTES..MAX_BYTES) use else emptyList()
    }

    /** Однакова модель від різних авторів → один ключ. */
    fun key(repo: String): String = repo.substringAfter('/').lowercase().replace(Regex("[-_.]?(gguf|mnn|litert(-lm)?|instruct|it)(?=$|[-_])"), "").replace(Regex("[^a-z0-9]"), "")

    private val CONVERTED = Regex("[-_.](gguf|mnn|litert(-lm)?|bf16|fp16|f16|fp8|qa[dt]|unquantized|q\\d\\w*|w\\d\\w*|int\\d|mixed|mobile|blockwise|instruct|it)(?=$|[-_.])", RegexOption.IGNORE_CASE)
    private fun family(repo: String): String { var n = repo.substringAfter('/'); while (true) { val m = n.replace(CONVERTED, ""); if (m == n) break; n = m }; return n.lowercase().replace(Regex("[^a-z0-9]"), "") }

    /** Та сама модель в іншому форматі («X-GGUF» ← «nvidia/X-BF16»), а не її предок, з якого її донавчили. */
    fun sameModel(a: String, b: String): Boolean { val x = family(a); val y = family(b); return x.isNotEmpty() && y.isNotEmpty() && (x.endsWith(y) || y.endsWith(x)) }

    /** Назва для людини: «gemma-4-E2B-it-GGUF» → «Gemma 4 E2B». */
    fun title(repo: String): String = repo.substringAfter('/').replace(Regex("[-_](GGUF|MNN|LiteRT(-LM)?)$", RegexOption.IGNORE_CASE), "")
        .split('-', '_', ' ').filter { it.isNotEmpty() && !it.equals("it", true) && !it.equals("instruct", true) }
        .let { w -> if (w.size > 2 && w[0].equals("nvidia", true)) w.drop(1) else w }
        .joinToString(" ") { w -> if (Regex("[\\d.]+b").matches(w)) w.uppercase() else if (w.length > 2 && w[0].isLowerCase() && w.all { it.isLowerCase() || it.isDigit() || it == '.' }) w.replaceFirstChar(Char::uppercase) else w }

    private val QUANT_IN_NAME = Regex("\\s+(QA[DT][ -])?(Q4_K_M|Q4_0|Q8_0|INT[248])(\\s+QA[DT])?(?=\\s|$)", RegexOption.IGNORE_CASE)
    /** Назва без квантування: воно показується окремо, дрібнішим. */
    fun withoutQuant(name: String): String = name.replace(QUANT_IN_NAME, "").trim()

    fun quant(file: String): String = Regex("QA[DT]-Q4_0|Q4_K_M|Q4_0|mixed_int4|int4|int2|int8", RegexOption.IGNORE_CASE).find(file)?.value.orEmpty().uppercase().replace("MIXED_", "").replace("-", " ")

    /** "0.21.0" >= "0.20.1" */
    fun versionAtLeast(have: String, need: String): Boolean {
        val a = have.split('.').map { it.toIntOrNull() ?: 0 }; val b = need.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) { val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }; if (d != 0) return d > 0 }
        return true
    }

    fun minRuntime(card: String): String = Regex("min_runtime_version:\\s*\"?([\\d.]+)").find(card)?.groupValues?.get(1).orEmpty()

    /** Українська: true — заявлена, false — мови перелічено без неї, null — невідомо. */
    fun ukrainian(languages: List<String>, card: String): Boolean? = when {
        languages.any { it.equals("uk", true) || it.equals("ukr", true) } || Regex("\\bUkrainian\\b").containsMatchIn(card) -> true
        languages.isNotEmpty() && languages.none { it.equals("multilingual", true) } -> false
        else -> null
    }

    /** Картка моделі → читабельний текст: без розмітки, таблиць, коду й значків. Заголовки починаються з «# ». */
    fun cleanCard(md: String, limit: Int = 5000): String {
        var t = md.replace("\r", "")
        if (t.startsWith("---")) t = t.substring((t.indexOf("\n---", 3).takeIf { it > 0 } ?: -4) + 4)
        t = t.replace(Regex("```.*?(```|$)", RegexOption.DOT_MATCHES_ALL), "\n")
            .replace(Regex("<(style|script|table|details|svg)[^>]*>.*?</\\1>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "\n")
            .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("<a\\s[^>]*>(.*?)</a>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))) { m -> "\u0001" + m.groupValues[1].replace(Regex("<[^>]*>|\\s+"), " ").trim() + "\u0002" }
            .replace(Regex("</(p|div|li|h\\d|tr|br)>|<br\\s*/?>", RegexOption.IGNORE_CASE), "\n").replace(Regex("<[^>\\n]*>"), "").replace(Regex("<[^>]*>"), "")
            .replace(Regex("\\[!\\[[^\\]]*]\\([^)]*\\)]\\([^)]*\\)"), "").replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), "")
            .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "\u0001$1\u0002").replace(Regex("https?://\\S+"), "")
            .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
            .replace(Regex("\\\\([-\\\\`*_{}\\[\\]()#+.!|<>~])"), "$1")
        val out = ArrayList<String>()
        for (raw in t.lines()) {
            var l = raw.trim()
            // Рядок із самих посилань («Try LFM • Docs • Discord») — це меню сторінки, а не опис
            if ('\u0001' in l) {
                if (!l.startsWith("#") && l.replace(Regex("\u0001[^\u0002]*\u0002"), "").none { it.isLetterOrDigit() }) continue
                l = l.replace("\u0001", "").replace("\u0002", "")
            }
            if (l.startsWith("|") || Regex("^[-=*_|:\\s]{3,}$").matches(l) || Regex("^\\[!\\w+]").containsMatchIn(l.removePrefix("> "))) continue
            val head = l.startsWith("#")
            l = l.trimStart('#', '>', ' ').replace(Regex("\\*\\*|__|`|~~"), "").replace(Regex("(?<!\\w)\\*(?=\\S)|(?<=\\S)\\*(?!\\w)"), "").replace(Regex("[\\t ]+"), " ").trim()
            if (!head) l = l.replace(Regex("^[*+-]\\s+"), "• ")
            if (l.length < 2 || l == "•" || (!head && l.none { it.isLetter() })) { if (out.lastOrNull()?.isNotEmpty() == true) out += ""; continue }
            // Заголовок без тексту під ним (була лише таблиця чи код) прибираємо
            if (head && out.lastOrNull { it.isNotEmpty() }?.startsWith("# ") == true) { while (out.lastOrNull()?.isEmpty() == true) out.removeAt(out.lastIndex); out.removeAt(out.lastIndex) }
            out += if (head) "# $l" else l
        }
        while (out.isNotEmpty() && (out.last().isEmpty() || out.last().startsWith("# "))) out.removeAt(out.lastIndex)
        val s = out.joinToString("\n").trim()
        return if (s.length <= limit) s else s.take(limit).let { c -> c.substring(0, c.lastIndexOf('\n').takeIf { it > limit / 2 } ?: limit) } + "\n…"
    }
}
