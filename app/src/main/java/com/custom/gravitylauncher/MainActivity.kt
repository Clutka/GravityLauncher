@file:Suppress("DEPRECATION", "WorldReadableFiles")

package com.custom.gravitylauncher

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private var worldReadableOk = false

    private lateinit var sbGravity: SeekBar
    private lateinit var tvGravity: TextView
    private lateinit var sbBounce: SeekBar
    private lateinit var tvBounce: TextView
    private lateinit var sbShake: SeekBar
    private lateinit var tvShake: TextView
    private lateinit var swCollide: Switch
    private lateinit var swAntiGrav: Switch
    private lateinit var swHaptic: Switch

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        prefs = try {
            val p = getSharedPreferences("gravity_prefs", Context.MODE_WORLD_READABLE)
            worldReadableOk = true
            p
        } catch (_: SecurityException) {
            worldReadableOk = false
            getSharedPreferences("gravity_prefs", Context.MODE_PRIVATE)
        }

        window.statusBarColor = Color.parseColor("#121212")
        window.navigationBarColor = Color.parseColor("#121212")

        val dp = resources.displayMetrics.density
        fun Int.dp() = (this * dp).toInt()

        val root = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#121212"))
            isFillViewport = true
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20.dp(), 28.dp(), 20.dp(), 32.dp())
        }
        root.addView(container)

        // Заголовок
        container.addView(TextView(this).apply {
            text = "GravityLauncher"
            textSize = 26f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        })

        container.addView(TextView(this).apply {
            text = if (worldReadableOk) {
                "Модуль активен • изменения применяются сразу"
            } else {
                "Активируй модуль в LSPosed / Vector и перезапусти лаунчер"
            }
            textSize = 13f
            setTextColor(if (worldReadableOk) Color.parseColor("#4CAF50") else Color.parseColor("#FF9800"))
            setPadding(0, 4.dp(), 0, 20.dp())
        })

        // Пресеты
        container.addView(sectionTitle("Пресеты физики", dp))
        val presetRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, 8.dp())
        }
        val presetRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, 16.dp())
        }

        fun presetBtn(label: String, onClick: () -> Unit): Button {
            return Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 13f
                setTextColor(Color.WHITE)
                background = roundedBg("#262626", 12 * dp)
                layoutParams = LinearLayout.LayoutParams(0, 44.dp(), 1f).apply {
                    setMargins(4.dp(), 0, 4.dp(), 0)
                }
                setOnClickListener {
                    onClick()
                    Toast.makeText(this@MainActivity, "Пресет: $label", Toast.LENGTH_SHORT).show()
                }
            }
        }

        presetRow1.addView(presetBtn("Обычный") { applyPreset(100, 100, 50, false, false) })
        presetRow1.addView(presetBtn("Луна") { applyPreset(22, 130, 50, false, false) })
        presetRow2.addView(presetBtn("Антигравитация") { applyPreset(100, 100, 50, true, false) })
        presetRow2.addView(presetBtn("Хаос") { applyPreset(170, 160, 50, false, true) })

        container.addView(presetRow1)
        container.addView(presetRow2)

        // Ползунки
        val slidersCard = card(dp)
        container.addView(sectionTitle("Параметры", dp))
        container.addView(slidersCard)

        val (gTv, gSb) = addSlider(slidersCard, "Сила гравитации", 250, dp) { progress ->
            val v = progress.coerceAtLeast(10)
            prefs.edit().putInt("gravity", v).apply()
            "$v%"
        }
        tvGravity = gTv; sbGravity = gSb

        val (bTv, bSb) = addSlider(slidersCard, "Отскок (упругость)", 180, dp) { progress ->
            prefs.edit().putInt("bounce", progress).apply()
            "$progress%"
        }
        tvBounce = bTv; sbBounce = bSb

        val (sTv, sSb) = addSlider(slidersCard, "Чувствительность тряски", 100, dp) { progress ->
            prefs.edit().putInt("shake", progress).apply()
            "$progress%"
        }
        tvShake = sTv; sbShake = sSb

        // Переключатели
        val switchCard = card(dp)
        container.addView(sectionTitle("Режимы", dp))
        container.addView(switchCard)

        swCollide = addSwitch(switchCard, "Столкновения иконок", "Иконки отталкиваются и не заезжают друг на друга", dp) {
            prefs.edit().putBoolean("collide", it).apply()
        }
        swAntiGrav = addSwitch(switchCard, "Антигравитация", "Иконки падают вверх к потолку", dp) {
            prefs.edit().putBoolean("antigrav", it).apply()
        }
        swHaptic = addSwitch(switchCard, "Вибрация (Haptic)", "Отклик при встряхивании и ударах", dp) {
            prefs.edit().putBoolean("haptic", it).apply()
        }

        // Кнопка сброса
        container.addView(Button(this).apply {
            text = "Сбросить по умолчанию"
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.parseColor("#FF6B6B"))
            background = roundedBg("#221818", 12 * dp)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                48.dp()
            ).apply { topMargin = 20.dp() }
            setOnClickListener {
                applyPreset(100, 100, 50, false, false)
                swHaptic.isChecked = true
                prefs.edit().putBoolean("haptic", true).apply()
                Toast.makeText(this@MainActivity, "Настройки сброшены", Toast.LENGTH_SHORT).show()
            }
        })

        setContentView(root)
        syncUiFromPrefs()
    }

    private fun applyPreset(grav: Int, bounce: Int, shake: Int, anti: Boolean, collide: Boolean) {
        prefs.edit()
            .putInt("gravity", grav)
            .putInt("bounce", bounce)
            .putInt("shake", shake)
            .putBoolean("antigrav", anti)
            .putBoolean("collide", collide)
            .apply()
        syncUiFromPrefs()
    }

    private fun syncUiFromPrefs() {
        val g = prefs.getInt("gravity", 100)
        val b = prefs.getInt("bounce", 100)
        val s = prefs.getInt("shake", 50)
        sbGravity.progress = g
        tvGravity.text = "$g%"
        sbBounce.progress = b
        tvBounce.text = "$b%"
        sbShake.progress = s
        tvShake.text = "$s%"
        swCollide.isChecked = prefs.getBoolean("collide", false)
        swAntiGrav.isChecked = prefs.getBoolean("antigrav", false)
        swHaptic.isChecked = prefs.getBoolean("haptic", true)
    }

    private fun roundedBg(hex: String, radiusPx: Float): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(hex))
            cornerRadius = radiusPx
        }
    }

    private fun sectionTitle(text: String, dp: Float): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 14f
            setTextColor(Color.parseColor("#9E9E9E"))
            typeface = Typeface.DEFAULT_BOLD
            setPadding((4 * dp).toInt(), (10 * dp).toInt(), 0, (8 * dp).toInt())
        }
    }

    private fun card(dp: Float): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg("#1C1C1C", 16 * dp)
            setPadding((16 * dp).toInt(), (12 * dp).toInt(), (16 * dp).toInt(), (12 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (12 * dp).toInt() }
        }
    }

    private fun addSlider(
        parent: LinearLayout,
        title: String,
        max: Int,
        dp: Float,
        onChange: (Int) -> String
    ): Pair<TextView, SeekBar> {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (6 * dp).toInt(), 0, (2 * dp).toInt())
        }
        val tvTitle = TextView(this).apply {
            text = title
            textSize = 15f
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val tvVal = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.parseColor("#64B5F6"))
            typeface = Typeface.DEFAULT_BOLD
        }
        header.addView(tvTitle)
        header.addView(tvVal)
        parent.addView(header)

        val sb = SeekBar(this).apply {
            this.max = max
            setPadding((4 * dp).toInt(), (4 * dp).toInt(), (4 * dp).toInt(), (10 * dp).toInt())
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) tvVal.text = onChange(progress)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        parent.addView(sb)
        return tvVal to sb
    }

    private fun addSwitch(
        parent: LinearLayout,
        title: String,
        subtitle: String,
        dp: Float,
        onChange: (Boolean) -> Unit
    ): Switch {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (8 * dp).toInt(), 0, (8 * dp).toInt())
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        texts.addView(TextView(this).apply {
            text = title
            textSize = 15f
            setTextColor(Color.WHITE)
        })
        texts.addView(TextView(this).apply {
            text = subtitle
            textSize = 12f
            setTextColor(Color.parseColor("#9E9E9E"))
        })
        val sw = Switch(this).apply {
            setOnCheckedChangeListener { _, isChecked -> onChange(isChecked) }
        }
        row.addView(texts)
        row.addView(sw)
        parent.addView(row)
        return sw
    }
}
