package com.custom.gravitylauncher

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.appwidget.AppWidgetHostView
import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RenderNode
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.view.Choreographer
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
import kotlin.math.pow
import kotlin.math.sqrt

class GravityHook : IXposedHookLoadPackage {

    private var isGravityActive = false
    private var isPaused = false
    private var isRunning = false
    private var isRefreshBoosted = false
    private var origRefreshRate = 0f
    private var sensorManager: SensorManager? = null
    private var lastShakeTime = 0L
    private var lastHapticTime = 0L
    private var lastFrameNanos = 0L
    private var accelX = 0f
    private var accelY = 9.8f

    private val physicsItems = mutableListOf<PhysicsItem>()
    private var overlayView: GravityOverlayView? = null
    private var returnAnimator: ValueAnimator? = null
    private var screenWidth = 1080f
    private var screenHeight = 2400f
    private var topBound = 110f
    private var bottomBound = 2340f
    private var currentActivity: Activity? = null

    private data class PhysicsItem(
        val view: View,
        val node: RenderNode,
        val origAlpha: Float,
        val scaleX: Float,
        val scaleY: Float,
        var x: Float = 0f,
        var y: Float = 0f,
        var vx: Float = 0f,
        var vy: Float = 0f,
        var rot: Float = 0f,
        var vRot: Float = 0f,
        var retX: Float = 0f,
        var retY: Float = 0f,
        var retRot: Float = 0f,
        val rotFactor: Float = 0.05f,
        val startX: Float,
        val startY: Float,
        val width: Float,
        val height: Float
    )

    private inner class GravityOverlayView(context: Context) : View(context) {
        init {
            isClickable = false
            isFocusable = false
            translationZ = 9999f
            elevation = 9999f
        }

        override fun onDraw(canvas: Canvas) {
            if (Build.VERSION.SDK_INT < 29 || !canvas.isHardwareAccelerated) return
            for (item in physicsItems) {
                canvas.save()
                canvas.translate(item.startX + item.x, item.startY + item.y)
                canvas.rotate(item.rot, item.width * 0.5f, item.height * 0.5f)
                if (item.scaleX != 1f || item.scaleY != 1f) {
                    canvas.scale(item.scaleX, item.scaleY)
                }
                canvas.drawRenderNode(item.node)
                canvas.restore()
            }
        }
    }

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val gx = event.values[0]
            val gy = event.values[1]
            val gz = event.values[2]
            accelX += (-gx - accelX) * 0.35f
            accelY += (gy - accelY) * 0.35f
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

    private fun boostRefreshRate(activity: Activity) {
        try {
            val w = activity.window ?: return
            val lp = w.attributes
            if (!isRefreshBoosted) {
                origRefreshRate = lp.preferredRefreshRate
            }
            val display = if (Build.VERSION.SDK_INT >= 30) {
                activity.display
            } else {
                @Suppress("DEPRECATION")
                activity.windowManager.defaultDisplay
            }
            var maxHz = 120f
            display?.supportedModes?.forEach { mode ->
                if (mode.refreshRate > maxHz) maxHz = mode.refreshRate
            }
            if (lp.preferredRefreshRate != maxHz) {
                lp.preferredRefreshRate = maxHz
                w.attributes = lp
            }
            isRefreshBoosted = true
        } catch (_: Throwable) {}
    }

