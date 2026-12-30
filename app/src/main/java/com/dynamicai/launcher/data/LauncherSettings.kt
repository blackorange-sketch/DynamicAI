package com.dynamicai.launcher.data

import com.dynamicai.launcher.Edition
import android.content.Context

data class LauncherSettings(
    val iconSizeDp: Int = 48,
    val dockIconSizeDp: Int = 48,
    val fontSizeSp: Int = 18,
    val menuIconSizeDp: Int = 56,
    val showSearchBar: Boolean = true,
    val showRecentButton: Boolean = true,
    val useLlm: Boolean = true,
    val useTts: Boolean = true,
    val ttsSpeed: Float = 1.0f,
    val ttsPitch: Float = 1.0f,
    val showLabels: Boolean = true,
    // Оверлей
    val overlayIconSizeDp: Int = 54,
    val overlayPosition: String = "right",   // "right" | "left"
    val overlayOffsetYPercent: Int = 50,     // 0..100, вертикальний центр дока
    val overlayHandleLengthDp: Int = 140,
    val overlayHandleAlphaPercent: Int = 55,
    val overlayOffsetYPercentLandscape: Int = 50,
    val overlayPositionLandscape: String = "right",
    val pageParallax: Boolean = true,
    val proactiveHints: Boolean = true,       // картка-підказка на головному екрані
    val nightClockMode: Boolean = false,
    val overlayHideInLandscape: Boolean = true,  // ховати плаваючий док у ландшафті (відео, ігри)
    val overlayHideOnKeyboard: Boolean = true,   // ховати плаваючий док при відкритій клавіатурі
    val overlayAutoCollapseMs: Int = 0,      // 0 = вимкнено
    val overlayEdgePaddingDp: Int = 14,      // відступ риски від краю екрана
    val backgroundAlphaPercent: Int = 100,   // 0 = прозорий, 100 = чорний
    val wallpaperBlurRadius: Int = 80,       // 0 = без розмиття, 100 = максимальне
    val backgroundImageUri: String = "",    // URI вибраного фото
    val llmBackend: String = "auto",        // "auto" | "npu" | "gpu" | "cpu"
    val llmTemperature: Float = 0.2f,       // 0.0 – 1.5
    val wpPauseOnScreenOff: Boolean = true,
    val wpPauseOnLowBattery: Boolean = true,
    val wpFps: Int = 30,
    val showWeather: Boolean = true,
    val weatherUnit: String = "C",   // "C" | "F"
    val weatherUseGps: Boolean = true,
    val weatherLat: Float = 50.4501f,
    val weatherLon: Float = 30.5234f,
    val cityName: String = "",
    val defaultMusicApp: String = "",
    val defaultBrowser: String = "",
    val defaultSms: String = "",
    val defaultDialer: String = "",
    val defaultEmail: String = "",
    val defaultMaps: String = "",
    val defaultCamera: String = "",
    val webSuggest: Boolean = false,      // підказки пошуку з інтернету (запит йде до Google)
    val browserSuggest: Boolean = false,  // закладки й історія OperaFast у пошуку
    val appTheme: String = "glass_dark", // "glass_dark" | "glass_light"
    // LiteRT GPU (експериментальні): точність активацій, speculative decoding, окремий кеш
    val litertActivation: String = "default",  // "default" | "float32" | "float16"
    val llamaThreads: Int = 5,                 // llama.cpp: потоки генерації (5 = усі швидкі ядра 8 Gen 2)
    val llamaBatchThreads: Int = 0,            // llama.cpp: потоки обробки запиту (0 = як для генерації)
    val llamaContext: Int = 4096,              // llama.cpp: розмір контексту в токенах
    val litertMtp: String = "default",         // "default" | "on" | "off"
    val litertSeparateCache: Boolean = false,
    val maxResponseTokens: Int = 256,          // ліміт довжини відповіді (MNN: токени; усі: обрізання за реченням)
    val iconPlatePadDp: Int = 6,              // підкладка під іконкою (додається до розміру іконки)
    val gridGapHDp: Int = 4,                  // горизонтальний відступ між іконками в сітці
    val gridGapVDp: Int = 12,                 // вертикальний відступ між іконками в сітці
    val listGapDp: Int = 6,                   // відступ між рядками списку
    val dockGapDp: Int = 6,                   // відступ між іконками в доку
    val dockCornerDp: Int = 26,               // заокруглення панелі дока
    val dockOpacityPercent: Int = 100,        // прозорість панелі дока
    val animSpeedPercent: Int = 100,          // швидкість анімацій: 0 = вимкнено, 100 = звичайна
    val accentColor: Int = 0,                 // свій акцентний колір (ARGB), 0 = колір теми
    val uniformIcons: Boolean = false,         // один розмір іконок у списку, доку та сітці
    val clockStyle: String = "classic",         // "classic" | "flip" | "strip" | "dots"
    val dotDigits: Boolean = false,             // точкові цифри у віджеті ресурсів
    val phoneTheme: Boolean = true,            // вигляд із теми, застосованої в Nubia Themes
    val phoneThemeClock: Boolean = true,       // годинник теми замість нашого
    val phoneThemeWallpaper: Boolean = true,   // шпалери теми замість власного фото
    val liveAurora: Boolean = false,           // жива аврора на фоні головного екрана
    val oneHandMode: Boolean = false,          // вміст головного екрана зсунуто вниз
    val iconShape: String = "original",        // "original" | "circle" | "squircle" | "square"
    val gestureDoubleTap: String = "none",      // "none" | "notifications" | "voice" | "lock" | "macro:<id>"
    val gestureSwipeDown: String = "notifications",
    val gestureSwipeUp: String = "none",
    val vacuumIp: String = "",
    val vacuumToken: String = "",
    val vacuumProto: String = "auto",           // "auto" | "miot" | "roborock"
    val carBtName: String = "",                  // назва Bluetooth-пристрою авто для сценарію «музика в авто»
    val answerLanguage: String = "uk",         // "uk" | "auto" (мова питання) | "en"
    val answerStyle: String = "short",         // "short" | "normal": чи просити модель відповідати коротко
    val autoSearch: Boolean = true,            // для фактичних питань спершу шукати у Вікіпедії
    val cloudEnabled: Boolean = false,         // хмарна модель (Gemini/Groq) для складних питань і пошуку
    val cloudMode: String = "auto",            // "auto" — фактичні й складні питання; "always" — усі питання до моделі
    val geminiKey: String = "",
    val geminiModel: String = "gemini-3.5-flash-lite",
    val groqKey: String = "",
    val groqModel: String = "openai/gpt-oss-120b",
    val fastCommands: Boolean = true,          // прості команди телефону виконуються без моделі
    val llmPreload: Boolean = false,           // завантажувати модель у фоні при старті лаунчера
    val llmUnloadMinutes: Int = 3,             // 0 = ніколи не вивантажувати
    // Голосовий чат: true = агент з інструментами (довгий промпт ~1000+ токенів), false = простий чат (короткий промпт)
    val useAgent: Boolean = true
)

