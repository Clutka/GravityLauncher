package com.custom.gravitylauncher

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.appwidget.AppWidgetHostView
import android.content.Context
import android.graphics.*
import android.hardware.*
import android.os.Build
import android.view.*
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.TextView
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import kotlin.math.*

class GravityHook : IXposedHookLoadPackage {

    private var isActive = false
    private var isPaused = false
    private var isRunning = false
    private var isBoosted = false
    private var origHz = 0f
    private var sensorMgr: SensorManager? = null
    private var lastShake = 0L
    private var lastHaptic = 0L
    private var lastFrame = 0L
    private var ax = 0f
    private var ay = 9.8f

    private val items = mutableListOf<Item>()
    private var overlay: Overlay? = null
    private var retAnim: ValueAnimator? = null
    private var dragged: Item? = null
    private var grabOffX = 0f
    private var grabOffY = 0f
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var isDragging = false
    private var velTracker: VelocityTracker? = null

    private var sw = 1080f
    private var sh = 2400f
    private var topB = 110f
    private var botB = 2340f
    private var act: Activity? = null

    private data class Item(
        val v: View, val node: RenderNode, val origA: Float, val sx: Float, val sy: Float,
        var x: Float = 0f, var y: Float = 0f, var vx: Float = 0f, var vy: Float = 0f,
        var rot: Float = 0f, var vRot: Float = 0f, var rx: Float = 0f, var ry: Float = 0f,
        var rRot: Float = 0f, val rFac: Float = 0.05f,
        val bx: Float, val by: Float, val w: Float, val h: Float
    )

    private inner class Overlay(ctx: Context) : View(ctx) {
        init { isClickable = false; isFocusable = false; translationZ = 9999f; elevation = 9999f }

        override fun onDraw(c: Canvas) {
            if (Build.VERSION.SDK_INT < 29 || !c.isHardwareAccelerated) return
            for (m in items) {
                c.save()
                c.translate(m.bx + m.x, m.by + m.y)
                c.rotate(m.rot, m.w * 0.5f, m.h * 0.5f)
                if (m.sx != 1f || m.sy != 1f) c.scale(m.sx, m.sy)
                c.drawRenderNode(m.node)
                c.restore()
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (!isActive || isPaused) return false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    for (i in items.indices.reversed()) {
                        val m = items[i]
                        val lx = m.bx + m.x
                        val ly = m.by + m.y
                        if (e.x >= lx && e.x <= lx + m.w && e.y >= ly && e.y <= ly + m.h) {
                            items.removeAt(i)
                            items.add(m)
                            dragged = m
                            downX = e.x; downY = e.y; downTime = System.currentTimeMillis()
                            isDragging = false
                            grabOffX = e.x - lx; grabOffY = e.y - ly
                            m.vx = 0f; m.vy = 0f; m.vRot = 0f
                            velTracker?.recycle()
                            velTracker = VelocityTracker.obtain().also { it.addMovement(e) }
                            invalidate()
                            return true
                        }
                    }
                    return false
                }
                MotionEvent.ACTION_MOVE -> {
                    val m = dragged ?: return false
                    velTracker?.addMovement(e)
                    if (!isDragging && hypot(e.x - downX, e.y - downY) > 20f) {
                        isDragging = true
                        performHapticFeedback(
                            HapticFeedbackConstants.CLOCK_TICK,
                            HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
                        )
                    }
                    if (isDragging) {
                        val maxX = (sw - m.w).coerceAtLeast(0f)
                        val maxY = (botB - m.h).coerceAtLeast(topB)
                        val wx = (e.x - grabOffX).coerceIn(0f, maxX)
                        val wy = (e.y - grabOffY).coerceIn(topB, maxY)
                        m.x = wx - m.bx; m.y = wy - m.by
                        m.vx = 0f; m.vy = 0f; m.vRot = 0f
                        invalidate()
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val m = dragged ?: return false
                    dragged = null
                    velTracker?.addMovement(e)
                    velTracker?.computeCurrentVelocity(1000, 6500f)
                    val tvx = velTracker?.xVelocity ?: 0f
                    val tvy = velTracker?.yVelocity ?: 0f
                    velTracker?.recycle(); velTracker = null

                    if (e.actionMasked == MotionEvent.ACTION_UP && !isDragging &&
                        System.currentTimeMillis() - downTime < 350
                    ) {
                        try { m.v.performClick() } catch (_: Throwable) {}
                    } else {
                        m.vx = (tvx * 0.55f).coerceIn(-3500f, 3500f)
                        m.vy = (tvy * 0.55f).coerceIn(-3500f, 3500f)
                        val rotMul = if (m.rFac < 0.03f) 0.03f else 0.08f
                        m.vRot = (tvx * rotMul).coerceIn(-450f, 450f)
                    }
                    isDragging = false
                    return true
                }
            }
            return false
        }
    }

