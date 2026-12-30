package com.custom.gravitylauncher

import android.app.Activity
import android.app.Instrumentation
import android.appwidget.AppWidgetHostView
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RenderNode
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.SystemClock
import android.view.Choreographer
import android.view.MotionEvent
import android.view.Surface
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class GravityHook : IXposedHookLoadPackage {

    companion object {
        private const val TAG = "GravityLauncher"
        private const val SHAKE_THRESHOLD = 14.5f
        private const val SHAKE_WINDOW_MS = 900L
        private const val SHAKE_COOLDOWN_MS = 1200L
        private const val GRAVITY_SCALE = 260f
        private const val BOUNCE = 0.52f
        private const val FRICTION = 0.992f
        private const val ANGULAR_FRICTION = 0.96f
    }

    private var currentActivityRef: WeakReference<Activity>? = null
    private var controller: GravityController? = null

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName == "android" || lpparam.packageName == "com.android.systemui") return

        try {
            XposedHelpers.findAndHookMethod(
                Instrumentation::class.java,
                "callActivityOnResume",
                Activity::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val activity = param.args[0] as? Activity ?: return
                        attachIfLauncher(activity)
                    }
                }
            )

            XposedHelpers.findAndHookMethod(
                Instrumentation::class.java,
                "callActivityOnNewIntent",
                Activity::class.java,
                Intent::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val activity = param.args[0] as? Activity ?: return
                        if (controller?.isSameActivity(activity) == true && controller?.isActive == true) {
                            controller?.stop(animated = true)
                        }
                    }
                }
            )

            XposedHelpers.findAndHookMethod(
                Activity::class.java,
                "onWindowFocusChanged",
                Boolean::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val activity = param.thisObject as? Activity ?: return
                        val hasFocus = param.args[0] as? Boolean ?: return
                        if (hasFocus) {
                            attachIfLauncher(activity)
                        } else if (controller?.isSameActivity(activity) == true && controller?.isActive == true) {
                            controller?.stop(animated = false)
                        }
                    }
                }
            )

            XposedHelpers.findAndHookMethod(
                Activity::class.java,
                "onPause",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val activity = param.thisObject as? Activity ?: return
                        if (controller?.isSameActivity(activity) == true) {
                            controller?.onPause()
                        }
                    }
                }
            )
        } catch (t: Throwable) {
            XposedBridge.log("$TAG hook error: ${t.message}")
        }
    }

    private fun attachIfLauncher(activity: Activity) {
        val name = activity.javaClass.name.lowercase()
        val hasHomeCategory = activity.intent?.hasCategory(Intent.CATEGORY_HOME) == true
        val isHome = hasHomeCategory ||
            name.contains("launcher") ||
            name.contains("home") ||
            name.contains("workspace") ||
            name.contains("desktop") ||
            isHomePackage(activity)

        if (!isHome) return

        val current = currentActivityRef?.get()
        if (current !== activity || controller == null) {
            controller?.destroy()
            currentActivityRef = WeakReference(activity)
            controller = GravityController(activity)
        }
        controller?.onResume()
    }

    private fun isHomePackage(activity: Activity): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val defaultHome = activity.packageManager.resolveActivity(intent, 0)
            if (defaultHome?.activityInfo?.packageName == activity.packageName) return true
            val resolved = activity.packageManager.queryIntentActivities(intent, 0)
            resolved.any { it.activityInfo?.packageName == activity.packageName }
        } catch (_: Throwable) {
            false
        }
    }

    private class GravityBody(
        val originalView: View,
        val renderNode: RenderNode,
        val startX: Float,
        val startY: Float,
        val width: Float,
        val height: Float
    ) {
        var x = startX
        var y = startY
        var vx = 0f
        var vy = 0f
        var angle = 0f
        var angularVelocity = 0f
        var isDragged = false
    }

    private class GravityController(private val activity: Activity) : SensorEventListener {

        private val sensorManager = activity.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        private val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        private var sensorRegistered = false
        private var lastShakeTime = 0L
        private var shakeCount = 0
        private var lastToggleTime = 0L

        private var gx = 0f
        private var gy = 9.8f

        var isActive = false
            private set

        private var overlay: GravityOverlayView? = null
        private val bodies = mutableListOf<GravityBody>()

        fun isSameActivity(other: Activity): Boolean = activity === other

        fun onResume() {
            if (!sensorRegistered && accelerometer != null) {
                sensorManager?.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME)
                sensorRegistered = true
            }
        }

        fun onPause() {
            if (isActive) stop(animated = false)
            if (sensorRegistered) {
                sensorManager?.unregisterListener(this)
                sensorRegistered = false
            }
        }

        fun destroy() {
            onPause()
            removeOverlay()
        }

        override fun onSensorChanged(event: SensorEvent) {
            val rawX = event.values[0]
            val rawY = event.values[1]
            val rawZ = event.values[2]

            when (getDisplayRotation()) {
                Surface.ROTATION_0 -> {
                    gx = -rawX
                    gy = rawY
                }
                Surface.ROTATION_90 -> {
                    gx = rawY
                    gy = rawX
                }
                Surface.ROTATION_180 -> {
                    gx = rawX
                    gy = -rawY
                }
                Surface.ROTATION_270 -> {
                    gx = -rawY
                    gy = -rawX
                }
            }

            val totalAccel = sqrt(rawX * rawX + rawY * rawY + rawZ * rawZ)
            val linearAccel = abs(totalAccel - SensorManager.GRAVITY_EARTH)
            val now = SystemClock.uptimeMillis()

            if (linearAccel > SHAKE_THRESHOLD && now - lastToggleTime > SHAKE_COOLDOWN_MS) {
                if (now - lastShakeTime > SHAKE_WINDOW_MS) {
                    shakeCount = 1
                } else {
                    shakeCount++
                }
                lastShakeTime = now

                if (shakeCount >= 2) {
                    shakeCount = 0
                    lastToggleTime = now
                    activity.runOnUiThread {
                        if (isActive) stop(animated = true) else start()
                    }
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

        @Suppress("DEPRECATION")
        private fun getDisplayRotation(): Int {
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    activity.display?.rotation ?: Surface.ROTATION_0
                } else {
                    activity.windowManager.defaultDisplay.rotation
                }
            } catch (_: Throwable) {
                Surface.ROTATION_0
            }
        }

        private fun start() {
            if (isActive) return
            val decor = activity.window?.decorView as? ViewGroup ?: return
            val screenW = decor.width
            val screenH = decor.height
            if (screenW <= 0 || screenH <= 0) return

            val targets = collectTargetViews(decor, screenW, screenH)
            if (targets.isEmpty()) return

            bodies.clear()
            val decorLoc = IntArray(2)
            decor.getLocationOnScreen(decorLoc)

            for (view in targets) {
                val w = view.width
                val h = view.height
                if (w <= 0 || h <= 0) continue

                val loc = IntArray(2)
                view.getLocationOnScreen(loc)
                val x = (loc[0] - decorLoc[0]).toFloat()
                val y = (loc[1] - decorLoc[1]).toFloat()

                val node = captureRenderNode(view, w, h) ?: continue
                bodies.add(GravityBody(view, node, x, y, w.toFloat(), h.toFloat()))
            }

            if (bodies.isEmpty()) return

            for (b in bodies) {
                b.originalView.visibility = View.INVISIBLE
            }

            val ov = GravityOverlayView(activity, bodies, ::getGravityX, ::getGravityY) { clickedView ->
                stop(animated = false)
                clickedView.post {
                    try {
                        if (!clickedView.performClick()) {
                            clickedView.callOnClick()
                        }
                    } catch (_: Throwable) {
                    }
                }
            }
            ov.isForceDarkAllowed = false
            ov.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )

            decor.addView(ov)
            overlay = ov
            isActive = true
            ov.startLoop()
        }

        fun stop(animated: Boolean) {
            if (!isActive) return
            val ov = overlay
            if (animated && ov != null) {
                ov.animateReturn {
                    finishStop()
                }
            } else {
                finishStop()
            }
        }

        private fun finishStop() {
            isActive = false
            for (b in bodies) {
                b.originalView.visibility = View.VISIBLE
                try {
                    b.renderNode.discardDisplayList()
                } catch (_: Throwable) {
                }
            }
            bodies.clear()
            removeOverlay()
        }

        private fun removeOverlay() {
            val ov = overlay ?: return
            ov.stopLoop()
            (ov.parent as? ViewGroup)?.removeView(ov)
            overlay = null
        }

        private fun getGravityX(): Float = gx
        private fun getGravityY(): Float = gy

        private fun shouldUseHardwareNode(view: View): Boolean {
            if (view is AppWidgetHostView || view is ViewGroup) return true
            val cls = view.javaClass.name.lowercase()
            return cls.contains("folder") || cls.contains("widget")
        }

        private fun hasVisiblePixels(bmp: Bitmap): Boolean {
            val w = bmp.width
            val h = bmp.height
            val stepX = max(1, w / 8)
            val stepY = max(1, h / 8)
            var opaqueCount = 0
            var y = stepY / 2
            while (y < h) {
                var x = stepX / 2
                while (x < w) {
                    if (Color.alpha(bmp.getPixel(x, y)) > 20) {
                        opaqueCount++
                        if (opaqueCount >= 4) return true
                    }
                    x += stepX
                }
                y += stepY
            }
            return false
        }

        private fun captureHardwareNode(view: View, w: Int, h: Int): RenderNode? {
            return try {
                val node = RenderNode("gravity_hw_${view.id}")
                node.setPosition(0, 0, w, h)
                node.isForceDarkAllowed = false
                node.setUseCompositingLayer(true, null)
                val canvas = node.beginRecording(w, h)
                val save = canvas.save()
                try {
                    view.draw(canvas)
                } finally {
                    canvas.restoreToCount(save)
                    node.endRecording()
                }
                node
            } catch (_: Throwable) {
                null
            }
        }

        private fun captureRenderNode(view: View, w: Int, h: Int): RenderNode? {
            // Папки, виджеты и составные ViewGroup на всех прошивках (OxygenOS, HyperOS,
            // One UI, Pixel) часто используют HARDWARE-слои и блюр — снимаем через RenderNode.
            if (shouldUseHardwareNode(view)) {
                return captureHardwareNode(view, w, h)
            }

            // Для одиночных иконок — чистый ARGB_8888 Bitmap (100% защита от перекраски Force Dark)
            val bitmap: Bitmap? = try {
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.TRANSPARENT)
                val swCanvas = Canvas(bmp)
                val save = swCanvas.save()
                try {
                    view.draw(swCanvas)
                } finally {
                    swCanvas.restoreToCount(save)
                }
                if (hasVisiblePixels(bmp)) bmp else null
            } catch (_: Throwable) {
                null
            }

            if (bitmap != null) {
                return try {
                    val node = RenderNode("gravity_bmp_${view.id}")
                    node.setPosition(0, 0, w, h)
                    node.isForceDarkAllowed = false
                    val canvas = node.beginRecording(w, h)
                    try {
                        canvas.drawBitmap(bitmap, 0f, 0f, bitmapPaint)
                    } finally {
                        node.endRecording()
                    }
                    node
                } catch (_: Throwable) {
                    captureHardwareNode(view, w, h)
                }
            }

            return captureHardwareNode(view, w, h)
        }

        private fun collectTargetViews(root: ViewGroup, screenW: Int, screenH: Int): List<View> {
            val result = mutableListOf<View>()
            val visited = HashSet<View>()
            val density = activity.resources.displayMetrics.density
            val minSizePx = (30f * density).toInt().coerceAtLeast(36)

            fun isKnownItem(v: View): Boolean {
                if (v is AppWidgetHostView) return true
                val cls = v.javaClass.name.lowercase()
                if (cls.contains("bubbletextview") ||
                    cls.contains("foldericon") ||
                    cls.contains("folderview") ||
                    cls.contains("appicon") ||
                    cls.contains("iconview") ||
                    cls.contains("shortcutview") ||
                    cls.contains("shortcuticon") ||
                    cls.contains("itemicon") ||
                    cls.contains("launcherappwidget") ||
                    cls.contains("widgethostview") ||
                    cls.contains("workspaceicon") ||
                    cls.contains("workspaceitem") ||
                    cls.contains("desktopitem") ||
                    cls.contains("itemview")
                ) return true

                if (v is TextView) {
                    val drawables = v.compoundDrawablesRelative
                    val legacy = v.compoundDrawables
                    if (drawables.any { it != null } || legacy.any { it != null }) {
                        return true
                    }
                }
                return false
            }

            fun isVisibleOnScreen(v: View): Boolean {
                if (v.visibility != View.VISIBLE || v.alpha < 0.05f) return false
                if (v.width < minSizePx || v.height < minSizePx) return false
                if (v.width > screenW * 0.96f && v.height > screenH * 0.78f) return false
                val loc = IntArray(2)
                v.getLocationOnScreen(loc)
                val centerX = loc[0] + v.width * 0.5f
                val centerY = loc[1] + v.height * 0.5f
                return centerX >= 0f && centerX <= screenW && centerY >= 0f && centerY <= screenH
            }

            fun walk(v: View) {
                if (v === overlay || !visited.add(v)) return
                if (v.visibility != View.VISIBLE || v.alpha < 0.05f) return

                val cls = v.javaClass.name.lowercase()
                if (cls.contains("statusbar") ||
                    cls.contains("navigationbar") ||
                    cls.contains("scrim") ||
                    cls.contains("pageindicator") ||
                    cls.contains("searchbox")
                ) return

                if (isKnownItem(v) && isVisibleOnScreen(v)) {
                    result.add(v)
                    return
                }

                if (v is ViewGroup) {
                    val count = v.childCount
                    if (count == 0) return

                    if ((v.isClickable || v.hasOnClickListeners()) &&
                        v.width <= screenW * 0.36f &&
                        v.height <= screenH * 0.25f &&
                        isVisibleOnScreen(v)
                    ) {
                        result.add(v)
                        return
                    }

                    for (i in 0 until count) {
                        walk(v.getChildAt(i))
                    }
                } else if ((v.isClickable || v.hasOnClickListeners()) && isVisibleOnScreen(v)) {
                    result.add(v)
                }
            }

            walk(root)
            return result
        }
    }

    private class GravityOverlayView(
        context: Context,
        private val bodies: List<GravityBody>,
        private val gxProvider: () -> Float,
        private val gyProvider: () -> Float,
        private val onItemClick: (View) -> Unit
    ) : View(context), Choreographer.FrameCallback {

        private val choreographer = Choreographer.getInstance()
        private var running = false
        private var returning = false
        private var returnCallback: (() -> Unit)? = null
        private var lastFrameNanos = 0L

        private var activeBody: GravityBody? = null
        private var downX = 0f
        private var downY = 0f
        private var dragOffsetX = 0f
        private var dragOffsetY = 0f
        private var downTime = 0L
        private var velocityTracker: VelocityTracker? = null
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

        init {
            isForceDarkAllowed = false
            isClickable = true
            isFocusable = true
        }

        fun startLoop() {
            if (running) return
            running = true
            returning = false
            lastFrameNanos = 0L
            choreographer.postFrameCallback(this)
        }

        fun stopLoop() {
            running = false
            choreographer.removeFrameCallback(this)
            velocityTracker?.recycle()
            velocityTracker = null
        }

        fun animateReturn(onDone: () -> Unit) {
            returning = true
            returnCallback = onDone
        }

        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return

            val dt = if (lastFrameNanos == 0L) {
                0.016f
            } else {
                min((frameTimeNanos - lastFrameNanos) / 1_000_000_000f, 0.033f)
            }
            lastFrameNanos = frameTimeNanos

            if (returning) {
                stepReturn()
            } else {
                stepPhysics(dt)
            }

            invalidate()
            if (running) {
                choreographer.postFrameCallback(this)
            }
        }

        private fun stepReturn() {
            var allDone = true
            for (b in bodies) {
                b.x += (b.startX - b.x) * 0.25f
                b.y += (b.startY - b.y) * 0.25f
                b.angle *= 0.75f
                if (abs(b.startX - b.x) > 1.5f || abs(b.startY - b.y) > 1.5f || abs(b.angle) > 1f) {
                    allDone = false
                }
            }
            if (allDone) {
                running = false
                val cb = returnCallback
                returnCallback = null
                cb?.invoke()
            }
        }

        private fun stepPhysics(dt: Float) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val ax = gxProvider() * GRAVITY_SCALE
            val ay = gyProvider() * GRAVITY_SCALE

            for (b in bodies) {
                if (b.isDragged) continue

                b.vx = (b.vx + ax * dt) * FRICTION
                b.vy = (b.vy + ay * dt) * FRICTION

                b.x += b.vx * dt
                b.y += b.vy * dt
                b.angle += b.angularVelocity * dt
                b.angularVelocity *= ANGULAR_FRICTION

                if (b.x < 0f) {
                    b.x = 0f
                    b.vx = abs(b.vx) * BOUNCE
                    b.angularVelocity += b.vy * 0.05f
                } else if (b.x + b.width > w) {
                    b.x = w - b.width
                    b.vx = -abs(b.vx) * BOUNCE
                    b.angularVelocity -= b.vy * 0.05f
                }

                if (b.y < 0f) {
                    b.y = 0f
                    b.vy = abs(b.vy) * BOUNCE
                    b.angularVelocity -= b.vx * 0.05f
                } else if (b.y + b.height > h) {
                    b.y = h - b.height
                    b.vy = -abs(b.vy) * BOUNCE
                    b.angularVelocity += b.vx * 0.05f
                }
            }

            val n = bodies.size
            for (i in 0 until n) {
                val a = bodies[i]
                for (j in i + 1 until n) {
                    val b = bodies[j]
                    val axc = a.x + a.width * 0.5f
                    val ayc = a.y + a.height * 0.5f
                    val bxc = b.x + b.width * 0.5f
                    val byc = b.y + b.height * 0.5f

                    val dx = bxc - axc
                    val dy = byc - ayc
                    val minDist = (min(a.width, a.height) + min(b.width, b.height)) * 0.42f
                    val dist = hypot(dx, dy)

                    if (dist > 0.001f && dist < minDist) {
                        val overlap = (minDist - dist) * 0.5f
                        val nx = dx / dist
                        val ny = dy / dist

                        if (!a.isDragged) {
                            a.x -= nx * overlap
                            a.y -= ny * overlap
                        }
                        if (!b.isDragged) {
                            b.x += nx * overlap
                            b.y += ny * overlap
                        }

                        val rvx = b.vx - a.vx
                        val rvy = b.vy - a.vy
                        val velAlongNormal = rvx * nx + rvy * ny
                        if (velAlongNormal < 0f) {
                            val impulse = -(1f + BOUNCE) * velAlongNormal * 0.5f
                            if (!a.isDragged) {
                                a.vx -= impulse * nx
                                a.vy -= impulse * ny
                                a.angularVelocity += (nx * rvy - ny * rvx) * 0.02f
                            }
                            if (!b.isDragged) {
                                b.vx += impulse * nx
                                b.vy += impulse * ny
                                b.angularVelocity -= (nx * rvy - ny * rvx) * 0.02f
                            }
                        }
                    }
                }
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            for (b in bodies) {
                val save = canvas.save()
                canvas.translate(b.x + b.width * 0.5f, b.y + b.height * 0.5f)
                canvas.rotate(b.angle)
                canvas.translate(-b.width * 0.5f, -b.height * 0.5f)
                canvas.drawRenderNode(b.renderNode)
                canvas.restoreToCount(save)
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (returning) return true

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    downTime = SystemClock.uptimeMillis()
                    activeBody = findBodyAt(downX, downY)
                    activeBody?.let { b ->
                        b.isDragged = true
                        b.vx = 0f
                        b.vy = 0f
                        b.angularVelocity = 0f
                        dragOffsetX = downX - b.x
                        dragOffsetY = downY - b.y
                    }
                    velocityTracker?.recycle()
                    velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    velocityTracker?.addMovement(event)
                    activeBody?.let { b ->
                        b.x = max(0f, min(width - b.width, event.x - dragOffsetX))
                        b.y = max(0f, min(height - b.height, event.y - dragOffsetY))
                    }
                    return true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    velocityTracker?.addMovement(event)
                    velocityTracker?.computeCurrentVelocity(1000)

                    val b = activeBody
                    activeBody = null

                    if (b != null) {
                        b.isDragged = false
                        val dist = hypot(event.x - downX, event.y - downY)
                        val elapsed = SystemClock.uptimeMillis() - downTime
                        if (event.actionMasked == MotionEvent.ACTION_UP && dist < touchSlop && elapsed < 260L) {
                            onItemClick(b.originalView)
                        } else {
                            b.vx = velocityTracker?.xVelocity ?: 0f
                            b.vy = velocityTracker?.yVelocity ?: 0f
                            b.angularVelocity = (b.vx * 0.08f).coerceIn(-240f, 240f)
                        }
                    }

                    velocityTracker?.recycle()
                    velocityTracker = null
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        private fun findBodyAt(x: Float, y: Float): GravityBody? {
            for (i in bodies.size - 1 downTo 0) {
                val b = bodies[i]
                if (x >= b.x && x <= b.x + b.width && y >= b.y && y <= b.y + b.height) {
                    return b
                }
            }
            return null
        }
    }
}
