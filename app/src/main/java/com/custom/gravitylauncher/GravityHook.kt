@file:Suppress("DEPRECATION", "NewApi")

package com.custom.gravitylauncher

import android.animation.*
import android.app.*
import android.appwidget.AppWidgetHostView
import android.content.*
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
    companion object {
        private val SKIP_PKGS = setOf(
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.android.phone",
            "com.android.providers.settings"
        )
    }

    @Volatile var act: Activity? = null
    var hDec: View? = null
    var sm: SensorManager? = null; var km: KeyguardManager? = null; var pm: PowerManager? = null
    var ov: Ov? = null; var fRoot: View? = null
    var retA: ValueAnimator? = null; var drag: It? = null; var vt: VelocityTracker? = null
    var sTh: HandlerThread? = null; var sH: Handler? = null
    val items = mutableListOf<It>()
    val sdk = Build.VERSION.SDK_INT; val VIS = View.VISIBLE; val INV = View.INVISIBLE
    val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    // Настройки из MainActivity (подхватываются на лету)
    val xPrefs by lazy { XSharedPreferences("com.custom.gravitylauncher", "gravity_prefs") }
    @Volatile var pGravScale = 1.0f
    @Volatile var pBounceScale = 1.0f
    @Volatile var pShakeSq = 340f
    @Volatile var pCollide = false
    @Volatile var pAntiGrav = false
    @Volatile var pHaptic = true

    fun loadPrefs() = ok {
        xPrefs.reload()
        pGravScale = (xPrefs.getInt("gravity", 100).coerceIn(10, 250)) / 100f
        pBounceScale = (xPrefs.getInt("bounce", 100).coerceIn(0, 180)) / 100f
        val shVal = xPrefs.getInt("shake", 50).coerceIn(0, 100)
        // 0% -> 520f (нужно сильно трясти), 50% -> 340f (стандарт), 100% -> 180f (легко срабатывает)
        pShakeSq = 520f - shVal * 3.4f
        pCollide = xPrefs.getBoolean("collide", false)
        pAntiGrav = xPrefs.getBoolean("antigrav", false)
        pHaptic = xPrefs.getBoolean("haptic", true)
    }

    var homePkg: String? = null
    val homeActs = HashSet<String>()

    @Volatile var on = false; @Volatile var pau = true; @Volatile var busy = false
    @Volatile var locked = false; @Volatile var screenOn = true
    @Volatile var rot = Surface.ROTATION_0
    @Volatile var ax = 0f; @Volatile var ay = 9.8f
    @Volatile var focT = 0L; @Volatile var hits = 0

    var reg = false; var run = false; var bst = false; var drg = false; var brReg = false
    var oHz = 0f; var oMode = 0; var curHz = 0f; var curMode = 0
    var lShk = 0L; var lHit = 0L; var lHap = 0L; var lFr = 0L; var lHz = 0L; var dT = 0L
    var gx0 = 0f; var gy0 = 0f; var dx0 = 0f; var dy0 = 0f
    var sw = 1080f; var sh = 2400f; var topB = 110f; var botB = 2340f

    val ch by lazy { Choreographer.getInstance() }
    val fc = Float::class.java; val ic = Int::class.java; val bc = Boolean::class.java
    val velObj: Any = 5000f
    fun mtd(c: Class<*>, n: String, vararg p: Class<*>) = runCatching { c.getMethod(n, *p) }.getOrNull()
    val mReq by lazy { mtd(View::class.java, "setRequestedFrameRate", fc) }
    val mVel by lazy { mtd(View::class.java, "setFrameContentVelocity", fc) }
    val mArr by lazy { mtd(Window::class.java, "setFrameRatePowerSavingsBalanced", bc) }
    val mS3 by lazy { mtd(Surface::class.java, "setFrameRate", fc, ic, ic) }
    val mS2 by lazy { mtd(Surface::class.java, "setFrameRate", fc, ic) }
    val mSc4 by lazy { mtd(SurfaceControl.Transaction::class.java, "setFrameRate", SurfaceControl::class.java, fc, ic, ic) }
    val mSc3 by lazy { mtd(SurfaceControl.Transaction::class.java, "setFrameRate", SurfaceControl::class.java, fc, ic) }

    inline fun ok(b: () -> Unit) { try { b() } catch (_: Throwable) {} }
    fun log(msg: String) = ok { XposedBridge.log("GravityHook: $msg") }
    fun now() = System.currentTimeMillis()
    fun rn(a: Float, b: Float) = a + Math.random().toFloat() * (b - a)
    fun dec(k: Float, fs: Float): Float { val x = k * fs; return 1f / (1f + x + 0.5f * x * x) }
    fun String.has(s: String) = s.split('|').any { contains(it, true) }
    fun String.end(s: String) = s.split('|').any { endsWith(it) }
    fun vib(v: View?, c: Int) { if (pHaptic) v?.performHapticFeedback(c, H.FLAG_IGNORE_VIEW_SETTING) }
    fun hide(m: It) { m.v.alpha = 0f; m.v.visibility = INV }
    fun fDead() = fRoot?.let { !it.isAttachedToWindow || it.visibility != VIS || it.alpha < 0.1f } == true
    fun updSys() { locked = km?.isKeyguardLocked == true; screenOn = pm?.isInteractive != false }
    fun updRot(a: Activity) = ok {
        val d = if (sdk >= 30) a.display else a.windowManager.defaultDisplay
        if (d != null) rot = d.rotation
    }

    fun isL(a: Activity): Boolean {
        val pkg = a.packageName ?: return false
        if (homePkg != pkg) {
            homePkg = pkg
            homeActs.clear()
            ok {
                val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(pkg)
                a.packageManager.queryIntentActivities(i, 0).forEach { ri ->
                    ri.activityInfo?.let { ai ->
                        ai.name?.let { homeActs.add(it) }
                        ai.targetActivity?.let { homeActs.add(it) }
                    }
                }
            }
            log("init pkg=$pkg homeActs=$homeActs")
        }
        val cls = a.javaClass.name
        if (cls in homeActs) return true
        if (a.intent?.hasCategory(Intent.CATEGORY_HOME) == true) return true
        val sn = a.javaClass.simpleName
        return homeActs.isEmpty() &&
            (sn.contains("Launcher", true) || sn.contains("Home", true)) &&
            !cls.has("Settings|Picker|Preview|Wallpaper|Widget|Dialog|Search|Theme|Permission|AppInfo|Customize|Edit|Backup|Store")
    }

    fun desk(): Boolean {
        if (pau || locked || !screenOn) return false
        val a = act ?: return false
        val d = a.window?.decorView ?: return false
        return d.isAttachedToWindow && d.visibility == VIS && d.windowVisibility == VIS && a.hasWindowFocus()
    }

    val br = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            when (i?.action) {
                Intent.ACTION_SCREEN_OFF -> { screenOn = false; locked = true }
                Intent.ACTION_SCREEN_ON -> { screenOn = true; locked = km?.isKeyguardLocked == true }
                Intent.ACTION_USER_PRESENT -> { screenOn = true; locked = false; focT = now() }
            }
            act?.let { sync(it) }
        }
    }

    fun sHandler(): Handler? = runCatching {
        var h = sH
        if (h == null || sTh?.isAlive != true) {
            val t = HandlerThread("g_s", android.os.Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
            sTh = t; h = Handler(t.looper); sH = h
        }
        h
    }.getOrNull()

    fun regSensor(): Boolean {
        val m = sm ?: return false
        val s = m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return false
        m.unregisterListener(sL)
        val h = sHandler()
        if (h != null) {
            if (runCatching { m.registerListener(sL, s, 10000, h) }.getOrDefault(false)) return true
            if (runCatching { m.registerListener(sL, s, SensorManager.SENSOR_DELAY_GAME, h) }.getOrDefault(false)) return true
        }
        if (runCatching { m.registerListener(sL, s, SensorManager.SENSOR_DELAY_GAME) }.getOrDefault(false)) return true
        return runCatching { m.registerListener(sL, s, SensorManager.SENSOR_DELAY_UI) }.getOrDefault(false)
    }

    data class It(
        val v: View, val nd: RenderNode, val a0: Float, val v0: Int, val isFld: Boolean,
        var x: Float = 0f, var y: Float = 0f, var vx: Float = 0f, var vy: Float = 0f,
        var r: Float = 0f, var vr: Float = 0f, var rx: Float = 0f, var ry: Float = 0f, var rr: Float = 0f,
        val rf: Float, val gm: Float, val bnc: Float, val ka: Float, val kf: Float, val kr: Float,
        val bx: Float, val by: Float, val w: Float, val h: Float
    )

    inner class Ov(c: Context) : View(c) {
        init {
            isClickable = false; isFocusable = false
            translationZ = 9999f; elevation = 9999f
            setWillNotDraw(false)
            if (sdk >= 29) isForceDarkAllowed = false
        }
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            if (ow > 0 && oh > 0 && (w != ow || h != oh) && (on || retA != null)) clean()
        }
        override fun onDraw(c: Canvas) {
            if (sdk < 29 || !c.isHardwareAccelerated) return
            mVel?.let { ok { it.invoke(this, velObj) } }
            val n = items.size
            for (i in 0 until n) c.drawRenderNode(items[i].nd)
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
                        m.vx = 0f; m.vy = 0f; m.vr = 0f
                        m.nd.translationX = m.bx + m.x; m.nd.translationY = m.by + m.y
                        mVel?.let { ok { it.invoke(this, velObj) } }; invalidate()
                    }
                    return true
                }
                M.ACTION_UP, M.ACTION_CANCEL -> {
                    val m = drag ?: return false; drag = null; vt?.addMovement(e); vt?.computeCurrentVelocity(1000, 6500f)
                    val tvx = vt?.xVelocity ?: 0f; val tvy = vt?.yVelocity ?: 0f; vt?.recycle(); vt = null
                    if (e.actionMasked == M.ACTION_UP && !drg && now() - dT < 350) {
                        ok {
                            m.v.alpha = m.a0; m.v.visibility = m.v0; m.v.performClick()
                            if (m.isFld) clean() else if (on) hide(m)
                        }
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
            if (pau || locked || !screenOn) { hits = 0; return }
            val x = e.values[0]; val y = e.values[1]; val z = e.values[2]
            val sx: Float; val sy: Float
            when (rot) {
                Surface.ROTATION_90 -> { sx = y; sy = x }
                Surface.ROTATION_180 -> { sx = x; sy = -y }
                Surface.ROTATION_270 -> { sx = -y; sy = -x }
                else -> { sx = -x; sy = y }
            }
            ax += (sx - ax) * 0.30f; ay += (sy - ay) * 0.30f
            if (x * x + y * y + z * z > pShakeSq) {
                val t = now(); if (t - lHit > 300L) hits = 0; lHit = t; hits++
                if (hits >= 2 && t - lShk > 1000L && t - focT > 650L) {
                    hits = 0; lShk = t; act?.let { tog(it) }
                }
            }
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    fun sHz(a: Activity?, r: Float) = ok {
        val vri = XH.callMethod(a?.window?.decorView ?: return@ok, "getViewRootImpl") ?: return@ok
        val c = if (r > 0f) 1 else 0
        var done = false
        ok {
            val sc = XH.callMethod(vri, "getSurfaceControl") as? SurfaceControl
            if (sc != null && sc.isValid) {
                val tx = SurfaceControl.Transaction()
                try {
                    val f4 = mSc4
                    if (f4 != null) { f4.invoke(tx, sc, r, c, c); done = true }
                    else mSc3?.let { it.invoke(tx, sc, r, c); done = true }
                    if (done) tx.apply()
                } finally { tx.close() }
            }
        }
        if (!done) ok {
            val s = XH.getObjectField(vri, "mSurface") as? Surface
            if (s != null && s.isValid) {
                val f3 = mS3
                if (f3 != null) f3.invoke(s, r, c, c) else mS2?.invoke(s, r, c)
            }
        }
    }

    fun hz(a: Activity?, up: Boolean) = ok {
        if (!up) {
            if (!bst) return@ok; bst = false; curHz = 0f; curMode = 0
            a?.window?.let { w ->
                val lp = w.attributes; lp.preferredDisplayModeId = oMode; lp.preferredRefreshRate = oHz; w.attributes = lp
                ok { mArr?.invoke(w, true) }; w.decorView?.let { ok { mReq?.invoke(it, Float.NaN) } }
            }
            ov?.let { ok { mReq?.invoke(it, Float.NaN) } }; sHz(a, 0f); return@ok
        }
        val w = a?.window ?: return@ok; val lp = w.attributes
        if (!bst) { oHz = lp.preferredRefreshRate; oMode = lp.preferredDisplayModeId }
        val d = if (sdk >= 30) a.display else a.windowManager.defaultDisplay
        val cur = d?.mode; var bh = cur?.refreshRate ?: 0f; var bi = cur?.modeId ?: 0
        d?.supportedModes?.forEach { m ->
            if ((cur == null || (m.physicalWidth == cur.physicalWidth && m.physicalHeight == cur.physicalHeight)) && m.refreshRate > bh) {
                bh = m.refreshRate; bi = m.modeId
            }
        }
        val r = if (bh > 0f) bh else 120f
        if (bi != 0) lp.preferredDisplayModeId = bi
        lp.preferredRefreshRate = r; w.attributes = lp; ok { mArr?.invoke(w, false) }
        w.decorView?.let { ok { mReq?.invoke(it, r) } }
        ov?.let { ok { mReq?.invoke(it, r) }; mVel?.let { mv -> ok { mv.invoke(it, velObj) } } }
        sHz(a, r); curHz = r; curMode = bi; lHz = System.nanoTime(); bst = true
    }

    fun hap(s: Float) { val t = now(); if (s > 450f && t - lHap > 140) { lHap = t; vib(act?.window?.decorView, H.CLOCK_TICK) } }

    fun hasVisiblePixels(bmp: Bitmap): Boolean {
        val w = bmp.width; val h = bmp.height
        val sx = max(1, w / 8); val sy = max(1, h / 8)
        var cnt = 0; var y = sy / 2
        while (y < h) {
            var x = sx / 2
            while (x < w) {
                if (Color.alpha(bmp.getPixel(x, y)) > 20) { cnt++; if (cnt >= 4) return true }
                x += sx
            }
            y += sy
        }
        return false
    }

    fun makeNode(vw: Int, vh: Int, alpha: Float, bx: Float, by: Float): RenderNode {
        return RenderNode("g").apply {
            setPosition(0, 0, vw, vh)
            this.alpha = alpha
            isForceDarkAllowed = false
            pivotX = vw * 0.5f; pivotY = vh * 0.5f
            translationX = bx; translationY = by; rotationZ = 0f
        }
    }

    fun rec(v: View, sx: Float, sy: Float, bx: Float, by: Float, isFld: Boolean, isW: Boolean, winSnap: Bitmap?): RenderNode? {
        val vw = (v.width * abs(sx)).roundToInt(); val vh = (v.height * abs(sy)).roundToInt()
        if (sdk < 29 || vw <= 0 || vh <= 0) return null

        // 1. Для папок: вырезаем реальный снимок с экрана (PixelCopy) — сохраняет все мини-иконки внутри и блюр
        if (isFld && winSnap != null) {
            val crop = runCatching {
                val x0 = bx.roundToInt().coerceIn(0, winSnap.width - 1)
                val y0 = by.roundToInt().coerceIn(0, winSnap.height - 1)
                val cw = min(vw, winSnap.width - x0)
                val ch = min(vh, winSnap.height - y0)
                if (cw > 0 && ch > 0) Bitmap.createBitmap(winSnap, x0, y0, cw, ch) else null
            }.getOrNull()
            if (crop != null) {
                val n = makeNode(vw, vh, v.alpha, bx, by)
                val rc = n.beginRecording(vw, vh)
                try {
                    var clipped = false
                    ok {
                        val o = Outline(); v.outlineProvider?.getOutline(v, o); val r = Rect()
                        if (o.getRect(r) && !r.isEmpty) {
                            val rf = RectF(r.left * abs(sx), r.top * abs(sy), r.right * abs(sx), r.bottom * abs(sy))
                            if (o.radius > 0f) rc.clipPath(Path().apply { addRoundRect(rf, o.radius * abs(sx), o.radius * abs(sy), Path.Direction.CW) })
                            else rc.clipRect(rf)
                            clipped = true
                        }
                    }
                    if (!clipped) {
                        val rad = min(vw, vh) * 0.22f
                        rc.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, vw.toFloat(), vh.toFloat()), rad, rad, Path.Direction.CW) })
                    }
                    rc.drawBitmap(crop, 0f, 0f, bmpPaint)
                } finally { n.endRecording() }
                return n
            }
        }

        // 2. Для обычных иконок: чистый ARGB_8888 Bitmap — защита от перекраски цветов
        if (!isFld && !isW) {
            val bmp = runCatching {
                val b = Bitmap.createBitmap(vw, vh, Bitmap.Config.ARGB_8888)
                b.eraseColor(Color.TRANSPARENT)
                val sc = Canvas(b)
                if (sx != 1f || sy != 1f) {
                    if (sx < 0f) sc.translate(vw.toFloat(), 0f)
                    if (sy < 0f) sc.translate(0f, vh.toFloat())
                    sc.scale(sx, sy)
                }
                if (v.scrollX != 0 || v.scrollY != 0) sc.translate(-v.scrollX.toFloat(), -v.scrollY.toFloat())
                v.draw(sc)
                if (hasVisiblePixels(b)) b else null
            }.getOrNull()
            if (bmp != null) {
                val n = makeNode(vw, vh, v.alpha, bx, by)
                val rc = n.beginRecording(vw, vh)
                try { rc.drawBitmap(bmp, 0f, 0f, bmpPaint) } finally { n.endRecording() }
                return n
            }
        }

        // 3. Для виджетов (и запасной вариант): аппаратный RenderNode с выключенным ForceDark
        val n = makeNode(vw, vh, v.alpha, bx, by)
        val rc = n.beginRecording(vw, vh); var done = false
        try {
            if (sx != 1f || sy != 1f) {
                if (sx < 0f) rc.translate(vw.toFloat(), 0f)
                if (sy < 0f) rc.translate(0f, vh.toFloat())
                rc.scale(sx, sy)
            }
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
        ok { n.setUseCompositingLayer(true, null) }; return n
    }

    fun clean() {
        on = false; busy = false; clrD(); stopL(); hz(act, false); fRoot = null
        val ra = retA; retA = null
        ra?.let { if (it.isStarted || it.isRunning) ok { it.cancel() } }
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
                val rdt = if (lFr == 0L) 0.0083f else ((ns - lFr) * 1e-9f).coerceIn(0.001f, 0.033f)
                lFr = ns; val dt = rdt * 2f; val fs = rdt * 60f
                if (curHz > 0f && ns - lHz > 1_000_000_000L) {
                    lHz = ns
                    val a = act; val lp = a?.window?.attributes
                    if (a != null && lp != null) {
                        if (lp.preferredRefreshRate != curHz || (curMode != 0 && lp.preferredDisplayModeId != curMode)) hz(a, true)
                        else sHz(a, curHz)
                    }
                }
                val dir = if (pAntiGrav) -1f else 1f
                val gx = ax * 305f * pGravScale * dir * dt
                val gy = ay * 305f * pGravScale * dir * dt
                val bScale = pBounceScale
                val n = items.size

                for (i in 0 until n) {
                    val m = items[i]; if (m.v.alpha != 0f || m.v.visibility != INV) hide(m)
                    if (m === drag) continue
                    val dmp = dec(m.ka, fs)
                    val bnc = (m.bnc * bScale).coerceAtMost(0.92f)
                    m.vx = (m.vx + gx * m.gm) * dmp; m.vy = (m.vy + gy * m.gm) * dmp
                    m.x += m.vx * dt; m.y += m.vy * dt; m.r += m.vr * dt; m.vr *= dec(m.kr, fs)
                    val wx = m.bx + m.x; val wy = m.by + m.y; val mx = (sw - m.w).coerceAtLeast(0f)
                    if (mx <= 0f) { m.x = 0f; m.vx = 0f }
                    else if (wx < 0f) {
                        m.x = -m.bx; val sp = abs(m.vx); hap(sp)
                        if (sp > 40f) { m.vx = sp * bnc; m.vr += m.vy * m.rf } else m.vx = 0f
                    } else if (wx > mx) {
                        m.x = mx - m.bx; val sp = abs(m.vx); hap(sp)
                        if (sp > 40f) { m.vx = -sp * bnc; m.vr -= m.vy * m.rf } else m.vx = 0f
                    }
                    val my = (botB - m.h).coerceAtLeast(topB)
                    if (my <= topB) { m.y = topB - m.by; m.vy = 0f }
                    else if (wy < topB) {
                        m.y = topB - m.by; val sp = abs(m.vy); hap(sp)
                        if (sp > 40f) { m.vy = sp * bnc; m.vr -= m.vx * m.rf * 0.5f } else m.vy = 0f
                    } else if (wy > my) {
                        m.y = my - m.by; val sp = abs(m.vy); hap(sp)
                        m.vy = if (sp > 40f) -sp * bnc else 0f
                        m.vx *= dec(m.kf, fs)
                        m.vr += (m.vx * m.rf * 1.2f - m.vr) * (0.25f * fs).coerceAtMost(1f)
                    }
                }

                // Опциональные столкновения иконок (включаются в приложении)
                if (pCollide && n > 1) {
                    for (i in 0 until n) {
                        val a = items[i]
                        for (j in i + 1 until n) {
                            val b = items[j]
                            val axc = a.bx + a.x + a.w * 0.5f
                            val ayc = a.by + a.y + a.h * 0.5f
                            val bxc = b.bx + b.x + b.w * 0.5f
                            val byc = b.by + b.y + b.h * 0.5f
                            val dx = bxc - axc
                            val dy = byc - ayc
                            val minDist = (min(a.w, a.h) + min(b.w, b.h)) * 0.44f
                            val dist = hypot(dx, dy)
                            if (dist > 0.001f && dist < minDist) {
                                val overlap = (minDist - dist) * 0.5f
                                val nx = dx / dist; val ny = dy / dist
                                if (a !== drag) { a.x -= nx * overlap; a.y -= ny * overlap }
                                if (b !== drag) { b.x += nx * overlap; b.y += ny * overlap }
                                val rvx = b.vx - a.vx; val rvy = b.vy - a.vy
                                val vn = rvx * nx + rvy * ny
                                if (vn < 0f) {
                                    val imp = -(1f + (0.45f * bScale).coerceAtMost(0.85f)) * vn * 0.5f
                                    if (a !== drag) { a.vx -= imp * nx; a.vy -= imp * ny }
                                    if (b !== drag) { b.vx += imp * nx; b.vy += imp * ny }
                                }
                            }
                        }
                    }
                }

                for (i in 0 until n) {
                    val m = items[i]
                    m.nd.translationX = m.bx + m.x; m.nd.translationY = m.by + m.y; m.nd.rotationZ = m.r
                }

                mVel?.let { ok { it.invoke(o, velObj) } }; o.invalidate(); ch.postFrameCallback(this)
            } catch (_: Throwable) { run = false }
        }
    }

    fun startL() { if (!run) { run = true; lFr = 0L; ch.removeFrameCallback(fCb); ch.postFrameCallback(fCb) } }
    fun stopL() { run = false; lFr = 0L; ok { ch.removeFrameCallback(fCb) } }

    fun sync(a: Activity) {
        if (desk()) {
            loadPrefs()
            updRot(a)
            if (!reg) {
                reg = regSensor()
                if (!reg) log("sensor register failed")
            }
            val d = a.window?.decorView as? ViewGroup
            if (on && ov != null && d != null) {
                if (fDead()) { clean(); return }
                if (ov?.parent !== d) { (ov?.parent as? ViewGroup)?.removeView(ov); d.addView(ov, ViewGroup.LayoutParams(-1, -1)) }
                for (i in 0 until items.size) hide(items[i])
                ov?.bringToFront(); ov?.invalidate(); hz(a, true); startL()
            }
        } else { clrD(); stopL(); hz(a, false); hits = 0; ok { sm?.unregisterListener(sL) }; reg = false }
    }

    fun onActResume(a: Activity) {
        if (!isL(a)) return
        loadPrefs()
        val wp = pau; val prev = act
        act = a; pau = false
        if (wp || prev !== a || a.hasWindowFocus()) focT = now()
        if (prev !== a) log("attached to ${a.javaClass.name}")
        val d = a.window?.decorView as? ViewGroup; val dm = a.resources.displayMetrics
        sw = if (d != null && d.width > 0) d.width.toFloat() else dm.widthPixels.toFloat()
        sh = if (d != null && d.height > 0) d.height.toFloat() else dm.heightPixels.toFloat()
        val c = a.applicationContext
        if (sm == null) sm = c.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        if (km == null) km = c.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (pm == null) pm = c.getSystemService(Context.POWER_SERVICE) as? PowerManager
        updSys(); updRot(a)
        if (!brReg) ok {
            val f = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            if (sdk >= 33) c.registerReceiver(br, f, Context.RECEIVER_EXPORTED) else c.registerReceiver(br, f)
            brReg = true
        }
        if (d != null && d !== hDec) {
            hDec = d
            d.viewTreeObserver.addOnWindowFocusChangeListener { f ->
                ok { if (f) focT = now(); updSys(); act?.let { sync(it) } }
            }
        }
        sync(a)
        d?.postDelayed({ ok { if (act === a && !pau) { updSys(); sync(a) } } }, 300L)
    }

    fun onActPause(a: Activity) {
        if (a === act) {
            pau = true
            if (!on && ov != null) clean() else sync(a)
        }
    }

    fun onActDestroy(a: Activity) {
        if (a === act) {
            clean(); ok { sm?.unregisterListener(sL) }; reg = false
            if (brReg) { ok { a.applicationContext.unregisterReceiver(br) }; brReg = false }
            ok { sTh?.quitSafely() }; sTh = null; sH = null
            act = null; hDec = null
        }
    }

    override fun handleLoadPackage(lp: XC_LoadPackage.LoadPackageParam) {
        if (lp.packageName in SKIP_PKGS) return
        loadPrefs()
        log("loaded in ${lp.packageName} (sdk=$sdk)")
        fun hkI(m: String, f: (Activity) -> Unit) = ok {
            XH.findAndHookMethod(Instrumentation::class.java, m, Activity::class.java, object : XC_MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) = ok { (p.args[0] as? Activity)?.let(f) }
            })
        }
        hkI("callActivityOnResume", ::onActResume)
        hkI("callActivityOnPause", ::onActPause)
        hkI("callActivityOnStop", ::onActPause)
        hkI("callActivityOnDestroy", ::onActDestroy)
        ok {
            XH.findAndHookMethod(Instrumentation::class.java, "callActivityOnNewIntent", Activity::class.java, Intent::class.java, object : XC_MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) = ok {
                    val a = p.args[0] as? Activity
                    if (a === act && on) a?.runOnUiThread { ok { if (on) reset(true) } }
                }
            })
        }
        ok {
            XH.findAndHookMethod(Activity::class.java, "onWindowFocusChanged", bc, object : XC_MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) = ok {
                    val a = p.thisObject as Activity
                    val f = p.args[0] as Boolean
                    if (isL(a)) {
                        if (act !== a && f) onActResume(a)
                        else {
                            act = a
                            if (f) focT = now()
                            updSys(); sync(a)
                        }
                    }
                }
            })
        }
    }

    fun tog(a: Activity) = a.runOnUiThread {
        ok {
            loadPrefs()
            updSys()
            if (act !== a || !desk() || now() - focT < 650L || busy) return@ok
            if (on) { vib(a.window?.decorView, H.LONG_PRESS); reset(true) }
            else goAsync(a)
        }
    }

    fun findF(v: View): ViewGroup? {
        if (v === ov || v.visibility != VIS || v.alpha < 0.1f) return null
        val c = v.javaClass.name
        if (c.has("Workspace|Hotseat|AllApps|AppsView|Recents|FolderIcon|ShortcutAndWidget|Taskbar|Drawer|MinusOne|Finder")) return null
        if (v is ViewGroup) {
            val tn = v.tag?.javaClass?.name ?: ""
            if ((c.has("Folder") || tn.has("Folder")) &&
                !c.has("Icon|Preview|Shortcut|Badge|Decor|DragLayer|Root|LargeFolder|BigFolder|SuperFolder") &&
                v.width > sw * 0.45f && v.height > sh * 0.18f) {
                val l = IntArray(2); v.getLocationOnScreen(l)
                if (l[0] + v.width * 0.5f in 0f..sw && l[1] + v.height * 0.5f in 0f..sh) return v
            }
            for (i in 0 until v.childCount) findF(v.getChildAt(i))?.let { return it }
        }
        return null
    }

    fun goAsync(a: Activity) {
        if (sdk < 29 || !desk()) return
        val w = a.window ?: return
        val root = w.decorView as? ViewGroup ?: return
        val rw = root.width; val rh = root.height
        if (rw <= 0 || rh <= 0) { goWithSnap(a, null); return }

        val h = sHandler()
        if (h == null) { goWithSnap(a, null); return }

        busy = true
        val snap = runCatching { Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888) }.getOrNull()
        if (snap == null) {
            busy = false; goWithSnap(a, null); return
        }

        try {
            PixelCopy.request(w, snap, { res ->
                a.runOnUiThread {
                    busy = false
                    val good = if (res == PixelCopy.SUCCESS) snap else { ok { snap.recycle() }; null }
                    goWithSnap(a, good)
                    good?.let { ok { it.recycle() } }
                }
            }, h)
        } catch (_: Throwable) {
            busy = false
            ok { snap.recycle() }
            goWithSnap(a, null)
        }
    }

    fun goWithSnap(a: Activity, winSnap: Bitmap?) {
        if (sdk < 29 || !desk()) return
        val root = a.window?.decorView as? ViewGroup ?: return
        clean()
        updRot(a)
        if (root.width > 0 && root.height > 0) { sw = root.width.toFloat(); sh = root.height.toFloat() }
        val rl = IntArray(2); root.getLocationOnScreen(rl)
        val of = findF(root)
        if (of != null) { col(of, rl, true, false, winSnap); if (items.isNotEmpty()) fRoot = of }
        if (items.isEmpty()) col(root, rl, false, false, winSnap)
        if (items.isEmpty()) col(root, rl, false, true, winSnap)
        if (items.isEmpty()) { log("go() found 0 items"); return }
        var minT = 110f; var maxB = sh - 60f
        for (m in items) { if (m.by < minT) minT = m.by; if (m.by + m.h > maxB) maxB = m.by + m.h }
        topB = minT.coerceAtLeast(0f); botB = maxB.coerceAtMost(sh)
        val o = Ov(a); root.addView(o, ViewGroup.LayoutParams(-1, -1)); o.bringToFront(); ov = o
        for (m in items) hide(m)
        hz(a, true); on = true; startL()
        vib(a.window?.decorView, H.LONG_PRESS)
        log("go() active: ${items.size} items (folder=${fRoot != null}, hz=$curHz, rot=$rot)")
    }

    fun reset(anim: Boolean) {
        on = false; clrD(); stopL()
        if (anim && items.isNotEmpty() && ov != null) {
            for (m in items) {
                m.rx = m.x; m.ry = m.y
                var rr = m.r % 360f
                if (rr > 180f) rr -= 360f else if (rr < -180f) rr += 360f
                m.rr = rr
            }
            val old = retA; retA = null
            old?.let { if (it.isStarted || it.isRunning) ok { it.cancel() } }
            val va = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 450L; interpolator = OvershootInterpolator(1.2f)
                addUpdateListener { a ->
                    val inv = 1f - (a.animatedValue as Float)
                    for (i in 0 until items.size) {
                        val m = items[i]; m.x = m.rx * inv; m.y = m.ry * inv; m.r = m.rr * inv
                        m.nd.translationX = m.bx + m.x; m.nd.translationY = m.by + m.y; m.nd.rotationZ = m.r
                    }
                    ov?.let { mVel?.let { mv -> ok { mv.invoke(it, velObj) } }; it.invalidate() }
                }
                addListener(object : AnimatorListenerAdapter() { override fun onAnimationEnd(animation: Animator) { if (retA == animation) clean() } })
            }
            retA = va; va.start()
        } else clean()
    }

    fun hasVisual(v: View, depth: Int = 0): Boolean {
        if (depth > 3 || v.visibility != VIS || v.alpha < 0.05f) return false
        if (v is ImageView && v.drawable != null) return true
        if (v is TextView && (!v.text.isNullOrEmpty() || v.compoundDrawables.any { it != null })) return true
        if (v.background != null && v.width > 0 && v.height > 0 && depth > 0) return true
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) if (hasVisual(v.getChildAt(i), depth + 1)) return true
        }
        return false
    }

    fun col(v: View, rl: IntArray, inF: Boolean, relaxed: Boolean, winSnap: Bitmap?) {
        if (v === ov || v.visibility != VIS || v.alpha < 0.1f) return
        val c = v.javaClass.name
        if (c.has("AllApps|AppsView|Recents|Drawer|PageIndicator|Scrim|ResizeFrame|DragOutline|DropTarget|StatusBar|NavigationBar|PopupContainer|Taskbar|Overview|MinusOne|Finder|Feed|Assistant")) return
        val w = v.width.toFloat(); val h = v.height.toFloat()
        val skip = v is EditText ||
            c.end("Workspace|Hotseat|DragLayer|CellLayout|PagedView|LauncherRootView|RecyclerView|GridView|ViewPager|ViewPager2|ScrollView|HorizontalScrollView|GridLayout") ||
            c.has("ShortcutAndWidget|FolderName|FolderTitle|FolderPaged|FolderGrid|FolderContent|FolderFooter|DockLayout|HotseatLayout|IconGrid")
        if (w > 40f && h > 40f && !skip) {
            val sx = v.scaleX; val sy = v.scaleY; val vw = w * abs(sx); val vh = h * abs(sy)
            val l = IntArray(2); v.getLocationOnScreen(l)
            val cx = l[0] + vw * 0.5f; val cy = l[1] + vh * 0.5f
            val onS = cx in 0f..sw && cy in 36f..sh && l[0] >= -90 && l[0] + vw <= sw + 90
            val fitL = vw <= sw * 1.05f && vh <= sh * 0.85f && vw * vh < sw * sh * 0.80f
            val fitI = vw < sw * 0.48f && vh < sh * 0.28f
            if (onS && (if (inF) fitI else fitL)) {
                val pn = v.parent?.javaClass?.name ?: ""; val lp = v.layoutParams?.javaClass?.name ?: ""; val tn = v.tag?.javaClass?.name ?: ""
                val isW = !inF && (v is AppWidgetHostView || c.has("Widget|CardHost|Seedling|CardView|Smartspace|Qsb|SearchBox|ClockView|Weather"))
                val isG = (pn.has("ShortcutAndWidget|CellLayout|Hotseat|Dock|FolderGrid|IconGrid") ||
                    lp.has("CellLayout|Hotseat|Workspace") ||
                    (inF && pn.has("RecyclerView|GridView|GridLayout"))) && (isW || (vw < sw * 0.96f && vh < sh * 0.72f))
                val isF = !inF && (c.has("FolderIcon|FolderIconView|LargeFolder|BigFolder|SuperFolder") || (isG && c.has("Folder")))
                val isT = if (inF) tn.has("ItemInfo|AppInfo|ShortcutInfo|WorkspaceItem|IconInfo|LauncherItem") && !tn.has("Folder")
                else ((tn.has("ItemInfo|AppInfo|ShortcutInfo|WorkspaceItem|Widget|CardInfo|Seedling|IconInfo|LauncherItem") && !tn.has("Folder")) || (isG && tn.has("Folder")))
                val isTitle = inF && !isT && !isG && v is TextView && vh < vw * 0.75f
                val clk = v.isClickable || v.hasOnClickListeners()
                val isI = fitI && !isTitle && clk && (v is TextView || v is ImageView || c.has("Bubble|Icon|Shortcut|Tile|AppItem") || (v is ViewGroup && v.childCount in 1..8 && hasVisual(v)))
                val isFallback = relaxed && fitI && (clk || v is ImageView || v is TextView) && hasVisual(v)
                if (isW || isF || isT || isG || isI || isFallback) {
                    val bx = (l[0] - rl[0]).toFloat(); val by = (l[1] - rl[1]).toFloat()
                    val isFld = isF || (!inF && tn.has("Folder"))
                    val nd = rec(v, sx, sy, bx, by, isFld, isW, winSnap) ?: return
                    val lg = !fitI || isW || isF
                    items.add(It(v, nd, v.alpha, v.visibility, isFld,
                        vx = rn(-320f, 320f), vy = rn(-240f, 80f), vr = rn(-1f, 1f) * if (lg) 55f else 180f,
                        rf = (if (lg) 0.012f else 0.048f) * rn(0.88f, 1.12f),
                        gm = rn(0.92f, 1.08f),
                        bnc = if (lg) rn(0.38f, 0.48f) else rn(0.50f, 0.62f),
                        ka = -ln(rn(0.984f, 0.992f)),
                        kf = -ln(rn(0.86f, 0.93f)),
                        kr = -ln(rn(0.965f, 0.978f)),
                        bx = bx, by = by, w = vw, h = vh))
                    return
                }
            }
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) col(v.getChildAt(i), rl, inF, relaxed, winSnap)
    }
}