    private fun clearDrag() {
        dragged = null; isDragging = false
        try { velTracker?.recycle() } catch (_: Throwable) {}
        velTracker = null
    }

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val gx = e.values[0]; val gy = e.values[1]; val gz = e.values[2]
            ax += (-gx - ax) * 0.35f
            ay += (gy - ay) * 0.35f
            val now = System.currentTimeMillis()
            if (sqrt(gx * gx + gy * gy + gz * gz) > 22f && now - lastShake > 1200) {
                lastShake = now
                act?.let { toggle(it) }
            }
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    @Suppress("DEPRECATION")
    private fun boostHz(a: Activity) {
        try {
            val w = a.window ?: return
            val lp = w.attributes
            if (!isBoosted) origHz = lp.preferredRefreshRate
            val d = if (Build.VERSION.SDK_INT >= 30) a.display else a.windowManager.defaultDisplay
            var maxHz = 120f
            d?.supportedModes?.forEach { if (it.refreshRate > maxHz) maxHz = it.refreshRate }
            if (lp.preferredRefreshRate != maxHz) { lp.preferredRefreshRate = maxHz; w.attributes = lp }
            isBoosted = true
        } catch (_: Throwable) {}
    }

    private fun restoreHz(a: Activity?) {
        if (!isBoosted) return
        try {
            a?.window?.let { val lp = it.attributes; lp.preferredRefreshRate = origHz; it.attributes = lp }
        } catch (_: Throwable) {}
        isBoosted = false
    }

    private fun hapticBounce(spd: Float) {
        val now = System.currentTimeMillis()
        if (spd > 450f && now - lastHaptic > 140) {
            lastHaptic = now
            act?.window?.decorView?.performHapticFeedback(
                HapticFeedbackConstants.CLOCK_TICK, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
            )
        }
    }

    private fun recordView(v: View): RenderNode? {
        if (Build.VERSION.SDK_INT < 29 || v.width <= 0 || v.height <= 0) return null
        val node = RenderNode("g")
        node.setPosition(0, 0, v.width, v.height)
        node.alpha = v.alpha
        val rc = node.beginRecording(v.width, v.height)
        var ok = false
        try {
            if (v.clipToOutline) {
                try {
                    val o = Outline(); v.outlineProvider?.getOutline(v, o)
                    val r = Rect()
                    if (o.getRect(r) && !r.isEmpty) {
                        if (o.radius > 0f) {
                            val p = Path()
                            p.addRoundRect(r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat(), o.radius, o.radius, Path.Direction.CW)
                            rc.clipPath(p)
                        } else rc.clipRect(r)
                    }
                } catch (_: Throwable) {}
            }
            if (v.scrollX != 0 || v.scrollY != 0) rc.translate(-v.scrollX.toFloat(), -v.scrollY.toFloat())
            v.draw(rc)
            ok = true
        } catch (_: Throwable) {
        } finally {
            node.endRecording()
        }
        if (!ok) { node.discardDisplayList(); return null }
        return node
    }

    private fun cleanup() {
        clearDrag()
        stopLoop()
        retAnim?.let { if (it.isStarted || it.isRunning) try { it.cancel() } catch (_: Throwable) {} }
        retAnim = null
        for (m in items) {
            try { m.v.alpha = m.origA } catch (_: Throwable) {}
            try { if (Build.VERSION.SDK_INT >= 29) m.node.discardDisplayList() } catch (_: Throwable) {}
        }
        items.clear()
        overlay?.let { try { (it.parent as? ViewGroup)?.removeView(it) } catch (_: Throwable) {} }
        overlay = null
        restoreHz(act)
    }