class SettingsStorage(context: Context) {
    private val prefs = context.getSharedPreferences("dynamicai_settings", Context.MODE_PRIVATE)

    fun load() = LauncherSettings(
        iconSizeDp = prefs.getInt("iconSizeDp", 48),
        dockIconSizeDp = prefs.getInt("dockIconSizeDp", 48),
        fontSizeSp = prefs.getInt("fontSizeSp", 18),
        menuIconSizeDp = prefs.getInt("menuIconSizeDp", 56),
        showSearchBar = prefs.getBoolean("showSearchBar", true),
        showRecentButton = prefs.getBoolean("showRecentButton", true),
        useLlm = prefs.getBoolean("useLlm", true),
        useTts = prefs.getBoolean("useTts", true),
        ttsSpeed = prefs.getFloat("ttsSpeed", 1.0f),
        ttsPitch = prefs.getFloat("ttsPitch", 1.0f),
        showLabels = prefs.getBoolean("showLabels", true),
        overlayIconSizeDp = prefs.getInt("overlayIconSizeDp", 54),
        overlayPosition = prefs.getString("overlayPosition", "right") ?: "right",
        overlayOffsetYPercent = prefs.getInt("overlayOffsetYPercent", 50),
        overlayHandleLengthDp = prefs.getInt("overlayHandleLengthDp", 140),
        overlayHandleAlphaPercent = prefs.getInt("overlayHandleAlphaPercent", 55),
        overlayHideOnKeyboard = prefs.getBoolean("overlayHideOnKeyboard", true),
        overlayHideInLandscape = prefs.getBoolean("overlayHideInLandscape", true),
        overlayOffsetYPercentLandscape = prefs.getInt("overlayOffsetYPercentLandscape", 50),
        overlayPositionLandscape = prefs.getString("overlayPositionLandscape", "right") ?: "right",
        pageParallax = prefs.getBoolean("pageParallax", true),
        proactiveHints = prefs.getBoolean("proactiveHints", true),
        nightClockMode = prefs.getBoolean("nightClockMode", false),
        overlayAutoCollapseMs = prefs.getInt("overlayAutoCollapseMs", 0),
        overlayEdgePaddingDp = prefs.getInt("overlayEdgePaddingDp", 14),
        backgroundAlphaPercent = prefs.getInt("backgroundAlphaPercent", 100),
            wallpaperBlurRadius = prefs.getInt("wallpaperBlurRadius", 80),
            backgroundImageUri = prefs.getString("backgroundImageUri", "") ?: "",
            llmBackend = prefs.getString("llmBackend", "auto") ?: "auto",
            llmTemperature = prefs.getFloat("llmTemperature", 0.2f),
        wpPauseOnScreenOff = prefs.getBoolean("wpPauseOnScreenOff", true),
        wpPauseOnLowBattery = prefs.getBoolean("wpPauseOnLowBattery", true),
        wpFps = prefs.getInt("wpFps", 30),
        showWeather = prefs.getBoolean("showWeather", true),
        weatherUnit = prefs.getString("weatherUnit", "C") ?: "C",
        weatherUseGps = prefs.getBoolean("weatherUseGps", true),
        weatherLat = prefs.getFloat("weatherLat", 50.4501f),
        weatherLon = prefs.getFloat("weatherLon", 30.5234f),
        cityName = prefs.getString("cityName", "") ?: "",
        defaultMusicApp = prefs.getString("defaultMusicApp", "") ?: "",
        defaultBrowser = prefs.getString("defaultBrowser", "") ?: "",
        defaultSms = prefs.getString("defaultSms", "") ?: "",
        defaultDialer = prefs.getString("defaultDialer", "") ?: "",
        defaultEmail = prefs.getString("defaultEmail", "") ?: "",
        defaultMaps = prefs.getString("defaultMaps", "") ?: "",
        defaultCamera = prefs.getString("defaultCamera", "") ?: "",
        webSuggest = prefs.getBoolean("webSuggest", false),
        browserSuggest = prefs.getBoolean("browserSuggest", false),
            appTheme = prefs.getString("appTheme", "glass_dark") ?: "glass_dark",
            litertActivation = prefs.getString("litertActivation", "default") ?: "default",
            // Новий ключ: старе збережене «4» не має перекривати нове значення за замовчуванням
            llamaThreads = prefs.getInt("llamaThreads2", 5),
            llamaBatchThreads = prefs.getInt("llamaBatchThreads", 0),
            llamaContext = prefs.getInt("llamaContext", 4096),
            litertMtp = prefs.getString("litertMtp", "default") ?: "default",
            litertSeparateCache = prefs.getBoolean("litertSeparateCache", false),
            maxResponseTokens = prefs.getInt("maxResponseTokens", 256),
            carBtName = prefs.getString("carBtName", "") ?: "",
            iconPlatePadDp = prefs.getInt("iconPlatePadDp", 6),
            gridGapHDp = prefs.getInt("gridGapHDp", 4),
            gridGapVDp = prefs.getInt("gridGapVDp", 12),
            listGapDp = prefs.getInt("listGapDp", 6),
            dockGapDp = prefs.getInt("dockGapDp", 6),
            dockCornerDp = prefs.getInt("dockCornerDp", 26),
            dockOpacityPercent = prefs.getInt("dockOpacityPercent", 100),
            animSpeedPercent = prefs.getInt("animSpeedPercent", 100),
            accentColor = prefs.getInt("accentColor", 0),
            uniformIcons = prefs.getBoolean("uniformIcons", false),
            phoneTheme = prefs.getBoolean("phoneTheme", true),
            phoneThemeClock = prefs.getBoolean("phoneThemeClock", true),
            phoneThemeWallpaper = prefs.getBoolean("phoneThemeWallpaper", true),
            liveAurora = prefs.getBoolean("liveAurora", false),
            clockStyle = prefs.getString("clockStyle", "classic") ?: "classic",
            dotDigits = prefs.getBoolean("dotDigits", false),
            oneHandMode = prefs.getBoolean("oneHandMode", false),
            iconShape = prefs.getString("iconShape", "original") ?: "original",
            gestureDoubleTap = prefs.getString("gestureDoubleTap", "none") ?: "none",
            gestureSwipeDown = prefs.getString("gestureSwipeDown", "notifications") ?: "notifications",
            gestureSwipeUp = prefs.getString("gestureSwipeUp", "none") ?: "none",
            vacuumIp = prefs.getString("vacuumIp", "") ?: "",
            vacuumToken = prefs.getString("vacuumToken", "") ?: "",
            vacuumProto = prefs.getString("vacuumProto", "auto") ?: "auto",
            answerLanguage = prefs.getString("answerLanguage", "uk") ?: "uk",
            answerStyle = prefs.getString("answerStyle", "short") ?: "short",
            autoSearch = prefs.getBoolean("autoSearch", true),
            cloudEnabled = Edition.CLOUD_ONLY || prefs.getBoolean("cloudEnabled", false),
            cloudMode = prefs.getString("cloudMode", "auto") ?: "auto",
            geminiKey = prefs.getString("geminiKey", "") ?: "",
            // Старе типове значення gemini-flash-latest недоступне на безкоштовному рівні — замінюємо на актуальну Flash-Lite
            geminiModel = (prefs.getString("geminiModel", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite")
                .takeIf { it != "gemini-flash-latest" } ?: "gemini-3.5-flash-lite",
            groqKey = prefs.getString("groqKey", "") ?: "",
            // Llama 3.3 70B Groq прибрав з безкоштовного рівня — старе збережене значення замінюємо на актуальне
            groqModel = (prefs.getString("groqModel", "openai/gpt-oss-120b") ?: "openai/gpt-oss-120b")
                .takeIf { it != "llama-3.3-70b-versatile" && it != "llama-3.1-8b-instant" } ?: "openai/gpt-oss-120b",
            fastCommands = prefs.getBoolean("fastCommands", true),
            llmPreload = prefs.getBoolean("llmPreload", false),
            llmUnloadMinutes = prefs.getInt("llmUnloadMinutes", 3),
            useAgent = prefs.getBoolean("useAgent", true)
    )

    fun save(s: LauncherSettings) {
        prefs.edit()
            .putInt("iconSizeDp", s.iconSizeDp)
            .putInt("dockIconSizeDp", s.dockIconSizeDp)
            .putInt("fontSizeSp", s.fontSizeSp)
            .putInt("menuIconSizeDp", s.menuIconSizeDp)
            .putBoolean("showSearchBar", s.showSearchBar)
            .putBoolean("showRecentButton", s.showRecentButton)
            .putBoolean("useLlm", s.useLlm)
            .putBoolean("useTts", s.useTts)
            .putFloat("ttsSpeed", s.ttsSpeed)
            .putFloat("ttsPitch", s.ttsPitch)
            .putBoolean("showLabels", s.showLabels)
            .putInt("overlayIconSizeDp", s.overlayIconSizeDp)
            .putString("overlayPosition", s.overlayPosition)
            .putInt("overlayOffsetYPercent", s.overlayOffsetYPercent)
            .putInt("overlayHandleLengthDp", s.overlayHandleLengthDp)
            .putInt("overlayHandleAlphaPercent", s.overlayHandleAlphaPercent)
            .putBoolean("overlayHideOnKeyboard", s.overlayHideOnKeyboard)
            .putBoolean("overlayHideInLandscape", s.overlayHideInLandscape)
            .putInt("overlayOffsetYPercentLandscape", s.overlayOffsetYPercentLandscape)
            .putString("overlayPositionLandscape", s.overlayPositionLandscape)
            .putBoolean("pageParallax", s.pageParallax)
            .putBoolean("proactiveHints", s.proactiveHints)
            .putBoolean("nightClockMode", s.nightClockMode)
            .putInt("overlayAutoCollapseMs", s.overlayAutoCollapseMs)
            .putInt("overlayEdgePaddingDp", s.overlayEdgePaddingDp)
            .putInt("backgroundAlphaPercent", s.backgroundAlphaPercent)
            .putInt("wallpaperBlurRadius", s.wallpaperBlurRadius)
            .putString("backgroundImageUri", s.backgroundImageUri)
            .putString("llmBackend", s.llmBackend)
            .putFloat("llmTemperature", s.llmTemperature)
            .putBoolean("wpPauseOnScreenOff", s.wpPauseOnScreenOff)
            .putBoolean("wpPauseOnLowBattery", s.wpPauseOnLowBattery)
            .putInt("wpFps", s.wpFps)
            .putBoolean("showWeather", s.showWeather)
            .putString("weatherUnit", s.weatherUnit)
            .putBoolean("weatherUseGps", s.weatherUseGps)
            .putFloat("weatherLat", s.weatherLat)
            .putFloat("weatherLon", s.weatherLon)
            .putString("cityName", s.cityName)
            .putString("defaultMusicApp", s.defaultMusicApp)
            .putString("defaultBrowser", s.defaultBrowser)
            .putString("defaultSms", s.defaultSms)
            .putString("defaultDialer", s.defaultDialer)
            .putString("defaultEmail", s.defaultEmail)
            .putString("defaultMaps", s.defaultMaps)
            .putString("defaultCamera", s.defaultCamera)
            .putBoolean("webSuggest", s.webSuggest)
            .putBoolean("browserSuggest", s.browserSuggest)
            .putString("appTheme", s.appTheme)
            .putString("litertActivation", s.litertActivation)
            .putInt("llamaThreads2", s.llamaThreads)
            .putInt("llamaBatchThreads", s.llamaBatchThreads)
            .putInt("llamaContext", s.llamaContext)
            .putString("litertMtp", s.litertMtp)
            .putBoolean("litertSeparateCache", s.litertSeparateCache)
            .putInt("maxResponseTokens", s.maxResponseTokens)
            .putString("carBtName", s.carBtName)
            .putInt("iconPlatePadDp", s.iconPlatePadDp)
            .putInt("gridGapHDp", s.gridGapHDp)
            .putInt("gridGapVDp", s.gridGapVDp)
            .putInt("listGapDp", s.listGapDp)
            .putInt("dockGapDp", s.dockGapDp)
            .putInt("dockCornerDp", s.dockCornerDp)
            .putInt("dockOpacityPercent", s.dockOpacityPercent)
            .putInt("animSpeedPercent", s.animSpeedPercent)
            .putInt("accentColor", s.accentColor)
            .putBoolean("uniformIcons", s.uniformIcons)
            .putBoolean("phoneTheme", s.phoneTheme)
            .putBoolean("phoneThemeClock", s.phoneThemeClock)
            .putBoolean("phoneThemeWallpaper", s.phoneThemeWallpaper)
            .putBoolean("liveAurora", s.liveAurora)
            .putString("clockStyle", s.clockStyle)
            .putBoolean("dotDigits", s.dotDigits)
            .putBoolean("oneHandMode", s.oneHandMode)
            .putString("iconShape", s.iconShape)
            .putString("gestureDoubleTap", s.gestureDoubleTap)
            .putString("gestureSwipeDown", s.gestureSwipeDown)
            .putString("gestureSwipeUp", s.gestureSwipeUp)
            .putString("vacuumIp", s.vacuumIp)
            .putString("vacuumToken", s.vacuumToken)
            .putString("vacuumProto", s.vacuumProto)
            .putString("answerLanguage", s.answerLanguage)
            .putString("answerStyle", s.answerStyle)
            .putBoolean("autoSearch", s.autoSearch)
            .putBoolean("cloudEnabled", s.cloudEnabled)
            .putString("cloudMode", s.cloudMode)
            .putString("geminiKey", s.geminiKey)
            .putString("geminiModel", s.geminiModel)
            .putString("groqKey", s.groqKey)
            .putString("groqModel", s.groqModel)
            .putBoolean("fastCommands", s.fastCommands)
            .putBoolean("llmPreload", s.llmPreload)
            .putInt("llmUnloadMinutes", s.llmUnloadMinutes)
            .putBoolean("useAgent", s.useAgent)
            .putLong("updatedAt", System.currentTimeMillis())
            .apply()
    }
}
