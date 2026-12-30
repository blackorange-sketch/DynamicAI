package com.dynamicai.launcher.suggestion

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** Розпізнаний фрагмент рядка вводу — для кольорових міток. */
data class EventSpan(val start: Int, val end: Int, val kind: Kind) {
    enum class Kind { DATE, TIME, PERSON }
}

data class ParsedEvent(
    val title: String,
    val start: LocalDateTime,
    val end: LocalDateTime,
    /** Дату вказано, а час ні — подія на весь день. */
    val allDay: Boolean,
    val reminder: Boolean,
    val spans: List<EventSpan>
)

/**
 * Розбирає «обід з Марою в п'ятницю о 13» на назву, дату, час і людину.
 * Без моделі й без Android-залежностей. Межі слів — через lookaround: \b у різних рушіях по-різному бачить кирилицю.
 */
object EventParser {
    private const val L = "(?<![\\p{L}\\d])"
    private const val R = "(?![\\p{L}\\d])"
    private fun rx(p: String) = Regex(L + p + R, RegexOption.IGNORE_CASE)

    private val QUESTION = Regex("^(погод|яка|який|яке|які|коли|скільки|чому|хто|що|як|де|чи|курс|новини|розклад)(?!\\p{L})|^погод", RegexOption.IGNORE_CASE)
    private val REMIND = Regex("^(нагадай|нагадати|нагадування)(\\s+мені)?(\\s+про)?\\s+", RegexOption.IGNORE_CASE)

    private val DAYS = listOf(
        "понеділ(?:ок|ка)" to DayOfWeek.MONDAY, "вівтор(?:ок|ка)" to DayOfWeek.TUESDAY, "серед(?:у|а|и)" to DayOfWeek.WEDNESDAY,
        "четвер(?:га)?" to DayOfWeek.THURSDAY, "п['’ʼ`]?ятниц(?:ю|я|і)" to DayOfWeek.FRIDAY, "субот(?:у|а|и)" to DayOfWeek.SATURDAY,
        "неділ(?:ю|я|і)" to DayOfWeek.SUNDAY
    )
    private val MONTHS = listOf(
        "січня", "лютого", "березня", "квітня", "травня", "червня", "липня", "серпня", "вересня", "жовтня", "листопада", "грудня"
    )

    private val REL_DAY = rx("(?:на\\s+)?(сьогодні|завтра|післязавтра)")
    private val WEEKDAY = DAYS.map { (p, d) -> rx("(?:(?:в|у|на)\\s+)?(наступн(?:ий|у|ої|ого)\\s+)?$p") to d }
    private val DAY_MONTH = rx("(?:на\\s+)?(\\d{1,2})(?:-?го)?\\s+(${MONTHS.joinToString("|")})(?:\\s+(\\d{4}))?")
    private val DOTTED = rx("(?:на\\s+)?(\\d{1,2})\\.(\\d{2})(?:\\.(\\d{4}|\\d{2}))?")
    private val IN_DAYS = rx("через\\s+(?:(\\d{1,3})\\s+)?(день|дні|днів|тиждень|тижні|тижнів)")
    private val IN_TIME = rx("через\\s+(?:(\\d{1,3})\\s+|(пів)\\s*)?(хвилину|хвилини|хвилин|хв|годину|години|годин|год)")

    private const val PART = "(?:\\s*(?:годин[аиіу]|год))?(?:\\s+(ранку|дня|вечора|ночі))?"
    private val RANGE = rx("(?:з|із|від)\\s+(\\d{1,2})(?::(\\d{2}))?\\s+до\\s+(\\d{1,2})(?::(\\d{2}))?$PART")
    private val AT = rx("(?:о|об|на)\\s+(\\d{1,2})(?::(\\d{2}))?$PART")
    private val BARE = rx("(\\d{1,2}):(\\d{2})$PART")
    private val NOON = rx("(опівдні|опівночі)")

    private val PERSON = Regex("$L(?:з|із|зі)\\s+([\\p{L}'’ʼ-]{3,})(?:\\s+(\\p{Lu}[\\p{L}'’ʼ-]+))?", RegexOption.IGNORE_CASE)

