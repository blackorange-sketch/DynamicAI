package com.dynamicai.launcher.llm

import android.content.Context
import android.util.Log
import com.dynamicai.launcher.Edition
import com.dynamicai.launcher.ocr.MlKitTranslator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

/**
 * Автооновлюваний каталог: раз на добу питає Hugging Face, що нового випустили перевірені автори,
 * лишає те, що підходить телефону (див. [CatalogRules]), і зберігає список на диску.
 */
object ModelCatalog {
    private const val TAG = "ModelCatalog"
    /** Версія LiteRT-LM у збірці (app/build.gradle.kts): новіші файли моделей вона не відкриє. */
    const val LITERT_VERSION = "0.21.0"
    private const val API = "https://huggingface.co/api/models"
    private const val SINCE = "2026-02"
    /** Змінюється разом із правилами відбору: старий збережений список тоді перевіряється наново. */
    private const val RULES = 2
    private const val DAY = 24 * 3600_000L

    private data class Source(val engine: String, val author: String, val limit: Int)
    private val SOURCES = listOf(
        Source("litert", "litert-community", 400), Source("mnn", "taobao-mnn", 100),
        Source("gguf", "LiquidAI", 100), Source("gguf", "ibm-granite", 100), Source("gguf", "unsloth", 200), Source("gguf", "ggml-org", 100)
    )

    data class Status(val checking: Boolean = false, val checkedAt: Long = 0L, val error: String? = null, val fresh: Int = 0)

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _models = MutableStateFlow<List<LlmModel>>(emptyList())
    /** Знайдені моделі, найновіші першими. */
    val models: StateFlow<List<LlmModel>> = _models.asStateFlow()

    /** Репозиторії, які вже перевірено й відкинуто: ім'я → час останньої зміни. */
    private var rejected: Map<String, String> = emptyMap()
    private var seen: Set<String> = emptySet()
    @Volatile private var loaded = false
    private val lock = Mutex()

    private fun file(ctx: Context) = File(ctx.filesDir, "model_catalog.json")

    @Synchronized
    fun load(ctx: Context) {
        if (loaded || Edition.CLOUD_ONLY) return
        loaded = true
        try {
            val o = JSONObject(file(ctx).takeIf { it.exists() }?.readText() ?: return)
            _models.value = o.getJSONArray("models").let { a -> List(a.length()) { read(a.getJSONObject(it)) } }
                .filter { CatalogRules.fitsPhone(it.repo) || ModelRepository.getModelFile(ctx, it).exists() }
            rejected = o.optJSONObject("rejected")?.let { r -> r.keys().asSequence().associateWith { r.getString(it) } } ?: emptyMap()
            seen = o.optJSONArray("seen")?.let { a -> List(a.length()) { a.getString(it) }.toSet() } ?: emptySet()
            _status.value = Status(checkedAt = if (o.optInt("rules") == RULES) o.optLong("checked") else 0L, fresh = countFresh())
        } catch (t: Throwable) { Log.w(TAG, "load: ${t.message}") }
    }

    private fun save(ctx: Context) = try {
        val tmp = File(ctx.filesDir, "model_catalog.tmp")
        tmp.writeText(JSONObject().put("rules", RULES).put("checked", _status.value.checkedAt).put("models", JSONArray(_models.value.map(::write)))
            .put("rejected", JSONObject(rejected)).put("seen", JSONArray(seen)).toString())
        tmp.renameTo(file(ctx))
    } catch (t: Throwable) { Log.w(TAG, "save: ${t.message}"); false }

    fun isFresh(m: LlmModel): Boolean = m.created.isNotEmpty() && m.id !in seen && isRecent(m)
    /** Вийшла за останні півтора місяця. */
    fun isRecent(m: LlmModel): Boolean = try { LocalDate.parse(m.created).isAfter(LocalDate.now().minusDays(45)) } catch (_: Exception) { false }
    private fun countFresh() = _models.value.filter(::isFresh).distinctBy { it.repo }.size

    /** Людина відкрила каталог — позначка «нові» в меню гасне. */
    fun markSeen(ctx: Context) {
        if (_status.value.fresh == 0) return
        seen = _models.value.map { it.id }.toSet()
        _status.value = _status.value.copy(fresh = 0)
        save(ctx)
    }

    suspend fun refreshIfOld(ctx: Context) { load(ctx); if (System.currentTimeMillis() - _status.value.checkedAt > DAY) refresh(ctx) }

    suspend fun refresh(ctx: Context) {
        if (Edition.CLOUD_ONLY || !lock.tryLock()) return
        try {
            load(ctx)
            _status.value = _status.value.copy(checking = true, error = null)
            withContext(Dispatchers.IO) { doRefresh(ctx) }
        } catch (e: CancellationException) { throw e } catch (t: Throwable) {
            Log.w(TAG, "refresh: ${t.message}")
            _status.value = _status.value.copy(error = if (t is IOException) "Немає зв'язку з Hugging Face" else "Не вдалося оновити список")
        } finally {
            _status.value = _status.value.copy(checking = false)
            lock.unlock()
        }
    }

