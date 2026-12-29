package com.custom.gravitylauncher

import android.app.Activity
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import kotlin.math.abs
import kotlin.math.sqrt

class GravityHook : IXposedHookLoadPackage {

    private var isGravityActive = false
    private var sensorManager: SensorManager? = null
    private var lastShakeTime = 0L
    private var accelX = 0f
    private var accelY = 9.8f

    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val physicsItems = mutableListOf<PhysicsItem>()
    private var screenWidth = 1080f
    private var screenHeight = 2400f
    private var isRunning = false

    private data class PhysicsItem(
        val view: View,
        val origTx: Float,
        val origTy: Float,
        val origRot: Float,
        var x: Float,
        var y: Float,
        var vx: Float = 0f,
        var vy: Float = 0f,
        var rot: Float = 0f,
        var vRot: Float = 0f,
        val startScreenX: Float,
        val startScreenY: Float,
        val width: Float,
        val height: Float
    )

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val gx = event.values[0]
            val gy = event.values[1]
            val gz = event.values[2]

            accelX = -gx
            accelY = gy

            val magnitude = sqrt(gx * gx + gy * gy + gz * gz)
            val now = System.currentTimeMillis()
            if (magnitude > 22f && now - lastShakeTime > 1200) {
                lastShakeTime = now
                currentActivity?.let { toggleGravity(it) }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    private var currentActivity: Activity? = null

    private val physicsRunnable = object : Runnable {
        override fun run() {
            if (!isGravityActive) {
                isRunning = false
                return
            }

            val dt = 0.032f
            val gravityScale = 220f
            val bounce = 0.55f
            val damping = 0.985f

            for (item in physicsItems) {
                item.vx += accelX * gravityScale * dt
                item.vy += accelY * gravityScale * dt

                item.vx *= damping
                item.vy *= damping

                item.x += item.vx * dt
                item.y += item.vy * dt
                item.rot += item.vRot * dt
                item.vRot *= 0.97f

                val worldX = item.startScreenX + item.x
                val worldY = item.startScreenY + item.y

                // Левый и правый края экрана
                if (worldX < 0f) {
                    item.x = -item.startScreenX
                    item.vx = abs(item.vx) * bounce
                    item.vRot += item.vy * 0.05f
                } else if (worldX + item.width > screenWidth) {
                    item.x = screenWidth - item.width - item.startScreenX
                    item.vx = -abs(item.vx) * bounce
                    item.vRot -= item.vy * 0.05f
                }

                // Верхний и нижний края экрана
                if (worldY < 100f) {
                    item.y = 100f - item.startScreenY
                    item.vy = abs(item.vy) * bounce
                } else if (worldY + item.height > screenHeight - 120f) {
                    item.y = screenHeight - 120f - item.height - item.startScreenY
                    item.vy = -abs(item.vy) * bounce
                    item.vx *= 0.90f
                    item.vRot += item.vx * 0.04f
                }

                item.view.translationX = item.origTx + item.x
                item.view.translationY = item.origTy + item.y
                item.view.rotation = item.origRot + item.rot
            }

            handler.postDelayed(this, 16)
        }
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.android.launcher") return

        XposedHelpers.findAndHookMethod(
            Activity::class.java,
            "onResume",
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val activity = param.thisObject as Activity
                    if (activity.javaClass.name.contains("Launcher")) {
                        currentActivity = activity
                        val dm = activity.resources.displayMetrics
                        screenWidth = dm.widthPixels.toFloat()
                        screenHeight = dm.heightPixels.toFloat()

                        if (sensorManager == null) {
                            sensorManager = activity.getSystemService(Context.SENSOR_SERVICE) as SensorManager
                        }
                        val accel = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                        sensorManager?.registerListener(sensorListener, accel, SensorManager.SENSOR_DELAY_GAME)
                    }
                }
            }
        )

        XposedHelpers.findAndHookMethod(
            Activity::class.java,
            "onPause",
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val activity = param.thisObject as Activity
                    if (activity == currentActivity) {
                        sensorManager?.unregisterListener(sensorListener)
                        if (isGravityActive) {
                            resetIcons()
                        }
                    }
                }
            }
        )
    }

    private fun toggleGravity(activity: Activity) {
        activity.runOnUiThread {
            if (isGravityActive) {
                resetIcons()
            } else {
                startGravity(activity)
            }
        }
    }

    private fun startGravity(activity: Activity) {
        val root = activity.window.decorView as? ViewGroup ?: return
        physicsItems.clear()
        collectIcons(root)
        if (physicsItems.isEmpty()) return

        isGravityActive = true
        if (!isRunning) {
            isRunning = true
            handler.post(physicsRunnable)
        }
    }

    private fun resetIcons() {
        isGravityActive = false
        for (item in physicsItems) {
            item.view.animate()
                .translationX(item.origTx)
                .translationY(item.origTy)
                .rotation(item.origRot)
                .setDuration(300)
                .start()
        }
        physicsItems.clear()
    }

    private fun collectIcons(view: View) {
        if (view.visibility != View.VISIBLE || view.alpha < 0.1f) return

        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        val w = view.width.toFloat()
        val h = view.height.toFloat()

        // Отсеиваем невидимые и элементы за пределами текущего экрана
        if (w > 40f && h > 40f && w < screenWidth * 0.45f && h < screenHeight * 0.25f) {
            val onScreen = loc[0] >= -10 && loc[0] < screenWidth && loc[1] >= 80 && loc[1] < screenHeight - 40
            val className = view.javaClass.name
            val looksLikeIcon = view is TextView ||
                view is ImageView ||
                className.contains("Bubble", ignoreCase = true) ||
                className.contains("Icon", ignoreCase = true)

            if (onScreen && looksLikeIcon && view.isClickable) {
                physicsItems.add(
                    PhysicsItem(
                        view = view,
                        origTx = view.translationX,
                        origTy = view.translationY,
                        origRot = view.rotation,
                        x = 0f,
                        y = 0f,
                        vx = ((Math.random() - 0.5) * 400).toFloat(),
                        vy = (Math.random() * -250).toFloat(),
                        vRot = ((Math.random() - 0.5) * 180).toFloat(),
                        startScreenX = loc[0].toFloat(),
                        startScreenY = loc[1].toFloat(),
                        width = w,
                        height = h
                    )
                )
                return
            }
        }

        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collectIcons(view.getChildAt(i))
            }
        }
    }
}