    private val frameCb = object : Choreographer.FrameCallback {
        override fun doFrame(nanos: Long) {
            if (!isActive || isPaused || act == null || overlay == null) { isRunning = false; return }
            try {
                val rdt = if (lastFrame == 0L) 0.0083f else ((nanos - lastFrame) / 1_000_000_000f).coerceIn(0.001f, 0.033f)
                lastFrame = nanos
                val dt = rdt * 2f; val fs = rdt * 60f
                val damp = 0.985f.pow(fs); val rDamp = 0.97f.pow(fs); val fric = 0.90f.pow(fs)
                for (m in items) {
                    if (m === dragged) continue
                    m.vx = (m.vx + ax * 220f * dt) * damp
                    m.vy = (m.vy + ay * 220f * dt) * damp
                    m.x += m.vx * dt; m.y += m.vy * dt
                    m.rot += m.vRot * dt; m.vRot *= rDamp

                    val wx = m.bx + m.x; val wy = m.by + m.y
                    val maxX = (sw - m.w).coerceAtLeast(0f)
                    if (maxX <= 0f) { m.x = 0f; m.vx = 0f }
                    else if (wx < 0f) { m.x = -m.bx; hapticBounce(abs(m.vx)); m.vx = abs(m.vx) * 0.55f; m.vRot += m.vy * m.rFac }
                    else if (wx > maxX) { m.x = maxX - m.bx; hapticBounce(abs(m.vx)); m.vx = -abs(m.vx) * 0.55f; m.vRot -= m.vy * m.rFac }

                    val maxY = (botB - m.h).coerceAtLeast(topB)
                    if (maxY <= topB) { m.y = topB - m.by; m.vy = 0f }
                    else if (wy < topB) { m.y = topB - m.by; hapticBounce(abs(m.vy)); m.vy = abs(m.vy) * 0.55f }
                    else if (wy > maxY) { m.y = maxY - m.by; hapticBounce(abs(m.vy)); m.vy = -abs(m.vy) * 0.55f; m.vx *= fric; m.vRot += m.vx * m.rFac * 0.8f }
                }
                overlay?.invalidate()
                Choreographer.getInstance().postFrameCallback(this)
            } catch (_: Throwable) { isRunning = false }
        }
    }

    private fun startLoop() {
        if (isRunning) return
        isRunning = true; lastFrame = 0L
        Choreographer.getInstance().removeFrameCallback(frameCb)
        Choreographer.getInstance().postFrameCallback(frameCb)
    }

