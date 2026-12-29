@file:Suppress("DEPRECATION", "NewApi")

package com.custom.gravitylauncher

import android.animation.*
import android.app.*
import android.appwidget.AppWidgetHostView
import android.content.Context
import android.graphics.*
import android.hardware.*
import android.os.*
import android.view.*
import android.view.HapticFeedbackConstants as H
import android.view.MotionEvent as M
import android.view.animation.OvershootInterpolator
import android.widget.*
import de.robv.android.xposed.*
import de.robv.android.xposed.XposedHelpers as XH
import de.robv.android.xposed.callbacks.XC_LoadPackage
import kotlin.math.*

class GravityHook : IXposedHookLoadPackage {
    var act: Activity? = null; var hDec: View? = null
    var sm: SensorManager? = null; var km: KeyguardManager? = null; var pm: PowerManager? = null
    var ov: Ov? = null; var fRoot: View? = null
    var retA: ValueAnimator? = null; var drag: It? = null; var vt: VelocityTracker? = null
    val items = mutableListOf<It>()
    val sdk = Build.VERSION.SDK_INT; val VIS = View.VISIBLE; val INV = View.INVISIBLE
    var on = false; var pau = true; var topR = false; var wFoc = false
    var reg = false; var run = false; var bst = false; var drg = false
    var oHz = 0f; var oMode = 0; var hits = 0
    var lShk = 0L; var lHit = 0L; var focT = 0L; var lHap = 0L; var lFr = 0L; var dT = 0L
    var ax = 0f; var ay = 9.8f; var gx0 = 0f; var gy0 = 0f; var dx0 = 0f; var dy0 = 0f
    var sw = 1080f; var sh = 2400f; var topB = 110f; var botB = 2340f

    val ch by lazy { Choreographer.getInstance() }
    val fc = Float::class.java; val ic = Int::class.java; val bc = Boolean::class.java
    fun mtd(c: Class<*>, n: String, vararg p: Class<*>) = runCatching { c.getMethod(n, *p) }.getOrNull()
    val mReq by lazy { mtd(View::class.java, "setRequestedFrameRate", fc) }
    val mVel by lazy { mtd(View::class.java, "setFrameContentVelocity", fc) }
    val mArr by lazy { mtd(Window::class.java, "setFrameRatePowerSavingsBalanced", bc) }
    val mS3 by lazy { mtd(Surface::class.java, "setFrameRate", fc, ic, ic) }
    val mS2 by lazy { mtd(Surface::class.java, "setFrameRate", fc, ic) }

    inline fun ok(b: () -> Unit) { try { b() } catch (_: Throwable) {} }
    fun now() = System.currentTimeMillis()
    fun rn(a: Float, b: Float) = a + Math.random().toFloat() * (b - a)
    fun String.has(s: String) = s.split('|').any { contains(it, true) }
    fun String.end(s: String) = s.split('|').any { endsWith(it) }
    fun isL(a: Activity) = a.javaClass.name == "com.android.launcher.Launcher" || a.javaClass.simpleName == "Launcher"
    fun vib(v: View?, c: Int) { v?.performHapticFeedback(c, H.FLAG_IGNORE_VIEW_SETTING) }
    fun hide(m: It) { m.v.alpha = 0f; m.v.visibility = INV }
    fun fDead() = fRoot?.let { !it.isAttachedToWindow || it.visibility != VIS || it.alpha < 0.1f } == true
    fun desk(): Boolean {
        val a = act ?: return false; val d = a.window?.decorView ?: return false
        return !pau && topR && wFoc && a.hasWindowFocus() && d.isAttachedToWindow &&
            d.visibility == VIS && d.windowVisibility == VIS && km?.isKeyguardLocked != true && pm?.isInteractive != false
    }

    data class It(
        val v: View, val nd: RenderNode, val a0: Float, val v0: Int, val sx: Float, val sy: Float,
        var x: Float = 0f, var y: Float = 0f, var vx: Float = 0f, var vy: Float = 0f,
        var r: Float = 0f, var vr: Float = 0f, var rx: Float = 0f, var ry: Float = 0f, var rr: Float = 0f,
        val rf: Float, val gm: Float, val bnc: Float, val air: Float, val frc: Float, val invM: Float,
        val bx: Float, val by: Float, val w: Float, val h: Float
    )