    private suspend fun doRefresh(ctx: Context) {
        val old = _models.value.groupBy { it.repo }
        val bad = HashMap<String, String>()
        val out = ArrayList<LlmModel>()
        var failed = 0
        for (src in SOURCES) {
            val list = try {
                JSONArray(get("$API?author=${src.author}&sort=createdAt&direction=-1&limit=${src.limit}" + (if (src.engine == "gguf") "&filter=gguf" else "") +
                    "&expand[]=createdAt&expand[]=lastModified&expand[]=downloads&expand[]=pipeline_tag&expand[]=tags"))
            } catch (e: IOException) {
                // Автор недоступний — лишаємо те, що знали
                failed++; Log.w(TAG, "${src.author}: ${e.message}")
                out += _models.value.filter { it.repo.startsWith(src.author + "/") }; continue
            }
            val todo = List(list.length()) { list.getJSONObject(it) }
                .filter { it.optString("createdAt") >= SINCE && CatalogRules.fitsPhone(it.getString("id")) &&
                    CatalogRules.chatByTags(it.optString("pipeline_tag"), it.optJSONArray("tags")?.let { a -> List(a.length()) { i -> a.optString(i) } }.orEmpty()) }
            out += coroutineScope {
                todo.chunked(6).flatMap { part ->
                    part.map { o -> async { inspect(src, o, old[o.getString("id")], bad) } }.awaitAll().flatten()
                }
            }
        }
        if (failed == SOURCES.size) throw IOException("all sources failed")
        // Та сама модель від кількох авторів GGUF — беремо першого в списку джерел
        val unique = out.distinctBy { Triple(it.engine, CatalogRules.key(it.repo), CatalogRules.quant(it.fileName)) }
        // Завантажене не зникає зі списку, навіть якщо автор прибрав сторінку
        val gone = _models.value.filter { m -> unique.none { it.id == m.id } && ModelRepository.getModelFile(ctx, m).exists() }
        rejected = synchronized(bad) { HashMap(bad) }
        _models.value = (unique + gone).sortedWith(compareByDescending<LlmModel> { it.created }.thenBy { it.name })
        _status.value = _status.value.copy(checkedAt = System.currentTimeMillis(), fresh = countFresh())
        save(ctx)
        Log.i(TAG, "catalog: ${_models.value.size} models, fresh=${_status.value.fresh}, failed sources=$failed")
    }

    /** Розміри файлів є лише на сторінці моделі, тож питаємо її один раз — доки автор щось не змінить. */
    private fun inspect(src: Source, o: JSONObject, known: List<LlmModel>?, bad: HashMap<String, String>): List<LlmModel> {
        val repo = o.getString("id"); val modified = o.optString("lastModified")
        val downloads = o.optInt("downloads")
        if (known != null && known.all { it.modified == modified }) return known.map { it.copy(downloads = downloads) }
        if (known == null && rejected[repo] == modified) { synchronized(bad) { bad[repo] = modified }; return emptyList() }
        val files = try {
            val s = JSONObject(get("$API/$repo?blobs=true")).getJSONArray("siblings")
            List(s.length()) { i -> s.getJSONObject(i).let { CatalogRules.RepoFile(it.getString("rfilename"), it.optLong("size")) } }
        } catch (e: IOException) { return known.orEmpty() }
        val created = o.optString("createdAt").take(10)
        val title = CatalogRules.title(repo); val base = "https://huggingface.co/$repo/resolve/main/"
        val name = repo.substringAfter('/')
        val found = when (src.engine) {
            "mnn" -> CatalogRules.pickMnn(files).takeIf { it.isNotEmpty() }?.let { fs ->
                val folder = name.removeSuffix("-MNN").lowercase()
                listOf(LlmModel("mnn-$folder", title, base + "llm.mnn.weight", fs.sumOf { it.size }, folder, engine = "mnn",
                    repoName = repo, created = created, modified = modified, downloads = downloads, files = fs))
            }.orEmpty()
            "gguf" -> CatalogRules.pickGguf(files).map { f ->
                LlmModel("gguf-hf-${f.name.removeSuffix(".gguf").lowercase()}", named(repo, "gguf", f.name), base + f.name, f.size,
                    "${ModelRepository.GGUF_DIR}/${f.name}", listOf("CPU"), "gguf", repo, created, modified, downloads)
            }
            else -> CatalogRules.pickLitert(files).let { fs ->
                val need = if (fs.isEmpty()) "" else try { CatalogRules.minRuntime(get("https://huggingface.co/$repo/raw/main/README.md")) } catch (_: IOException) { "" }
                fs.map { f ->
                    LlmModel("hf-${name.lowercase()}-${f.name.removeSuffix(".litertlm").lowercase()}", named(repo, "litert", f.name), base + f.name, f.size,
                        "litert_models/${name}__${f.name}", if ("gpu" in f.name.lowercase()) listOf("GPU") else listOf("CPU", "GPU"), "litert",
                        repo, created, modified, downloads, needs = need)
                }
            }
        }
        if (found.isEmpty()) synchronized(bad) { bad[repo] = modified }
        return found
    }