    fun parse(input: String, now: LocalDateTime, contacts: List<String> = emptyList()): ParsedEvent? {
        val text = input.trimEnd()
        if (text.length < 5 || QUESTION.containsMatchIn(text.trimStart())) return null
        val remind = REMIND.find(text)
        val spans = ArrayList<EventSpan>()
        fun free(r: IntRange) = spans.none { it.start <= r.last && r.first < it.end }
        fun take(m: MatchResult, k: EventSpan.Kind) { spans += EventSpan(m.range.first, m.range.last + 1, k) }

        var date: LocalDate? = null
        var time: LocalTime? = null
        var endTime: LocalTime? = null
        var exact: LocalDateTime? = null
        val today = now.toLocalDate()

        IN_TIME.find(text)?.let { m ->
            val half = m.groupValues[2].isNotEmpty()
            val n = m.groupValues[1].toLongOrNull() ?: 1L
            val minutes = if (m.groupValues[3].lowercase().startsWith("хв")) n else if (half) 30L else n * 60
            if (minutes in 1..(60L * 24 * 60)) {
                exact = now.plusMinutes(minutes).withSecond(0).withNano(0); take(m, EventSpan.Kind.TIME)
            }
        }
        if (exact == null) {
            REL_DAY.find(text)?.let { m ->
                date = today.plusDays(when (m.groupValues[1].lowercase()) { "сьогодні" -> 0L; "завтра" -> 1L; else -> 2L }); take(m, EventSpan.Kind.DATE)
            }
            if (date == null) DAY_MONTH.find(text)?.let { m ->
                val month = MONTHS.indexOf(m.groupValues[2].lowercase()) + 1
                dateOf(m.groupValues[1].toInt(), month, m.groupValues[3].toIntOrNull(), today)?.let { date = it; take(m, EventSpan.Kind.DATE) }
            }
            if (date == null) DOTTED.find(text)?.let { m ->
                val y = m.groupValues[3].toIntOrNull()?.let { if (it < 100) 2000 + it else it }
                dateOf(m.groupValues[1].toInt(), m.groupValues[2].toInt(), y, today)?.let { date = it; take(m, EventSpan.Kind.DATE) }
            }
            if (date == null) IN_DAYS.find(text)?.let { m ->
                val n = m.groupValues[1].toLongOrNull() ?: 1L
                date = today.plusDays(if (m.groupValues[2].lowercase().startsWith("ти")) n * 7 else n); take(m, EventSpan.Kind.DATE)
            }
            if (date == null) for ((r, d) in WEEKDAY) {
                val m = r.find(text) ?: continue
                val next = today.with(TemporalAdjusters.next(d))   // сьогоднішній день тижня = через тиждень
                // «Наступна п'ятниця» — п'ятниця наступного календарного тижня
                date = if (m.groupValues[1].isNotEmpty()) today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).with(TemporalAdjusters.nextOrSame(d)) else next
                take(m, EventSpan.Kind.DATE); break
            }

            RANGE.findAll(text).firstOrNull { free(it.range) }?.let { m ->
                val part = m.groupValues[5].lowercase()
                val a = timeOf(m.groupValues[1], m.groupValues[2], part); val b = timeOf(m.groupValues[3], m.groupValues[4], part)
                if (a != null && b != null) { time = a; endTime = b; take(m, EventSpan.Kind.TIME) }
            }
            if (time == null) (AT.findAll(text) + BARE.findAll(text)).firstOrNull { m ->
                free(m.range) && timeOf(m.groupValues[1], m.groupValues[2], m.groupValues[3].lowercase()) != null &&
                    // «на 5 людей» — не час: «на N» приймаємо лише з хвилинами, частиною доби або коли вже є дата
                    (!m.value.lowercase().startsWith("на ") || m.groupValues[2].isNotEmpty() || m.groupValues[3].isNotEmpty())
            }?.let { m -> time = timeOf(m.groupValues[1], m.groupValues[2], m.groupValues[3].lowercase()); take(m, EventSpan.Kind.TIME) }
            if (time == null) NOON.find(text)?.let { m ->
                time = if (m.value.lowercase() == "опівдні") LocalTime.NOON else LocalTime.MIDNIGHT; take(m, EventSpan.Kind.TIME)
            }
        }
        if (date == null && time == null && exact == null) return null

        // Назва = рядок без міток дати й часу
        val sb = StringBuilder(text)
        spans.sortedByDescending { it.start }.forEach { sb.replace(it.start, it.end, " ") }
        var title = sb.toString()
        if (remind != null) title = title.replaceFirst(REMIND, "")
        title = title.replace(Regex("\\s+"), " ").trim(' ', ',', '.', '-', ':')
        if (title.length < 2) return null

        PERSON.findAll(text).firstOrNull { m ->
            val g = m.groups[1]!!
            free(g.range) && (g.value.first().isUpperCase() || contacts.any { sameName(it.substringBefore(' '), g.value) })
        }?.let { m ->
            val g = m.groups[1]!!
            val last = m.groups[2]?.takeIf { it.value.first().isUpperCase() && free(it.range) }
            spans += EventSpan(g.range.first, (last ?: g).range.last + 1, EventSpan.Kind.PERSON)
        }