    inner class Ov(c: Context) : View(c) {
        init { isClickable = false; isFocusable = false; translationZ = 9999f; elevation = 9999f }
        override fun onDraw(c: Canvas) {
            if (sdk < 29 || !c.isHardwareAccelerated) return
            for (i in 0 until items.size) {
                val m = items[i]; c.save()
                c.translate(m.bx + m.x, m.by + m.y); c.rotate(m.r, m.w * 0.5f, m.h * 0.5f)
                if (m.sx != 1f || m.sy != 1f) c.scale(m.sx, m.sy)
                c.drawRenderNode(m.nd); c.restore()
            }
        }
        override fun onTouchEvent(e: M): Boolean {
            if (!on || !desk()) return false
            when (e.actionMasked) {
                M.ACTION_DOWN -> {
                    for (i in items.size - 1 downTo 0) {
                        val m = items[i]; val lx = m.bx + m.x; val ly = m.by + m.y
                        if (e.x in lx..(lx + m.w) && e.y in ly..(ly + m.h)) {
                            items.removeAt(i); items.add(m); drag = m; dx0 = e.x; dy0 = e.y; dT = now(); drg = false
                            gx0 = e.x - lx; gy0 = e.y - ly; m.vx = 0f; m.vy = 0f; m.vr = 0f
                            vt?.recycle(); vt = VelocityTracker.obtain().also { it.addMovement(e) }; invalidate(); return true
                        }
                    }
                    return false
                }
                M.ACTION_MOVE -> {
                    val m = drag ?: return false; vt?.addMovement(e)
                    if (!drg && hypot(e.x - dx0, e.y - dy0) > 20f) { drg = true; vib(this, H.CLOCK_TICK) }
                    if (drg) {
                        m.x = (e.x - gx0).coerceIn(0f, (sw - m.w).coerceAtLeast(0f)) - m.bx
                        m.y = (e.y - gy0).coerceIn(topB, (botB - m.h).coerceAtLeast(topB)) - m.by
                        m.vx = 0f; m.vy = 0f; m.vr = 0f; ok { mVel?.invoke(this, 2500f) }; invalidate()
                    }
                    return true
                }
                M.ACTION_UP, M.ACTION_CANCEL -> {
                    val m = drag ?: return false; drag = null; vt?.addMovement(e); vt?.computeCurrentVelocity(1000, 6500f)
                    val tvx = vt?.xVelocity ?: 0f; val tvy = vt?.yVelocity ?: 0f; vt?.recycle(); vt = null
                    if (e.actionMasked == M.ACTION_UP && !drg && now() - dT < 350) {
                        ok { m.v.alpha = m.a0; m.v.visibility = m.v0; m.v.performClick(); if (on) hide(m) }
                    } else {
                        m.vx = (tvx * 0.55f).coerceIn(-3500f, 3500f); m.vy = (tvy * 0.55f).coerceIn(-3500f, 3500f)
                        m.vr = (tvx * if (m.rf < 0.03f) 0.03f else 0.08f).coerceIn(-450f, 450f)
                    }
                    drg = false; return true
                }
            }
            return false
        }
    }

    fun clrD() { drag = null; drg = false; ok { vt?.recycle() }; vt = null }

    val sL = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            if (!desk()) { hits = 0; sm?.unregisterListener(this); reg = false; return }
            val x = e.values[0]; val y = e.values[1]; val z = e.values[2]
            ax += (-x - ax) * 0.28f; ay += (y - ay) * 0.28f
            if (x * x + y * y + z * z > 340f) {
                val t = now(); if (t - lHit > 300L) hits = 0; lHit = t; hits++
                if (hits >= 2 && t - lShk > 1000L && t - focT > 650L) { hits = 0; lShk = t; act?.let { tog(it) } }
            }
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    fun sHz(a: Activity?, r: Float) = ok {
        val vri = XH.callMethod(a?.window?.decorView ?: return@ok, "getViewRootImpl") ?: return@ok
        val s = XH.getObjectField(vri, "mSurface") as? Surface ?: return@ok
        if (!s.isValid) return@ok
        val c = if (r > 0f) 1 else 0; val f3 = mS3
        if (f3 != null) f3.invoke(s, r, c, c) else mS2?.invoke(s, r, c)
    }

