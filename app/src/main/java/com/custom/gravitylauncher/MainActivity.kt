package com.custom.gravitylauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class PhysicsPreset(
    val name: String,
    val gravity: Float,
    val bounce: Float,
    val damping: Float,
    val shake: Float,
    val dragThrow: Boolean,
    val isCustom: Boolean = false
)

data class AppStrings(
    val subtitle: String,
    val builtInTitle: String,
    val customTitle: String,
    val noCustomPresets: String,
    val savePresetBtn: String,
    val physicsCardTitle: String,
    val dragThrowSwitch: String,
    val gravityTitle: String,
    val bounceTitle: String,
    val dampingTitle: String,
    val shakeTitle: String,
    val settingsBtn: String,
    val settingsTitle: String,
    val systemLang: String,
    val presetApplied: String,
    val newPresetTitle: String,
    val presetNameHint: String,
    val save: String,
    val cancel: String,
    val deleteTitle: String,
    val deleteConfirm: String,
    val delete: String,
    val presetNormal: String,
    val presetMoon: String,
    val presetAntiGravity: String,
    val presetChaos: String,
    val presetUnderwater: String
)

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var tr: AppStrings

    private lateinit var seekGravity: SeekBar
    private lateinit var seekBounce: SeekBar
    private lateinit var seekDamping: SeekBar
    private lateinit var seekShake: SeekBar
    private lateinit var switchDragThrow: Switch

    private lateinit var tvGravityVal: TextView
    private lateinit var tvBounceVal: TextView
    private lateinit var tvDampingVal: TextView
    private lateinit var tvShakeVal: TextView

    private lateinit var builtInPresetsContainer: LinearLayout
    private lateinit var customPresetsContainer: LinearLayout

    private var activePresetName: String? = null

    // Палитра: Космос / Глассморфизм / Неон
    private val colorNeonCyan = Color.parseColor("#00E5FF")
    private val colorNeonPurple = Color.parseColor("#7C4DFF")
    private val colorNeonPink = Color.parseColor("#E040FB")
    private val colorTextPrimary = Color.parseColor("#F5F7FF")
    private val colorTextSecondary = Color.parseColor("#9AA6C8")

    private val supportedLanguages = listOf(
        "system" to null,
        "en" to "English",
        "ru" to "Русский",
        "uk" to "Українська",
        "be" to "Беларуская",
        "es" to "Español",
        "it" to "Italiano",
        "de" to "Deutsch",
        "fr" to "Français",
        "pt" to "Português"
    )

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Окрашиваем системные панели под космический фон
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            window.statusBarColor = Color.parseColor("#070B19")
            window.navigationBarColor = Color.parseColor("#091426")
        }

        try {
            prefs = try {
                getSharedPreferences("gravity_prefs", Context.MODE_WORLD_READABLE)
            } catch (_: Throwable) {
                getSharedPreferences("gravity_prefs", Context.MODE_PRIVATE)
            }

            buildUI()
        } catch (e: Throwable) {
            val errorView = ScrollView(this).apply {
                setBackgroundColor(Color.BLACK)
                addView(TextView(this@MainActivity).apply {
                    text = "Startup error:\n\n${e.stackTraceToString()}"
                    setTextColor(Color.RED)
                    textSize = 13f
                    setPadding(dp(16), dp(32), dp(16), dp(32))
                })
            }
            setContentView(errorView)
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private fun resolveLanguageCode(): String {
        val saved = try {
            prefs.getString("app_language", "system") ?: "system"
        } catch (_: Throwable) {
            "system"
        }
        if (saved != "system") return saved

        val sysLang = Locale.getDefault().language.lowercase(Locale.ROOT)
        return when (sysLang) {
            "ru", "uk", "be", "es", "it", "de", "fr", "pt", "en" -> sysLang
            else -> "en"
        }
    }

    private fun getStrings(lang: String): AppStrings = when (lang) {
        "ru" -> AppStrings(
            subtitle = "Физический движок рабочего стола",
            builtInTitle = "ВСТРОЕННЫЕ ПРЕСЕТЫ",
            customTitle = "СВОИ ПРЕСЕТЫ (УДЕРЖАНИЕ — УДАЛИТЬ)",
            noCustomPresets = "Пока нет своих пресетов",
            savePresetBtn = "+ Сохранить как пресет",
            physicsCardTitle = "ПАРАМЕТРЫ ФИЗИКИ",
            dragThrowSwitch = "Захват и бросок иконок пальцем",
            gravityTitle = "Гравитация",
            bounceTitle = "Отскок",
            dampingTitle = "Среда (0.90 = вода)",
            shakeTitle = "Порог тряски",
            settingsBtn = "⚙ Настройки языка",
            settingsTitle = "Язык приложения",
            systemLang = "Системный (Авто)",
            presetApplied = "Пресет «%s» применён",
            newPresetTitle = "Новый пресет",
            presetNameHint = "Название пресета",
            save = "Сохранить",
            cancel = "Отмена",
            deleteTitle = "Удалить пресет?",
            deleteConfirm = "Удалить «%s»?",
            delete = "Удалить",
            presetNormal = "Обычный",
            presetMoon = "Луна",
            presetAntiGravity = "Антигравитация",
            presetChaos = "Хаос",
            presetUnderwater = "Под водой"
        )
        "uk" -> AppStrings(
            subtitle = "Фізичний рушій робочого столу",
            builtInTitle = "ВБУДОВАНІ ПРЕСЕТИ",
            customTitle = "СВОЇ ПРЕСЕТИ (УТРИМАННЯ — ВИДАЛИТИ)",
            noCustomPresets = "Поки немає своїх пресетів",
            savePresetBtn = "+ Зберегти як пресет",
            physicsCardTitle = "ПАРАМЕТРИ ФІЗИКИ",
            dragThrowSwitch = "Захоплення та кидок іконок пальцем",
            gravityTitle = "Гравітація",
            bounceTitle = "Відскік",
            dampingTitle = "Середовище (0.90 = вода)",
            shakeTitle = "Поріг трясіння",
            settingsBtn = "⚙ Налаштування мови",
            settingsTitle = "Мова додатку",
            systemLang = "Системна (Авто)",
            presetApplied = "Пресет «%s» застосовано",
            newPresetTitle = "Новий пресет",
            presetNameHint = "Назва пресету",
            save = "Зберегти",
            cancel = "Скасувати",
            deleteTitle = "Видалити пресет?",
            deleteConfirm = "Видалити «%s»?",
            delete = "Видалити",
            presetNormal = "Звичайний",
            presetMoon = "Місяць",
            presetAntiGravity = "Антигравітація",
            presetChaos = "Хаос",
            presetUnderwater = "Під водою"
        )
        "be" -> AppStrings(
            subtitle = "Фізічны рухавік працоўнага стала",
            builtInTitle = "УБУДАВАНЫЯ ПРЭСЕТЫ",
            customTitle = "СВАЕ ПРЭСЕТЫ (УТРЫМАННЕ — ВЫДАЛІЦЬ)",
            noCustomPresets = "Пакуль няма сваіх прэсетаў",
            savePresetBtn = "+ Захаваць як прэсет",
            physicsCardTitle = "ПАРАМЕТРЫ ФІЗІКІ",
            dragThrowSwitch = "Захоп і кідок іконак пальцам",
            gravityTitle = "Гравітацыя",
            bounceTitle = "Адскок",
            dampingTitle = "Асяроддзе (0.90 = вада)",
            shakeTitle = "Парог трасення",
            settingsBtn = "⚙ Налады мовы",
            settingsTitle = "Мова праграмы",
            systemLang = "Сістэмная (Аўта)",
            presetApplied = "Прэсет «%s» прыменены",
            newPresetTitle = "Новы прэсет",
            presetNameHint = "Назва прэсета",
            save = "Захаваць",
            cancel = "Адмена",
            deleteTitle = "Выдаліць прэсет?",
            deleteConfirm = "Выдаліць «%s»?",
            delete = "Выдаліць",
            presetNormal = "Звычайны",
            presetMoon = "Месяц",
            presetAntiGravity = "Антыгравітацыя",
            presetChaos = "Хаос",
            presetUnderwater = "Пад вадой"
        )
        "es" -> AppStrings(
            subtitle = "Motor de física para el lanzador",
            builtInTitle = "PRESETS INTEGRADOS",
            customTitle = "MIS PRESETS (MANTENER PARA BORRAR)",
            noCustomPresets = "Aún no hay presets propios",
            savePresetBtn = "+ Guardar como preset",
            physicsCardTitle = "PARÁMETROS DE FÍSICA",
            dragThrowSwitch = "Agarrar y lanzar iconos con el dedo",
            gravityTitle = "Gravedad",
            bounceTitle = "Rebote",
            dampingTitle = "Medio (0.90 = agua)",
            shakeTitle = "Umbral de agitación",
            settingsBtn = "⚙ Idioma",
            settingsTitle = "Idioma de la aplicación",
            systemLang = "Idioma del sistema (Auto)",
            presetApplied = "Preset «%s» aplicado",
            newPresetTitle = "Nuevo preset",
            presetNameHint = "Nombre del preset",
            save = "Guardar",
            cancel = "Cancelar",
            deleteTitle = "¿Eliminar preset?",
            deleteConfirm = "¿Eliminar «%s»?",
            delete = "Eliminar",
            presetNormal = "Normal",
            presetMoon = "Luna",
            presetAntiGravity = "Antigravedad",
            presetChaos = "Caos",
            presetUnderwater = "Bajo el agua"
        )
        "it" -> AppStrings(
            subtitle = "Motore fisico per il launcher",
            builtInTitle = "PRESET PREDEFINITI",
            customTitle = "I MIEI PRESET (TIENI PREMUTO PER ELIMINARE)",
            noCustomPresets = "Nessun preset personalizzato",
            savePresetBtn = "+ Salva come preset",
            physicsCardTitle = "PARAMETRI FISICI",
            dragThrowSwitch = "Afferra e lancia le icone col dito",
            gravityTitle = "Gravità",
            bounceTitle = "Rimbalzo",
            dampingTitle = "Mezzo (0.90 = acqua)",
            shakeTitle = "Soglia di scuotimento",
            settingsBtn = "⚙ Lingua",
            settingsTitle = "Lingua dell'app",
            systemLang = "Lingua di sistema (Auto)",
            presetApplied = "Preset «%s» applicato",
            newPresetTitle = "Nuovo preset",
            presetNameHint = "Nome del preset",
            save = "Salva",
            cancel = "Annulla",
            deleteTitle = "Eliminare il preset?",
            deleteConfirm = "Eliminare «%s»?",
            delete = "Elimina",
            presetNormal = "Normale",
            presetMoon = "Luna",
            presetAntiGravity = "Antigravità",
            presetChaos = "Caos",
            presetUnderwater = "Sott'acqua"
        )
        "de" -> AppStrings(
            subtitle = "Physik-Engine für den Launcher",
            builtInTitle = "STANDARD-PRESETS",
            customTitle = "EIGENE PRESETS (LANGE DRÜCKEN = LÖSCHEN)",
            noCustomPresets = "Noch keine eigenen Presets",
            savePresetBtn = "+ Als Preset speichern",
            physicsCardTitle = "PHYSIK-PARAMETER",
            dragThrowSwitch = "Icons mit dem Finger greifen & werfen",
            gravityTitle = "Schwerkraft",
            bounceTitle = "Abprall",
            dampingTitle = "Dämpfung (0.90 = Wasser)",
            shakeTitle = "Schüttel-Schwelle",
            settingsBtn = "⚙ Sprache",
            settingsTitle = "App-Sprache",
            systemLang = "Systemsprache (Auto)",
            presetApplied = "Preset «%s» angewendet",
            newPresetTitle = "Neues Preset",
            presetNameHint = "Preset-Name",
            save = "Speichern",
            cancel = "Abbrechen",
            deleteTitle = "Preset löschen?",
            deleteConfirm = "«%s» löschen?",
            delete = "Löschen",
            presetNormal = "Normal",
            presetMoon = "Mond",
            presetAntiGravity = "Antigravitation",
            presetChaos = "Chaos",
            presetUnderwater = "Unter Wasser"
        )
        "fr" -> AppStrings(
            subtitle = "Moteur physique du lanceur",
            builtInTitle = "PRÉRÉGLAGES INTÉGRÉS",
            customTitle = "MES PRÉRÉGLAGES (APPUI LONG = SUPPRIMER)",
            noCustomPresets = "Aucun préréglage personnalisé",
            savePresetBtn = "+ Enregistrer le préréglage",
            physicsCardTitle = "PARAMÈTRES PHYSIQUES",
            dragThrowSwitch = "Saisir et lancer les icônes au doigt",
            gravityTitle = "Gravité",
            bounceTitle = "Rebond",
            dampingTitle = "Milieu (0.90 = eau)",
            shakeTitle = "Seuil de secousse",
            settingsBtn = "⚙ Langue",
            settingsTitle = "Langue de l'application",
            systemLang = "Langue du système (Auto)",
            presetApplied = "Préréglage «%s» appliqué",
            newPresetTitle = "Nouveau préréglage",
            presetNameHint = "Nom du préréglage",
            save = "Enregistrer",
            cancel = "Annuler",
            deleteTitle = "Supprimer le préréglage ?",
            deleteConfirm = "Supprimer «%s» ?",
            delete = "Supprimer",
            presetNormal = "Normal",
            presetMoon = "Lune",
            presetAntiGravity = "Antigravité",
            presetChaos = "Chaos",
            presetUnderwater = "Sous l'eau"
        )
        "pt" -> AppStrings(
            subtitle = "Motor de física para o launcher",
            builtInTitle = "PREDEFINIÇÕES",
            customTitle = "MINHAS PREDEFINIÇÕES (SEGURE PARA EXCLUIR)",
            noCustomPresets = "Nenhuma predefinição personalizada",
            savePresetBtn = "+ Salvar como predefinição",
            physicsCardTitle = "PARÂMETROS DE FÍSICA",
            dragThrowSwitch = "Arrastar e jogar ícones com o dedo",
            gravityTitle = "Gravidade",
            bounceTitle = "Quique",
            dampingTitle = "Meio (0.90 = água)",
            shakeTitle = "Limite de agitação",
            settingsBtn = "⚙ Idioma",
            settingsTitle = "Idioma do aplicativo",
            systemLang = "Idioma do sistema (Auto)",
            presetApplied = "Predefinição «%s» aplicada",
            newPresetTitle = "Nova predefinição",
            presetNameHint = "Nome da predefinição",
            save = "Salvar",
            cancel = "Cancelar",
            deleteTitle = "Excluir predefinição?",
            deleteConfirm = "Excluir «%s»?",
            delete = "Excluir",
            presetNormal = "Normal",
            presetMoon = "Lua",
            presetAntiGravity = "Antigravidade",
            presetChaos = "Caos",
            presetUnderwater = "Debaixo d'água"
        )
        else -> AppStrings(
            subtitle = "Launcher gravity physics engine",
            builtInTitle = "BUILT-IN PRESETS",
            customTitle = "CUSTOM PRESETS (HOLD TO DELETE)",
            noCustomPresets = "No custom presets yet",
            savePresetBtn = "+ Save as preset",
            physicsCardTitle = "PHYSICS PARAMETERS",
            dragThrowSwitch = "Grab & throw icons with finger",
            gravityTitle = "Gravity",
            bounceTitle = "Bounce",
            dampingTitle = "Medium (0.90 = water)",
            shakeTitle = "Shake threshold",
            settingsBtn = "⚙ Language Settings",
            settingsTitle = "App Language",
            systemLang = "System default (Auto)",
            presetApplied = "Preset \"%s\" applied",
            newPresetTitle = "New preset",
            presetNameHint = "Preset name",
            save = "Save",
            cancel = "Cancel",
            deleteTitle = "Delete preset?",
            deleteConfirm = "Delete \"%s\"?",
            delete = "Delete",
            presetNormal = "Normal",
            presetMoon = "Moon",
            presetAntiGravity = "Antigravity",
            presetChaos = "Chaos",
            presetUnderwater = "Underwater"
        )
    }

    private fun getBuiltInPresets(): List<PhysicsPreset> = listOf(
        PhysicsPreset(tr.presetNormal, 9.8f, 0.60f, 0.99f, 15.0f, true),
        PhysicsPreset(tr.presetMoon, 1.6f, 0.70f, 0.995f, 15.0f, true),
        PhysicsPreset(tr.presetAntiGravity, -5.0f, 0.60f, 0.99f, 15.0f, true),
        PhysicsPreset(tr.presetChaos, 20.0f, 0.95f, 1.00f, 10.0f, true),
        PhysicsPreset(tr.presetUnderwater, 2.0f, 0.15f, 0.90f, 18.0f, true)
    )

    private fun safeGetFloat(key: String, default: Float): Float {
        return try {
            prefs.getFloat(key, default)
        } catch (_: ClassCastException) {
            val raw = prefs.all[key]
            val converted = when (raw) {
                is Number -> raw.toFloat()
                is String -> raw.toFloatOrNull() ?: default
                else -> default
            }
            prefs.edit().remove(key).putFloat(key, converted).apply()
            converted
        }
    }

    private fun safeGetBoolean(key: String, default: Boolean): Boolean {
        return try {
            prefs.getBoolean(key, default)
        } catch (_: ClassCastException) {
            prefs.edit().remove(key).putBoolean(key, default).apply()
            default
        }
    }

    // --- Генераторы Glassmorphism & Neon фонов ---

    private fun makeCosmicBackground(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(
            Color.parseColor("#070B19"),
            Color.parseColor("#160F33"),
            Color.parseColor("#091426")
        )
    )

    private fun makeGlassCardBackground(): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(22).toFloat()
        setColor(Color.parseColor("#1AFFFFFF")) // полупрозрачное стекло
        setStroke(dp(1), Color.parseColor("#33FFFFFF")) // тонкий блик по краю
    }

    private fun makeChipBackground(isActive: Boolean, isCustom: Boolean): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(50).toFloat()
        if (isActive) {
            val start = if (isCustom) colorNeonPurple else colorNeonCyan
            val end = if (isCustom) colorNeonPink else colorNeonPurple
            orientation = GradientDrawable.Orientation.LEFT_RIGHT
            colors = intArrayOf(start, end)
            setStroke(dp(1), Color.parseColor("#99FFFFFF"))
        } else {
            setColor(Color.parseColor("#22FFFFFF"))
            setStroke(
                dp(1),
                if (isCustom) Color.parseColor("#667C4DFF") else Color.parseColor("#40FFFFFF")
            )
        }
    }

    private fun makeNeonButtonBackground(startHex: String, endHex: String): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(Color.parseColor(startHex), Color.parseColor(endHex))
    ).apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(16).toFloat()
        setStroke(dp(1), Color.parseColor("#55FFFFFF"))
    }

    private fun makeValueBadgeBackground(): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(10).toFloat()
        setColor(Color.parseColor("#2600E5FF"))
        setStroke(dp(1), Color.parseColor("#5500E5FF"))
    }

    private fun styleNeonSeekBar(seekBar: SeekBar) {
        seekBar.progressTintList = ColorStateList.valueOf(colorNeonCyan)
        seekBar.thumbTintList = ColorStateList.valueOf(colorNeonCyan)
        seekBar.progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#33FFFFFF"))
    }

    // --- Построение интерфейса ---

    private fun buildUI() {
        tr = getStrings(resolveLanguageCode())

        val scrollView = ScrollView(this).apply {
            background = makeCosmicBackground()
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(26), dp(18), dp(36))
        }

        // 1. Шапка: Название + кнопка языка справа
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), dp(20))
        }

        val titleBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        titleBlock.addView(TextView(this).apply {
            text = "GravityLauncher"
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colorTextPrimary)
        })

        titleBlock.addView(TextView(this).apply {
            text = "${tr.subtitle} • v1.4"
            textSize = 13f
            setTextColor(colorNeonCyan)
            setPadding(0, dp(2), 0, 0)
        })

        val btnHeaderLang = TextView(this).apply {
            text = "⚙"
            textSize = 22f
            setTextColor(colorTextPrimary)
            gravity = Gravity.CENTER
            background = makeGlassCardBackground().apply { cornerRadius = dp(14).toFloat() }
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
            setOnClickListener { showLanguageSettingsDialog() }
        }

        headerRow.addView(titleBlock)
        headerRow.addView(btnHeaderLang)
        root.addView(headerRow)

        // 2. Стеклянная карточка: Пресеты
        val presetsCard = makeGlassCard()

        presetsCard.addView(makeCardSectionLabel(tr.builtInTitle))
        val builtInScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        builtInPresetsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(14))
        }
        builtInScroll.addView(builtInPresetsContainer)
        presetsCard.addView(builtInScroll)

        presetsCard.addView(makeCardSectionLabel(tr.customTitle))
        val customScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        customPresetsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(14))
        }
        customScroll.addView(customPresetsContainer)
        presetsCard.addView(customScroll)

        val btnSavePreset = TextView(this).apply {
            text = tr.savePresetBtn
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = makeNeonButtonBackground("#7C4DFF", "#00B8D4")
            setPadding(dp(16), dp(13), dp(16), dp(13))
            setOnClickListener { showSavePresetDialog() }
        }
        presetsCard.addView(btnSavePreset, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4) })

        root.addView(presetsCard, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(16) })

        // 3. Стеклянная карточка: Параметры физики + тумблер
        val physicsCard = makeGlassCard()
        physicsCard.addView(makeCardSectionLabel(tr.physicsCardTitle))

        switchDragThrow = Switch(this).apply {
            text = tr.dragThrowSwitch
            textSize = 15f
            setTextColor(colorTextPrimary)
            isChecked = safeGetBoolean("enable_drag_throw", true)
            setPadding(0, dp(10), 0, dp(16))
            thumbTintList = ColorStateList.valueOf(colorNeonCyan)
            trackTintList = ColorStateList.valueOf(Color.parseColor("#557C4DFF"))
            setOnCheckedChangeListener { _, isChecked ->
                activePresetName = null
                prefs.edit().putBoolean("enable_drag_throw", isChecked).apply()
                refreshAllPresetChips()
            }
        }
        physicsCard.addView(switchDragThrow)

        // Разделитель
        physicsCard.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#22FFFFFF"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply {
                bottomMargin = dp(14)
            }
        })

        // Ползунок: Гравитация
        tvGravityVal = addSliderRow(physicsCard, tr.gravityTitle)
        seekGravity = SeekBar(this).apply { max = 400; styleNeonSeekBar(this) }
        physicsCard.addView(seekGravity, sliderParams())

        // Ползунок: Отскок
        tvBounceVal = addSliderRow(physicsCard, tr.bounceTitle)
        seekBounce = SeekBar(this).apply { max = 100; styleNeonSeekBar(this) }
        physicsCard.addView(seekBounce, sliderParams())

        // Ползунок: Среда / Затухание
        tvDampingVal = addSliderRow(physicsCard, tr.dampingTitle)
        seekDamping = SeekBar(this).apply { max = 200; styleNeonSeekBar(this) }
        physicsCard.addView(seekDamping, sliderParams())

        // Ползунок: Порог тряски
        tvShakeVal = addSliderRow(physicsCard, tr.shakeTitle)
        seekShake = SeekBar(this).apply { max = 250; styleNeonSeekBar(this) }
        physicsCard.addView(seekShake, sliderParams(isLast = true))

        root.addView(physicsCard, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(16) })

        // 4. Кнопка настроек языка внизу (стеклянная)
        val btnSettingsBottom = TextView(this).apply {
            text = tr.settingsBtn
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colorTextPrimary)
            gravity = Gravity.CENTER
            background = makeGlassCardBackground().apply { cornerRadius = dp(16).toFloat() }
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setOnClickListener { showLanguageSettingsDialog() }
        }
        root.addView(btnSettingsBottom, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        scrollView.addView(root)
        setContentView(scrollView)

        setupSeekBars()
        loadCurrentValuesToUI()
        refreshAllPresetChips()
    }

    private fun makeGlassCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = makeGlassCardBackground()
        setPadding(dp(18), dp(18), dp(18), dp(18))
    }

    private fun makeCardSectionLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 11f
        typeface = Typeface.DEFAULT_BOLD
        letterSpacing = 0.08f
        setTextColor(colorTextSecondary)
        setPadding(0, 0, 0, dp(8))
    }

    private fun addSliderRow(parent: LinearLayout, title: String): TextView {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(6))
        }

        val label = TextView(this).apply {
            text = title
            textSize = 15f
            setTextColor(colorTextPrimary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val badge = TextView(this).apply {
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colorNeonCyan)
            background = makeValueBadgeBackground()
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }

        row.addView(label)
        row.addView(badge)
        parent.addView(row)
        return badge
    }

    private fun sliderParams(isLast: Boolean = false) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply {
        bottomMargin = if (isLast) dp(4) else dp(16)
    }

    private fun setupSeekBars() {
        seekGravity.setOnSeekBarChangeListener(simpleSeekListener { p ->
            val value = (p - 150) / 10f
            tvGravityVal.text = "%.1f".format(value)
            prefs.edit().putFloat("gravity", value).apply()
            clearActivePreset()
        })

        seekBounce.setOnSeekBarChangeListener(simpleSeekListener { p ->
            val value = p / 100f
            tvBounceVal.text = "%.2f".format(value)
            prefs.edit().putFloat("bounce", value).apply()
            clearActivePreset()
        })

        seekDamping.setOnSeekBarChangeListener(simpleSeekListener { p ->
            val value = 0.80f + (p / 1000f)
            tvDampingVal.text = "%.3f".format(value)
            prefs.edit().putFloat("damping", value).apply()
            clearActivePreset()
        })

        seekShake.setOnSeekBarChangeListener(simpleSeekListener { p ->
            val value = 5.0f + (p / 10f)
            tvShakeVal.text = "%.1f".format(value)
            prefs.edit().putFloat("shake_threshold", value).apply()
            clearActivePreset()
        })
    }

    private fun clearActivePreset() {
        if (activePresetName != null) {
            activePresetName = null
            refreshAllPresetChips()
        }
    }

    private fun loadCurrentValuesToUI() {
        val g = safeGetFloat("gravity", 9.8f)
        val b = safeGetFloat("bounce", 0.60f)
        val d = safeGetFloat("damping", 0.99f)
        val s = safeGetFloat("shake_threshold", 15.0f)
        val dt = safeGetBoolean("enable_drag_throw", true)

        seekGravity.progress = ((g * 10f) + 150).toInt().coerceIn(0, 400)
        seekBounce.progress = (b * 100f).toInt().coerceIn(0, 100)
        seekDamping.progress = ((d - 0.80f) * 1000f).toInt().coerceIn(0, 200)
        seekShake.progress = ((s - 5.0f) * 10f).toInt().coerceIn(0, 250)
        switchDragThrow.isChecked = dt

        tvGravityVal.text = "%.1f".format(g)
        tvBounceVal.text = "%.2f".format(b)
        tvDampingVal.text = "%.3f".format(d)
        tvShakeVal.text = "%.1f".format(s)
    }

    private fun applyPreset(preset: PhysicsPreset) {
        activePresetName = preset.name
        prefs.edit()
            .putFloat("gravity", preset.gravity)
            .putFloat("bounce", preset.bounce)
            .putFloat("damping", preset.damping)
            .putFloat("shake_threshold", preset.shake)
            .putBoolean("enable_drag_throw", preset.dragThrow)
            .apply()

        loadCurrentValuesToUI()
        refreshAllPresetChips()
        Toast.makeText(this, tr.presetApplied.format(preset.name), Toast.LENGTH_SHORT).show()
    }

    private fun showLanguageSettingsDialog() {
        val currentSaved = try {
            prefs.getString("app_language", "system") ?: "system"
        } catch (_: Throwable) {
            "system"
        }

        val labels = supportedLanguages.map { (code, name) ->
            if (code == "system") tr.systemLang else (name ?: code)
        }.toTypedArray()

        val checkedIndex = supportedLanguages.indexOfFirst { it.first == currentSaved }.coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle(tr.settingsTitle)
            .setSingleChoiceItems(labels, checkedIndex) { dialog, which ->
                val selectedCode = supportedLanguages[which].first
                prefs.edit().putString("app_language", selectedCode).apply()
                dialog.dismiss()
                buildUI()
            }
            .setNegativeButton(tr.cancel, null)
            .show()
    }

    private fun showSavePresetDialog() {
        val input = EditText(this).apply {
            hint = tr.presetNameHint
            setPadding(dp(20), dp(14), dp(20), dp(14))
        }
        AlertDialog.Builder(this)
            .setTitle(tr.newPresetTitle)
            .setView(input)
            .setPositiveButton(tr.save) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    val preset = PhysicsPreset(
                        name = name,
                        gravity = safeGetFloat("gravity", 9.8f),
                        bounce = safeGetFloat("bounce", 0.60f),
                        damping = safeGetFloat("damping", 0.99f),
                        shake = safeGetFloat("shake_threshold", 15.0f),
                        dragThrow = safeGetBoolean("enable_drag_throw", true),
                        isCustom = true
                    )
                    saveCustomPreset(preset)
                    activePresetName = preset.name
                    refreshAllPresetChips()
                }
            }
            .setNegativeButton(tr.cancel, null)
            .show()
    }

    private fun getCustomPresets(): MutableList<PhysicsPreset> {
        val list = mutableListOf<PhysicsPreset>()
        val raw = try {
            prefs.getString("custom_presets", "[]") ?: "[]"
        } catch (_: Throwable) {
            "[]"
        }
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    PhysicsPreset(
                        name = obj.getString("name"),
                        gravity = obj.getDouble("gravity").toFloat(),
                        bounce = obj.getDouble("bounce").toFloat(),
                        damping = obj.optDouble("damping", 0.99).toFloat(),
                        shake = obj.getDouble("shake").toFloat(),
                        dragThrow = obj.optBoolean("dragThrow", true),
                        isCustom = true
                    )
                )
            }
        } catch (_: Throwable) {}
        return list
    }

    private fun saveCustomPreset(preset: PhysicsPreset) {
        val list = getCustomPresets()
        list.removeAll { it.name == preset.name }
        list.add(preset)
        writeCustomPresets(list)
    }

    private fun deleteCustomPreset(name: String) {
        val list = getCustomPresets()
        list.removeAll { it.name == name }
        writeCustomPresets(list)
        if (activePresetName == name) activePresetName = null
        refreshAllPresetChips()
    }

    private fun writeCustomPresets(list: List<PhysicsPreset>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().apply {
                put("name", p.name)
                put("gravity", p.gravity.toDouble())
                put("bounce", p.bounce.toDouble())
                put("damping", p.damping.toDouble())
                put("shake", p.shake.toDouble())
                put("dragThrow", p.dragThrow)
            })
        }
        prefs.edit().putString("custom_presets", arr.toString()).apply()
    }

    private fun refreshAllPresetChips() {
        builtInPresetsContainer.removeAllViews()
        getBuiltInPresets().forEach { preset ->
            builtInPresetsContainer.addView(makePresetChip(preset))
        }

        customPresetsContainer.removeAllViews()
        val list = getCustomPresets()
        if (list.isEmpty()) {
            customPresetsContainer.addView(TextView(this).apply {
                text = tr.noCustomPresets
                textSize = 13f
                setTextColor(colorTextSecondary)
                setPadding(dp(4), dp(8), dp(4), dp(8))
            })
        } else {
            list.forEach { preset ->
                customPresetsContainer.addView(makePresetChip(preset))
            }
        }
    }

    private fun makePresetChip(preset: PhysicsPreset): TextView {
        val isActive = preset.name == activePresetName
        return TextView(this).apply {
            text = preset.name
            textSize = 14f
            typeface = if (isActive) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            setTextColor(if (isActive) Color.WHITE else colorTextPrimary)
            gravity = Gravity.CENTER
            background = makeChipBackground(isActive, preset.isCustom)
            setPadding(dp(18), dp(10), dp(18), dp(10))

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(10) }

            setOnClickListener { applyPreset(preset) }

            if (preset.isCustom) {
                setOnLongClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle(tr.deleteTitle)
                        .setMessage(tr.deleteConfirm.format(preset.name))
                        .setPositiveButton(tr.delete) { _, _ -> deleteCustomPreset(preset.name) }
                        .setNegativeButton(tr.cancel, null)
                        .show()
                    true
                }
            }
        }
    }

    private fun simpleSeekListener(onChange: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
            if (fromUser) onChange(progress)
        }
        override fun onStartTrackingTouch(seekBar: SeekBar?) {}
        override fun onStopTrackingTouch(seekBar: SeekBar?) {}
    }
}
