package com.custom.gravitylauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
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
    val builtInTitle: String,
    val customTitle: String,
    val noCustomPresets: String,
    val savePresetBtn: String,
    val dragThrowSwitch: String,
    val gravityLabel: String,
    val bounceLabel: String,
    val dampingLabel: String,
    val shakeLabel: String,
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

    private lateinit var tvGravity: TextView
    private lateinit var tvBounce: TextView
    private lateinit var tvDamping: TextView
    private lateinit var tvShake: TextView

    private lateinit var customPresetsContainer: LinearLayout

    private val supportedLanguages = listOf(
        "system" to null, // Название подставится из текущего языка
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
                    setPadding(30, 60, 30, 60)
                })
            }
            setContentView(errorView)
        }
    }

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
            builtInTitle = "Встроенные пресеты",
            customTitle = "Свои пресеты (долгое нажатие — удалить)",
            noCustomPresets = "Пока нет своих пресетов",
            savePresetBtn = "+ Сохранить текущие настройки как пресет",
            dragThrowSwitch = "Захват и бросок иконок пальцем",
            gravityLabel = "Гравитация: %.1f",
            bounceLabel = "Отскок: %.2f",
            dampingLabel = "Плавность / Среда (0.90 = вода): %.3f",
            shakeLabel = "Порог тряски: %.1f",
            settingsBtn = "⚙ Настройки (Язык)",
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
            builtInTitle = "Вбудовані пресети",
            customTitle = "Свої пресети (довге натискання — видалити)",
            noCustomPresets = "Поки немає своїх пресетів",
            savePresetBtn = "+ Зберегти поточні налаштування як пресет",
            dragThrowSwitch = "Захоплення та кидок іконок пальцем",
            gravityLabel = "Гравітація: %.1f",
            bounceLabel = "Відскік: %.2f",
            dampingLabel = "Плавність / Середовище (0.90 = вода): %.3f",
            shakeLabel = "Поріг трясіння: %.1f",
            settingsBtn = "⚙ Налаштування (Мова)",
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
            builtInTitle = "Убудаваныя прэсеты",
            customTitle = "Свае прэсеты (доўгі націск — выдаліць)",
            noCustomPresets = "Пакуль няма сваіх прэсетаў",
            savePresetBtn = "+ Захаваць бягучыя налады як прэсет",
            dragThrowSwitch = "Захоп і кідок іконак пальцам",
            gravityLabel = "Гравітацыя: %.1f",
            bounceLabel = "Адскок: %.2f",
            dampingLabel = "Плыўнасць / Асяроддзе (0.90 = вада): %.3f",
            shakeLabel = "Парог трасення: %.1f",
            settingsBtn = "⚙ Налады (Мова)",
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
            builtInTitle = "Ajustes preestablecidos",
            customTitle = "Mis presets (mantén pulsado para borrar)",
            noCustomPresets = "Aún no hay presets propios",
            savePresetBtn = "+ Guardar configuración como preset",
            dragThrowSwitch = "Agarrar y lanzar iconos con el dedo",
            gravityLabel = "Gravedad: %.1f",
            bounceLabel = "Rebote: %.2f",
            dampingLabel = "Amortiguación (0.90 = agua): %.3f",
            shakeLabel = "Umbral de agitación: %.1f",
            settingsBtn = "⚙ Configuración (Idioma)",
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
            builtInTitle = "Preset predefiniti",
            customTitle = "I miei preset (tieni premuto per eliminare)",
            noCustomPresets = "Nessun preset personalizzato",
            savePresetBtn = "+ Salva impostazioni come preset",
            dragThrowSwitch = "Afferra e lancia le icone col dito",
            gravityLabel = "Gravità: %.1f",
            bounceLabel = "Rimbalzo: %.2f",
            dampingLabel = "Attrito / Mezzo (0.90 = acqua): %.3f",
            shakeLabel = "Soglia di scuotimento: %.1f",
            settingsBtn = "⚙ Impostazioni (Lingua)",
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
            builtInTitle = "Standard-Presets",
            customTitle = "Eigene Presets (lange drücken zum Löschen)",
            noCustomPresets = "Noch keine eigenen Presets",
            savePresetBtn = "+ Aktuelle Einstellungen als Preset speichern",
            dragThrowSwitch = "Icons mit dem Finger greifen & werfen",
            gravityLabel = "Schwerkraft: %.1f",
            bounceLabel = "Abprall: %.2f",
            dampingLabel = "Dämpfung (0.90 = Wasser): %.3f",
            shakeLabel = "Schüttel-Schwelle: %.1f",
            settingsBtn = "⚙ Einstellungen (Sprache)",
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
            builtInTitle = "Préréglages intégrés",
            customTitle = "Mes préréglages (appui long pour supprimer)",
            noCustomPresets = "Aucun préréglage personnalisé",
            savePresetBtn = "+ Enregistrer comme préréglage",
            dragThrowSwitch = "Saisir et lancer les icônes au doigt",
            gravityLabel = "Gravité : %.1f",
            bounceLabel = "Rebond : %.2f",
            dampingLabel = "Amortissement (0.90 = eau) : %.3f",
            shakeLabel = "Seuil de secousse : %.1f",
            settingsBtn = "⚙ Paramètres (Langue)",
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
            builtInTitle = "Predefinições",
            customTitle = "Minhas predefinições (segure para excluir)",
            noCustomPresets = "Nenhuma predefinição personalizada",
            savePresetBtn = "+ Salvar configurações como predefinição",
            dragThrowSwitch = "Arrastar e jogar ícones com o dedo",
            gravityLabel = "Gravidade: %.1f",
            bounceLabel = "Quique: %.2f",
            dampingLabel = "Amortecimento (0.90 = água): %.3f",
            shakeLabel = "Limite de agitação: %.1f",
            settingsBtn = "⚙ Configurações (Idioma)",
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
            builtInTitle = "Built-in presets",
            customTitle = "Custom presets (long press to delete)",
            noCustomPresets = "No custom presets yet",
            savePresetBtn = "+ Save current settings as preset",
            dragThrowSwitch = "Grab & throw icons with finger",
            gravityLabel = "Gravity: %.1f",
            bounceLabel = "Bounce: %.2f",
            dampingLabel = "Damping / Medium (0.90 = water): %.3f",
            shakeLabel = "Shake threshold: %.1f",
            settingsBtn = "⚙ Settings (Language)",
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

    private fun buildUI() {
        tr = getStrings(resolveLanguageCode())

        val scrollView = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#121212"))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 60, 40, 80)
        }

        root.addView(TextView(this).apply {
            text = "GravityLauncher 1.4"
            textSize = 24f
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, 30)
        })

        // Встроенные пресеты
        root.addView(makeSectionTitle(tr.builtInTitle))
        val builtInScroll = HorizontalScrollView(this)
        val builtInRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        getBuiltInPresets().forEach { preset ->
            builtInRow.addView(makePresetButton(preset))
        }
        builtInScroll.addView(builtInRow)
        root.addView(builtInScroll)

        // Свои пресеты
        root.addView(makeSectionTitle(tr.customTitle))
        val customScroll = HorizontalScrollView(this)
        customPresetsContainer = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        customScroll.addView(customPresetsContainer)
        root.addView(customScroll)

        val btnSavePreset = Button(this).apply {
            text = tr.savePresetBtn
            setBackgroundColor(Color.parseColor("#2E7D32"))
            setTextColor(Color.WHITE)
            setOnClickListener { showSavePresetDialog() }
        }
        root.addView(btnSavePreset, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = 20; bottomMargin = 30 })

        // Тумблер захвата и броска
        switchDragThrow = Switch(this).apply {
            text = tr.dragThrowSwitch
            textSize = 16f
            setTextColor(Color.WHITE)
            isChecked = safeGetBoolean("enable_drag_throw", true)
            setPadding(0, 20, 0, 30)
            setOnCheckedChangeListener { _, isChecked ->
                prefs.edit().putBoolean("enable_drag_throw", isChecked).apply()
            }
        }
        root.addView(switchDragThrow)

        // Ползунки
        tvGravity = makeValueLabel()
        seekGravity = SeekBar(this).apply { max = 400 }
        root.addView(tvGravity)
        root.addView(seekGravity)

        tvBounce = makeValueLabel()
        seekBounce = SeekBar(this).apply { max = 100 }
        root.addView(tvBounce)
        root.addView(seekBounce)

        tvDamping = makeValueLabel()
        seekDamping = SeekBar(this).apply { max = 200 }
        root.addView(tvDamping)
        root.addView(seekDamping)

        tvShake = makeValueLabel()
        seekShake = SeekBar(this).apply { max = 250 }
        root.addView(tvShake)
        root.addView(seekShake)

        // Кнопка настроек (выбор языка) снизу
        val btnSettings = Button(this).apply {
            text = tr.settingsBtn
            setBackgroundColor(Color.parseColor("#2A2A2A"))
            setTextColor(Color.WHITE)
            setOnClickListener { showLanguageSettingsDialog() }
        }
        root.addView(btnSettings, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = 50 })

        scrollView.addView(root)
        setContentView(scrollView)

        setupSeekBars()
        loadCurrentValuesToUI()
        refreshCustomPresetsUI()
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

    private fun setupSeekBars() {
        seekGravity.setOnSeekBarChangeListener(simpleSeekListener { p ->
            val value = (p - 150) / 10f
            tvGravity.text = tr.gravityLabel.format(value)
            prefs.edit().putFloat("gravity", value).apply()
        })

        seekBounce.setOnSeekBarChangeListener(simpleSeekListener { p ->
            val value = p / 100f
            tvBounce.text = tr.bounceLabel.format(value)
            prefs.edit().putFloat("bounce", value).apply()
        })

        seekDamping.setOnSeekBarChangeListener(simpleSeekListener { p ->
            val value = 0.80f + (p / 1000f)
            tvDamping.text = tr.dampingLabel.format(value)
            prefs.edit().putFloat("damping", value).apply()
        })

        seekShake.setOnSeekBarChangeListener(simpleSeekListener { p ->
            val value = 5.0f + (p / 10f)
            tvShake.text = tr.shakeLabel.format(value)
            prefs.edit().putFloat("shake_threshold", value).apply()
        })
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

        tvGravity.text = tr.gravityLabel.format(g)
        tvBounce.text = tr.bounceLabel.format(b)
        tvDamping.text = tr.dampingLabel.format(d)
        tvShake.text = tr.shakeLabel.format(s)
    }

    private fun applyPreset(preset: PhysicsPreset) {
        prefs.edit()
            .putFloat("gravity", preset.gravity)
            .putFloat("bounce", preset.bounce)
            .putFloat("damping", preset.damping)
            .putFloat("shake_threshold", preset.shake)
            .putBoolean("enable_drag_throw", preset.dragThrow)
            .apply()

        loadCurrentValuesToUI()
        Toast.makeText(this, tr.presetApplied.format(preset.name), Toast.LENGTH_SHORT).show()
    }

    private fun showSavePresetDialog() {
        val input = EditText(this).apply {
            hint = tr.presetNameHint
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
                    refreshCustomPresetsUI()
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
        refreshCustomPresetsUI()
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

    private fun refreshCustomPresetsUI() {
        customPresetsContainer.removeAllViews()
        val list = getCustomPresets()
        if (list.isEmpty()) {
            customPresetsContainer.addView(TextView(this).apply {
                text = tr.noCustomPresets
                setTextColor(Color.GRAY)
                setPadding(10, 16, 10, 16)
            })
        } else {
            list.forEach { preset ->
                customPresetsContainer.addView(makePresetButton(preset))
            }
        }
    }

    private fun makePresetButton(preset: PhysicsPreset): Button {
        return Button(this).apply {
            text = preset.name
            setTextColor(Color.WHITE)
            setBackgroundColor(if (preset.isCustom) Color.parseColor("#1565C0") else Color.parseColor("#333333"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = 16 }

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

    private fun makeSectionTitle(title: String): TextView = TextView(this).apply {
        text = title
        textSize = 15f
        setTextColor(Color.LTGRAY)
        setPadding(0, 24, 0, 12)
    }

    private fun makeValueLabel(): TextView = TextView(this).apply {
        textSize = 15f
        setTextColor(Color.WHITE)
        gravity = Gravity.START
        setPadding(0, 24, 0, 8)
    }

    private fun simpleSeekListener(onChange: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
            if (fromUser) onChange(progress)
        }
        override fun onStartTrackingTouch(seekBar: SeekBar?) {}
        override fun onStopTrackingTouch(seekBar: SeekBar?) {}
    }
}