    fun hz(a: Activity?, up: Boolean) = ok {
        if (!up) {
            if (!bst) return@ok; bst = false
            a?.window?.let { w -> val lp = w.attributes; lp.preferredDisplayModeId = oMode; lp.preferredRefreshRate = oHz; w.attributes = lp; ok { mArr?.invoke(w, true) } }
            ov?.let { ok { mReq?.invoke(it, 0f) } }; sHz(a, 0f); return@ok
        }
        val w = a?.window ?: return@ok; val lp = w.attributes
        if (!bst) { oHz = lp.preferredRefreshRate; oMode = lp.preferredDisplayModeId }
        val d = if (sdk >= 30) a.display else a.windowManager.defaultDisplay
        val cur = d?.mode; var bh = cur?.refreshRate ?: 120f; var bi = cur?.modeId ?: 0
        d?.supportedModes?.forEach { m ->
            if ((cur == null || (m.physicalWidth == cur.physicalWidth && m.physicalHeight == cur.physicalHeight)) && m.refreshRate > bh) { bh = m.refreshRate; bi = m.modeId }
        }
        val r = bh.coerceAtLeast(120f); if (bi != 0) lp.preferredDisplayModeId = bi
        lp.preferredRefreshRate = r; w.attributes = lp; ok { mArr?.invoke(w, false) }
        ov?.let { ok { mReq?.invoke(it, r) }; ok { mVel?.invoke(it, 2500f) } }
        sHz(a, r); bst = true
    }

    fun hap(s: Float) { val t = now(); if (s > 450f && t - lHap > 140) { lHap = t; vib(act?.window?.decorView, H.CLOCK_TICK) } }

    fun rec(v: View): RenderNode? {
        if (sdk < 29 || v.width <= 0 || v.height <= 0) return null
        val n = RenderNode("g"); n.setPosition(0, 0, v.width, v.height); n.alpha = v.alpha
        val rc = n.beginRecording(v.width, v.height); var done = false
        try {
            if (v.clipToOutline) ok {
                val o = Outline(); v.outlineProvider?.getOutline(v, o); val r = Rect()
                if (o.getRect(r) && !r.isEmpty) {
                    if (o.radius > 0f) rc.clipPath(Path().apply { addRoundRect(RectF(r), o.radius, o.radius, Path.Direction.CW) }) else rc.clipRect(r)
                }
            }
            if (v.scrollX != 0 || v.scrollY != 0) rc.translate(-v.scrollX.toFloat(), -v.scrollY.toFloat())
            v.draw(rc); done = true
        } catch (_: Throwable) {} finally { n.endRecording() }
        if (!done) { n.discardDisplayList(); return null }
        n.setUseCompositingLayer(true, null); return n
    }

    fun clean() {
        on = false; clrD(); stopL(); hz(act, false); fRoot = null
        retA?.let { if (it.isStarted || it.isRunning) ok { it.cancel() } }; retA = null
        for (i in 0 until items.size) {
            val m = items[i]; ok { m.v.alpha = m.a0; m.v.visibility = m.v0 }
            ok { if (sdk >= 29) { m.nd.setUseCompositingLayer(false, null); m.nd.discardDisplayList() } }
        }
        items.clear(); ov?.let { ok { (it.parent as? ViewGroup)?.removeView(it) } }; ov = null
    }

