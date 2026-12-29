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
import java.lang.reflect.Method
import kotlin.math.*

class GravityHook : IXposedHookLoadPackage {

    private var active = false; private var paused = false
    private var running = false; private var boosted = false
    private var origHz = 0f; private var origMode = 0; private var targetHz = 120f
    private var sm: SensorManager? = null
    private var lastShake = 0L; private var lastHap = 0L; private var lastFrame = 0L
    private var ax = 0f; private var ay = 9.8f

    private val items = mutableListOf<Item>()
    private var ov: Overlay? = null
    private var retAnim: ValueAnimator? = null
    private var drag: Item? = null
    private var gx0 = 0f; private var gy0 = 0f; private var dx0 = 0f; private var dy0 = 0f
    private var downT = 0L; private var dragging = false
    private var vt: VelocityTracker? = null
    private var sw = 1080f; private var sh = 2400f
    private var topB = 110f; private var botB = 2340f
    private var act: Activity? = null

    private val ch by lazy { Choreographer.getInstance() }
    private val mReqHz: Method? by lazy { runCatching { View::class.java.getMethod("setRequestedFrameRate", Float::class.java) }.getOrNull() }
    private val mVel: Method? by lazy { runCatching { View::class.java.getMethod("setFrameContentVelocity", Float::class.java) }.getOrNull() }
    private val mArr: Method? by lazy { runCatching { Window::class.java.getMethod("setFrameRatePowerSavingsBalanced", Boolean::class.java) }.getOrNull() }
    private val mS3: Method? by lazy { runCatching { Surface::class.java.getMethod("setFrameRate", Float::class.java, Int::class.java, Int::class.java) }.getOrNull() }
    private val mS2: Method? by lazy { runCatching { Surface::class.java.getMethod("setFrameRate", Float::class.java, Int::class.java) }.getOrNull() }

    private inline fun safe(b: () -> Unit) { try { b() } catch (_: Throwable) {} }
    private fun String.has(vararg k: String) = k.any { this.contains(it, true) }
    private fun String.ends(vararg k: String) = k.any { this.endsWith(it) }

    private data class Item(
        val v: View, val node: RenderNode, val a0: Float, val sx: Float, val sy: Float,
        var x: Float = 0f, var y: Float = 0f, var vx: Float = 0f, var vy: Float = 0f,
        var rot: Float = 0f, var vr: Float = 0f, var rx: Float = 0f, var ry: Float = 0f,
        var rr: Float = 0f, val rf: Float, val bx: Float, val by: Float, val w: Float, val h: Float
    )

    private inner class Overlay(ctx: Context) : View(ctx) {
        init { isClickable = false; isFocusable = false; translationZ = 9999f; elevation = 9999f }

        override fun onDraw(c: Canvas) {
            if (Build.VERSION.SDK_INT < 29 || !c.isHardwareAccelerated) return
            var i = 0; val n = items.size
            while (i < n) {
                val m = items[i++]
                c.save()
                c.translate(m.bx + m.x, m.by + m.y)
                c.rotate(m.rot, m.w * 0.5f, m.h * 0.5f)
                if (m.sx != 1f || m.sy != 1f) c.scale(m.sx, m.sy)
                c.drawRenderNode(m.node)
                c.restore()
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (!active || paused) return false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    for (i in items.size - 1 downTo 0) {
                        val m = items[i]; val lx = m.bx + m.x; val ly = m.by + m.y
                        if (e.x in lx..(lx + m.w) && e.y in ly..(ly + m.h)) {
                            items.removeAt(i); items.add(m); drag = m
                            dx0 = e.x; dy0 = e.y; downT = System.currentTimeMillis(); dragging = false
                            gx0 = e.x - lx; gy0 = e.y - ly; m.vx = 0f; m.vy = 0f; m.vr = 0f
                            vt?.recycle(); vt = VelocityTracker.obtain().also { it.addMovement(e) }
                            invalidate(); return true
                        }
                    }
                    return false
                }
                MotionEvent.ACTION_MOVE -> {
                    val m = drag ?: return false
                    vt?.addMovement(e)
                    if (!dragging && hypot(e.x - dx0, e.y - dy0) > 20f) {
                        dragging = true
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
                    }
                    if (dragging) {
                        m.x = (e.x - gx0).coerceIn(0f, (sw - m.w).coerceAtLeast(0f)) - m.bx
                        m.y = (e.y - gy0).coerceIn(topB, (botB - m.h).coerceAtLeast(topB)) - m.by
                        m.vx = 0f; m.vy = 0f; m.vr = 0f
                        safe { mVel?.invoke(this, 2500f) }; invalidate()
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val m = drag ?: return false
                    drag = null; vt?.addMovement(e); vt?.computeCurrentVelocity(1000, 6500f)
                    val tvx = vt?.xVelocity ?: 0f; val tvy = vt?.yVelocity ?: 0f
                    vt?.recycle(); vt = null
                    if (e.actionMasked == MotionEvent.ACTION_UP && !dragging && System.currentTimeMillis() - downT < 350) {
                        safe { m.v.performClick() }
                    } else {
                        m.vx = (tvx * 0.55f).coerceIn(-3500f, 3500f)
                        m.vy = (tvy * 0.55f).coerceIn(-3500f, 3500f)
                        m.vr = (tvx * if (m.rf < 0.03f) 0.03f else 0.08f).coerceIn(-450f, 450f)
                    }
                    dragging = false; return true
                }
            }
            return false
        }
    }