        val allDay = exact == null && time == null
        val start = exact ?: run {
            val t = time ?: LocalTime.of(9, 0)
            var d = (date ?: today).atTime(t)
            if (date == null && !d.isAfter(now)) d = d.plusDays(1)   // «о 9», а вже 14:00 → завтра
            d
        }
        var end = endTime?.let { start.toLocalDate().atTime(it) } ?: start.plusHours(1)
        if (!end.isAfter(start)) end = end.plusDays(1)
        return ParsedEvent(title.replaceFirstChar { it.uppercase() }, start, end, allDay, remind != null, spans.sortedBy { it.start })
    }

    private fun timeOf(h: String, m: String, part: String): LocalTime? {
        var hour = h.toIntOrNull() ?: return null
        val min = m.ifEmpty { "0" }.toIntOrNull() ?: return null
        if (hour > 23 || min > 59) return null
        when (part) {
            "дня", "вечора" -> if (hour in 1..11) hour += 12
            "ранку" -> if (hour == 12) hour = 0
            "ночі" -> if (hour == 12) hour = 0 else if (hour in 9..11) hour += 12
            // «О 3» без уточнення — майже завжди третя дня; з хвилинами (03:00) лишаємо як є
            else -> if (hour in 1..6 && m.isEmpty()) hour += 12
        }
        return LocalTime.of(hour, min)
    }

    private fun dateOf(d: Int, m: Int, y: Int?, today: LocalDate): LocalDate? = try {
        val r = LocalDate.of(y ?: today.year, m, d)
        if (y == null && r.isBefore(today)) r.plusYears(1) else r
    } catch (_: Exception) { null }

    /** «Марою» ~ «Мара»: спільна основа, різні лише відмінкові закінчення. */
    private fun sameName(a: String, b: String): Boolean {
        val x = a.lowercase(); val y = b.lowercase()
        if (x.length < 3 || y.length < 3) return false
        val common = x.commonPrefixWith(y).length
        return common >= 3 && common >= x.length - 1 && y.length - common <= 3
    }
}

/** Ділить надиктований текст на окремі справи: «купити хліб потім подзвонити мамі» → дві. */
object TaskSplitter {
    private val HARD = Regex("[.;!?\\n]+|,|(?<!\\p{L})(?:а\\s+потім|потім|після\\s+цього|а\\s+також|також|а\\s+ще|і\\s+ще|й\\s+ще|ще\\s+треба)(?!\\p{L})", RegexOption.IGNORE_CASE)
    private val INF = Regex("\\p{L}{2,}(?:[аиіїуюя]ти|[йсзг]ти|тися|тись)", RegexOption.IGNORE_CASE)
    // Іменники, схожі на неозначену форму
    private val NOT_VERB = setOf(
        "діти", "квіти", "квити", "щити", "візити", "ліміти", "хати", "плати", "салати", "томати", "дати", "мати", "сорти", "гості",
        "мінути", "маршрути", "мости", "хвости", "листи", "тости", "пости", "тексти", "тести", "пакети", "апарати", "кредити", "напої",
        "кімнати", "лопати", "зарплати", "цитати", "канати", "халати", "гранати", "автомати", "формати", "сертифікати", "білети", "рости", "турист", "гроші"
    )
    private val LINK = setOf("і", "й", "та", "і", "ще")

    fun split(text: String): List<String> = text.split(HARD).flatMap(::byVerbs)
        .map { it.trim(' ', '-', '—', ':') }.filter { it.length > 1 }
        .map { s -> s.replaceFirstChar { it.uppercase() } }

    private fun isVerb(w: String): Boolean = INF.matches(w) && w.lowercase() !in NOT_VERB

    private fun byVerbs(part: String): List<String> {
        val words = part.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val out = ArrayList<List<String>>(); var cur = ArrayList<String>()
        for (w in words) {
            val prev = cur.lastOrNull { it.lowercase() !in LINK }
            // Нове дієслово починає нову справу, якщо попередня вже має дієслово й щось після нього («треба піти купити» не ділимо)
            if (isVerb(w) && cur.any(::isVerb) && prev != null && !isVerb(prev) && prev.lowercase() != "не") {
                while (cur.lastOrNull()?.lowercase() in LINK) cur.removeAt(cur.lastIndex)
                out += cur; cur = ArrayList()
            }
            cur.add(w)
        }
        if (cur.isNotEmpty()) out += cur
        return out.map { it.joinToString(" ") }
    }
}