    val fCb = object : Choreographer.FrameCallback {
        override fun doFrame(ns: Long) {
            val o = ov; if (!on || !desk() || o == null) { run = false; return }
            if (fDead()) { clean(); return }
            try {
                val rdt = if (lFr == 0L) 0.0083f else ((ns - lFr) / 1e9f).coerceIn(0.001f, 0.033f)
                lFr = ns; val dt = rdt * 2f; val fs = rdt * 60f; val rd = 0.97f.pow(fs)
                val gx = ax * 260f * dt; val gy = ay * 260f * dt; val n = items.size
                for (i in 0 until n) {
                    val m = items[i]; if (m.v.alpha != 0f || m.v.visibility != INV) hide(m)
                    if (m === drag) continue
                    val dmp = m.air.pow(fs)
                    m.vx = (m.vx + gx * m.gm) * dmp; m.vy = (m.vy + gy * m.gm) * dmp
                    m.x += m.vx * dt; m.y += m.vy * dt; m.r += m.vr * dt; m.vr *= rd
                }
                for (i in 0 until n) {
                    val a = items[i]
                    for (j in i + 1 until n) {
                        val b = items[j]
                        val dx = (b.bx + b.x + b.w * 0.5f) - (a.bx + a.x + a.w * 0.5f)
                        val dy = (b.by + b.y + b.h * 0.5f) - (a.by + a.y + a.h * 0.5f)
                        val ox = (a.w + b.w) * 0.43f - abs(dx); val oy = (a.h + b.h) * 0.43f - abs(dy)
                        if (ox <= 0f || oy <= 0f) continue
                        val wa = if (a === drag) 0f else a.invM; val wb = if (b === drag) 0f else b.invM
                        val ws = wa + wb; if (ws <= 0f) continue
                        val ra = wa / ws; val rb = wb / ws; val rs = (a.bnc + b.bnc) * 0.38f
                        if (ox < oy) {
                            val s = if (dx == 0f) 1f else sign(dx); val p = ox * 0.85f
                            a.x -= s * p * ra; b.x += s * p * rb; val rv = (b.vx - a.vx) * s
                            if (rv < 0f) {
                                val imp = -(1f + if (rv < -45f) rs else 0f) * rv
                                a.vx -= s * imp * ra; b.vx += s * imp * rb
                                val t = (b.vy - a.vy) * 0.14f; a.vr += t * a.rf * s; b.vr -= t * b.rf * s
                            }
                        } else {
                            val s = if (dy == 0f) 1f else sign(dy); val p = oy * 0.85f
                            a.y -= s * p * ra; b.y += s * p * rb; val rv = (b.vy - a.vy) * s
                            if (rv < 0f) {
                                val imp = -(1f + if (rv < -45f) rs else 0f) * rv
                                a.vy -= s * imp * ra; b.vy += s * imp * rb
                                val t = (b.vx - a.vx) * 0.14f; a.vr -= t * a.rf * s; b.vr += t * b.rf * s
                            }
                        }
                    }
                }
                for (i in 0 until n) {
                    val m = items[i]; if (m === drag) continue
                    val wx = m.bx + m.x; val wy = m.by + m.y; val mx = (sw - m.w).coerceAtLeast(0f)
                    if (mx <= 0f) { m.x = 0f; m.vx = 0f }
                    else if (wx < 0f) { m.x = -m.bx; hap(abs(m.vx)); m.vx = abs(m.vx) * m.bnc; m.vr += m.vy * m.rf }
                    else if (wx > mx) { m.x = mx - m.bx; hap(abs(m.vx)); m.vx = -abs(m.vx) * m.bnc; m.vr -= m.vy * m.rf }
                    val my = (botB - m.h).coerceAtLeast(topB)
                    if (my <= topB) { m.y = topB - m.by; m.vy = 0f }
                    else if (wy < topB) { m.y = topB - m.by; hap(abs(m.vy)); m.vy = abs(m.vy) * m.bnc }
                    else if (wy > my) { m.y = my - m.by; hap(abs(m.vy)); m.vy = -abs(m.vy) * m.bnc; m.vx *= m.frc.pow(fs); m.vr += m.vx * m.rf * 0.8f }
                }
                ok { mVel?.invoke(o, 2500f) }; o.invalidate(); ch.postFrameCallback(this)
            } catch (_: Throwable) { run = false }
        }
    }

    fun startL() { if (!run) { run = true; lFr = 0L; ch.removeFrameCallback(fCb); ch.postFrameCallback(fCb) } }
    fun stopL() { run = false; lFr = 0L; ok { ch.removeFrameCallback(fCb) } }