    private fun clearDrag() { drag = null; dragging = false; safe { vt?.recycle() }; vt = null }

    private val sListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val gx = e.values[0]; val gy = e.values[1]; val gz = e.values[2]
            ax += (-gx - ax) * 0.22f; ay += (gy - ay) * 0.22f
            val now = System.currentTimeMillis()
            if (gx * gx + gy * gy + gz * gz > 484f && now - lastShake > 1200) {
                lastShake = now; act?.let { toggle(it) }
            }
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    private fun surfHz(a: Activity?, hz: Float) = safe {
        val vri = XposedHelpers.callMethod(a?.window?.decorView ?: return@safe, "getViewRootImpl") ?: return@safe
        val s = XposedHelpers.getObjectField(vri, "mSurface") as? Surface ?: return@safe
        if (!s.isValid) return@safe
        val c = if (hz > 0f) 1 else 0
        val f3 = mS3
        if (f3 != null) f3.invoke(s, hz, c, c) else mS2?.invoke(s, hz, c)
    }

    @Suppress("DEPRECATION")
    private fun boostHz(a: Activity) = safe {
        val w = a.window ?: return@safe; val lp = w.attributes
        if (!boosted) { origHz = lp.preferredRefreshRate; origMode = lp.preferredDisplayModeId }
        val d = if (Build.VERSION.SDK_INT >= 30) a.display else a.windowManager.defaultDisplay
        val cur = d?.mode; var bh = cur?.refreshRate ?: 120f; var bi = cur?.modeId ?: 0
        d?.supportedModes?.forEach { m ->
            if ((cur == null || (m.physicalWidth == cur.physicalWidth && m.physicalHeight == cur.physicalHeight)) && m.refreshRate > bh) {
                bh = m.refreshRate; bi = m.modeId
            }
        }
        targetHz = bh.coerceAtLeast(120f)
        if (bi != 0) lp.preferredDisplayModeId = bi
        lp.preferredRefreshRate = targetHz; w.attributes = lp
        safe { mArr?.invoke(w, false) }
        ov?.let { safe { mReqHz?.invoke(it, targetHz) }; safe { mVel?.invoke(it, 2500f) } }
        surfHz(a, targetHz); boosted = true
    }

    private fun restoreHz(a: Activity?) {
        if (!boosted) return
        safe {
            a?.window?.let { w ->
                val lp = w.attributes; lp.preferredDisplayModeId = origMode; lp.preferredRefreshRate = origHz
                w.attributes = lp; safe { mArr?.invoke(w, true) }
            }
            ov?.let { safe { mReqHz?.invoke(it, 0f) } }; surfHz(a, 0f)
        }
        boosted = false
    }

    private fun hap(spd: Float) {
        val now = System.currentTimeMillis()
        if (spd > 450f && now - lastHap > 140) {
            lastHap = now
            act?.window?.decorView?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
        }
    }

    private fun record(v: View): RenderNode? {
        if (Build.VERSION.SDK_INT < 29 || v.width <= 0 || v.height <= 0) return null
        val n = RenderNode("g"); n.setPosition(0, 0, v.width, v.height); n.alpha = v.alpha
        val rc = n.beginRecording(v.width, v.height); var ok = false
        try {
            if (v.clipToOutline) safe {
                val o = Outline(); v.outlineProvider?.getOutline(v, o); val r = Rect()
                if (o.getRect(r) && !r.isEmpty) {
                    if (o.radius > 0f) rc.clipPath(Path().apply { addRoundRect(r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat(), o.radius, o.radius, Path.Direction.CW) })
                    else rc.clipRect(r)
                }
            }
            if (v.scrollX != 0 || v.scrollY != 0) rc.translate(-v.scrollX.toFloat(), -v.scrollY.toFloat())
            v.draw(rc); ok = true
        } catch (_: Throwable) {} finally { n.endRecording() }
        if (!ok) { n.discardDisplayList(); return null }
        n.setUseCompositingLayer(true, null)
        return n
    }

