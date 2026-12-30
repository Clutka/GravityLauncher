package com.clutka.gravitylauncher // <-- ПРОВЕРЬ И ОСТАВЬ СВОЙ PACKAGE ИЗ 1.2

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

data class PhysicsPreset(
    val name: String,
    val gravity: Float,
    val bounce: Float,
    val damping: Float,
    val shake: Float,
    val dragThrow: Boolean,
    val isCustom: Boolean = false
)

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences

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

    private val builtInPresets = listOf(
        PhysicsPreset("Обычный", 9.8f, 0.60f, 0.99f, 15.0f, true),
        PhysicsPreset("Луна", 1.6f, 0.70f, 0.995f, 15.0f, true),
        PhysicsPreset("Антигравитация", -5.0f, 0.60f, 0.99f, 15.0f, true),
        PhysicsPreset("Хаос", 20.0f, 0.95f, 1.00f, 10.0f, true),
        PhysicsPreset("Под водой", 2.0f, 0.15f, 0.90f, 18.0f, true)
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
            // Если вдруг что-то упадёт, покажем ошибку на экране вместо вылета
            val errorView = ScrollView(this).apply {
                setBackgroundColor(Color.BLACK)
                addView(TextView(this@MainActivity).apply {
                    text = "Ошибка запуска:\n\n${e.stackTraceToString()}"
                    setTextColor(Color.RED)
                    textSize = 13f
                    setPadding(30, 60, 30, 60)
                })
            }
            setContentView(errorView)
        }
    }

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
        val scrollView = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#121212"))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 60, 40, 80)
        }

        root.addView(TextView(this).apply {
            text = "GravityLauncher 1.3"
            textSize = 24f
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, 30)
        })

        // Встроенные пресеты
        root.addView(makeSectionTitle("Встроенные пресеты"))
        val builtInScroll = HorizontalScrollView(this)
        val builtInRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        builtInPresets.forEach { preset ->
            builtInRow.addView(makePresetButton(preset))
        }
        builtInScroll.addView(builtInRow)
        root.addView(builtInScroll)

        // Свои пресеты
        root.addView(makeSectionTitle("Свои пресеты (долгое нажатие — удалить)"))
        val customScroll = HorizontalScrollView(this)
        customPresetsContainer = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        customScroll.addView(customPresetsContainer)
        root.addView(customScroll)

        val btnSavePreset = Button(this).apply {
            text = "+ Сохранить текущие настройки как пресет"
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
            text = "Захват и бросок иконок пальцем"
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

        scrollView.addView(root)
        setContentView(scrollView)

        setupSeekBars()
        loadCurrentValuesToUI()
        refreshCustomPresetsUI()
    }

    private fun setupSeekBars() {
        seekGravity.setOnSeekBarChangeListener(simpleSeekListener { p ->
            val value = (p - 150) / 10f
            tvGravity.text = "Гравитация: %.1f".format(value)
            prefs.edit().putFloat("gravity", value).apply()
        })

        seekBounce.setOnSeekBarChangeListener(simpleSeekListener { p ->
            val value = p / 100f
            tvBounce.text = "Отскок: %.2f".format(value)
            prefs.edit().putFloat("bounce", value).apply()
        })

        seekDamping.setOnSeekBarChangeListener(simpleSeekListener { p ->
            val value = 0.80f + (p / 1000f)
            tvDamping.text = "Плавность / Среда (0.90 = вода): %.3f".format(value)
            prefs.edit().putFloat("damping", value).apply()
        })

        seekShake.setOnSeekBarChangeListener(simpleSeekListener { p ->
            val value = 5.0f + (p / 10f)
            tvShake.text = "Порог тряски: %.1f".format(value)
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

        tvGravity.text = "Гравитация: %.1f".format(g)
        tvBounce.text = "Отскок: %.2f".format(b)
        tvDamping.text = "Плавность / Среда (0.90 = вода): %.3f".format(d)
        tvShake.text = "Порог тряски: %.1f".format(s)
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
        Toast.makeText(this, "Пресет «${preset.name}» применён", Toast.LENGTH_SHORT).show()
    }

    private fun showSavePresetDialog() {
        val input = EditText(this).apply {
            hint = "Название пресета"
        }
        AlertDialog.Builder(this)
            .setTitle("Новый пресет")
            .setView(input)
            .setPositiveButton("Сохранить") { _, _ ->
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
            .setNegativeButton("Отмена", null)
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
                text = "Пока нет своих пресетов"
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
                        .setTitle("Удалить пресет?")
                        .setMessage("Удалить «${preset.name}»?")
                        .setPositiveButton("Удалить") { _, _ -> deleteCustomPreset(preset.name) }
                        .setNegativeButton("Отмена", null)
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
