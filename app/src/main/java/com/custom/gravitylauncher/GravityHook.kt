package com.custom.gravitylauncher

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.app.Activity
import android.appwidget.AppWidgetHostView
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
        val clipBounds: Rect?,
        val translationZ: Float
    )

    private data class PhysicsItem(
        val view: View,
        val origTx: Float,
        val origTy: Float,
        val origTz: Float,
        val origRot: Float,
        var x: Float,
        var y: Float,
        var vx: Float = 0f,
        var vy: Float = 0f,
        var rot: Float = 0f,
        var vRot: Float = 0f,
        val rotFactor: Float = 0.05f,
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

    private fun disableParentClippingAndElevate(root: ViewGroup) {
        for (item in physicsItems) {
            item.view.translationZ = item.origTz + 40f
            var parent = item.view.parent
            while (parent is ViewGroup) {
                if (!savedClipStates.containsKey(parent)) {
                    savedClipStates[parent] = ClipState(
                        clipChildren = parent.clipChildren,
                        clipToPadding = parent.clipToPadding,
                        clipToOutline = parent.clipToOutline,
                        clipBounds = parent.clipBounds?.let { Rect(it) },
                        translationZ = parent.translationZ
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
                    val pName = parent.javaClass.name
                    if (pName.contains("Hotseat", ignoreCase = true) ||
                        pName.contains("Dock", ignoreCase = true)
                    ) {
                        parent.translationZ = (savedClipStates[parent]?.translationZ ?: 0f) + 50f
                    }
                }
                parent.invalidate()
                if (parent == root) break
                parent = parent.parent
            }
        }
    }

    private fun restoreParentClippingAndZ() {
        for ((group, state) in savedClipStates) {
            try {
                group.clipChildren = state.clipChildren
                group.clipToPadding = state.clipToPadding
                group.clipToOutline = state.clipToOutline
                group.clipBounds = state.clipBounds?.let { Rect(it) }
                group.translationZ = state.translationZ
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
            restoreParentClippingAndZ()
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
                    val maxWorldX = (screenWidth - item.width).coerceAtLeast(0f)
                    if (maxWorldX <= 0f) {
                        item.x = -item.startScreenX
                        item.vx = 0f
                    } else if (worldX < 0f) {
                        item.x = -item.startScreenX
                        triggerBounceHaptic(abs(item.vx))
                        item.vx = abs(item.vx) * bounce
                        item.vRot += item.vy * item.rotFactor
                    } else if (worldX > maxWorldX) {
                        item.x = maxWorldX - item.startScreenX
                        triggerBounceHaptic(abs(item.vx))
                        item.vx = -abs(item.vx) * bounce
                        item.vRot -= item.vy * item.rotFactor
                    }

                    // Верхний и нижний края экрана
                    val maxWorldY = (bottomBound - item.height).coerceAtLeast(topBound)
                    if (maxWorldY <= topBound) {
                        item.y = topBound - item.startScreenY
                        item.vy = 0f
                    } else if (worldY < topBound) {
                        item.y = topBound - item.startScreenY
                        triggerBounceHaptic(abs(item.vy))
                        item.vy = abs(item.vy) * bounce
                    } else if (worldY > maxWorldY) {
                        item.y = maxWorldY - item.startScreenY
                        triggerBounceHaptic(abs(item.vy))
                        item.vy = -abs(item.vy) * bounce
                        item.vx *= 0.90f
                        item.vRot += item.vx * (item.rotFactor * 0.8f)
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
        collectItems(root)
        if (physicsItems.isEmpty()) return false

        var minItemTop = 110f
        var maxItemBottom = screenHeight - 60f
        for (item in physicsItems) {
            if (item.startScreenY < minItemTop) {
                minItemTop = item.startScreenY
            }
            val itemBottom = item.startScreenY + item.height
            if (itemBottom > maxItemBottom) {
                maxItemBottom = itemBottom
            }
        }
        topBound = minItemTop.coerceAtLeast(0f)
        bottomBound = maxItemBottom.coerceAtMost(screenHeight)

        disableParentClippingAndElevate(root)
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
                    item.view.translationZ = item.origTz
                    item.view.rotation = item.origRot
                    continue
                }
                val animator = ObjectAnimator.ofPropertyValuesHolder(
                    item.view,
                    PropertyValuesHolder.ofFloat(View.TRANSLATION_X, item.origTx),
                    PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, item.origTy),
                    PropertyValuesHolder.ofFloat(View.TRANSLATION_Z, item.origTz),
                    PropertyValuesHolder.ofFloat(View.ROTATION, item.origRot)
                ).apply {
                    duration = 450
                    interpolator = springInterpolator
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            activeAnimators.remove(this@apply)
                            if (activeAnimators.isEmpty() && !isGravityActive) {
                                restoreParentClippingAndZ()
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
                restoreParentClippingAndZ()
            }
        } else {
            for (item in physicsItems) {
                try {
                    item.view.translationX = item.origTx
                    item.view.translationY = item.origTy
                    item.view.translationZ = item.origTz
                    item.view.rotation = item.origRot
                } catch (_: Throwable) {
                }
            }
            restoreParentClippingAndZ()
        }
        physicsItems.clear()
    }

    private fun isExcludedStructuralView(className: String): Boolean {
        return className.contains("Overlay", ignoreCase = true) ||
            className.contains("Outline", ignoreCase = true) ||
            className.contains("Preview", ignoreCase = true) ||
            className.contains("Indicator", ignoreCase = true) ||
            className.contains("Divider", ignoreCase = true) ||
            className.contains("Shadow", ignoreCase = true) ||
            className.contains("Blur", ignoreCase = true) ||
            className.contains("Resize", ignoreCase = true)
    }

    private fun isFolderOrBigFolder(className: String): Boolean {
        return className.contains("FolderIcon", ignoreCase = true) ||
            className.contains("BigFolder", ignoreCase = true) ||
            className.contains("LargeFolder", ignoreCase = true) ||
            className.contains("EnlargeFolder", ignoreCase = true) ||
            className.contains("CustomFolder", ignoreCase = true) ||
            className.contains("OplusFolder", ignoreCase = true)
    }

    private fun isWidgetView(view: View, className: String): Boolean {
        if (view is AppWidgetHostView) return true
        if (className.contains("Container", ignoreCase = true) ||
            className.contains("Layout", ignoreCase = true) ||
            className.contains("Layer", ignoreCase = true) ||
            className.contains("Workspace", ignoreCase = true) ||
            className.contains("Hotseat", ignoreCase = true) ||
            className.contains("Sheet", ignoreCase = true) ||
            className.contains("Picker", ignoreCase = true) ||
            className.contains("Tray", ignoreCase = true)
        ) {
            return false
        }
        return className.contains("WidgetHost", ignoreCase = true) ||
            className.contains("CardWidget", ignoreCase = true) ||
            className.contains("CardHost", ignoreCase = true) ||
            className.contains("SeedlingCard", ignoreCase = true) ||
            className.contains("WidgetView", ignoreCase = true) ||
            className.contains("AppWidget", ignoreCase = true)
    }

    private fun collectItems(view: View) {
        if (view.visibility != View.VISIBLE || view.alpha < 0.1f) return

        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        val w = view.width.toFloat()
        val h = view.height.toFloat()
        val className = view.javaClass.name
        val parentName = view.parent?.javaClass?.name ?: ""
        val isGridChild = parentName.contains("ShortcutAndWidgetContainer", ignoreCase = true)

        if (!isExcludedStructuralView(className) && w > 40f && h > 40f) {
            val onScreen = loc[0] >= -25 && loc[0] + w <= screenWidth + 25 &&
                loc[1] >= 40 && lo