    private fun cleanup() {
        clearDrag(); stopLoop(); restoreHz(act)
        retAnim?.let { if (it.isStarted || it.isRunning) safe { it.cancel() } }; retAnim = null
        var i = 0; val n = items.size
        while (i < n) {
            val m = items[i++]
            safe { m.v.alpha = m.a0 }
            safe { if (Build.VERSION.SDK_INT >= 29) { m.node.setUseCompositingLayer(false, null); m.node.discardDisplayList() } }
        }
        items.clear()
        ov?.let { safe { (it.parent as? ViewGroup)?.removeView(it) } }; ov = null
    }

    private val fCb = object : Choreographer.FrameCallback {
        override fun doFrame(ns: Long) {
            val o = ov
            if (!active || paused || act == null || o == null) { running = false; return }
            try {
                val rdt = if (lastFrame == 0L) 0.0083f else ((ns - lastFrame) / 1e9f).coerceIn(0.001f, 0.033f)
                lastFrame = ns
                val dt = rdt * 2f; val fs = rdt * 60f
                val dmp = 0.985f.pow(fs); val rd = 0.97f.pow(fs); val fr = 0.90f.pow(fs)
                val gx = ax * 220f * dt; val gy = ay * 220f * dt
                var i = 0; val n = items.size
                while (i < n) {
                    val m = items[i++]
                    if (m === drag) continue
                    m.vx = (m.vx + gx) * dmp; m.vy = (m.vy + gy) * dmp
                    m.x += m.vx * dt; m.y += m.vy * dt; m.rot += m.vr * dt; m.vr *= rd
                    val wx = m.bx + m.x; val wy = m.by + m.y
                    val mx = (sw - m.w).coerceAtLeast(0f)
                    if (mx <= 0f) { m.x = 0f; m.vx = 0f }
                    else if (wx < 0f) { m.x = -m.bx; hap(abs(m.vx)); m.vx = abs(m.vx) * 0.55f; m.vr += m.vy * m.rf }
                    else if (wx > mx) { m.x = mx - m.bx; hap(abs(m.vx)); m.vx = -abs(m.vx) * 0.55f; m.vr -= m.vy * m.rf }
                    val my = (botB - m.h).coerceAtLeast(topB)
                    if (my <= topB) { m.y = topB - m.by; m.vy = 0f }
                    else if (wy < topB) { m.y = topB - m.by; hap(abs(m.vy)); m.vy = abs(m.vy) * 0.55f }
                    else if (wy > my) { m.y = my - m.by; hap(abs(m.vy)); m.vy = -abs(m.vy) * 0.55f; m.vx *= fr; m.vr += m.vx * m.rf * 0.8f }
                }
                safe { mVel?.invoke(o, 2500f) }
                o.invalidate(); ch.postFrameCallback(this)
            } catch (_: Throwable) { running = false }
        }
    }

    private fun startLoop() { if (!running) { running = true; lastFrame = 0L; ch.removeFrameCallback(fCb); ch.postFrameCallback(fCb) } }
    private fun stopLoop() { running = false; lastFrame = 0L; safe { ch.removeFrameCallback(fCb) } }