    private fun stopLoop() {
        isRunning = false; lastFrame = 0L
        try { Choreographer.getInstance().removeFrameCallback(frameCb) } catch (_: Throwable) {}
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.android.launcher") return
        XposedHelpers.findAndHookMethod(Activity::class.java, "onResume", object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                try {
                    val a = p.thisObject as Activity
                    if (a.javaClass.name == "com.android.launcher.Launcher" || a.javaClass.simpleName == "Launcher") {
                        act = a; isPaused = false
                        val d = a.window?.decorView as? ViewGroup
                        val dm = a.resources.displayMetrics
                        sw = if (d != null && d.width > 0) d.width.toFloat() else dm.widthPixels.toFloat()
                        sh = if (d != null && d.height > 0) d.height.toFloat() else dm.heightPixels.toFloat()
                        if (sensorMgr == null) sensorMgr = a.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
                        sensorMgr?.unregisterListener(sensorListener)
                        sensorMgr?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
                            sensorMgr?.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_GAME)
                        }
                        if (isActive && overlay != null && d != null) {
                            if (overlay?.parent !== d) {
                                (overlay?.parent as? ViewGroup)?.removeView(overlay)
                                d.addView(overlay, ViewGroup.LayoutParams(-1, -1))
                            }
                            overlay?.bringToFront(); overlay?.invalidate()
                            boostHz(a); startLoop()
                        }
                    }
                } catch (_: Throwable) {}
            }
        })
        XposedHelpers.findAndHookMethod(Activity::class.java, "onPause", object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                try {
                    val a = p.thisObject as Activity
                    if (a == act) {
                        isPaused = true; clearDrag(); stopLoop(); restoreHz(a)
                        sensorMgr?.unregisterListener(sensorListener)
                    }
                } catch (_: Throwable) {}
            }
        })
    }

    private fun toggle(a: Activity) {
        a.runOnUiThread {
            try {
                if (act != a) return@runOnUiThread
                val h = { a.window?.decorView?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING) }
                if (isActive) { h(); resetIcons(true) } else if (startGravity(a)) { h() }
            } catch (_: Throwable) {}
        }
    }

    private fun startGravity(a: Activity): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        val root = a.window?.decorView as? ViewGroup ?: return false
        cleanup()
        if (root.width > 0 && root.height > 0) { sw = root.width.toFloat(); sh = root.height.toFloat() }
        val rl = IntArray(2); root.getLocationOnScreen(rl)
        collect(root, rl)
        if (items.isEmpty()) return false
        var minT = 110f; var maxB = sh - 60f
        for (m in items) {
            if (m.by < minT) minT = m.by
            if (m.by + m.h > maxB) maxB = m.by + m.h
        }
        topB = minT.coerceAtLeast(0f); botB = maxB.coerceAtMost(sh)
        val ov = Overlay(a)
        root.addView(ov, ViewGroup.LayoutParams(-1, -1))
        ov.bringToFront(); overlay = ov
        for (m in items) m.v.alpha = 0f
        boostHz(a); isActive = true; isPaused = false; startLoop()
        return true
    }

    private fun resetIcons(anim: Boolean) {
        isActive = false; clearDrag(); stopLoop()
        if (anim && items.isNotEmpty() && overlay != null) {
            for (m in items) { m.rx = m.x; m.ry = m.y; m.rRot = m.rot }
            retAnim?.let { if (it.isStarted || it.isRunning) try { it.cancel() } catch (_: Throwable) {} }
            retAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 450L; interpolator = OvershootInterpolator(1.2f)
                addUpdateListener { va ->
                    val inv = 1f - (va.animatedValue as Float)
                    for (m in items) { m.x = m.rx * inv; m.y = m.ry * inv; m.rot = m.rRot * inv }
                    overlay?.invalidate()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        if (retAnim == animation) cleanup()
                    }
                })
                start()
            }
        } else cleanup()
    }

    private fun isContainer(c: String) =
        c.endsWith("Workspace") || c.endsWith("Hotseat") || c.endsWith("DragLayer") ||
        c.endsWith("CellLayout") || c.contains("ShortcutAndWidget", true) || c.endsWith("PagedView") ||
        c.endsWith("LauncherRootView") || c.contains("AllApps", true) || c.contains("Recents", true) ||
        c.contains("PageIndicator", true) || c.contains("Scrim", true) ||
        c.contains("ResizeFrame", true) || c.contains("DragOutline", true)

    private fun hasTag(v: View): Boolean {
        val t = v.tag?.javaClass?.name ?: return false
        return t.contains("ItemInfo", true) || t.contains("AppInfo", true) || t.contains("ShortcutInfo", true) ||
            t.contains("FolderInfo", true) || t.contains("WidgetInfo", true) || t.contains("AppWidget", true) ||
            t.contains("CardWidget", true) || t.contains("CardInfo", true) || t.contains("Seedling", true)
    }

    private fun collect(v: View, rl: IntArray) {
        if (v === overlay || v.visibility != View.VISIBLE || v.alpha < 0.1f) return
        val w = v.width.toFloat(); val h = v.height.toFloat(); val c = v.javaClass.name
        if (w > 40f && h > 40f && !isContainer(c)) {
            val sx = v.scaleX; val sy = v.scaleY
            val vw = w * abs(sx); val vh = h * abs(sy)
            val loc = IntArray(2); v.getLocationOnScreen(loc)
            val cx = loc[0] + vw * 0.5f; val cy = loc[1] + vh * 0.5f
            val onScr = cx > 0f && cx < sw && cy > 40f && cy < sh && loc[0] >= -80 && loc[0] + vw <= sw + 80
            val fitsL = vw <= sw * 1.1f && vh <= sh * 0.9f && (vw * vh) < (sw * sh * 0.85f)
            val fitsI = vw < sw * 0.45f && vh < sh * 0.25f
            if (onScr && fitsL) {
                val pn = v.parent?.javaClass?.name ?: ""; val lp = v.layoutParams?.javaClass?.name ?: ""
                val isW = v is AppWidgetHostView || c.contains("Widget", true) || c.contains("CardHost", true) || c.contains("Seedling", true) || c.contains("CardView", true)
                val isF = c.contains("FolderIcon", true) || c.contains("BigFolder", true) || c.contains("LargeFolder", true) || c.contains("EnlargeFolder", true) || c.contains("CustomFolder", true) || c.contains("OplusFolder", true)
                val isG = pn.contains("ShortcutAndWidget", true) || lp.contains("CellLayout", true)
                val isI = fitsI && v.isClickable && (v is TextView || v is ImageView || c.contains("Bubble", true) || c.contains("Icon", true))
                if (isW || isF || hasTag(v) || isG || isI) {
                    val node = recordView(v) ?: return
                    val lg = !fitsI || isW || isF
                    items.add(Item(
                        v, node, v.alpha, sx, sy,
                        vx = ((Math.random() - 0.5) * 400).toFloat(),
                        vy = (Math.random() * -250).toFloat(),
                        vRot = ((Math.random() - 0.5) * 1