    fun sync(a: Activity) {
        if (desk()) {
            if (!reg) { sm?.unregisterListener(sL); sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm?.registerListener(sL, it, 8333); reg = true } }
            val d = a.window?.decorView as? ViewGroup
            if (on && ov != null && d != null) {
                if (fDead()) { clean(); return }
                if (ov?.parent !== d) { (ov?.parent as? ViewGroup)?.removeView(ov); d.addView(ov, ViewGroup.LayoutParams(-1, -1)) }
                for (i in 0 until items.size) hide(items[i])
                ov?.bringToFront(); ov?.invalidate(); hz(a, true); startL()
            }
        } else { clrD(); stopL(); hz(a, false); hits = 0; sm?.unregisterListener(sL); reg = false }
    }

    override fun handleLoadPackage(lp: XC_LoadPackage.LoadPackageParam) {
        if (lp.packageName != "com.android.launcher") return
        fun hk(m: String, vararg t: Any, f: (XC_MethodHook.MethodHookParam) -> Unit) =
            XH.findAndHookMethod(Activity::class.java, m, *t, object : XC_MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) = ok { f(p) }
            })
        hk("onResume") { p ->
            val a = p.thisObject as Activity
            if (isL(a)) {
                val wp = pau; act = a; pau = false; topR = true; wFoc = a.hasWindowFocus()
                if (wp || wFoc) focT = now()
                val d = a.window?.decorView as? ViewGroup; val dm = a.resources.displayMetrics
                sw = if (d != null && d.width > 0) d.width.toFloat() else dm.widthPixels.toFloat()
                sh = if (d != null && d.height > 0) d.height.toFloat() else dm.heightPixels.toFloat()
                val c = a.applicationContext
                if (sm == null) sm = c.getSystemService("sensor") as? SensorManager
                if (km == null) km = c.getSystemService("keyguard") as? KeyguardManager
                if (pm == null) pm = c.getSystemService("power") as? PowerManager
                if (d != null && d !== hDec) {
                    hDec = d; d.viewTreeObserver.addOnWindowFocusChangeListener { f -> ok { wFoc = f; if (f) focT = now(); act?.let { sync(it) } } }
                }
                sync(a)
            }
        }
        ok { hk("onTopResumedActivityChanged", bc) { p -> val a = p.thisObject as Activity; if (isL(a)) { act = a; topR = p.args[0] as Boolean; if (topR) focT = now(); sync(a) } } }
        hk("onWindowFocusChanged", bc) { p -> val a = p.thisObject as Activity; if (isL(a)) { act = a; wFoc = p.args[0] as Boolean; if (wFoc) focT = now(); sync(a) } }
        val off: (XC_MethodHook.MethodHookParam) -> Unit = { p -> val a = p.thisObject as Activity; if (a == act) { pau = true; topR = false; wFoc = false; sync(a) } }
        hk("onPause", f = off); hk("onStop", f = off)
        hk("onDestroy") { p -> val a = p.thisObject as Activity; if (a == act) { clean(); sm?.unregisterListener(sL); reg = false; act = null; hDec = null } }
    }

    fun tog(a: Activity) = a.runOnUiThread {
        ok {
            if (act != a || !desk() || now() - focT < 650L) return@ok
            if (on) { vib(a.window?.decorView, H.LONG_PRESS); reset(true) }
            else if (go(a)) { vib(a.window?.decorView, H.LONG_PRESS) }
        }
    }

    fun findF(v: View): ViewGroup? {
        if (v === ov || v.visibility != VIS || v.alpha < 0.1f) return null
        val c = v.javaClass.name
        if (c.has("Workspace|Hotseat|AllApps|Recents|FolderIcon|ShortcutAndWidget")) return null
        if (v is ViewGroup) {
            val tn = v.tag?.javaClass?.name ?: ""
            if ((c.has("Folder") || tn.has("Folder")) && !c.has("Icon|Preview|Shortcut|Badge|Decor|DragLayer|Root") &&
                v.width > sw * 0.45f && v.height > sh * 0.18f) {
                val l = IntArray(2); v.getLocationOnScreen(l)
                if (l[0] + v.width * 0.5f in 0f..sw && l[1] + v.height * 0.5f in 0f..sh) return v
            }
            for (i in 0 until v.childCount) findF(v.getChildAt(i))?.let { return it }
        }
        return null
    }

    fun go(a: Activity): Boolean {
        if (sdk < 29 || !desk()) return false
        val root = a.window?.decorView as? ViewGroup ?: return false
        clean()
        if (root.width > 0 && root.height > 0) { sw = root.width.toFloat(); sh = root.height.toFloat() }
        val rl = IntArray(2); root.getLocationOnScreen(rl)
        val of = findF(root)
        if (of != null) { col(of, rl, true); if (items.isNotEmpty()) fRoot = of }
        if (items.isEmpty()) col(root, rl, false)
        if (items.isEmpty()) return false
        var minT = 110f; var maxB = sh - 60f
        for (m in items) { if (m.by < minT) minT = m.by; if (m.by + m.h > maxB) maxB = m.by + m.h }
        topB = minT.coerceAtLeast(0f); botB = maxB.coerceAtMost(sh)
        val o = Ov(a); root.addView(o, ViewGroup.LayoutParams(-1, -1)); o.bringToFront(); ov = o
        for (m in items) hide(m)
        hz(a, true); on = true; startL(); return true
    }

    fun reset(anim: Boolean) {
        on = false; clrD(); stopL()
        if (anim && items.isNotEmpty() && ov != null) {
            for (m in items) { m.rx = m.x; m.ry = m.y; m.rr = m.r }
            retA?.let { if (it.isStarted || it.isRunning) ok { it.cancel() } }
            val va = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 450L; interpolator = OvershootInterpolator(1.2f)
                addUpdateListener { a ->
                    val inv = 1f - (a.animatedValue as Float)
                    for (i in 0 until items.size) { val m = items[i]; m.x = m.rx * inv; m.y = m.ry * inv; m.r = m.rr * inv }
                    ov?.let { ok { mVel?.invoke(it, 2500f) }; it.invalidate() }
                }
                addListener(object : AnimatorListenerAdapter() { override fun onAnimationEnd(animation: Animator) { if (retA == animation) clean() } })
            }
            retA = va; va.start()
        } else clean()
    }

    fun col(v: View, rl: IntArray, inF: Boolean) {
        if (v === ov || v.visibility != VIS || v.alpha < 0.1f) return
        val w = v.width.toFloat(); val h = v.height.toFloat(); val c = v.javaClass.name
        val skip = v is EditText || c.end("Workspace|Hotseat|DragLayer|CellLayout|PagedView|LauncherRootView|RecyclerView|GridView|ViewPager") ||
            c.has("ShortcutAndWidget|AllApps|Recents|PageIndicator|Scrim|ResizeFrame|DragOutline|FolderName|FolderTitle|FolderPaged|FolderGrid|FolderContent|FolderFooter")
        if (w > 40f && h > 40f && !skip) {
            val sx = v.scaleX; val sy = v.scaleY; val vw = w * abs(sx); val vh = h * abs(sy)
            val l = IntArray(2); v.getLocationOnScreen(l)
            val cx = l[0] + vw * 0.5f; val cy = l[1] + vh * 0.5f
            val onS = cx in 0f..sw && cy in 40f..sh && l[0] >= -80 && l[0] + vw <= sw + 80
            val fitL = vw <= sw * 1.1f && vh <= sh * 0.9f && vw * vh < sw * sh * 0.85f
            val fitI = vw < sw * 0.45f && vh < sh * 0.25f
            if (onS && (if (inF) fitI else fitL)) {
                val pn = v.parent?.javaClass?.name ?: ""; val lp = v.layoutParams?.javaClass?.name ?: ""; val tn = v.tag?.javaClass?.name ?: ""
                val isG = pn.has("ShortcutAndWidget") || lp.has("CellLayout") || (inF && pn.has("RecyclerView|GridView"))
                val isW = !inF && (v is AppWidgetHostView || c.has("Widget|CardHost|Seedling|CardView"))
                val isF = !inF && (c.has("FolderIcon") || (isG && c.has("Folder")))
                val isT = if (inF) tn.has("ItemInfo|AppInfo|ShortcutInfo|WorkspaceItem") && !tn.has("Folder")
                else ((tn.has("ItemInfo|AppInfo|ShortcutInfo|Widget|CardInfo|Seedling") && !tn.has("Folder")) || (isG && tn.has("Folder")))
                val isTitle = inF && !isT && !isG && v is TextView && vh < vw * 0.75f
                val isI = fitI && !isTitle && v.isClickable && (v is TextView || v is ImageView || c.has("Bubble|Icon"))
                if (isW || isF || isT || isG || isI) {
                    val nd = rec(v) ?: return; val lg = !fitI || isW || isF
                    items.add(It(v, nd, v.alpha, v.visibility, sx, sy,
                        vx = rn(-550f, 550f), vy = rn(-420f, 120f), vr = rn(-1f, 1f) * if (lg) 65f else 220f,
                        rf = (if (lg) 0.012f else 0.05f) * rn(0.65f, 1.45f),
                        gm = rn(0.72f, 1.32f), bnc = if (lg) rn(0.32f, 0.52f) else rn(0.42f, 0.78f),
                        air = rn(0.974f, 0.992f), frc = rn(0.78f, 0.95f), invM = if (lg) 0.25f else 1f / rn(0.75f, 1.35f),
                        bx = (l[0] - rl[0]).toFloat(), by = (l[1] - rl[1]).toFloat(), w = vw, h = vh))
                    return
                }
            }
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) col(v.getChildAt(i), rl, inF)
    }
}
