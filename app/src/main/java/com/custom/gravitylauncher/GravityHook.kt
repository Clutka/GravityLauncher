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
                        parent.clipChildren, parent.clipToPadding,
                        parent.clipToOutline, parent.clipBounds?.let { Rect(it) }, parent.translationZ
                    )
                }
                parent.clipChildren = false
                parent.clipToPadding = false
                if (parent != root) {
                    if (parent.clipToOutline) parent.clipToOutline = false
                    if (parent.clipBounds != null) parent.clipBounds = null
                    val pName = parent.javaClass.name
                    if (pName.contains("Hotseat", true) || pName.contains("Dock", true)) {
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
            } catch (_: Throwable) {}
        }
        savedClipStates.clear()
    }

    private fun finishReturnAnimations() {
        val copy = activeAnimators.toList()
        activeAnimators.clear()
        for (a in copy) {
            try { if (a.isStarted || a.isRunning) a.end() } catch (_: Throwable) {}
        }
        if (!isGravityActive) restoreParentClippingAndZ()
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
                    item.vx = (item.vx + accelX * gravityScale * dt) * damping
                    item.vy = (item.vy + accelY * gravityScale * dt) * damping
                    item.x += item.vx * dt
                    item.y += item.vy * dt
                    item.rot += item.vRot * dt
                    item.vRot *= 0.97f

                    val worldX = item.startScreenX + item.x
                    val worldY = item.startScreenY + item.y

                    val maxWorldX = (screenWidth - item.width).coerceAtLeast(0f)
                    if (maxWorldX <= 0f) {
                        item.x = -item.startScreenX; item.vx = 0f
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

                    val maxWorldY = (bottomBound - item.height).coerceAtLeast(topBound)
                    if (maxWorldY <= topBound) {
                        item.y = topBound - item.startScreenY; item.vy = 0f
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
                resetIcons(false)
                return
            }
            handler.postDelayed(this, 16)
        }
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.android.launcher") return

        XposedHelpers.findAndHookMethod(Activity::class.java, "onResume", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                try {
                    val activity = param.thisObject as Activity
                    if (isLauncherActivity(activity)) {
                        currentActivity = activity
                        val decor = activity.window?.decorView
                        val dm = activity.resources.displayMetrics
                        screenWidth = if (decor != null && decor.width > 0) decor.width.toFloat() else dm.widthPixels.toFloat()
                        screenHeight = if (decor != null && decor.height > 0) decor.height.toFloat() else dm.heightPixels.toFloat()
                        if (sensorManager == null) {
                            sensorManager = activity.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
                        }
                        sensorManager?.unregisterListener(sensorListener)
                        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
                            sensorManager?.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_GAME)
                        }
                    }
                } catch (_: Throwable) {}
            }
        })

        XposedHelpers.findAndHookMethod(Activity::class.java, "onPause", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                try {
                    val activity = param.thisObject as Activity
                    if (activity == currentActivity) {
                        sensorManager?.unregisterListener(sensorListener)
                        if (isGravityActive) resetIcons(false) else finishReturnAnimations()
                        currentActivity = null
                    }
                } catch (_: Throwable) {}
            }
        })
    }

    private fun toggleGravity(activity: Activity) {
        activity.runOnUiThread {
            try {
                if (currentActivity != activity) return@runOnUiThread
                if (isGravityActive) {
                    activity.window.decorView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
                    resetIcons(true)
                } else if (startGravity(activity)) {
                    activity.window.decorView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
                }
            } catch (_: Throwable) {
                resetIcons(false)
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

        var minTop = 110f
        var maxBottom = screenHeight - 60f
        for (item in physicsItems) {
            if (item.startScreenY < minTop) minTop = item.startScreenY
            if (item.startScreenY + item.height > maxBottom) maxBottom = item.startScreenY + item.height
        }
        topBound = minTop.coerceAtLeast(0f)
        bottomBound = maxBottom.coerceAtMost(screenHeight)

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
        for (a in copy) {
            try { if (a.isStarted || a.isRunning) a.end() } catch (_: Throwable) {}
        }

        if (animate && physicsItems.isNotEmpty()) {
            val spring = OvershootInterpolator(1.2f)
            val batch = mutableListOf<ObjectAnimator>()
            for (item in physicsItems) {
                if (!item.view.isAttachedToWindow) {
                    item.view.translationX = item.origTx; item.view.translationY = item.origTy
                    item.view.translationZ = item.origTz; item.view.rotation = item.origRot
                    continue
                }
                val anim = ObjectAnimator.ofPropertyValuesHolder(
                    item.view,
                    PropertyValuesHolder.ofFloat(View.TRANSLATION_X, item.origTx),
                    PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, item.origTy),
                    PropertyValuesHolder.ofFloat(View.TRANSLATION_Z, item.origTz),
                    PropertyValuesHolder.ofFloat(View.ROTATION, item.origRot)
                ).apply {
                    duration = 450
                    interpolator = spring
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            activeAnimators.remove(this@apply)
                            if (activeAnimators.isEmpty() && !isGravityActive) restoreParentClippingAndZ()
                        }
                    })
                }
                batch.add(anim)
            }
            activeAnimators.addAll(batch)
            for (a in batch) a.start()
            if (activeAnimators.isEmpty()) restoreParentClippingAndZ()
        } else {
            for (item in physicsItems) {
                try {
                    item.view.translationX = item.origTx; item.view.translationY = item.origTy
                    item.view.translationZ = item.origTz; item.view.rotation = item.origRot
                } catch (_: Throwable) {}
            }
            restoreParentClippingAndZ()
        }
        physicsItems.clear()
    }

    private fun isExcluded(c: String): Boolean {
        return c.contains("Overlay", true) || c.contains("Outline", true) ||
            c.contains("Preview", true) || c.contains("Indicator", true) ||
            c.contains("Divider", true) || c.contains("Shadow", true) ||
            c.contains("Blur", true) || c.contains("Resize", true)
    }

    private fun isFolder(c: String): Boolean {
        return c.contains("FolderIcon", true) || c.contains("BigFolder", true) ||
            c.contains("LargeFolder", true) || c.contains("EnlargeFolder", true) ||
            c.contains("CustomFolder", true) || c.contains("OplusFolder", true)
    }

    private fun isWidget(view: View, c: String): Boolean {
        if (view is AppWidgetHostView) return true
        if (c.contains("Container", true) || c.contains("Layout", true) ||
            c.contains("Layer", true) || c.contains("Workspace", true) ||
            c.contains("Hotseat", true) || c.contains("Sheet", true) ||
            c.contains("Picker", true) || c.contains("Tray", true)
        ) return false
        return c.contains("WidgetHost", true) || c.contains("CardWidget", true) ||
            c.contains("CardHost", true) || c.contains("SeedlingCard", true) ||
            c.contains("WidgetView", true) || c.contains("AppWidget", true)
    }

    private fun collectItems(view: View) {
        if (view.visibility != View.VISIBLE || view.alpha < 0.1f) return
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        val w = view.width.toFloat()
        val h = view.height.toFloat()
        val c = view.javaClass.name
        val pName = view.parent?.javaClass?.name ?: ""
        val isGridChild = pName.contains("ShortcutAndWidgetContainer", true)

        if (!isExcluded(c) && w > 40f && h > 40f) {
            val onScreen = loc[0] >= -25 && loc[0] + w <= screenWidth + 25 &&
                loc[1] >= 40 && loc[1] + h <= screenHeight + 25
            if (onScreen) {
                val fitsLarge = w <= screenWidth * 0.98f && h <= screenHeight * 0.78f && (w * h) < (screenWidth * screenHeight * 0.72f)
                val fitsIcon = w < screenWidth * 0.45f && h < screenHeight * 0.25f
                val isF = fitsLarge && isFolder(c)
                val isW = fitsLarge && isWidget(view, c)
                val isG = fitsLarge && isGridChild
                val isI = fitsIcon && view.isClickable && (view is TextView || view is ImageView || c.contains("Bubble", true) || c.contains("Icon", true))
                if (isF || isW || isG || isI) {
                    val large = !fitsIcon || isW || isF
                    physicsItems.add(
                        PhysicsItem(
                            view, view.translationX, view.translationY, view.translationZ, view.rotation,
                            0f, 0f, ((Math.random() - 0.5) * 400).toFloat(), (Math.random() * -250).toFloat(),
                            0f, ((Math.random() - 0.5) * 180 * if (large) 0.35f else 1f).toFloat(),
                            if (large) 0.015f else 0.05f, loc[0].toFloat(), loc[1].toFloat(), w, h
                        )
                    )
                    return
                }
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) collectItems(view.getChildAt(i))
        }
    }
}