    private fun restoreRefreshRate(activity: Activity?) {
        if (!isRefreshBoosted) return
        try {
            val w = activity?.window
            if (w != null) {
                val lp = w.attributes
                lp.preferredRefreshRate = origRefreshRate
                w.attributes = lp
            }
        } catch (_: Throwable) {}
        isRefreshBoosted = false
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

    private fun recordView(view: View): RenderNode? {
        if (Build.VERSION.SDK_INT < 29) return null
        val w = view.width
        val h = view.height
        if (w <= 0 || h <= 0) return null
        val node = RenderNode("gravity_item")
        node.setPosition(0, 0, w, h)
        node.alpha = view.alpha
        val rc = node.beginRecording(w, h)
        var ok = false
        try {
            if (view.clipToOutline) {
                try {
                    val outline = Outline()
                    view.outlineProvider?.getOutline(view, outline)
                    val rect = Rect()
                    if (outline.getRect(rect) && !rect.isEmpty) {
                        val r = outline.radius
                        if (r > 0f) {
                            val path = Path()
                            path.addRoundRect(
                                rect.left.toFloat(), rect.top.toFloat(),
                                rect.right.toFloat(), rect.bottom.toFloat(),
                                r, r, Path.Direction.CW
                            )
                            rc.clipPath(path)
                        } else {
                            rc.clipRect(rect)
                        }
                    }
                } catch (_: Throwable) {}
            }
            if (view.scrollX != 0 || view.scrollY != 0) {
                rc.translate(-view.scrollX.toFloat(), -view.scrollY.toFloat())
            }
            view.draw(rc)
            ok = true
        } catch (_: Throwable) {
        } finally {
            node.endRecording()
        }
        if (!ok) {
            node.discardDisplayList()
            return null
        }
        return node
    }

    private fun cleanupOverlayAndRestore() {
        stopLoop()
        val anim = returnAnimator
        returnAnimator = null
        if (anim != null && (anim.isStarted || anim.isRunning)) {
            try { anim.cancel() } catch (_: Throwable) {}
        }
        for (item in physicsItems) {
            try { item.view.alpha = item.origAlpha } catch (_: Throwable) {}
            try { if (Build.VERSION.SDK_INT >= 29) item.node.discardDisplayList() } catch (_: Throwable) {}
        }
        physicsItems.clear()
        val ov = overlayView
        overlayView = null
        if (ov != null) {
            try { (ov.parent as? ViewGroup)?.removeView(ov) } catch (_: Throwable) {}
        }
        restoreRefreshRate(currentActivity)
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isGravityActive || isPaused || currentActivity == null || overlayView == null) {
                isRunning = false
                return
            }
            try {
                val realDt = if (lastFrameNanos == 0L) {
                    0.0083f
                } else {
                    ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.033f)
                }
                lastFrameNanos = frameTimeNanos

                val dt = realDt * 2.0f
                val frameScale = realDt * 60f
                val gravityScale = 220f
                val bounce = 0.55f
                val damping = 0.985f.pow(frameScale)
                val rotDamping = 0.97f.pow(frameScale)
                val floorFriction = 0.90f.pow(frameScale)

                for (item in physicsItems) {
                    item.vx = (item.vx + accelX * gravityScale * dt) * damping
                    item.vy = (item.vy + accelY * gravityScale * dt) * damping
                    item.x += item.vx * dt
                    item.y += item.vy * dt
                    item.rot += item.vRot * dt
                    item.vRot *= rotDamping

                    val worldX = item.startX + item.x
                    val worldY = item.startY + item.y

                    val maxWorldX = (screenWidth - item.width).coerceAtLeast(0f)
                    if (maxWorldX <= 0f) {
                        item.x = 0f; item.vx = 0f
                    } else if (worldX < 0f) {
                        item.x = -item.startX
                        triggerBounceHaptic(abs(item.vx))
                        item.vx = abs(item.vx) * bounce
                        item.vRot += item.vy * item.rotFactor
                    } else if (worldX > maxWorldX) {
                        item.x = maxWorldX - item.startX
                        triggerBounceHaptic(abs(item.vx))
                        item.vx = -abs(item.vx) * bounce
                        item.vRot -= item.vy * item.rotFactor
                    }

                    val maxWorldY = (bottomBound - item.height).coerceAtLeast(topBound)
                    if (maxWorldY <= topBound) {
                        item.y = topBound - item.startY; item.vy = 0f
                    } else if (worldY < topBound) {
                        item.y = topBound - item.startY
                        triggerBounceHaptic(abs(item.vy))
                        item.vy = abs(item.vy) * bounce
                    } else if (worldY > maxWorldY) {
                        item.y = maxWorldY - item.startY
                        triggerBounceHaptic(abs(item.vy))
                        item.vy = -abs(item.vy) * bounce
                        item.vx *= floorFriction
                        item.vRot += item.vx * (item.rotFactor * 0.8f)
                    }
                }
                overlayView?.invalidate()
                Choreographer.getInstance().postFrameCallback(this)
            } catch (_: Throwable) {
                isRunning = false
            }
        }
    }

    private fun startLoop() {
        if (isRunning) return
        isRunning = true
        lastFrameNanos = 0L
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun stopLoop() {
        isRunning = false
        lastFrameNanos = 0L
        try { Choreographer.getInstance().removeFrameCallback(frameCallback) } catch (_: Throwable) {}
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.android.launcher") return

        XposedHelpers.findAndHookMethod(Activity::class.java, "onResume", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                try {
                    val activity = param.thisObject as Activity
                    if (isLauncherActivity(activity)) {
                        currentActivity = activity
                        isPaused = false
                        val decor = activity.window?.decorView as? ViewGroup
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
                        if (isGravityActive && overlayView != null && decor != null) {
                            if (overlayView?.parent !== decor) {
                                (overlayView?.parent as? ViewGroup)?.removeView(overlayView)
                                decor.addView(overlayView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                            }
                            overlayView?.bringToFront()
                            overlayView?.invalidate()
                            boostRefreshRate(activity)
                            startLoop()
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
                        isPaused = true
                        stopLoop()
                        restoreRefreshRate(activity)
                        sensorManager?.unregisterListener(sensorListener)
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
                    activity.window.decorView.performHapticFeedback(
                        HapticFeedbackConstants.LONG_PRESS,
                        HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
                    )
                    resetIcons(true)
                } else if (startGravity(activity)) {
                    activity.window.decorView.performHapticFeedback(
                        HapticFeedbackConstants.LONG_PRESS,
                        HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
                    )
                }
            } catch (_: Throwable) {}
        }
    }

    private fun startGravity(activity: Activity): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        val root = activity.window?.decorView as? ViewGroup ?: return false
        cleanupOverlayAndRestore()

        if (root.width > 0 && root.height > 0) {
            screenWidth = root.width.toFloat()
            screenHeight = root.height.toFloat()
        }
        val rootLoc = IntArray(2)
        root.getLocationOnScreen(rootLoc)

        collectItems(root, rootLoc)
        if (physicsItems.isEmpty()) return false

        var minTop = 110f
        var maxBottom = screenHeight - 60f
        for (item in physicsItems) {
            if (item.startY < minTop) minTop = item.startY
            if (item.startY + item.height > maxBottom) maxBottom = item.startY + item.height
        }
        topBound = minTop.coerceAtLeast(0f)
        bottomBound = maxBottom.coerceAtMost(screenHeight)

        val ov = GravityOverlayView(activity)
        root.addView(ov, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        ov.bringToFront()
        overlayView = ov

        for (item in physicsItems) {
            item.view.alpha = 0f
        }

        boostRefreshRate(activity)
        isGravityActive = true
        isPaused = false
        startLoop()
        return true
    }

    private fun resetIcons(animate: Boolean) {
        isGravityActive = false
        stopLoop()

        if (animate && physicsItems.isNotEmpty() && overlayView != null) {
            for (item in physicsItems) {
                item.retX = item.x
                item.retY = item.y
                item.retRot = item.rot
            }
            val prev = returnAnimator
            returnAnimator = null
            if (prev != null && (prev.isStarted || prev.isRunning)) {
                try { prev.cancel() } catch (_: Throwable) {}
            }
            returnAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 450L
                interpolator = OvershootInterpolator(1.2f)
                addUpdateListener { anim ->
                    val inv = 1f - (anim.animatedValue as Float)
                    for (item in physicsItems) {
                        item.x = item.retX * inv
                        item.y = item.retY * inv
                        item.rot = item.retRot * inv
                    }
                    overlayView?.invalidate()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        if (returnAnimator == animation) {
                            cleanupOverlayAndRestore()
                        }
                    }
                })
                start()
            }
        } else {
            cleanupOverlayAndRestore()
        }
    }

    private fun isHardContainer(c: String): Boolean {
        return c.endsWith("Workspace") || c.endsWith("Hotseat") ||
            c.endsWith("DragLayer") || c.endsWith("CellLayout") ||
            c.contains("ShortcutAndWidget", true) || c.endsWith("PagedView") ||
            c.endsWith("LauncherRootView") || c.contains("AllApps", true) ||
            c.contains("Recents", true) || c.contains("PageIndicator", true) ||
            c.contains("Scrim", true) || c.contains("ResizeFrame", true) ||
            c.contains("DragOutline", true)
    }

    private fun hasItemTag(view: View): Boolean {
        val t = view.tag?.javaClass?.name ?: return false
        return t.contains("ItemInfo", true) || t.contains("AppInfo", true) ||
            t.contains("ShortcutInfo", true) || t.contains("FolderInfo", true) ||
            t.contains("WidgetInfo", true) || t.contains("AppWidget", true) ||
            t.contains("CardWidget", true) || t.contains("CardInfo", true) ||
            t.contains("Seedling", true) || t.contains("LauncherAppWidget", true)
    }

    private fun collectItems(view: View, rootLoc: IntArray) {
        if (view === overlayView || view.visibility != View.VISIBLE || view.alpha < 0.1f) return
        val w = view.width.toFloat()
        val h = view.height.toFloat()
        val c = view.javaClass.name

        if (w > 40f && h > 40f && !isHardContainer(c)) {
            val sx = v