    override fun handleLoadPackage(lp: XC_LoadPackage.LoadPackageParam) {
        if (lp.packageName != "com.android.launcher") return
        XposedHelpers.findAndHookMethod(Activity::class.java, "onResume", object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) = safe {
                val a = p.thisObject as Activity
                if (a.javaClass.name == "com.android.launcher.Launcher" || a.javaClass.simpleName == "Launcher") {
                    act = a; paused = false
                    val d = a.window?.decorView as? ViewGroup; val dm = a.resources.displayMetrics
                    sw = if (d != null && d.width > 0) d.width.toFloat() else dm.widthPixels.toFloat()
                    sh = if (d != null && d.height > 0) d.height.toFloat() else dm.heightPixels.toFloat()
                    if (sm == null) sm = a.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
                    sm?.unregisterListener(sListener)
                    sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm?.registerListener(sListener, it, 8333) }
                    if (active && ov != null && d != null) {
                        if (ov?.parent !== d) { (ov?.parent as? ViewGroup)?.removeView(ov); d.addView(ov, ViewGroup.LayoutParams(-1, -1)) }
                        ov?.bringToFront(); ov?.invalidate(); boostHz(a); startLoop()
                    }
                }
            }
        })
        XposedHelpers.findAndHookMethod(Activity::class.java, "onPause", object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) = safe {
                val a = p.thisObject as Activity
                if (a == act) { paused = true; clearDrag(); stopLoop(); restoreHz(a); sm?.unregisterListener(sListener) }
            }
        })
    }

    private fun toggle(a: Activity) = a.runOnUiThread {
        safe {
            if (act != a) return@safe
            val h = { a.window?.decorView?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING) }
            if (active) { h(); reset(true) } else if (start(a)) { h() }
        }
    }

    private fun start(a: Activity): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        val root = a.window?.decorView as? ViewGroup ?: return false
        cleanup()
        if (root.width > 0 && root.height > 0) { sw = root.width.toFloat(); sh = root.height.toFloat() }
        val rl = IntArray(2); root.getLocationOnScreen(rl)
        collect(root, rl)
        if (items.isEmpty()) return false
        var minT = 110f; var maxB = sh - 60f
        for (m in items) { if (m.by < minT) minT = m.by; if (m.by + m.h > maxB) maxB = m.by + m.h }
        topB = minT.coerceAtLeast(0f); botB = maxB.coerceAtMost(sh)
        val o = Overlay(a)
        root.addView(o, ViewGroup.LayoutParams(-1, -1)); o.bringToFront(); ov = o
        for (m in items) m.v.alpha = 0f
        boostHz(a); active = true; paused = false; startLoop()
        return true
    }

    private fun reset(anim: Boolean) {
        active = false; clearDrag(); stopLoop()
        if (anim && items.isNotEmpty() && ov != null) {
            for (m in items) { m.rx = m.x; m.ry = m.y; m.rr = m.rot }
            retAnim?.let { if (it.isStarted || it.isRunning) safe { it.cancel() } }
            val va = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 450L; interpolator = OvershootInterpolator(1.2f)
                addUpdateListener { a ->
                    val inv = 1f - (a.animatedValue as Float)
                    var i = 0; val n = items.size
                    while (i < n) { val m = items[i++]; m.x = m.rx * inv; m.y = m.ry * inv; m.rot = m.rr * inv }
                    ov?.let { safe { mVel?.invoke(it, 2500f) }; it.invalidate() }
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) { if (retAnim == animation) cleanup() }
                })
            }
            retAnim = va; va.start()
        } else cleanup()
    }

    private fun collect(v: View, rl: IntArray) {
        if (v === ov || v.visibility != View.VISIBLE || v.alpha < 0.1f) return
        val w = v.width.toFloat(); val h = v.height.toFloat(); val c = v.javaClass.name
        val skip = c.ends("Workspace", "Hotseat", "DragLayer", "CellLayout", "PagedView", "LauncherRootView") ||
            c.has("ShortcutAndWidget", "AllApps", "Recents", "PageIndicator", "Scrim", "ResizeFrame", "DragOutline")
        if (w > 40f && h > 40f && !skip) {
            val sx = v.scaleX; val sy = v.scaleY; val vw = w * abs(sx); val vh = h * abs(sy)
            val loc = IntArray(2); v.getLocationOnScreen(loc)
            val cx = loc[0] + vw * 0.5f; val cy = loc[1] + vh * 0.5f
            val onScr = cx in 0f..sw && cy in 40f..sh && loc[0] >= -80 && loc[0] + vw <= sw + 80
            val fitsL = vw <= sw * 1.1f && vh <= sh * 0.9f && vw * vh < sw * sh * 0.85f
            val fitsI = vw < sw * 0.45f && vh < sh * 0.25f
            if (onScr && fitsL) {
                val pn = v.parent?.javaClass?.name ?: ""; val lp = v.layoutParams?.javaClass?.name ?: ""
                val tn = v.tag?.javaClass?.name ?: ""
                val isW = v is AppWidgetHostView || c.has("Widget", "CardHost", "Seedling", "CardView")
                val isF = c.has("FolderIcon", "BigFolder", "LargeFolder", "EnlargeFolder", "CustomFolder", "OplusFolder")
                val isT = tn.has("ItemInfo", "AppInfo", "ShortcutInfo", "FolderInfo", "WidgetInfo", "AppWidget", "CardWidget", "CardInfo", "Seedling")
                val isG = pn.has("ShortcutAndWidget") || lp.has("CellLayout")
                val isI = fitsI && v.isClickable && (v is TextView || v is ImageView || c.has("Bubble", "Icon"))
                if (isW || isF || isT || isG || isI) {
                    val node = record(v) ?: return
                    val lg = !fitsI || isW || isF
                    items.add(Item(
                        v, node, v.alpha, sx, sy,
                        vx = ((Math.random() - 0.5) * 400).toFloat(),
                        vy = (Math.random() * -250).toFloat(),
                        vr = ((Math.random() - 0.5) * 180 * if (lg) 0.3f else 1f).toFloat(),
                        rf = if (lg) 0.012f else 0.05f,
                        bx = (loc[0] - rl[0]).toFloat(), by = (loc[1] - rl[1]).toFloat(), w = vw, h = vh
                    ))
                    return
                }
            }
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) collect(v.getChildAt(i), rl)
    }
}
// END