    /** Чи відкриє модель наша версія рушія. */
    fun supported(m: LlmModel): Boolean = m.needs.isEmpty() || CatalogRules.versionAtLeast(LITERT_VERSION, m.needs)

    // ── Опис моделі ──

    data class Card(val license: String, val languages: List<String>, val ukrainian: Boolean?, val text: String, val page: String)

    /** Опис беремо в автора самої моделі: на сторінках конвертованих файлів здебільшого лише технічні подробиці. */
    suspend fun card(repo: String): Card = withContext(Dispatchers.IO) {
        val own = JSONObject(get("$API/$repo"))
        fun data(o: JSONObject) = o.optJSONObject("cardData") ?: JSONObject()
        fun strings(o: JSONObject, k: String): List<String> = when (val v = o.opt(k)) {
            is JSONArray -> List(v.length()) { v.optString(it) }; is String -> listOf(v); else -> emptyList()
        }
        var page = repo; var meta = data(own)
        // «GGUF → оригінал»: ідемо вгору, лише доки це та сама модель. Далі йде предок, і його опис розповідав би про іншу модель
        for (step in 0 until 2) {
            val up = strings(meta, "base_model").firstOrNull { '/' in it } ?: break
            if (up.endsWith("-Base", true) || !CatalogRules.sameModel(repo, up)) break
            try { meta = data(JSONObject(get("$API/$up"))); page = up } catch (_: IOException) { break }
        }
        val md = try { get("https://huggingface.co/$page/raw/main/README.md") } catch (e: IOException) {
            if (page == repo) throw e else { page = repo; get("https://huggingface.co/$repo/raw/main/README.md") }
        }
        val langs = strings(meta, "language").ifEmpty { strings(data(own), "language") }
        Card(
            license = (strings(meta, "license_name") + strings(meta, "license") + strings(data(own), "license")).firstOrNull { it.isNotBlank() && it != "other" }.orEmpty(),
            languages = langs, ukrainian = CatalogRules.ukrainian(langs, md), text = CatalogRules.cleanCard(md), page = "https://huggingface.co/$page"
        )
    }

    /** Переклад опису на телефоні (ML Kit). Перший раз завантажує словник ~30 МБ. null — не вдалося. */
    suspend fun toUkrainian(ctx: Context, text: String): String? {
        val tr = MlKitTranslator(ctx.applicationContext)
        try {
            if (!tr.downloadModel("en", "uk")) return null
            return text.lines().map { l ->
                val mark = listOf("# ", "• ").firstOrNull { l.startsWith(it) }.orEmpty(); val body = l.removePrefix(mark)
                if (body.none { it.isLetter() }) l else mark + (tr.translate(body, "en", "uk") ?: return null)
            }.joinToString("\n")
        } finally { tr.close() }
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 12_000; c.readTimeout = 25_000
            c.setRequestProperty("User-Agent", "DynamicAI-Launcher")
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    private fun write(m: LlmModel) = JSONObject().put("id", m.id).put("n", m.name).put("u", m.url).put("s", m.sizeBytes).put("f", m.fileName)
        .put("b", JSONArray(m.supportedBackends)).put("e", m.engine).put("r", m.repo).put("c", m.created).put("m", m.modified).put("d", m.downloads).put("v", m.needs)
        .put("fs", JSONArray(m.files.map { JSONObject().put("n", it.name).put("s", it.size) }))

    private fun named(repo: String, engine: String, file: String) = CatalogRules.title(repo) + if (engine == "mnn") "" else (" " + CatalogRules.quant(file)).trimEnd()

    private fun read(o: JSONObject) = LlmModel(
        o.getString("id"), named(o.getString("r"), o.getString("e"), o.getString("f")), o.getString("u"), o.getLong("s"), o.getString("f"),
        o.getJSONArray("b").let { a -> List(a.length()) { a.getString(it) } }, o.getString("e"), o.getString("r"), o.getString("c"), o.optString("m"),
        o.optInt("d"), o.optString("v"),
        o.optJSONArray("fs")?.let { a -> List(a.length()) { a.getJSONObject(it).let { f -> CatalogRules.RepoFile(f.getString("n"), f.getLong("s")) } } }.orEmpty()
    )
}
