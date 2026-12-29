package com.custom.gravitylauncher

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.app.Activity
import android.content.Context
import android.graphics.Rect
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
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
    private var lastHapticTime = 0L
    private var accelX = 0f
    private var accelY = 9.8f

    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val physicsItems = mutableListOf<PhysicsItem>()
    private val activeAnimators = mutableListOf<ObjectAnimator>()
    private val savedClipStates = LinkedHashMap<ViewGroup, ClipState>()
    private var screenWidth = 1080f
    private var screenHeight = 2400f
    private var topBound = 110f
    private var bottomBound = 2340f
    private var isRunning = false
    private var currentActivity: Activity? = null

    private data class ClipState(
        val clipChildren: Boolean,
        val clipToPadding: Boolean,
        val clipToOutline: Boolean,
        val clipBounds: Rect?
    )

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

    private fun isLauncherActivity(activity: Activity): Boolean {
        return activity.javaClass.name == "com.android.launcher.Launcher" ||
            activity.javaClass.simpleName == "Launcher"
    }

    private fun triggerBounceHaptic(speed: Float) {
        val now = System.currentTimeMillis()
        if (speed > 450f && now - lastHapticTime > 140) {
            lastHapticTime = now
            currentActivity?.window?.decorView?.performHapticFeedback(
                HapticFeedbackConstants.CLOCK_TICK,
                HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
            )
        }
    }

    private fun disableParentClipping(root: ViewGroup) {
        for (item in physicsItems) {
            var parent = item.view.parent
            while (parent is ViewGroup) {
                if (!savedClipStates.containsKey(parent)) {
                    savedClipStates[parent] = ClipState(
                        clipChildren = parent.clipChildren,
                        clipToPadding = parent.clipToPadding,
                        clipToOutline = parent.clipToOutline,
                        clipBounds = parent.clipBounds?.let { Rect(it) }
                    )
                }
                parent.clipChildren = false
                parent.clipToPadding = false
                if (parent != root) {
                    if (parent.clipToOutline) {
                        parent.clipToOutline = false
                    }
                    if (parent.clipBounds != null) {
                        parent.clipBounds = null
                    }
                }
                parent.invalidate()
                if (parent == root) break
                parent = parent.parent
            }
        }
    }

    private fun restoreParentClipping() {
        for ((group, state) in savedClipStates) {
            try {
                group.clipChildren = state.clipChildren
                group.clipToPadding = state.clipToPadding
                group.clipToOutline = state.clipToOutline
                group.clipBounds = state.clipBounds?.let { Rect(it) }
                group.invalidate()
            } catch (_: Throwable) {
            }
        }
        savedClipStates.clear()
    }

    private fun finishReturnAnimations() {
        val copy = activeAnimators.toList()
        activeAnimators.clear()
        for (animator in copy) {
            try {
                if (animator.isStarted || animator.isRunning) {
                    animator.end()
                }
            } catch (_: Throwable) {
            }
        }
        if (!isGravityActive) {
            restoreParentClipping()
        }
    }

    private val physicsRunnable = object : Runnable {
        override fun run() {
            if (!isGravityActive || currentActivity == null) {
                isRunning = false
                return
            }

            try {
                val dt = 0.032f
                val gravityScale = 220f
                val bounce = 0.55f
                val damping = 0.985f

                for (item in physicsItems) {
                    if (!item.view.isAttachedToWindow) continue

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
                        triggerBounceHaptic(abs(item.vx))
                        item.vx = abs(item.vx) * bounce
                        item.vRot += item.vy * 0.05f
                    } else if (worldX + item.width > screenWidth) {
                        item.x = screenWidth - item.width - item.startScreenX
                        triggerBounceHaptic(abs(item.vx))
                        item.vx = -abs(item.vx) * bounce
                        item.vRot -= item.vy * 0.05f
                    }

                    // Верхний и нижний края экрана
                    if (worldY < topBound) {
                        item.y = topBound - item.startScreenY
                        triggerBounceHaptic(abs(item.vy))
                        item.vy = abs(item.vy) * bounce
                    } else if (worldY + item.height > bottomBound) {
                        item.y = bottomBound - item.height - item.startScreenY
                        triggerBounceHaptic(abs(item.vy))
                        item.vy = -abs(item.vy) * bounce
                        item.vx *= 0.90f
                        item.vRot += item.vx * 0.04f
                    }

                    item.view.translationX = item.origTx + item.x
                    item.view.translationY = item.origTy + item.y
                    item.view.rotation = item.origRot + item.rot
                }
            } catch (_: Throwable) {
                resetIcons(animate = false)
                return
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
                    try {
                        val activity = param.thisObject as Activity
                        if (isLauncherActivity(activity)) {
                            currentActivity = activity
                            val decor = activity.window?.decorView
                            val dm = activity.resources.displayMetrics
                            screenWidth = if (decor != null && decor.width > 0) {
                                decor.width.toFloat()
                            } else {
                                dm.widthPixels.toFloat()
                            }
                            screenHeight = if (decor != null && decor.height > 0) {
                                decor.height.toFloat()
                            } else {
                                dm.heightPixels.toFloat()
                            }

                            if (sensorManager == null) {
                                sensorManager = activity.applicationContext
                                    .getSystemService(Context.SENSOR_SERVICE) as? SensorManager
                            }
                            sensorManager?.unregisterListener(sensorListener)
                            val accel = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                            if (accel != null) {
                                sensorManager?.registerListener(
                                    sensorListener,
                                    accel,
                                    SensorManager.SENSOR_DELAY_GAME
                                )
                            }
                        }
                    } catch (_: Throwable) {
                    }
                }
            }
        )

        XposedHelpers.findAndHookMethod(
            Activity::class.java,
            "onPause",
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    try {
                        val activity = param.thisObject as Activity
                        if (activity == currentActivity) {
                            sensorManager?.unregisterListener(sensorListener)
                            if (isGravityActive) {
                                resetIcons(animate = false)
                            } else {
                                finishReturnAnimations()
                            }
                            currentActivity = null
                        }
                    } catch (_: Throwable) {
                    }
                }
            }
        )
    }

    private fun toggleGravity(activity: Activity) {
        activity.runOnUiThread {
            try {
                if (currentActivity != activity) return@runOnUiThread
                if (isGravityActive) {
                    activity.window.decorView.performHapticFeedback(
                        HapticFeedbackConstants.LONG_PRESS,
                        HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
                    )
                    resetIcons(animate = true)
                } else if (startGravity(activity)) {
                    activity.window.decorView.performHapticFeedback(
                        HapticFeedbackConstants.LONG_PRESS,
                        HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
                    )
                }
            } catch (_: Throwable) {
                resetIcons(animate = false)
            }
        }
    }

    private fun startGravity(activity: Activity): Boolean {
        val root = activity.window?.decorView as? ViewGroup ?: return false
        finishReturnAnimations()

        if (root.width > 0 && root.height > 0) {
            screenWidth = root.width.toFloat()
            screenHeight = root.height.toFloat()
        }

        physicsItems.clear()
        collectIcons(root)
        if (physicsItems.isEmpty()) return false

        var minIconTop = 110f
        var maxIconBottom = screenHeight - 60f
        for (item in physicsItems) {
            if (item.startScreenY < minIconTop) {
                minIconTop = item.startScreenY
            }
            val itemBottom = item.startScreenY + item.height
            if (itemBottom > maxIconBottom) {
                maxIconBottom = itemBottom
            }
        }
        topBound = minIconTop.coerceAtLeast(0f)
        bottomBound = maxIconBottom.coerceAtMost(screenHeight)

        disableParentClipping(root)
        isGravityActive = true
        if (!isRunning) {
            isRunning = true
            handler.post(physicsRunnable)
        }
        return true
    }

    private fun resetIcons(animate: Boolean) {
        isGravityActive = false
        isRunning = false
        handler.removeCallbacks(physicsRunnable)

        val copy = activeAnimators.toList()
        activeAnimators.clear()
        for (animator in copy) {
            try {
                if (animator.isStarted || animator.isRunning) {
                    animator.end()
                }
            } catch (_: Throwable) {
            }
        }

        if (animate && physicsItems.isNotEmpty()) {
            val springInterpolator = OvershootInterpolator(1.2f)
            val batch = mutableListOf<ObjectAnimator>()
            for (item in physicsItems) {
                if (!item.view.isAttachedToWindow) {
                    item.view.translationX = item.origTx
                    item.view.translationY = item.origTy
                    item.view.rotation = item.origRot
                    continue
                }
                val animator = ObjectAnimator.ofPropertyValuesHolder(
                    item.view,
                    PropertyValuesHolder.ofFloat(View.TRANSLATION_X, item.origTx),
                    PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, item.origTy),
                    PropertyValuesHolder.ofFloat(View.ROTATION, item.origRot)
                ).apply {
                    duration = 450
                    interpolator = springInterpolator
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            activeAnimators.remove(this@apply)
                            if (activeAnimators.isEmpty() && !isGravityActive) {
                                restoreParentClipping()
                            }
                        }
                    })
                }
                batch.add(animator)
            }
            activeAnimators.addAll(batch)
            for (animator in batch) {
                animator.start()
            }
            if (activeAnimators.isEmpty()) {
                restoreParentClipping()
            }
        } else {
            for (item in physicsItems) {
                try {
                    item.view.translationX = item.origTx
                    item.view.translationY = item.origTy
                    item.view.rotation = item.origRot
                } catch (_: Throwable) {
                }
            }
            restoreParentClipping()
        }
        physicsItems.clear()
    }

    private fun collectIcons(view: View) {
        if (view.visibility != View.VISIBLE || view.alpha < 0.1f) return

        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        val w = view.width.toFloat()
        val h = view.height.toFloat()

        if (w > 40f && h > 40f && w < screenWidth * 0.45f && h < screenHeight * 0.25f) {
            val onScreen = loc[0] >= -15 && loc[0] + w <= screenWidth + 15 &&
                loc[1] >= 60 && loc[1] + h <= screenHeight + 15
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
