package com.cloudify.app

import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.app.DownloadManager
import android.media.MediaPlayer
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.graphics.pdf.PdfRenderer
import android.widget.SeekBar
import android.widget.VideoView
import org.json.JSONArray
import java.io.FileOutputStream
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// Native (no WebView) Android port of the Cloudify web app.
// Kotlin: MainActivity + all native UI / auth / history logic.
// Java:   FirebaseRest (Firebase Auth + RTDB REST), UploadClient (ImgBB/Cloudinary).
// Design tokens below mirror the web CSS variables / Tailwind ink palette.
// ---------------------------------------------------------------------------

private fun col(hex: String): Int = Color.parseColor(hex)

private object C {
    // Light is the default. Values are swapped at runtime for the Dark theme.
    var paper=Color.parseColor("#F2F5FB"); var paper2=Color.parseColor("#E7EDF7")
    var surface=Color.parseColor("#FFFFFF"); var surface2=Color.parseColor("#F4F7FC")
    var border=Color.parseColor("#DEE5F2"); var borderStrong=Color.parseColor("#CAD4E7")
    var text=Color.parseColor("#0A1636"); var muted=Color.parseColor("#64718F")
    var muted2=Color.parseColor("#8491A7"); var cyan=Color.parseColor("#1744F0")
    var cyan2=Color.parseColor("#5B8CFF"); var emerald=Color.parseColor("#10B981")
    var rose=Color.parseColor("#F43F5E"); var violet=Color.parseColor("#7C3AED"); var amber=Color.parseColor("#F59E0B")
    fun apply(dark:Boolean) {
        if(dark) {
            paper=Color.parseColor("#080D1B"); paper2=Color.parseColor("#10172A")
            surface=Color.parseColor("#11182A"); surface2=Color.parseColor("#18213A")
            border=Color.parseColor("#26304A"); borderStrong=Color.parseColor("#34405F")
            text=Color.parseColor("#F4F7FF"); muted=Color.parseColor("#A7B2CA")
            muted2=Color.parseColor("#7E8CAA"); cyan=Color.parseColor("#6D8FFF"); cyan2=Color.parseColor("#A6B7FF")
        } else {
            paper=Color.parseColor("#F2F5FB"); paper2=Color.parseColor("#E7EDF7")
            surface=Color.parseColor("#FFFFFF"); surface2=Color.parseColor("#F4F7FC")
            border=Color.parseColor("#DEE5F2"); borderStrong=Color.parseColor("#CAD4E7")
            text=Color.parseColor("#0A1636"); muted=Color.parseColor("#64718F")
            muted2=Color.parseColor("#8491A7"); cyan=Color.parseColor("#1744F0"); cyan2=Color.parseColor("#5B8CFF")
        }
    }
}

private const val DEFAULT_IMGBB = "f287a294ec2aef9a16d9adcc84135465"
private const val DEFAULT_CLD_NAME = "dg7eumaqa"
private const val DEFAULT_CLD_KEY = "389814129867671"
private const val DEFAULT_CLD_SECRET = "aNbWjgGbl-nj7UojlipMBG2P-yE"
private const val DEFAULT_PROVIDER = "imgbb"
private const val MAX_IMAGE_MB = 32L
private const val MAX_FILE_MB = 100L
private const val REQ_PICK = 1001
private const val REQ_PROFILE_PIC = 1002

private data class SelectedFile(val uri: Uri, val name: String, val size: Long, val mime: String)
private data class HistoryItem(
    var id: String = "", var provider: String = "", var url: String = "", var thumb: String = "",
    var display: String = "", var deleteUrl: String? = null, var publicId: String? = null,
    var resourceType: String? = null, var format: String = "", var name: String = "",
    var size: Long = 0L, var mime: String = "", var createdAt: Long = 0L
)

private class GlowLayout(c: Context) : FrameLayout(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    init { setWillNotDraw(false) }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        // radial-gradient(1200px 600px at 10% -10%, rgba(6,182,212,.10), transparent 60%)
        paint.shader = RadialGradient(w * 0.10f, -h * 0.10f, w * 0.85f,
            intArrayOf(Color.argb(26, 6, 182, 212), Color.TRANSPARENT), floatArrayOf(0f, 0.62f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        // radial-gradient(900px 500px at 110% 10%, rgba(139,92,246,.10), transparent 60%)
        paint.shader = RadialGradient(w * 1.10f, h * 0.06f, w * 0.65f,
            intArrayOf(Color.argb(26, 139, 92, 246), Color.TRANSPARENT), floatArrayOf(0f, 0.62f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
    }
}

private class GradientProgress(c: Context) : View(c) {
    var fraction: Float = 0f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        val r = h / 2f
        paint.shader = null; paint.color = C.border
        canvas.drawRoundRect(RectF(0f, 0f, w, h), r, r, paint)
        if (fraction > 0f) {
            val fw = max(1f, w * fraction)
            paint.shader = LinearGradient(0f, 0f, fw, 0f, C.cyan, C.violet, Shader.TileMode.CLAMP)
            val fr = min(r, fw / 2f)
            canvas.drawRoundRect(RectF(0f, 0f, fw, h), fr, fr, paint)
            paint.shader = null
        }
    }
}

class MainActivity : Activity() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val netExecutor = Executors.newFixedThreadPool(3)
    private val uploadExecutor = Executors.newSingleThreadExecutor()
    private val fontCache = HashMap<String, Typeface>()
    private val thumbCache = HashMap<String, Bitmap>()

    // session / prefs
    private lateinit var sessionPrefs: SharedPreferences
    private lateinit var localPrefs: SharedPreferences
    private var currentUid = ""
    private var currentEmail = ""
    private var idToken = ""
    private var refreshToken = ""
    private var expiresAt = 0L
    private var tokenLock = Object()

    // api settings (mirrors web variables)
    private var imgbbKey = DEFAULT_IMGBB
    private var cldName = DEFAULT_CLD_NAME
    private var cldKey = DEFAULT_CLD_KEY
    private var cldSecret = DEFAULT_CLD_SECRET
    private var imageProvider = DEFAULT_PROVIDER

    // app state (mirrors web variables)
    private val selectedFiles = ArrayList<SelectedFile>()
    private val historyCache = ArrayList<HistoryItem>()
    private var searchTerm = ""
    private var currentFilter = "all"
    private var authMode = "login"
    private var uploading = false
    private val pendingUris = ArrayList<Uri>()

    // views: root / splash
    private lateinit var root: GlowLayout
    private lateinit var splashView: FrameLayout
    private lateinit var splashIconBox: View
    private var splashAnimator: ValueAnimator? = null
    // views: auth
    private lateinit var authScreen: ScrollView
    private lateinit var authTitle: TextView
    private lateinit var authSubtitle: TextView
    private lateinit var emailInput: EditText
    private lateinit var passwordInput: EditText
    private lateinit var authBtnLabel: TextView
    private lateinit var authBtnSpinner: ProgressBar
    private lateinit var authPrimaryBtn: LinearLayout
    private lateinit var switchAuthBtn: TextView
    private lateinit var forgotBtn: TextView
    // views: app
    private lateinit var appScreen: LinearLayout
    private lateinit var brandLogo: LinearLayout
    private lateinit var avatarChip: LinearLayout
    private lateinit var avatarLetter: TextView
    private lateinit var userEmailDisp: TextView
    private lateinit var logoutLabel: TextView
    private lateinit var statTotal: TextView
    private lateinit var statToday: TextView
    private lateinit var statSize: TextView
    private lateinit var dropzone: LinearLayout
    private lateinit var previewWrap: LinearLayout
    private lateinit var selCount: TextView
    private lateinit var totalSizeTv: TextView
    private lateinit var previewGrid: LinearLayout
    private lateinit var progressWrap: LinearLayout
    private lateinit var progressTxt: TextView
    private lateinit var progressBar: GradientProgress
    private lateinit var uploadBtn: LinearLayout
    private lateinit var uploadBtnLabel: TextView
    private lateinit var searchInput: EditText
    private lateinit var resultList: LinearLayout
    private lateinit var emptyState: LinearLayout
    private val filterBtns = HashMap<String, TextView>()
    private lateinit var toastWrap: LinearLayout
    private lateinit var mainScroll: ScrollView
    private lateinit var filesHeader: View
    private lateinit var filesCountTv: TextView
    private val navIcons = HashMap<String, ImageView>()
    private val navLabels = HashMap<String, TextView>()
    private val navItems = HashMap<String, View>()
    private val navDots = HashMap<String, View>()
    private lateinit var offlineBanner: TextView
    private lateinit var avatarPhotoIv: ImageView
    private lateinit var profilePage: LinearLayout
    private lateinit var profileNameTv: TextView
    private lateinit var profileEmailTv: TextView
    private lateinit var profileHeroEmailTv: TextView
    private lateinit var profileUidTv: TextView
    private lateinit var profileHeroLetter: TextView
    private lateinit var profileHeroPhoto: ImageView
    private lateinit var profileSectionPhoto: ImageView
    private lateinit var profileSectionLetter: TextView
    private lateinit var removePhotoBtn: TextView
    private lateinit var currentPassInput: EditText
    private lateinit var newPassInput: EditText
    private lateinit var confirmPassInput: EditText
    private lateinit var changePassBtn: TextView
    private lateinit var nameInput: EditText
    private lateinit var nameFieldLabel: TextView
    private lateinit var profileAccountNameTv: TextView
    private var currentDisplayName = ""
    private lateinit var homePage: LinearLayout
    private lateinit var uploadPage: LinearLayout
    private lateinit var filesPage: LinearLayout
    private lateinit var breakdownList: LinearLayout
    private lateinit var recentList: LinearLayout
    private lateinit var foldersGrid: LinearLayout
    private lateinit var folderHeader: LinearLayout
    private lateinit var folderNameTv: TextView
    private lateinit var folderMetaTv: TextView
    private lateinit var filesListTitle: TextView
    private lateinit var emptyTitleTv: TextView
    private val folderMetaViews = HashMap<String, TextView>()
    private var currentTab = "home"
    private var selectedFolder: String? = null

    private val historyRefreshRunnable = object : Runnable {
        override fun run() {
            if (currentUid.isNotEmpty() && appScreen.visibility == View.VISIBLE && !uploading) {
                netExecutor.execute { loadHistoryInternal(false) }
            }
            mainHandler.postDelayed(this, 30000L)
        }
    }

    // ------------------------------------------------------------- helpers
    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).roundToInt()
    private fun dpI(v: Int): Int = dp(v.toFloat())
    private fun widthDp(): Int = (resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt()
    private fun isWide(): Boolean = widthDp() >= 600
    private fun sidePadDp(): Float {
        val wd = widthDp()
        var p = if (wd >= 600) 24f else 16f
        if (wd > 1024) p += (wd - 1024) / 2f
        return p
    }

    private fun hasBangla(s: String?): Boolean {
        if (s == null) return false
        for (ch in s) if (ch.code in 0x0980..0x09FF) return true
        return false
    }

    private fun hind(weight: Int): Typeface {
        val name = when {
            weight >= 700 -> "HindSiliguri-Bold.ttf"
            weight >= 600 -> "HindSiliguri-SemiBold.ttf"
            weight >= 500 -> "HindSiliguri-Medium.ttf"
            else -> "HindSiliguri-Regular.ttf"
        }
        val key = "h:$name"
        fontCache[key]?.let { return it }
        val tf = try { Typeface.createFromAsset(assets, "fonts/$name") } catch (e: Exception) { Typeface.DEFAULT }
        fontCache[key] = tf
        return tf
    }

    private fun fontFor(text: String?, weight: Int, display: Boolean = false): Typeface {
        if (hasBangla(text)) return hind(weight)
        return when {
            display && weight >= 700 -> Typeface.create("sans-serif-black", Typeface.NORMAL)
            weight >= 700 -> Typeface.create("sans-serif-bold", Typeface.NORMAL)
            weight >= 500 -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            else -> Typeface.create("sans-serif", Typeface.NORMAL)
        }
    }

    private fun txt(text: String, sizeSp: Float, color: Int, weight: Int = 400, display: Boolean = false): TextView {
        val v = TextView(this)
        v.text = text
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        v.setTextColor(color)
        v.typeface = fontFor(text, weight, display)
        v.includeFontPadding = false
        return v
    }

    private fun setTextStyled(v: TextView, text: String, weight: Int, display: Boolean = false) {
        v.text = text
        v.typeface = fontFor(text, weight, display)
    }

    /** brand-grad-text: cyan -> violet gradient over the measured text width. */
    private fun applyGradientText(v: TextView) {
        v.post {
            val w = max(1f, v.paint.measureText(v.text.toString()))
            v.paint.shader = LinearGradient(0f, 0f, w, 0f, C.cyan2, C.violet, Shader.TileMode.CLAMP)
        }
    }

    private fun roundBg(fill: Int, radiusDp: Float): GradientDrawable {
        val g = GradientDrawable()
        g.shape = GradientDrawable.RECTANGLE
        g.setColor(fill)
        g.cornerRadius = dp(radiusDp).toFloat()
        return g
    }

    private fun strokeBg(fill: Int, radiusDp: Float, strokeColor: Int, strokeDp: Float = 1f): GradientDrawable {
        val g = roundBg(fill, radiusDp)
        g.setStroke(max(1, dpI(1)), strokeColor)
        return g
    }

    private fun dashBg(fill: Int, radiusDp: Float, strokeColor: Int): GradientDrawable {
        val g = roundBg(fill, radiusDp)
        g.setStroke(max(1, dp(1.5f)), strokeColor, dp(5f).toFloat(), dp(4f).toFloat())
        return g
    }

    private fun gradBg(colors: IntArray, radiusDp: Float): GradientDrawable {
        val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, colors)
        g.shape = GradientDrawable.RECTANGLE
        g.cornerRadius = dp(radiusDp).toFloat()
        return g
    }

    private fun brandGradBg(radiusDp: Float): GradientDrawable =
        gradBg(intArrayOf(C.cyan, C.violet), radiusDp)

    private fun primaryGradBg(radiusDp: Float): GradientDrawable =
        gradBg(intArrayOf(C.cyan, C.cyan), radiusDp)

    private fun iconView(res: Int, sizeDp: Float, color: Int): ImageView {
        val iv = ImageView(this)
        iv.setImageResource(res)
        iv.scaleType = ImageView.ScaleType.FIT_CENTER
        try { iv.imageTintList = ColorStateList.valueOf(color) } catch (e: Exception) {}
        iv.layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        return iv
    }

    private fun iconBox(res: Int, boxDp: Float, iconDp: Float, bg: GradientDrawable, color: Int): FrameLayout {
        val f = FrameLayout(this)
        f.background = bg
        f.layoutParams = LinearLayout.LayoutParams(dp(boxDp), dp(boxDp))
        val iv = iconView(res, iconDp, color)
        val lp = FrameLayout.LayoutParams(dp(iconDp), dp(iconDp), Gravity.CENTER)
        f.addView(iv, lp)
        return f
    }

    private fun gradientIconBox(res: Int, boxDp: Float, iconDp: Float, radiusDp: Float, color: Int = Color.WHITE): FrameLayout =
        iconBox(res, boxDp, iconDp, brandGradBg(radiusDp), color)

    private fun card(fill: Int = C.surface, radiusDp: Float = 14f): LinearLayout {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        l.background = strokeBg(fill, radiusDp, C.border, 1f)
        return l
    }

    private fun makeInput(hint: String, inputType: Int, sizeSp: Float = 14f,
                          padHDp: Float = 14f, padVDp: Float = 10f, mono: Boolean = false,
                          password: Boolean = false): EditText {
        val e = EditText(this)
        e.background = strokeBg(C.surface2, 8f, C.borderStrong, 1f)
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        e.setTextColor(C.text)
        e.setHintTextColor(C.muted)
        e.hint = hint
        e.typeface = if (mono) Typeface.MONOSPACE else fontFor(hint, 400)
        e.setInputType(inputType)
        e.isSingleLine = true
        e.includeFontPadding = false
        e.setPadding(dp(padHDp), dp(padVDp), dp(padHDp), dp(padVDp))
        e.setHighlightColor(Color.argb(46, 6, 182, 212))
        if (password) e.transformationMethod = android.text.method.PasswordTransformationMethod.getInstance()
        e.setOnFocusChangeListener { v, focused ->
            v.background = strokeBg(C.surface2, 8f, if (focused) C.cyan else C.borderStrong, if (focused) 1.5f else 1f)
        }
        return e
    }

    private fun label(text: String): TextView {
        val t = txt(text, 12f, C.text, 500)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(6f)
        t.layoutParams = lp
        return t
    }

    private fun toast(msg: String, type: String = "info") {
        if (!::toastWrap.isInitialized) { runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }; return }
        runOnUiThread {
            val dotColor = when (type) { "success" -> C.emerald; "error" -> C.rose; else -> C.cyan2 }
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.background = strokeBg(C.surface, 14f, C.border, 1f)
            row.setPadding(dp(16f), dp(10f), dp(16f), dp(10f))
            val dot = View(this)
            dot.background = run {
                val g = GradientDrawable(); g.shape = GradientDrawable.OVAL; g.setColor(dotColor); g
            }
            dot.layoutParams = LinearLayout.LayoutParams(dp(6f), dp(6f))
            row.addView(dot)
            val t = txt(msg, 12f, C.text, 500)
            val tlp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            tlp.leftMargin = dp(10f)
            t.layoutParams = tlp
            row.addView(t)
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = dp(8f)
            lp.width = min(resources.displayMetrics.widthPixels - dp(32f), dp(340f))
            row.layoutParams = lp
            row.alpha = 0f; row.translationY = dp(-6f).toFloat()
            toastWrap.addView(row)
            row.animate().alpha(1f).translationY(0f).setDuration(180).start()
            mainHandler.postDelayed({
                row.animate().alpha(0f).translationY(dp(-6f).toFloat()).setDuration(180).withEndAction {
                    toastWrap.removeView(row)
                }.start()
            }, 2500L)
        }
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) { toast("Could not open link", "error") }
    }

    private fun formatBytes(b: Long): String {
        if (b <= 0L) return "0 B"
        val k = 1024.0
        val sizes = arrayOf("B", "KB", "MB", "GB")
        var i = kotlin.math.floor(kotlin.math.ln(b.toDouble()) / kotlin.math.ln(k)).toInt()
        if (i > 3) i = 3
        val v = b / Math.pow(k, i.toDouble())
        return (if (i == 0) v.toLong().toString() else String.format(Locale.US, "%.1f", v)) + " " + sizes[i]
    }

    private fun fileExt(name: String?): String {
        if (name.isNullOrEmpty()) return ""
        val m = Regex("\\.([a-z0-9]+)$", RegexOption.IGNORE_CASE).find(name)
        return m?.groupValues?.get(1) ?: ""
    }

    private fun prettyAuthError(raw: String?): String? {
        // Web prettyAuthError codes + Firebase REST error codes (same messages).
        val c = (raw ?: "").uppercase()
        return when {
            c.contains("INVALID_EMAIL") || c.contains("INVALID-EMAIL") -> "Invalid email address"
            c.contains("EMAIL_NOT_FOUND") || c.contains("USER_NOT_FOUND") || c.contains("USER-NOT-FOUND") -> "No account found with that email"
            c.contains("INVALID_PASSWORD") || c.contains("WRONG-PASSWORD") -> "Incorrect password"
            c.contains("INVALID_LOGIN_CREDENTIALS") || c.contains("INVALID-CREDENTIAL") || c.contains("INVALID_CREDENTIAL") -> "Invalid email or password"
            c.contains("EMAIL_EXISTS") || c.contains("EMAIL-ALREADY-IN-USE") -> "Email is already in use"
            c.contains("WEAK_PASSWORD") || c.contains("WEAK-PASSWORD") -> "Password is too weak"
            c.contains("NETWORK") || c.contains("TIMEOUT") || c.contains("FAILED TO CONNECT") || c.contains("UNABLE TO RESOLVE") -> "Network error. Check your connection."
            else -> null
        }
    }

    // ------------------------------------------------------------- lifecycle
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sessionPrefs = getSharedPreferences("cloudify_session", MODE_PRIVATE)
        localPrefs = getSharedPreferences("cloudify_local", MODE_PRIVATE)
        C.apply(localPrefs.getString("theme_mode", "light") == "dark")
        applyWindowTheme()

        root = GlowLayout(this)
        root.setBackgroundColor(C.paper)
        setContentView(root)
        val matchAll = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        // Toast overlay (below fixed header, top-right like web)
        toastWrap = LinearLayout(this)
        toastWrap.orientation = LinearLayout.VERTICAL
        toastWrap.gravity = Gravity.END
        val toastLp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END)
        toastLp.topMargin = dp(76f); toastLp.rightMargin = dp(16f)
        toastWrap.layoutParams = toastLp
        toastWrap.isClickable = false

        buildSplash()
        splashView.layoutParams = matchAll
        root.addView(splashView)
        buildAuth()
        authScreen.layoutParams = matchAll
        authScreen.visibility = View.GONE
        root.addView(authScreen)
        buildApp()
        appScreen.layoutParams = matchAll
        appScreen.visibility = View.GONE
        root.addView(appScreen)
        root.addView(toastWrap)

        collectShareUris(intent, pendingUris)

        // Splash pulse (animate-pulse on the gradient logo box)
        splashAnimator = ValueAnimator.ofFloat(0.85f, 1.08f)
        splashAnimator?.duration = 700
        splashAnimator?.repeatCount = ValueAnimator.INFINITE
        splashAnimator?.repeatMode = ValueAnimator.REVERSE
        splashAnimator?.interpolator = AccelerateDecelerateInterpolator()
        splashAnimator?.addUpdateListener { a ->
            val s = a.animatedValue as Float
            splashIconBox.scaleX = s; splashIconBox.scaleY = s
            splashIconBox.alpha = 0.75f + 0.25f * ((s - 0.85f) / 0.23f)
        }
        splashAnimator?.start()

        restoreSessionOrShowAuth()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val uris = ArrayList<Uri>()
        collectShareUris(intent, uris)
        if (uris.isNotEmpty()) {
            if (currentUid.isNotEmpty() && appScreen.visibility == View.VISIBLE) addFiles(uris)
            else pendingUris.addAll(uris)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (currentTab == "profile") {
            showTab("home")
        } else if (currentTab == "files" && selectedFolder != null) {
            selectedFolder = null
            renderHistory()
        } else if (currentTab != "home") {
            showTab("home")
        } else {
            super.onBackPressed()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::avatarChip.isInitialized) avatarChip.visibility = if (isWide()) View.VISIBLE else View.GONE
        if (::logoutLabel.isInitialized) logoutLabel.visibility = if (isWide()) View.VISIBLE else View.GONE
        if (selectedFiles.isNotEmpty()) renderSelectedPreviews()
    }

    @Suppress("DEPRECATION")
    private fun collectShareUris(intent: Intent?, out: MutableList<Uri>) {
        if (intent == null) return
        try {
            when (intent.action) {
                Intent.ACTION_SEND -> {
                    val u = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                    if (u != null) out.add(u)
                }
                Intent.ACTION_SEND_MULTIPLE -> {
                    val list = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                    if (list != null) out.addAll(list)
                }
            }
        } catch (e: Exception) {}
    }

    // ------------------------------------------------------------- splash
    private fun buildSplash() {
        splashView = FrameLayout(this)
        splashView.setBackgroundColor(C.paper)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        splashIconBox = gradientIconBox(R.drawable.ic_logo_download, 48f, 24f, 12f)
        col.addView(splashIconBox)
        val t = txt("Loading Cloudify…", 14f, C.muted, 400)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(16f)
        t.layoutParams = lp
        col.addView(t)
        val clp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        splashView.addView(col, clp)
    }

    private fun hideSplash() {
        runOnUiThread {
            splashAnimator?.cancel()
            splashView.visibility = View.GONE
        }
    }

    // ------------------------------------------------------------- auth UI
    private fun buildAuth() {
        authScreen = ScrollView(this)
        authScreen.setBackgroundColor(Color.TRANSPARENT)
        authScreen.isFillViewport = true
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER
        val pad = dp(16f)
        col.setPadding(pad, dp(24f), pad, dp(24f))

        // brand row
        val brandRow = LinearLayout(this)
        brandRow.orientation = LinearLayout.HORIZONTAL
        brandRow.gravity = Gravity.CENTER_VERTICAL
        brandRow.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        brandRow.addView(gradientIconBox(R.drawable.ic_logo_download, 40f, 20f, 10f))
        val brandTxt = txt("Cloudify", 20f, C.cyan2, 800, display = true)
        val blp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        blp.leftMargin = dp(10f)
        brandTxt.layoutParams = blp
        brandRow.addView(brandTxt)
        applyGradientText(brandTxt)
        (brandRow.layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(24f)
        col.addView(brandRow)

        // card
        val cardCol = card()
        cardCol.setPadding(dp(28f), dp(28f), dp(28f), dp(28f))
        val cardLp = LinearLayout.LayoutParams(min(resources.displayMetrics.widthPixels - dp(32f), dp(448f)), ViewGroup.LayoutParams.WRAP_CONTENT)
        cardCol.layoutParams = cardLp
        col.addView(cardCol)

        authTitle = txt("Welcome back", 24f, C.text, 700, display = true)
        authTitle.gravity = Gravity.CENTER
        cardCol.addView(authTitle)
        authSubtitle = txt("Sign in to continue to Cloudify.", 14f, C.muted, 400)
        authSubtitle.gravity = Gravity.CENTER
        val subLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        subLp.topMargin = dp(4f); subLp.bottomMargin = dp(24f)
        authSubtitle.layoutParams = subLp
        cardCol.addView(authSubtitle)

        nameFieldLabel = label("Full name")
        nameFieldLabel.visibility = View.GONE
        cardCol.addView(nameFieldLabel)
        nameInput = makeInput("Your name", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PERSON_NAME)
        nameInput.visibility = View.GONE
        try { nameInput.setAutofillHints("name") } catch (e: Exception) {}
        cardCol.addView(nameInput)
        val emailLabel = label("Email")
        (emailLabel.layoutParams as LinearLayout.LayoutParams).topMargin = dp(16f)
        cardCol.addView(emailLabel)
        emailInput = makeInput("you@example.com", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        try { emailInput.setAutofillHints("emailAddress") } catch (e: Exception) {}
        cardCol.addView(emailInput)

        val passLabel = label("Password")
        val plp = passLabel.layoutParams as LinearLayout.LayoutParams
        plp.topMargin = dp(16f)
        cardCol.addView(passLabel)
        passwordInput = makeInput("••••••••", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, password = true)
        try { passwordInput.setAutofillHints("password") } catch (e: Exception) {}
        cardCol.addView(passwordInput)
        passwordInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) { submitAuth(); true } else false
        }

        // primary button (ProgressBar + label, mirrors disabled spinner state)
        authPrimaryBtn = LinearLayout(this)
        authPrimaryBtn.orientation = LinearLayout.HORIZONTAL
        authPrimaryBtn.gravity = Gravity.CENTER
        authPrimaryBtn.background = primaryGradBg(8f)
        authPrimaryBtn.setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
        authPrimaryBtn.isClickable = true
        val alp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        alp.topMargin = dp(16f)
        authPrimaryBtn.layoutParams = alp
        authBtnSpinner = ProgressBar(this)
        authBtnSpinner.isIndeterminate = true
        try { authBtnSpinner.indeterminateTintList = ColorStateList.valueOf(Color.WHITE) } catch (e: Exception) {}
        authBtnSpinner.layoutParams = LinearLayout.LayoutParams(dp(16f), dp(16f))
        authBtnSpinner.visibility = View.GONE
        authPrimaryBtn.addView(authBtnSpinner)
        authBtnLabel = txt("Sign in", 14f, Color.WHITE, 600)
        authBtnLabel.gravity = Gravity.CENTER
        val allp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        authBtnLabel.layoutParams = allp
        authPrimaryBtn.addView(authBtnLabel)
        authPrimaryBtn.setOnClickListener { submitAuth() }
        cardCol.addView(authPrimaryBtn)

        // switch / forgot row
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val rlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        rlp.topMargin = dp(12f)
        row.layoutParams = rlp
        switchAuthBtn = txt("Don't have an account? Sign up", 12f, C.cyan2, 500)
        switchAuthBtn.isClickable = true
        switchAuthBtn.setPadding(0, dp(4f), dp(8f), dp(4f))
        switchAuthBtn.setOnClickListener { toggleAuthMode(if (authMode == "signup") "login" else "signup") }
        row.addView(switchAuthBtn)
        val spacer = View(this)
        spacer.layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        row.addView(spacer)
        forgotBtn = txt("Forgot?", 12f, C.muted, 400)
        forgotBtn.isClickable = true
        forgotBtn.setPadding(dp(8f), dp(4f), 0, dp(4f))
        forgotBtn.setOnClickListener { handleForgot() }
        row.addView(forgotBtn)
        cardCol.addView(row)

        val foot = txt("Images on imgbb · Other files on Cloudinary · Metadata in your account.", 11f, C.muted, 400)
        foot.gravity = Gravity.CENTER
        val flp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        flp.topMargin = dp(20f)
        foot.layoutParams = flp
        col.addView(foot)

        authScreen.addView(col)
    }

    private fun toggleAuthMode(mode: String) {
        authMode = mode
        if (::nameInput.isInitialized) {
            val vis = if (mode == "signup") View.VISIBLE else View.GONE
            nameInput.visibility = vis
            nameFieldLabel.visibility = vis
        }
        setTextStyled(authTitle, if (mode == "signup") "Create your account" else "Welcome back", 700, display = true)
        setTextStyled(authSubtitle, if (mode == "signup") "Start uploading in seconds." else "Sign in to continue to Cloudify.", 400)
        setTextStyled(authBtnLabel, if (mode == "signup") "Create account" else "Sign in", 600)
        setTextStyled(switchAuthBtn, if (mode == "signup") "Already have an account? Sign in" else "Don't have an account? Sign up", 500)
        forgotBtn.visibility = if (mode == "signup") View.GONE else View.VISIBLE
    }

    private fun setAuthBusy(busy: Boolean) {
        authPrimaryBtn.isEnabled = !busy
        authPrimaryBtn.alpha = if (busy) 0.85f else 1f
        authBtnSpinner.visibility = if (busy) View.VISIBLE else View.GONE
        if (busy) {
            val lp = authBtnLabel.layoutParams as LinearLayout.LayoutParams
            lp.leftMargin = dp(8f)
            setTextStyled(authBtnLabel, "Please wait...", 600)
        } else {
            (authBtnLabel.layoutParams as LinearLayout.LayoutParams).leftMargin = 0
            setTextStyled(authBtnLabel, if (authMode == "signup") "Create account" else "Sign in", 600)
        }
    }

    private fun submitAuth() {
        val email = emailInput.text.toString().trim()
        val pass = passwordInput.text.toString()
        if (pass.length < 6) { toast("Password must be at least 6 characters", "error"); return }
        val signupName = if (authMode == "signup") nameInput.text.toString().trim() else ""
        if (authMode == "signup" && signupName.isEmpty()) { toast("Please enter your full name", "error"); return }
        if (email.isEmpty()) { toast("Enter your email first", "error"); return }
        val mode = authMode
        setAuthBusy(true)
        netExecutor.execute {
            try {
                val r = if (mode == "signup") FirebaseRest.signUp(email, pass) else FirebaseRest.signIn(email, pass)
                if (r.email.isEmpty()) r.email = email
                saveSession(r.uid, r.email, r.idToken, r.refreshToken, r.expiresAt)
                if (mode == "signup" && signupName.isNotEmpty()) {
                    try {
                        val prof = JSONObject()
                        prof.put("name", signupName)
                        FirebaseRest.dbPatch("users/${r.uid}/profile", r.idToken, prof)
                    } catch (e: Exception) {}
                    currentDisplayName = signupName
                    saveLocalProfileName(signupName)
                }
                runOnUiThread {
                    setAuthBusy(false)
                    onLoggedIn()
                }
            } catch (e: FirebaseRest.ApiException) {
                runOnUiThread {
                    setAuthBusy(false)
                    toast(prettyAuthError(e.code) ?: e.message ?: "Authentication failed", "error")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    setAuthBusy(false)
                    toast(prettyAuthError(e.message) ?: (e.message ?: "Network error. Check your connection."), "error")
                }
            }
        }
    }

    private fun handleForgot() {
        val email = emailInput.text.toString().trim()
        if (email.isEmpty()) { toast("Enter your email first", "error"); return }
        netExecutor.execute {
            try {
                FirebaseRest.sendPasswordReset(email)
                runOnUiThread { toast("Password reset email sent", "success") }
            } catch (e: FirebaseRest.ApiException) {
                runOnUiThread { toast(prettyAuthError(e.code) ?: e.message ?: "Reset failed", "error") }
            } catch (e: Exception) {
                runOnUiThread { toast(prettyAuthError(e.message) ?: (e.message ?: "Reset failed"), "error") }
            }
        }
    }

    // ------------------------------------------------------------- session
    private fun saveSession(uid: String, email: String, token: String, refresh: String, exp: Long) {
        synchronized(tokenLock) {
            currentUid = uid; currentEmail = email; idToken = token; refreshToken = refresh; expiresAt = exp
        }
        sessionPrefs.edit()
            .putString("uid", uid).putString("email", email)
            .putString("idToken", token).putString("refreshToken", refresh)
            .putLong("expiresAt", exp).apply()
    }

    private fun clearSession() {
        synchronized(tokenLock) {
            currentUid = ""; currentEmail = ""; idToken = ""; refreshToken = ""; expiresAt = 0L
        }
        sessionPrefs.edit().clear().apply()
    }

    private fun restoreSessionOrShowAuth() {
        val uid = sessionPrefs.getString("uid", "") ?: ""
        val email = sessionPrefs.getString("email", "") ?: ""
        val token = sessionPrefs.getString("idToken", "") ?: ""
        val refresh = sessionPrefs.getString("refreshToken", "") ?: ""
        val exp = sessionPrefs.getLong("expiresAt", 0L)
        if (uid.isEmpty() || refresh.isEmpty()) { showAuth(); return }
        synchronized(tokenLock) {
            currentUid = uid; currentEmail = email; idToken = token; refreshToken = refresh; expiresAt = exp
        }
        if (exp > System.currentTimeMillis() + 60000L && token.isNotEmpty()) {
            onLoggedIn()
        } else {
            netExecutor.execute {
                try {
                    ensureToken()
                    runOnUiThread { onLoggedIn() }
                } catch (e: Exception) {
                    runOnUiThread { showAuth() }
                }
            }
        }
    }

    private fun showAuth() {
        hideSplash()
        appScreen.visibility = View.GONE
        authScreen.visibility = View.VISIBLE
    }

    private fun onLoggedIn() {
        hideSplash()
        authScreen.visibility = View.GONE
        appScreen.visibility = View.VISIBLE
        runOnUiThread {
            avatarLetter.text = (currentEmail.firstOrNull()?.uppercase() ?: "U")
            loadCachedHistory()
            refreshProfileUI()
            showTab("home")
            mainHandler.removeCallbacks(historyRefreshRunnable)
            mainHandler.postDelayed(historyRefreshRunnable, 30000L)
            if (pendingUris.isNotEmpty()) {
                val u = ArrayList(pendingUris); pendingUris.clear(); addFiles(u)
            }
        }
        netExecutor.execute {
            loadApiSettings()
            loadProfileName()
            loadHistoryInternal(false)
        }
    }

    private fun logout() {
        mainHandler.removeCallbacks(historyRefreshRunnable)
        clearSession()
        synchronized(thumbCache) { thumbCache.clear() }
        historyCache.clear()
        selectedFiles.clear()
        if (::previewWrap.isInitialized) renderSelectedPreviews()
        showAuth()
        toast("Signed out", "info")
    }

    /** Refreshes the ID token when it is about to expire. Call from background threads. */
    private fun ensureToken() {
        var need = false
        synchronized(tokenLock) {
            need = expiresAt < System.currentTimeMillis() + 60000L && refreshToken.isNotEmpty()
        }
        if (!need) return
        val r = FirebaseRest.refresh(refreshToken)
        synchronized(tokenLock) {
            if (r.idToken.isNotEmpty()) idToken = r.idToken
            if (r.refreshToken.isNotEmpty()) refreshToken = r.refreshToken
            if (r.uid.isEmpty()) r.uid = currentUid
            if (r.email.isEmpty()) r.email = currentEmail
            expiresAt = r.expiresAt
        }
        sessionPrefs.edit()
            .putString("idToken", idToken).putString("refreshToken", refreshToken)
            .putString("uid", currentUid).putString("email", currentEmail)
            .putLong("expiresAt", expiresAt).apply()
    }

    // ------------------------------------------------------------- API settings (Firebase, like web)
    private fun saveLocalProfileName(name: String) {
        localPrefs.edit()
            .putString("profile_name", name)
            .putString("profile_name_uid", currentUid)
            .apply()
    }

    private fun loadLocalProfileName(): String {
        val uid = localPrefs.getString("profile_name_uid", "") ?: ""
        if (uid.isEmpty() || uid != currentUid) return ""
        return localPrefs.getString("profile_name", "") ?: ""
    }

    private fun loadProfileName() {
        if (currentUid.isEmpty()) return
        try { ensureToken() } catch (e: Exception) {}
        var dbName = ""
        try {
            val o = FirebaseRest.dbGet("users/$currentUid/profile", idToken)
            if (o != null) dbName = o.optString("name", "").trim()
        } catch (e: Exception) {}
        if (dbName.isNotEmpty()) {
            currentDisplayName = dbName
            saveLocalProfileName(dbName)
        } else if (currentDisplayName.isEmpty()) {
            val local = loadLocalProfileName()
            if (local.isNotEmpty()) currentDisplayName = local
        }
        runOnUiThread { refreshProfileUI() }
    }

    private fun loadApiSettings() {
        try { ensureToken() } catch (e: Exception) {}
        var fromDb: JSONObject? = null
        try {
            fromDb = FirebaseRest.dbGet("users/$currentUid/api_settings", idToken)
        } catch (e: Exception) { /* fall through to local prefs, like web catch */ }
        if (fromDb != null) {
            imgbbKey = fromDb.optString("imgbb_key", DEFAULT_IMGBB).ifEmpty { DEFAULT_IMGBB }
            cldName = fromDb.optString("cld_name", DEFAULT_CLD_NAME).ifEmpty { DEFAULT_CLD_NAME }
            cldKey = fromDb.optString("cld_key", DEFAULT_CLD_KEY).ifEmpty { DEFAULT_CLD_KEY }
            cldSecret = fromDb.optString("cld_secret", DEFAULT_CLD_SECRET).ifEmpty { DEFAULT_CLD_SECRET }
            val prov = fromDb.optString("image_provider", "")
            imageProvider = if (prov == "cloudinary" || prov == "imgbb") prov
                else localPrefs.getString("cloudify_image_provider", DEFAULT_PROVIDER) ?: DEFAULT_PROVIDER
        } else {
            imgbbKey = localPrefs.getString("cloudify_imgbb_key", DEFAULT_IMGBB) ?: DEFAULT_IMGBB
            cldName = localPrefs.getString("cld_cloud_name", DEFAULT_CLD_NAME) ?: DEFAULT_CLD_NAME
            cldKey = localPrefs.getString("cld_api_key", DEFAULT_CLD_KEY) ?: DEFAULT_CLD_KEY
            cldSecret = localPrefs.getString("cld_api_secret", DEFAULT_CLD_SECRET) ?: DEFAULT_CLD_SECRET
            imageProvider = localPrefs.getString("cloudify_image_provider", DEFAULT_PROVIDER) ?: DEFAULT_PROVIDER
        }
        if (imageProvider != "cloudinary") imageProvider = "imgbb"
    }

    private fun saveApiSettings(imgbb: String, name: String, key: String, secret: String, provider: String) {
        if (currentUid.isEmpty()) return
        netExecutor.execute {
            try {
                ensureToken()
                val prov = if (provider == "cloudinary") "cloudinary" else "imgbb"
                val s = JSONObject()
                s.put("imgbb_key", imgbb); s.put("cld_name", name); s.put("cld_key", key)
                s.put("cld_secret", secret); s.put("image_provider", prov)
                FirebaseRest.dbPatch("users/$currentUid/api_settings", idToken, s)
                localPrefs.edit()
                    .putString("cloudify_imgbb_key", imgbb).putString("cld_cloud_name", name)
                    .putString("cld_api_key", key).putString("cld_api_secret", secret)
                    .putString("cloudify_image_provider", prov).apply()
                imgbbKey = imgbb; cldName = name; cldKey = key; cldSecret = secret; imageProvider = prov
                runOnUiThread { toast("API settings saved!", "success") }
            } catch (e: Exception) {
                runOnUiThread { toast("Save failed: " + (e.message ?: "error"), "error") }
            }
        }
    }

    private fun resetApiSettings() {
        if (currentUid.isEmpty()) return
        netExecutor.execute {
            try {
                ensureToken()
                val s = JSONObject()
                s.put("imgbb_key", DEFAULT_IMGBB); s.put("cld_name", DEFAULT_CLD_NAME)
                s.put("cld_key", DEFAULT_CLD_KEY); s.put("cld_secret", DEFAULT_CLD_SECRET)
                s.put("image_provider", DEFAULT_PROVIDER)
                FirebaseRest.dbPatch("users/$currentUid/api_settings", idToken, s)
                localPrefs.edit()
                    .remove("cloudify_imgbb_key").remove("cld_cloud_name").remove("cld_api_key")
                    .remove("cld_api_secret").remove("cloudify_image_provider").apply()
                imgbbKey = DEFAULT_IMGBB; cldName = DEFAULT_CLD_NAME; cldKey = DEFAULT_CLD_KEY
                cldSecret = DEFAULT_CLD_SECRET; imageProvider = DEFAULT_PROVIDER
                runOnUiThread { toast("API settings reset to default", "info") }
            } catch (e: Exception) {
                runOnUiThread { toast("Reset failed: " + (e.message ?: "error"), "error") }
            }
        }
    }

    // ------------------------------------------------------------- app UI
    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(24f)
    }

    private fun navBarHeight(): Int {
        val id = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }

    private fun isDarkTheme(): Boolean =
        ::localPrefs.isInitialized && localPrefs.getString("theme_mode", "light") == "dark"

    @Suppress("DEPRECATION")
    private fun applyWindowTheme() {
        try {
            window.statusBarColor = C.paper
            window.navigationBarColor = C.paper
            val light = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            window.decorView.systemUiVisibility = if (isDarkTheme()) {
                window.decorView.systemUiVisibility and light.inv()
            } else {
                window.decorView.systemUiVisibility or light
            }
        } catch (e: Exception) {}
    }

    private fun toggleTheme() {
        val dark = !isDarkTheme()
        localPrefs.edit().putString("theme_mode", if (dark) "dark" else "light").apply()
        C.apply(dark)
        applyWindowTheme()
        recreate()
    }

    private fun absoluteTop(v: View): Int {
        var y = 0
        var cur: View? = v
        while (cur != null && !(::mainScroll.isInitialized && cur === mainScroll)) {
            y += cur.top
            cur = cur.parent as? View
        }
        return y
    }

    private fun scrollToView(v: View) {
        if (!::mainScroll.isInitialized) return
        mainScroll.smoothScrollTo(0, max(0, absoluteTop(v) - dp(76f)))
    }

    private fun updateNavActive(name: String) {
        for ((k, container) in navItems) {
            val active = k == name
            container.background = if (active && k != "upload") {
                roundBg(Color.argb(28, Color.red(C.cyan), Color.green(C.cyan), Color.blue(C.cyan)), 12f)
            } else null
        }
        for ((k, dot) in navDots) {
            dot.visibility = if (k == name) View.VISIBLE else View.GONE
        }
        for ((k, iv) in navIcons) {
            val active = k == name
            try { iv.imageTintList = ColorStateList.valueOf(if (active) C.cyan else C.muted) } catch (e: Exception) {}
            iv.alpha = if (active) 1f else 0.82f
            iv.scaleX = if (active) 1.12f else 1f
            iv.scaleY = if (active) 1.12f else 1f
        }
        for ((k, tv) in navLabels) {
            val active = k == name
            tv.setTextColor(if (active) C.cyan else C.muted)
            tv.typeface = fontFor(tv.text.toString(), if (active) 700 else 500)
        }
    }

    private fun buildApp() {
        appScreen = LinearLayout(this)
        appScreen.orientation = LinearLayout.VERTICAL
        appScreen.setBackgroundColor(Color.TRANSPARENT)

        // ---- fixed header (static in native flow, same visual) ----
        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setBackgroundColor(C.surface)
        val sp = sidePadDp()
        header.setPadding(dp(sp), dp(10f), dp(sp), dp(10f))
        appScreen.addView(header)

        brandLogo = LinearLayout(this)
        brandLogo.orientation = LinearLayout.HORIZONTAL
        brandLogo.gravity = Gravity.CENTER_VERTICAL
        brandLogo.isClickable = true
        brandLogo.setPadding(0, dp(2f), dp(8f), dp(2f))
        attachLongPress(brandLogo) { openApiModal() }
        brandLogo.addView(gradientIconBox(R.drawable.ic_logo_download, 40f, 18f, 12f))
        val brandTexts = LinearLayout(this)
        brandTexts.orientation = LinearLayout.VERTICAL
        val btlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        btlp.leftMargin = dp(8f)
        brandTexts.layoutParams = btlp
        header.addView(brandLogo)
        val titleRow = LinearLayout(this)
        titleRow.orientation = LinearLayout.HORIZONTAL
        titleRow.gravity = Gravity.CENTER_VERTICAL
        titleRow.addView(txt("Cloudify", 16f, C.text, 800, display = true))
        val pro = txt("PRO", 8f, Color.WHITE, 700)
        pro.gravity = Gravity.CENTER
        pro.isSingleLine = true
        pro.minWidth = dp(34f)
        pro.background = brandGradBg(999f)
        pro.setPadding(dp(7f), dp(3f), dp(7f), dp(3f))
        val proLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        proLp.leftMargin = dp(6f)
        pro.layoutParams = proLp
        titleRow.addView(pro)
        brandTexts.addView(titleRow)
        val sub = txt("Professional Uploader", 9f, C.muted, 400)
        val subLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        subLp.topMargin = dp(2f)
        sub.layoutParams = subLp
        brandTexts.addView(sub)
        brandLogo.addView(brandTexts)

        val spacer = View(this)
        spacer.layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        header.addView(spacer)

        fun headerIconBtn(res: Int, desc: String, click: () -> Unit): FrameLayout {
            val btn = FrameLayout(this)
            btn.background = strokeBg(C.surface2, 12f, C.border, 1f)
            btn.isClickable = true
            btn.contentDescription = desc
            btn.layoutParams = LinearLayout.LayoutParams(dp(40f), dp(40f)).apply { leftMargin = dp(8f) }
            val iv = iconView(res, 18f, C.text)
            iv.layoutParams = FrameLayout.LayoutParams(dp(18f), dp(18f), Gravity.CENTER)
            btn.addView(iv)
            btn.setOnClickListener { click() }
            header.addView(btn)
            return btn
        }
        headerIconBtn(if (isDarkTheme()) R.drawable.ic_sun else R.drawable.ic_moon, "Toggle theme") { toggleTheme() }
        // API settings are intentionally not shown as a button: long-press the logo.

        val avatarBtn = FrameLayout(this)
        avatarBtn.background = brandGradBg(999f)
        avatarBtn.clipToOutline = true
        avatarBtn.isClickable = true
        avatarBtn.contentDescription = "Profile"
        avatarBtn.layoutParams = LinearLayout.LayoutParams(dp(40f), dp(40f)).apply { leftMargin = dp(8f) }
        avatarLetter = txt("U", 15f, Color.WHITE, 700)
        avatarLetter.gravity = Gravity.CENTER
        avatarLetter.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER)
        avatarBtn.addView(avatarLetter)
        avatarPhotoIv = ImageView(this)
        avatarPhotoIv.scaleType = ImageView.ScaleType.CENTER_CROP
        avatarPhotoIv.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        avatarPhotoIv.visibility = View.GONE
        avatarBtn.addView(avatarPhotoIv)
        avatarBtn.setOnClickListener { showProfilePage() }
        header.addView(avatarBtn)

        val logoutBtn = FrameLayout(this)
        logoutBtn.background = strokeBg(C.surface2, 12f, C.border, 1f)
        logoutBtn.isClickable = true
        logoutBtn.contentDescription = "Logout"
        logoutBtn.layoutParams = LinearLayout.LayoutParams(dp(40f), dp(40f)).apply { leftMargin = dp(8f) }
        val logoutIcon = iconView(R.drawable.ic_logout, 18f, C.text)
        logoutIcon.layoutParams = FrameLayout.LayoutParams(dp(18f), dp(18f), Gravity.CENTER)
        logoutBtn.addView(logoutIcon)
        logoutBtn.setOnClickListener { logout() }
        header.addView(logoutBtn)

        val headerBorder = View(this)
        headerBorder.setBackgroundColor(C.border)
        headerBorder.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, max(1, dp(1f)))
        appScreen.addView(headerBorder)

        // ---- scrollable main ----
        mainScroll = ScrollView(this)
        val scroll = mainScroll
        scroll.isFillViewport = false
        val scrollLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        scroll.layoutParams = scrollLp
        appScreen.addView(scroll)

        val main = LinearLayout(this)
        main.orientation = LinearLayout.VERTICAL
        main.setPadding(dp(sp), dp(16f), dp(sp), dp(28f))
        scroll.addView(main)

        // stats row — one compact summary card with dividers (Home page)
        homePage = LinearLayout(this)
        homePage.orientation = LinearLayout.VERTICAL
        main.addView(homePage)
        val statsCard = card()
        statsCard.setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
        homePage.addView(statsCard)
        val statsRow = LinearLayout(this)
        statsRow.orientation = LinearLayout.HORIZONTAL
        statsCard.addView(statsRow)
        fun statCol(labelText: String, valueText: String, valueColor: Int, gradient: Boolean): TextView {
            val col = LinearLayout(this)
            col.orientation = LinearLayout.VERTICAL
            col.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            col.addView(txt(labelText.uppercase(), 9f, C.muted, 700))
            val v = txt(valueText, 21f, valueColor, 800, display = true)
            val vlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            vlp.topMargin = dp(3f)
            v.layoutParams = vlp
            v.maxLines = 1
            v.ellipsize = TextUtils.TruncateAt.END
            col.addView(v)
            if (gradient) applyGradientText(v)
            statsRow.addView(col)
            return v
        }
        fun statDivider() {
            val d = View(this)
            d.setBackgroundColor(C.border)
            d.layoutParams = LinearLayout.LayoutParams(max(1, dp(1f)), ViewGroup.LayoutParams.MATCH_PARENT).apply {
                setMargins(dp(10f), dp(2f), dp(10f), dp(2f))
            }
            statsRow.addView(d)
        }
        statTotal = statCol("Total Files", "0", C.cyan, true)
        statDivider()
        statToday = statCol("Today", "0", C.emerald, false)
        statDivider()
        statSize = statCol("Total Size", "0 B", C.violet, false)
        statSize.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)

        // Home overview: storage by type + recent uploads
        val breakdownCard = card()
        breakdownCard.setPadding(dp(16f), dp(14f), dp(16f), dp(8f))
        breakdownCard.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12f) }
        homePage.addView(breakdownCard)
        breakdownCard.addView(txt("Storage by type", 15f, C.text, 700))
        breakdownList = LinearLayout(this)
        breakdownList.orientation = LinearLayout.VERTICAL
        breakdownList.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6f) }
        breakdownCard.addView(breakdownList)

        val recentCard = card()
        recentCard.setPadding(dp(16f), dp(14f), dp(16f), dp(10f))
        recentCard.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12f) }
        homePage.addView(recentCard)
        val recentHead = LinearLayout(this)
        recentHead.orientation = LinearLayout.HORIZONTAL
        recentHead.gravity = Gravity.CENTER_VERTICAL
        val recentTitle = txt("Recent uploads", 15f, C.text, 700)
        recentTitle.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        recentHead.addView(recentTitle)
        val viewAll = txt("View all", 12f, C.cyan, 700)
        viewAll.isClickable = true
        viewAll.setPadding(dp(8f), dp(4f), 0, dp(4f))
        viewAll.setOnClickListener { showTab("files") }
        recentHead.addView(viewAll)
        recentCard.addView(recentHead)
        recentList = LinearLayout(this)
        recentList.orientation = LinearLayout.VERTICAL
        recentList.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4f) }
        recentCard.addView(recentList)

        // ---- upload section (Upload page) ----
        uploadPage = LinearLayout(this)
        uploadPage.orientation = LinearLayout.VERTICAL
        uploadPage.visibility = View.GONE
        main.addView(uploadPage)
        val upCard = card()
        upCard.setPadding(dp(if (isWide()) 20f else 16f), dp(if (isWide()) 20f else 16f), dp(if (isWide()) 20f else 16f), dp(if (isWide()) 20f else 16f))
        val upLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        upLp.topMargin = dp(24f)
        upCard.layoutParams = upLp
        uploadPage.addView(upCard)

        dropzone = LinearLayout(this)
        dropzone.orientation = LinearLayout.VERTICAL
        dropzone.gravity = Gravity.CENTER_HORIZONTAL
        dropzone.background = dashBg(C.surface2, 12f, C.borderStrong)
        dropzone.setPadding(dp(16f), dp(20f), dp(16f), dp(20f))
        dropzone.isClickable = true
        dropzone.addView(gradientIconBox(R.drawable.ic_upload, 52f, 24f, 14f))
        val dzTitle = txt("Choose files to upload", 16f, C.text, 700)
        dzTitle.gravity = Gravity.CENTER
        val dzLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        dzLp.topMargin = dp(12f)
        dzTitle.layoutParams = dzLp
        dropzone.addView(dzTitle)
        val dzSub = txt("Images up to 32 MB · Other files up to 100 MB", 11f, C.muted, 400)
        dzSub.gravity = Gravity.CENTER
        val dzSp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        dzSp.topMargin = dp(4f)
        dzSub.layoutParams = dzSp
        dropzone.addView(dzSub)
        val dzHint = txt("Multiple selection supported", 10f, C.muted2, 500)
        dzHint.gravity = Gravity.CENTER
        val dzHintLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        dzHintLp.topMargin = dp(6f)
        dzHint.layoutParams = dzHintLp
        dropzone.addView(dzHint)
        dropzone.setOnTouchListener { v, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> v.background = dashBg(Color.argb(18, Color.red(C.cyan), Color.green(C.cyan), Color.blue(C.cyan)), 12f, C.cyan)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.background = dashBg(C.surface2, 12f, C.borderStrong)
            }
            false
        }
        dropzone.setOnClickListener { openPicker() }
        upCard.addView(dropzone)

        previewWrap = LinearLayout(this)
        previewWrap.orientation = LinearLayout.VERTICAL
        previewWrap.visibility = View.GONE
        val pwLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        pwLp.topMargin = dp(20f)
        previewWrap.layoutParams = pwLp
        upCard.addView(previewWrap)

        val prevHead = LinearLayout(this)
        prevHead.orientation = LinearLayout.HORIZONTAL
        prevHead.gravity = Gravity.CENTER_VERTICAL
        previewWrap.addView(prevHead)
        val metaRow = LinearLayout(this)
        metaRow.orientation = LinearLayout.HORIZONTAL
        metaRow.gravity = Gravity.CENTER_VERTICAL
        selCount = txt("0 selected", 12f, C.text, 600)
        metaRow.addView(selCount)
        val dotSep = View(this)
        val ds = GradientDrawable(); ds.shape = GradientDrawable.OVAL; ds.setColor(C.muted2)
        dotSep.background = ds
        val dsLp = LinearLayout.LayoutParams(dp(4f), dp(4f))
        dsLp.setMargins(dp(6f), 0, dp(6f), 0)
        dotSep.layoutParams = dsLp
        metaRow.addView(dotSep)
        totalSizeTv = txt("0 B", 12f, C.muted, 400)
        metaRow.addView(totalSizeTv)
        prevHead.addView(metaRow)
        val sp2 = View(this); sp2.layoutParams = LinearLayout.LayoutParams(0, 1, 1f); prevHead.addView(sp2)
        val clearBtn = txt("Clear", 12f, C.muted, 600)
        clearBtn.isClickable = true
        clearBtn.setPadding(dp(8f), dp(4f), 0, dp(4f))
        clearBtn.setOnClickListener {
            selectedFiles.clear(); renderSelectedPreviews()
        }
        prevHead.addView(clearBtn)

        previewGrid = LinearLayout(this)
        previewGrid.orientation = LinearLayout.VERTICAL
        val pgLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        pgLp.topMargin = dp(12f)
        previewGrid.layoutParams = pgLp
        previewWrap.addView(previewGrid)

        progressWrap = LinearLayout(this)
        progressWrap.orientation = LinearLayout.VERTICAL
        progressWrap.visibility = View.GONE
        val prLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        prLp.topMargin = dp(16f)
        progressWrap.layoutParams = prLp
        progressTxt = txt("Uploading…", 11f, C.text, 500)
        progressWrap.addView(progressTxt)
        progressBar = GradientProgress(this)
        progressBar.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(6f)).apply { topMargin = dp(6f) }
        progressWrap.addView(progressBar)
        previewWrap.addView(progressWrap)

        uploadBtn = LinearLayout(this)
        uploadBtn.orientation = LinearLayout.HORIZONTAL
        uploadBtn.gravity = Gravity.CENTER
        uploadBtn.background = primaryGradBg(12f)
        uploadBtn.setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
        uploadBtn.isClickable = true
        uploadBtn.addView(iconView(R.drawable.ic_check, 14f, Color.WHITE))
        uploadBtnLabel = txt("Upload files", 13f, Color.WHITE, 700)
        val ublp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        ublp.leftMargin = dp(6f)
        uploadBtnLabel.layoutParams = ublp
        uploadBtn.addView(uploadBtnLabel)
        val ubLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        ubLp.topMargin = dp(16f)
        uploadBtn.layoutParams = ubLp
        uploadBtn.setOnClickListener { startUpload() }
        previewWrap.addView(uploadBtn)

        // ---- history section ----
        filesPage = LinearLayout(this)
        filesPage.orientation = LinearLayout.VERTICAL
        filesPage.visibility = View.GONE
        main.addView(filesPage)

        val histTitleRow = LinearLayout(this)
        histTitleRow.orientation = LinearLayout.HORIZONTAL
        histTitleRow.gravity = Gravity.CENTER_VERTICAL
        if (!isWide()) histTitleRow.orientation = LinearLayout.VERTICAL
        val htLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        htLp.topMargin = dp(24f)
        histTitleRow.layoutParams = htLp
        filesPage.addView(histTitleRow)
        filesHeader = histTitleRow

        val titleWrap = LinearLayout(this)
        titleWrap.orientation = LinearLayout.HORIZONTAL
        titleWrap.gravity = Gravity.CENTER_VERTICAL
        val bar = View(this)
        bar.background = brandGradBg(999f)
        bar.layoutParams = LinearLayout.LayoutParams(dp(4f), dp(16f)).apply { rightMargin = dp(8f) }
        titleWrap.addView(bar)
        titleWrap.addView(txt("Your files", 17f, C.text, 800, display = true))
        filesCountTv = txt("0", 11f, C.cyan, 700)
        filesCountTv.gravity = Gravity.CENTER
        filesCountTv.background = strokeBg(C.surface2, 999f, C.border, 1f)
        filesCountTv.setPadding(dp(8f), dp(3f), dp(8f), dp(3f))
        filesCountTv.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(10f) }
        titleWrap.addView(filesCountTv)
        if (!isWide()) {
            titleWrap.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        histTitleRow.addView(titleWrap)

        // search
        val searchBox = FrameLayout(this)
        searchBox.background = strokeBg(C.surface, 16f, C.borderStrong, 1f)
        val sbLp = if (isWide()) LinearLayout.LayoutParams(dp(288f), ViewGroup.LayoutParams.WRAP_CONTENT)
            else LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12f) }
        if (isWide()) sbLp.leftMargin = dp(12f)
        searchBox.layoutParams = sbLp
        val searchIcon = iconView(R.drawable.ic_search, 16f, C.muted)
        searchBox.addView(searchIcon, FrameLayout.LayoutParams(dp(16f), dp(16f), Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = dp(12f) })
        searchInput = EditText(this)
        searchInput.background = null
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        searchInput.setTextColor(C.text)
        searchInput.setHintTextColor(C.muted)
        searchInput.hint = "Search by name, link, type…"
        searchInput.typeface = fontFor("", 400)
        searchInput.setInputType(InputType.TYPE_CLASS_TEXT)
        searchInput.isSingleLine = true
        searchInput.includeFontPadding = false
        searchInput.setPadding(dp(36f), dp(8f), dp(12f), dp(8f))
        searchInput.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        try { searchInput.setAutofillHints("none") } catch (e: Exception) {}
        searchBox.addView(searchInput)
        histTitleRow.addView(searchBox)

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                searchTerm = (s?.toString() ?: "").lowercase().trim()
                renderHistory()
            }
        })

        // segmented filters
        val seg = LinearLayout(this)
        seg.orientation = LinearLayout.HORIZONTAL
        seg.background = strokeBg(C.surface, 14f, C.border, 1f)
        seg.setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
        val segLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        segLp.topMargin = dp(16f)
        seg.layoutParams = segLp
        filesPage.addView(seg)
        seg.visibility = View.GONE
        val filters = listOf(
            "all" to "All Files", "image" to "Images", "video" to "Videos",
            "audio" to "Audio", "other" to "Others"
        )
        for ((key, labelText) in filters) {
            val b = txt(labelText, 11f, C.muted, 600)
            b.gravity = Gravity.CENTER
            b.isSingleLine = true
            b.setPadding(dp(6f), dp(6f), dp(6f), dp(6f))
            b.isClickable = true
            b.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            b.setOnClickListener {
                currentFilter = key
                updateFilterUI()
                renderHistory()
            }
            filterBtns[key] = b
            seg.addView(b)
        }
        updateFilterUI()

        // ---- Files page: type folders (file-manager style) ----
        offlineBanner = txt("Offline mode — showing saved files. Links can still be copied.", 12f, C.text, 600)
        offlineBanner.background = roundBg(Color.argb(36, 245, 158, 11), 10f)
        offlineBanner.setPadding(dp(12f), dp(9f), dp(12f), dp(9f))
        offlineBanner.visibility = View.GONE
        offlineBanner.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12f) }
        filesPage.addView(offlineBanner)

        foldersGrid = LinearLayout(this)
        foldersGrid.orientation = LinearLayout.VERTICAL
        foldersGrid.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16f) }
        filesPage.addView(foldersGrid)
        for ((ri, rowDefs) in folderDefs().chunked(2).withIndex()) {
            val frow = LinearLayout(this)
            frow.orientation = LinearLayout.HORIZONTAL
            val frLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            if (ri > 0) frLp.topMargin = dp(10f)
            frow.layoutParams = frLp
            foldersGrid.addView(frow)
            for ((ci, def) in rowDefs.withIndex()) {
                val fc = LinearLayout(this)
                fc.orientation = LinearLayout.VERTICAL
                fc.background = strokeBg(C.surface, 16f, C.border, 1f)
                fc.setPadding(dp(14f), dp(14f), dp(14f), dp(14f))
                fc.isClickable = true
                fc.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (ci > 0) leftMargin = dp(10f)
                }
                fc.addView(iconBox(def.iconRes, 40f, 20f,
                    roundBg(Color.argb(32, Color.red(def.color), Color.green(def.color), Color.blue(def.color)), 12f), def.color))
                val fn = txt(def.label, 15f, C.text, 700)
                val fnLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                fnLp.topMargin = dp(10f)
                fn.layoutParams = fnLp
                fc.addView(fn)
                val fm = txt("0 files · 0 B", 11f, C.muted, 400)
                fm.isSingleLine = true
                fm.ellipsize = TextUtils.TruncateAt.END
                val fmLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                fmLp.topMargin = dp(3f)
                fm.layoutParams = fmLp
                fc.addView(fm)
                folderMetaViews[def.key] = fm
                fc.setOnClickListener {
                    selectedFolder = def.key
                    renderHistory()
                    if (::filesPage.isInitialized) scrollToView(filesPage)
                }
                frow.addView(fc)
            }
            if (rowDefs.size == 1) {
                val filler = View(this)
                filler.layoutParams = LinearLayout.LayoutParams(0, 1, 1f).apply { leftMargin = dp(10f) }
                frow.addView(filler)
            }
        }

        // folder detail header (back + folder name)
        folderHeader = LinearLayout(this)
        folderHeader.orientation = LinearLayout.HORIZONTAL
        folderHeader.gravity = Gravity.CENTER_VERTICAL
        folderHeader.visibility = View.GONE
        folderHeader.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16f) }
        filesPage.addView(folderHeader)
        val backBtn = FrameLayout(this)
        backBtn.background = strokeBg(C.surface, 12f, C.border, 1f)
        backBtn.isClickable = true
        backBtn.contentDescription = "Back to folders"
        backBtn.layoutParams = LinearLayout.LayoutParams(dp(40f), dp(40f))
        val backIv = iconView(R.drawable.ic_back, 18f, C.text)
        backIv.layoutParams = FrameLayout.LayoutParams(dp(18f), dp(18f), Gravity.CENTER)
        backBtn.addView(backIv)
        backBtn.setOnClickListener {
            selectedFolder = null
            renderHistory()
        }
        folderHeader.addView(backBtn)
        val fhInfo = LinearLayout(this)
        fhInfo.orientation = LinearLayout.VERTICAL
        fhInfo.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(12f) }
        folderHeader.addView(fhInfo)
        folderNameTv = txt("Photos", 18f, C.text, 800, display = true)
        fhInfo.addView(folderNameTv)
        folderMetaTv = txt("0 files · 0 B", 12f, C.muted, 400)
        val fhLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        fhLp.topMargin = dp(2f)
        folderMetaTv.layoutParams = fhLp
        fhInfo.addView(folderMetaTv)

        filesListTitle = txt("All files", 15f, C.text, 700)
        filesListTitle.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(18f) }
        filesPage.addView(filesListTitle)

        resultList = LinearLayout(this)
        resultList.orientation = LinearLayout.VERTICAL
        val rlLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        rlLp.topMargin = dp(10f)
        resultList.layoutParams = rlLp
        filesPage.addView(resultList)

        emptyState = LinearLayout(this)
        emptyState.orientation = LinearLayout.VERTICAL
        emptyState.gravity = Gravity.CENTER_HORIZONTAL
        emptyState.background = strokeBg(C.surface, 14f, C.border, 1f)
        emptyState.setPadding(dp(40f), dp(40f), dp(40f), dp(40f))
        emptyState.visibility = View.GONE
        val esLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        esLp.topMargin = dp(16f)
        emptyState.layoutParams = esLp
        emptyState.addView(iconBox(R.drawable.ic_image, 44f, 20f, strokeBg(C.surface2, 12f, C.border, 1f), C.muted))
        val esTxt = txt("No uploads found", 12f, C.text, 600)
        emptyTitleTv = esTxt
        esTxt.gravity = Gravity.CENTER
        val esLp2 = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        esLp2.topMargin = dp(12f)
        esTxt.layoutParams = esLp2
        emptyState.addView(esTxt)
        filesPage.addView(emptyState)

        // ---- bottom navigation: Home / Upload / Files ----
        val navBorder = View(this)
        navBorder.setBackgroundColor(C.border)
        navBorder.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, max(1, dp(1f)))
        appScreen.addView(navBorder)
        val bottomNav = LinearLayout(this)
        bottomNav.orientation = LinearLayout.HORIZONTAL
        bottomNav.setBackgroundColor(C.surface)
        bottomNav.setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
        appScreen.addView(bottomNav)
        fun navItem(key: String, labelText: String, res: Int, click: () -> Unit): LinearLayout {
            val item = LinearLayout(this)
            item.orientation = LinearLayout.VERTICAL
            item.gravity = Gravity.CENTER_HORIZONTAL
            item.isClickable = true
            item.setPadding(dp(4f), dp(4f), dp(4f), dp(2f))
            item.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            val iv = iconView(res, 20f, C.muted)
            iv.layoutParams = LinearLayout.LayoutParams(dp(20f), dp(20f))
            item.addView(iv)
            val tv = txt(labelText, 10f, C.muted, 500)
            tv.gravity = Gravity.CENTER
            val tlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            tlp.topMargin = dp(3f)
            tv.layoutParams = tlp
            item.addView(tv)
            val dot = View(this)
            val dg = GradientDrawable()
            dg.shape = GradientDrawable.OVAL
            dg.setColor(C.cyan)
            dot.background = dg
            dot.layoutParams = LinearLayout.LayoutParams(dp(5f), dp(5f)).apply { topMargin = dp(3f) }
            dot.visibility = View.GONE
            item.addView(dot)
            navItems[key] = item
            navDots[key] = dot
            navIcons[key] = iv
            navLabels[key] = tv
            item.setOnClickListener { click() }
            bottomNav.addView(item)
            return item
        }
        navItem("home", "Home", R.drawable.ic_home) { showTab("home") }
        run {
            val center = LinearLayout(this)
            center.orientation = LinearLayout.VERTICAL
            center.gravity = Gravity.CENTER_HORIZONTAL
            center.isClickable = true
            center.setPadding(dp(4f), 0, dp(4f), dp(2f))
            center.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            val fab = gradientIconBox(R.drawable.ic_plus, 46f, 22f, 16f)
            fab.layoutParams = LinearLayout.LayoutParams(dp(46f), dp(46f)).apply { bottomMargin = dp(3f) }
            center.addView(fab)
            val tv = txt("Upload", 10f, C.cyan, 700)
            tv.gravity = Gravity.CENTER
            center.addView(tv)
            navLabels["upload"] = tv
            navItems["upload"] = center
            val upDot = View(this)
            val udg = GradientDrawable()
            udg.shape = GradientDrawable.OVAL
            udg.setColor(C.cyan)
            upDot.background = udg
            upDot.layoutParams = LinearLayout.LayoutParams(dp(5f), dp(5f)).apply { topMargin = dp(3f) }
            upDot.visibility = View.GONE
            center.addView(upDot)
            navDots["upload"] = upDot
            center.setOnClickListener { showTab("upload") }
            bottomNav.addView(center)
        }
        navItem("files", "Files", R.drawable.ic_folder) { showTab("files") }
        updateNavActive("home")
        // (tab highlight is driven by showTab, not scroll position)


        // ---- Profile page ----
        profilePage = LinearLayout(this)
        profilePage.orientation = LinearLayout.VERTICAL
        profilePage.visibility = View.GONE
        main.addView(profilePage)

        val profHead = LinearLayout(this)
        profHead.orientation = LinearLayout.HORIZONTAL
        profHead.gravity = Gravity.CENTER_VERTICAL
        profilePage.addView(profHead)
        val profBack = FrameLayout(this)
        profBack.background = strokeBg(C.surface, 12f, C.border, 1f)
        profBack.isClickable = true
        profBack.contentDescription = "Back"
        profBack.layoutParams = LinearLayout.LayoutParams(dp(40f), dp(40f))
        val profBackIv = iconView(R.drawable.ic_back, 18f, C.text)
        profBackIv.layoutParams = FrameLayout.LayoutParams(dp(18f), dp(18f), Gravity.CENTER)
        profBack.addView(profBackIv)
        profBack.setOnClickListener { showTab("home") }
        profHead.addView(profBack)
        val profTitle = txt("Profile", 19f, C.text, 800, display = true)
        profTitle.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(12f) }
        profHead.addView(profTitle)

        // hero card
        val hero = LinearLayout(this)
        hero.orientation = LinearLayout.HORIZONTAL
        hero.gravity = Gravity.CENTER_VERTICAL
        hero.background = brandGradBg(20f)
        hero.setPadding(dp(20f), dp(20f), dp(20f), dp(20f))
        hero.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16f) }
        profilePage.addView(hero)
        val heroAvatar = FrameLayout(this)
        heroAvatar.background = roundBg(Color.argb(46, 255, 255, 255), 999f)
        heroAvatar.clipToOutline = true
        heroAvatar.layoutParams = LinearLayout.LayoutParams(dp(84f), dp(84f))
        profileHeroLetter = txt("U", 32f, Color.WHITE, 800)
        profileHeroLetter.gravity = Gravity.CENTER
        profileHeroLetter.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER)
        heroAvatar.addView(profileHeroLetter)
        profileHeroPhoto = ImageView(this)
        profileHeroPhoto.scaleType = ImageView.ScaleType.CENTER_CROP
        profileHeroPhoto.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        profileHeroPhoto.visibility = View.GONE
        heroAvatar.addView(profileHeroPhoto)
        hero.addView(heroAvatar)
        val heroInfo = LinearLayout(this)
        heroInfo.orientation = LinearLayout.VERTICAL
        heroInfo.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(16f) }
        hero.addView(heroInfo)
        profileNameTv = txt("User", 20f, Color.WHITE, 800, display = true)
        heroInfo.addView(profileNameTv)
        val heroEmailTv = txt("user@email.com", 13f, Color.argb(217, 255, 255, 255), 400)
        profileHeroEmailTv = heroEmailTv
        heroEmailTv.maxLines = 1
        heroEmailTv.ellipsize = TextUtils.TruncateAt.END
        val peLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        peLp.topMargin = dp(4f)
        heroEmailTv.layoutParams = peLp
        heroInfo.addView(heroEmailTv)
        val memberPill = txt("Cloudify Member", 10f, Color.WHITE, 700)
        memberPill.isSingleLine = true
        memberPill.background = roundBg(Color.argb(56, 255, 255, 255), 999f)
        memberPill.setPadding(dp(9f), dp(4f), dp(9f), dp(4f))
        val mpLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        mpLp.topMargin = dp(10f)
        memberPill.layoutParams = mpLp
        heroInfo.addView(memberPill)
        val heroEditBtn = FrameLayout(this)
        heroEditBtn.background = roundBg(Color.argb(56, 255, 255, 255), 999f)
        heroEditBtn.isClickable = true
        heroEditBtn.contentDescription = "Edit name"
        heroEditBtn.layoutParams = LinearLayout.LayoutParams(dp(36f), dp(36f)).apply { leftMargin = dp(8f) }
        val heroEditIv = iconView(R.drawable.ic_edit, 16f, Color.WHITE)
        heroEditIv.layoutParams = FrameLayout.LayoutParams(dp(16f), dp(16f), Gravity.CENTER)
        heroEditBtn.addView(heroEditIv)
        heroEditBtn.setOnClickListener { editNameDialog() }
        hero.addView(heroEditBtn)

        fun detailRow(labelText: String, valueTv: TextView, mono: Boolean = false) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(0, dp(12f), 0, dp(12f))
            val l = txt(labelText, 13f, C.muted, 500)
            l.layoutParams = LinearLayout.LayoutParams(dp(118f), ViewGroup.LayoutParams.WRAP_CONTENT)
            row.addView(l)
            if (mono) valueTv.typeface = Typeface.MONOSPACE
            valueTv.maxLines = 1
            valueTv.ellipsize = TextUtils.TruncateAt.END
            valueTv.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            row.addView(valueTv)
            // (row added by caller via return not possible here; dummy no-op to keep structure clear)
        }
        val accountCard = card()
        accountCard.setPadding(dp(16f), dp(6f), dp(16f), dp(6f))
        accountCard.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12f) }
        profilePage.addView(accountCard)
        accountCard.addView(txt("Account", 15f, C.text, 700).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10f) }
        })
        fun accountRow(labelText: String, valueText: String, mono: Boolean = false): TextView {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(0, dp(11f), 0, dp(11f))
            val l = txt(labelText, 13f, C.muted, 500)
            l.layoutParams = LinearLayout.LayoutParams(dp(118f), ViewGroup.LayoutParams.WRAP_CONTENT)
            row.addView(l)
            val v = txt(valueText, 13f, C.text, if (mono) 400 else 600)
            if (mono) v.typeface = Typeface.MONOSPACE
            v.maxLines = 1
            v.ellipsize = TextUtils.TruncateAt.END
            v.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            row.addView(v)
            accountCard.addView(row)
            return v
        }
        val nameRowTv = accountRow("Full name", "—")
        profileAccountNameTv = nameRowTv
        val emailRowTv = accountRow("Email", "user@email.com")
        profileEmailTv = emailRowTv
        val uidRowTv = accountRow("User ID", "—", mono = true)
        profileUidTv = uidRowTv
        accountRow("Sign-in method", "Email & Password")

        // profile picture card
        val picCard = card()
        picCard.setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
        picCard.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12f) }
        profilePage.addView(picCard)
        picCard.addView(txt("Profile picture", 15f, C.text, 700))
        val picSub = txt("Saved on this device", 11f, C.muted, 400)
        val psLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        psLp.topMargin = dp(3f)
        picSub.layoutParams = psLp
        picCard.addView(picSub)
        val picRow = LinearLayout(this)
        picRow.orientation = LinearLayout.HORIZONTAL
        picRow.gravity = Gravity.CENTER_VERTICAL
        val prLp2 = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        prLp2.topMargin = dp(12f)
        picRow.layoutParams = prLp2
        picCard.addView(picRow)
        val picAvatar = FrameLayout(this)
        picAvatar.background = brandGradBg(999f)
        picAvatar.clipToOutline = true
        picAvatar.layoutParams = LinearLayout.LayoutParams(dp(56f), dp(56f))
        profileSectionLetter = txt("U", 20f, Color.WHITE, 700)
        profileSectionLetter.gravity = Gravity.CENTER
        profileSectionLetter.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER)
        picAvatar.addView(profileSectionLetter)
        profileSectionPhoto = ImageView(this)
        profileSectionPhoto.scaleType = ImageView.ScaleType.CENTER_CROP
        profileSectionPhoto.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        profileSectionPhoto.visibility = View.GONE
        picAvatar.addView(profileSectionPhoto)
        picRow.addView(picAvatar)
        val choosePhotoBtn = txt("Choose photo", 12f, Color.WHITE, 700)
        choosePhotoBtn.gravity = Gravity.CENTER
        choosePhotoBtn.background = primaryGradBg(10f)
        choosePhotoBtn.isClickable = true
        choosePhotoBtn.setPadding(dp(14f), dp(9f), dp(14f), dp(9f))
        choosePhotoBtn.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(14f) }
        choosePhotoBtn.setOnClickListener { openProfilePicker() }
        picRow.addView(choosePhotoBtn)
        removePhotoBtn = txt("Remove", 12f, C.rose, 600)
        removePhotoBtn.gravity = Gravity.CENTER
        removePhotoBtn.background = strokeBg(C.surface2, 10f, C.border, 1f)
        removePhotoBtn.isClickable = true
        removePhotoBtn.setPadding(dp(14f), dp(9f), dp(14f), dp(9f))
        removePhotoBtn.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(8f) }
        removePhotoBtn.visibility = View.GONE
        removePhotoBtn.setOnClickListener { clearProfilePhoto() }
        picRow.addView(removePhotoBtn)

        // security card
        val secCard = card()
        secCard.setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
        secCard.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12f) }
        profilePage.addView(secCard)
        secCard.addView(txt("Security", 15f, C.text, 700))
        val secSub = txt("Change your password", 11f, C.muted, 400)
        val ssLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        ssLp.topMargin = dp(3f)
        secSub.layoutParams = ssLp
        secCard.addView(secSub)
        fun passField(labelText: String, hint: String): EditText {
            val l = txt(labelText, 12f, C.text, 500)
            val ll = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            ll.topMargin = dp(14f); ll.bottomMargin = dp(6f)
            l.layoutParams = ll
            secCard.addView(l)
            val e = makeInput(hint, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, sizeSp = 13f, padHDp = 12f, padVDp = 9f, password = true)
            try { e.setAutofillHints("password") } catch (ex: Exception) {}
            secCard.addView(e)
            return e
        }
        currentPassInput = passField("Current password", "••••••••")
        newPassInput = passField("New password", "At least 6 characters")
        confirmPassInput = passField("Confirm new password", "••••••••")
        changePassBtn = txt("Update password", 13f, Color.WHITE, 700)
        changePassBtn.gravity = Gravity.CENTER
        changePassBtn.background = primaryGradBg(10f)
        changePassBtn.isClickable = true
        changePassBtn.setPadding(dp(14f), dp(11f), dp(14f), dp(11f))
        changePassBtn.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16f) }
        changePassBtn.setOnClickListener { submitChangePassword() }
        secCard.addView(changePassBtn)
        val forgotProfileBtn = txt("Forgot current password? Send reset email", 12f, C.cyan, 600)
        forgotProfileBtn.isClickable = true
        forgotProfileBtn.gravity = Gravity.CENTER
        forgotProfileBtn.setPadding(dp(8f), dp(10f), dp(8f), dp(4f))
        forgotProfileBtn.setOnClickListener { sendResetForCurrentEmail() }
        secCard.addView(forgotProfileBtn)

        val profileLogoutBtn = txt("Log out", 13f, C.rose, 700)
        profileLogoutBtn.gravity = Gravity.CENTER
        profileLogoutBtn.background = strokeBg(C.surface, 12f, C.border, 1f)
        profileLogoutBtn.isClickable = true
        profileLogoutBtn.setPadding(dp(14f), dp(11f), dp(14f), dp(11f))
        profileLogoutBtn.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12f) }
        profileLogoutBtn.setOnClickListener { logout() }
        profilePage.addView(profileLogoutBtn)

        val footer = txt("© Cloudify · Images via selected provider · Other files on Cloudinary", 10f, C.muted, 400)
        footer.gravity = Gravity.CENTER
        val fLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        fLp.topMargin = dp(40f); fLp.bottomMargin = dp(24f)
        footer.layoutParams = fLp
        // footer credit text removed from Files page
    }

    private fun attachLongPress(v: View, action: () -> Unit) {
        var timer: Runnable? = null
        v.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    val r = Runnable { action() }
                    timer = r
                    mainHandler.postDelayed(r, 650L)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_MOVE -> {
                    timer?.let { mainHandler.removeCallbacks(it) }
                    timer = null
                }
            }
            false
        }
    }

    private fun updateFilterUI() {
        val labels = mapOf(
            "all" to "All", "image" to "Images", "video" to "Videos",
            "audio" to "Audio", "other" to "Others"
        )
        fun countFor(key: String): Int = historyCache.count { i ->
            val mime = i.mime.lowercase()
            when (key) {
                "image" -> mime.startsWith("image/") || i.provider == "imgbb"
                "video" -> mime.startsWith("video/")
                "audio" -> mime.startsWith("audio/")
                "other" -> !mime.startsWith("image/") && !mime.startsWith("video/") && !mime.startsWith("audio/") && i.provider != "imgbb"
                else -> true
            }
        }
        for ((key, b) in filterBtns) {
            val base = labels[key] ?: key
            val n = countFor(key)
            b.text = if (n > 0) "$base $n" else base
            b.isSingleLine = true
            if (key == currentFilter) {
                b.background = primaryGradBg(10f)
                b.setTextColor(Color.WHITE)
            } else {
                b.background = null
                b.setTextColor(C.muted)
            }
        }
    }

    // ------------------------------------------------------------- API settings modal
    private fun openApiModal() {
        val dialog = Dialog(this, R.style.DialogTheme)
        val backdrop = FrameLayout(this)
        backdrop.setBackgroundColor(Color.argb(179, 3, 6, 12))
        backdrop.setOnClickListener { dialog.dismiss() }

        val cardCol = card()
        cardCol.setPadding(dp(24f), dp(24f), dp(24f), dp(24f))
        val cardLp = FrameLayout.LayoutParams(
            min(resources.displayMetrics.widthPixels - dp(32f), dp(448f)),
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        cardCol.layoutParams = cardLp
        // stop clicks passing through to backdrop dismiss
        cardCol.isClickable = true
        backdrop.addView(cardCol)

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.TOP
        cardCol.addView(head)
        val headCol = LinearLayout(this)
        headCol.orientation = LinearLayout.VERTICAL
        headCol.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        headCol.addView(txt("Developer API Settings", 16f, C.text, 800, display = true))
        val sub = txt("এই সেটিংসগুলো সরাসরি আপনার ফায়ারবেস অ্যাকাউন্টে সংরক্ষিত থাকবে।", 11f, C.muted, 400)
        val subLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        subLp.topMargin = dp(4f)
        sub.layoutParams = subLp
        headCol.addView(sub)
        head.addView(headCol)
        val closeBtn = txt("×", 24f, C.muted, 400)
        closeBtn.isClickable = true
        closeBtn.setPadding(dp(8f), 0, 0, dp(4f))
        closeBtn.setOnClickListener { dialog.dismiss() }
        head.addView(closeBtn)

        val scroll = ScrollView(this)
        val scLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        scLp.topMargin = dp(16f)
        scroll.layoutParams = scLp
        cardCol.addView(scroll)
        val fields = LinearLayout(this)
        fields.orientation = LinearLayout.VERTICAL
        scroll.addView(fields)

        // provider selector
        var selectedProvider = if (imageProvider == "cloudinary") "cloudinary" else "imgbb"
        val providerBtns = HashMap<String, TextView>()
        fields.addView(label("Image Upload Provider"))
        val provRow = LinearLayout(this)
        provRow.orientation = LinearLayout.HORIZONTAL
        fields.addView(provRow)
        fun provBtn(key: String, text: String): TextView {
            val b = txt(text, 12f, C.text, 600)
            b.gravity = Gravity.CENTER
            b.isClickable = true
            b.setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
            b.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            providerBtns[key] = b
            return b
        }
        val bImgbb = provBtn("imgbb", "imgbb")
        val lp1 = bImgbb.layoutParams as LinearLayout.LayoutParams; lp1.rightMargin = dp(4f)
        provRow.addView(bImgbb)
        val bCld = provBtn("cloudinary", "Cloudinary")
        provRow.addView(bCld)
        fun refreshProvider() {
            for ((k, b) in providerBtns) {
                if (k == selectedProvider) {
                    b.background = primaryGradBg(8f); b.setTextColor(Color.WHITE)
                } else {
                    b.background = strokeBg(C.surface2, 8f, C.borderStrong, 1f); b.setTextColor(C.text)
                }
            }
        }
        bImgbb.setOnClickListener { selectedProvider = "imgbb"; refreshProvider() }
        bCld.setOnClickListener { selectedProvider = "cloudinary"; refreshProvider() }
        refreshProvider()
        val provNote = txt("Non-image files always upload to Cloudinary.", 10f, C.muted, 400)
        val pnLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        pnLp.topMargin = dp(6f)
        provNote.layoutParams = pnLp
        fields.addView(provNote)

        fun divider(top: Int = 12): View {
            val d = View(this)
            d.setBackgroundColor(C.border)
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, max(1, dp(1f)))
            lp.topMargin = dp(top.toFloat()); lp.bottomMargin = dp(12f)
            d.layoutParams = lp
            return d
        }
        fun field(labelText: String, value: String, hint: String, password: Boolean = false): EditText {
            fields.addView(divider())
            fields.addView(label(labelText))
            val e = makeInput(hint, if (password) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT,
                sizeSp = 12f, padHDp = 12f, padVDp = 8f, mono = true, password = password)
            e.setText(value)
            e.setSelection(value.length)
            // modal inputs use 8dp radius like web (makeInput already 8dp)
            fields.addView(e)
            return e
        }
        val inImgbb = field("imgbb API Key", imgbbKey, "Enter imgbb API key")
        val inName = field("Cloudinary Cloud Name", cldName, "e.g. dg7eumaqa")
        val inKey = field("Cloudinary API Key", cldKey, "")
        val inSecret = field("Cloudinary API Secret", cldSecret, "API Secret", password = true)

        val footRow = LinearLayout(this)
        footRow.orientation = LinearLayout.HORIZONTAL
        val frLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        frLp.topMargin = dp(20f)
        footRow.layoutParams = frLp
        cardCol.addView(footRow)

        val resetBtn = txt("Reset Default", 12f, C.text, 500)
        resetBtn.gravity = Gravity.CENTER
        resetBtn.background = strokeBg(C.surface, 8f, C.borderStrong, 1f)
        resetBtn.setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
        resetBtn.isClickable = true
        resetBtn.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(4f) }
        resetBtn.setOnClickListener {
            resetApiSettings()
            dialog.dismiss()
        }
        footRow.addView(resetBtn)
        val saveBtn = txt("Save Changes", 12f, Color.WHITE, 600)
        saveBtn.gravity = Gravity.CENTER
        saveBtn.background = primaryGradBg(8f)
        saveBtn.setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
        saveBtn.isClickable = true
        saveBtn.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(4f) }
        saveBtn.setOnClickListener {
            saveApiSettings(
                inImgbb.text.toString().trim(), inName.text.toString().trim(),
                inKey.text.toString().trim(), inSecret.text.toString().trim(), selectedProvider)
            dialog.dismiss()
        }
        footRow.addView(saveBtn)

        dialog.setContentView(backdrop)
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        dialog.show()
    }

    // ------------------------------------------------------------- picking files (SAF)
    private fun openPicker() {
        if (uploading) return
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
        intent.addCategory(Intent.CATEGORY_OPENABLE)
        intent.type = "*/*"
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        try {
            startActivityForResult(Intent.createChooser(intent, "Select files"), REQ_PICK)
        } catch (e: Exception) {
            toast("No file picker available", "error")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PROFILE_PIC) {
            if (resultCode == RESULT_OK) {
                val u = data?.data
                if (u != null) saveProfilePhotoFromUri(u)
            }
            return
        }
        if (requestCode != REQ_PICK || resultCode != RESULT_OK || data == null) return
        val uris = ArrayList<Uri>()
        val clip = data.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { uris.add(it) }
        } else {
            data.data?.let { uris.add(it) }
        }
        for (u in uris) {
            try { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) {}
        }
        if (uris.isNotEmpty()) addFiles(uris)
    }

    private fun mimeForExtension(ext: String): String {
        return when (ext.lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "bmp" -> "image/bmp"
            "mp4" -> "video/mp4"
            "mov" -> "video/quicktime"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "ogg" -> "audio/ogg"
            "m4a" -> "audio/mp4"
            "pdf" -> "application/pdf"
            "txt" -> "text/plain"
            "zip" -> "application/zip"
            else -> "application/octet-stream"
        }
    }

    private fun queryFile(uri: Uri): SelectedFile? {
        var name = ""
        var size = -1L
        try {
            val cur = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            cur?.use {
                if (it.moveToFirst()) {
                    val ni = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = it.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0 && !it.isNull(ni)) name = it.getString(ni) ?: ""
                    if (si >= 0 && !it.isNull(si)) size = it.getLong(si)
                }
            }
        } catch (e: Exception) {}
        if (name.isEmpty()) {
            name = try { Uri.decode(uri.lastPathSegment ?: "file") } catch (e: Exception) { "file" }
            val slash = name.lastIndexOf('/')
            if (slash >= 0) name = name.substring(slash + 1)
            if (name.isEmpty()) name = "file"
        }
        if (size < 0L) {
            try {
                contentResolver.openAssetFileDescriptor(uri, "r")?.use { size = it.length }
            } catch (e: Exception) {}
        }
        if (size < 0L) size = 0L
        var mime = try { contentResolver.getType(uri) } catch (e: Exception) { null } ?: ""
        if (mime.isEmpty()) mime = mimeForExtension(fileExt(name))
        return SelectedFile(uri, name, size, mime)
    }

    private fun isImageMime(mime: String) = mime.startsWith("image/")
    private fun isVideoMime(mime: String) = mime.startsWith("video/")

    private fun addFiles(uris: List<Uri>) {
        // de-dup against already selected (same Uri twice in one pick)
        val seen = HashSet<String>()
        for (f in selectedFiles) seen.add(f.uri.toString())
        for (uri in uris) {
            if (!seen.add(uri.toString())) continue
            val f = queryFile(uri) ?: continue
            val limit = if (isImageMime(f.mime)) MAX_IMAGE_MB else MAX_FILE_MB
            if (f.size > limit * 1024L * 1024L) {
                toast("${f.name} exceeds ${limit}MB", "error")
                continue
            }
            selectedFiles.add(f)
        }
        renderSelectedPreviews()
    }

    private fun decodeSampled(uri: Uri, targetPx: Int): Bitmap? {
        try {
            val bounds = BitmapFactory.Options()
            bounds.inJustDecodeBounds = true
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            val maxDim = max(bounds.outWidth, bounds.outHeight)
            while (maxDim / (sample * 2) > targetPx && sample < 64) sample *= 2
            val opts = BitmapFactory.Options()
            opts.inSampleSize = sample
            contentResolver.openInputStream(uri)?.use { return BitmapFactory.decodeStream(it, null, opts) }
        } catch (e: Exception) {}
        return null
    }

    private fun renderSelectedPreviews() {
        if (!::previewGrid.isInitialized) return
        previewGrid.removeAllViews()
        val has = selectedFiles.isNotEmpty()
        previewWrap.visibility = if (has) View.VISIBLE else View.GONE
        if (!has) return
        selCount.text = "${selectedFiles.size} selected"
        totalSizeTv.text = formatBytes(selectedFiles.sumOf { it.size })

        for ((index, file) in selectedFiles.withIndex()) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.background = strokeBg(C.surface2, 12f, C.border, 1f)
            row.setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            val rlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            if (index > 0) rlp.topMargin = dp(8f)
            row.layoutParams = rlp
            previewGrid.addView(row)

            val thumb = FrameLayout(this)
            thumb.background = strokeBg(C.surface, 10f, C.border, 1f)
            thumb.clipToOutline = true
            thumb.layoutParams = LinearLayout.LayoutParams(dp(52f), dp(52f))
            row.addView(thumb)
            when {
                isImageMime(file.mime) -> {
                    val iv = ImageView(this)
                    iv.scaleType = ImageView.ScaleType.CENTER_CROP
                    iv.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    thumb.addView(iv)
                    netExecutor.execute {
                        val bmp = decodeSampled(file.uri, 160)
                        runOnUiThread { if (bmp != null) iv.setImageBitmap(bmp) }
                    }
                }
                isVideoMime(file.mime) -> {
                    thumb.setBackgroundColor(C.paper2)
                    val piv = iconView(R.drawable.ic_play, 22f, C.cyan)
                    piv.layoutParams = FrameLayout.LayoutParams(dp(22f), dp(22f), Gravity.CENTER)
                    thumb.addView(piv)
                }
                else -> {
                    val col = LinearLayout(this)
                    col.orientation = LinearLayout.VERTICAL
                    col.gravity = Gravity.CENTER
                    col.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    val fiv = iconView(R.drawable.ic_file, 20f, C.muted)
                    fiv.layoutParams = LinearLayout.LayoutParams(dp(20f), dp(20f))
                    col.addView(fiv)
                    val ext = txt(fileExt(file.name).uppercase().ifEmpty { "FILE" }, 7f, C.muted, 700)
                    val elp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    elp.topMargin = dp(1f)
                    ext.layoutParams = elp
                    col.addView(ext)
                    thumb.addView(col)
                }
            }

            val info = LinearLayout(this)
            info.orientation = LinearLayout.VERTICAL
            info.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(12f); rightMargin = dp(8f)
            }
            row.addView(info)
            val nameTv = txt(file.name, 13f, C.text, 600)
            nameTv.maxLines = 1
            nameTv.ellipsize = TextUtils.TruncateAt.END
            info.addView(nameTv)
            val kind = file.mime.substringBefore("/").replaceFirstChar { it.uppercase() }
            val meta = txt("${formatBytes(file.size)} · $kind", 11f, C.muted, 400)
            val mlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            mlp.topMargin = dp(2f)
            meta.layoutParams = mlp
            info.addView(meta)

            val rm = FrameLayout(this)
            rm.background = strokeBg(C.surface, 999f, C.border, 1f)
            rm.isClickable = true
            rm.contentDescription = "Remove file"
            rm.layoutParams = LinearLayout.LayoutParams(dp(36f), dp(36f))
            val xiv = iconView(R.drawable.ic_close, 15f, C.muted)
            xiv.layoutParams = FrameLayout.LayoutParams(dp(15f), dp(15f), Gravity.CENTER)
            rm.addView(xiv)
            rm.setOnClickListener {
                if (index in selectedFiles.indices) {
                    selectedFiles.removeAt(index)
                    renderSelectedPreviews()
                }
            }
            row.addView(rm)
        }
    }

    // ------------------------------------------------------------- upload
    private fun updateProgress(done: Int, total: Int) {
        runOnUiThread {
            val pct = if (total == 0) 0 else (done * 100 / total)
            progressBar.fraction = pct / 100f
            progressTxt.text = "Uploading $done of $total ($pct%)"
        }
    }

    private fun startUpload() {
        if (uploading || selectedFiles.isEmpty()) return
        val files = ArrayList(selectedFiles)
        uploading = true
        uploadBtn.isEnabled = false
        uploadBtn.alpha = 0.55f
        progressWrap.visibility = View.VISIBLE
        updateProgress(0, files.size)
        uploadExecutor.execute {
            var done = 0
            var failed = 0
            try { ensureToken() } catch (e: Exception) {}
            // refresh counts so auto-names continue the sequence (Photo 1, Photo 2, ...)
            loadHistoryInternal(false)
            val batchAssigned = HashMap<String, Int>()
            for (file in files) {
                try {
                    val record: UploadClient.UploadRecord? = if (isImageMime(file.mime)) {
                        contentResolver.openInputStream(file.uri)?.use { input ->
                            if (imageProvider == "cloudinary") {
                                UploadClient.uploadToCloudinary(input, file.name, file.mime, cldName, cldKey, cldSecret)
                            } else {
                                UploadClient.uploadToImgbb(input, file.name, file.mime, imgbbKey)
                            }
                        }
                    } else {
                        contentResolver.openInputStream(file.uri)?.use { input ->
                            UploadClient.uploadToCloudinary(input, file.name, file.mime, cldName, cldKey, cldSecret)
                        }
                    }
                    if (record != null) {
                        val cat = categoryOfMime(file.mime, file.name)
                        val already = historyCache.count { categoryOfItem(it) == cat }
                        val n = already + (batchAssigned[cat] ?: 0) + 1
                        val displayName = folderDef(cat).prefix + " " + n
                        saveUploadRecord(record, file, displayName)
                        batchAssigned[cat] = (batchAssigned[cat] ?: 0) + 1
                    } else failed++
                } catch (e: Exception) {
                    failed++
                }
                done++
                updateProgress(done, files.size)
            }
            val total = files.size
            runOnUiThread {
                uploading = false
                selectedFiles.clear()
                renderSelectedPreviews()
                progressWrap.visibility = View.GONE
                progressBar.fraction = 0f
                uploadBtn.isEnabled = true
                uploadBtn.alpha = 1f
                if (failed > 0) {
                    toast("${total - failed} uploaded, $failed failed", if (failed == total) "error" else "info")
                } else {
                    toast("Uploaded $total file${if (total > 1) "s" else ""} successfully", "success")
                }
            }
            loadHistoryInternal(false)
        }
    }

    private fun saveUploadRecord(record: UploadClient.UploadRecord, file: SelectedFile, displayName: String) {
        val o = JSONObject()
        o.put("provider", record.provider)
        o.put("url", record.url)
        o.put("thumb", record.thumb)
        o.put("display", record.display)
        if (record.deleteUrl != null) o.put("deleteUrl", record.deleteUrl)
        if (record.publicId != null) o.put("publicId", record.publicId)
        if (record.resourceType != null) o.put("resourceType", record.resourceType)
        if (record.format != null) o.put("format", record.format)
        o.put("name", displayName.ifEmpty { file.name })
        o.put("size", file.size)
        o.put("mime", file.mime)
        // web used serverTimestamp(); native sends the same millisecond value directly
        o.put("createdAt", System.currentTimeMillis())
        FirebaseRest.dbPost("users/$currentUid/uploads", idToken, o)
    }

    // ------------------------------------------------------------- history
    private fun persistHistoryCache() {
        try {
            val arr = JSONArray()
            for (i in historyCache) {
                val o = JSONObject()
                o.put("id", i.id); o.put("provider", i.provider); o.put("url", i.url)
                o.put("thumb", i.thumb); o.put("display", i.display)
                if (!i.deleteUrl.isNullOrEmpty()) o.put("deleteUrl", i.deleteUrl)
                if (!i.publicId.isNullOrEmpty()) o.put("publicId", i.publicId)
                if (!i.resourceType.isNullOrEmpty()) o.put("resourceType", i.resourceType)
                o.put("format", i.format); o.put("name", i.name); o.put("size", i.size)
                o.put("mime", i.mime); o.put("createdAt", i.createdAt)
                arr.put(o)
            }
            localPrefs.edit()
                .putString("history_cache_uid", currentUid)
                .putString("history_cache_json", arr.toString())
                .apply()
        } catch (e: Exception) {}
    }

    private fun loadCachedHistory() {
        try {
            val uid = localPrefs.getString("history_cache_uid", "") ?: ""
            if (uid.isEmpty() || uid != currentUid) {
                if (uid.isNotEmpty() && uid != currentUid) {
                    localPrefs.edit().remove("history_cache_uid").remove("history_cache_json").apply()
                }
                return
            }
            val raw = localPrefs.getString("history_cache_json", "") ?: ""
            if (raw.isEmpty()) return
            val arr = JSONArray(raw)
            val list = ArrayList<HistoryItem>()
            for (idx in 0 until arr.length()) {
                val v = arr.optJSONObject(idx) ?: continue
                list.add(HistoryItem(
                    id = v.optString("id", ""), provider = v.optString("provider", ""),
                    url = v.optString("url", ""), thumb = v.optString("thumb", ""),
                    display = v.optString("display", ""), deleteUrl = v.optString("deleteUrl", null),
                    publicId = v.optString("publicId", null), resourceType = v.optString("resourceType", null),
                    format = v.optString("format", ""), name = v.optString("name", ""),
                    size = v.optLong("size", 0L), mime = v.optString("mime", ""),
                    createdAt = v.optLong("createdAt", 0L)
                ))
            }
            if (list.isNotEmpty()) {
                list.sortByDescending { it.createdAt }
                historyCache.clear()
                historyCache.addAll(list)
            persistHistoryCache()
                renderStats()
                renderHistory()
            }
        } catch (e: Exception) {}
    }

    private fun loadHistoryInternal(notifyError: Boolean) {
        if (currentUid.isEmpty()) return
        try {
            ensureToken()
            val obj = FirebaseRest.dbGet("users/$currentUid/uploads", idToken)
            val list = ArrayList<HistoryItem>()
            if (obj != null) {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val v = obj.optJSONObject(key) ?: continue
                    list.add(HistoryItem(
                        id = key,
                        provider = v.optString("provider", ""),
                        url = v.optString("url", ""),
                        thumb = v.optString("thumb", ""),
                        display = v.optString("display", ""),
                        deleteUrl = v.optString("deleteUrl", null),
                        publicId = v.optString("publicId", null),
                        resourceType = v.optString("resourceType", null),
                        format = v.optString("format", ""),
                        name = v.optString("name", ""),
                        size = v.optLong("size", 0L),
                        mime = v.optString("mime", ""),
                        createdAt = v.optLong("createdAt", 0L)
                    ))
                }
            }
            list.sortByDescending { it.createdAt }
            historyCache.clear()
            historyCache.addAll(list)
            runOnUiThread {
                if (::offlineBanner.isInitialized) offlineBanner.visibility = View.GONE
                renderStats()
                renderHistory()
            }
        } catch (e: FirebaseRest.ApiException) {
            runOnUiThread {
                if (::offlineBanner.isInitialized) offlineBanner.visibility = View.VISIBLE
                if (notifyError) toast(prettyAuthError(e.code) ?: (e.message ?: "Failed to load history"), "error")
            }
        } catch (e: Exception) {
            runOnUiThread {
                if (::offlineBanner.isInitialized) offlineBanner.visibility = View.VISIBLE
                if (notifyError) toast(e.message ?: "Failed to load history", "error")
            }
        }
    }

    private fun renderStats() {
        val todayCal = java.util.Calendar.getInstance()
        todayCal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        todayCal.set(java.util.Calendar.MINUTE, 0)
        todayCal.set(java.util.Calendar.SECOND, 0)
        todayCal.set(java.util.Calendar.MILLISECOND, 0)
        val todayStart = todayCal.timeInMillis
        val todayCount = historyCache.count { it.createdAt >= todayStart }
        val totalSizeB = historyCache.sumOf { it.size }
        statTotal.text = historyCache.size.toString()
        applyGradientText(statTotal)
        statToday.text = todayCount.toString()
        statSize.text = formatBytes(totalSizeB)
        if (::filesCountTv.isInitialized) filesCountTv.text = historyCache.size.toString()
        if (filterBtns.isNotEmpty()) updateFilterUI()
        if (::breakdownList.isInitialized) renderOverview()
    }

    private data class FolderDef(val key: String, val label: String, val iconRes: Int, val color: Int, val prefix: String)

    private fun folderDefs(): List<FolderDef> = listOf(
        FolderDef("photo", "Photos", R.drawable.ic_image, C.violet, "Photo"),
        FolderDef("video", "Videos", R.drawable.ic_play, C.rose, "Video"),
        FolderDef("audio", "Audio", R.drawable.ic_music, C.emerald, "Audio"),
        FolderDef("document", "Documents", R.drawable.ic_file, C.amber, "Document"),
        FolderDef("other", "Others", R.drawable.ic_folder, C.muted, "File")
    )

    private fun folderDef(key: String): FolderDef =
        folderDefs().firstOrNull { it.key == key } ?: folderDefs().last()

    private fun categoryOfMime(mimeRaw: String, nameRaw: String?): String {
        val mime = mimeRaw.lowercase()
        val ext = fileExt(nameRaw ?: "").lowercase()
        if (mime.startsWith("image/")) return "photo"
        if (mime.startsWith("video/")) return "video"
        if (mime.startsWith("audio/")) return "audio"
        val docExts = setOf("pdf","doc","docx","xls","xlsx","ppt","pptx","txt","rtf","csv","md","odt","ods","odp")
        if (ext in docExts || mime.startsWith("text/") ||
            mime.contains("pdf") || mime.contains("document") || mime.contains("msword") ||
            mime.contains("officedocument") || mime.contains("rtf")) return "document"
        return "other"
    }

    private fun categoryOfItem(item: HistoryItem): String {
        if (item.provider == "imgbb" || item.mime.lowercase().startsWith("image/")) return "photo"
        return categoryOfMime(item.mime, item.name.ifEmpty { item.format })
    }

    private fun matchesSearch(item: HistoryItem): Boolean {
        val term = searchTerm
        if (term.isEmpty()) return true
        return item.name.lowercase().contains(term) ||
            item.url.lowercase().contains(term) ||
            item.mime.lowercase().contains(term) ||
            item.format.lowercase().contains(term)
    }

    private fun showTab(name: String) {
        currentTab = name
        if (::homePage.isInitialized) homePage.visibility = if (name == "home") View.VISIBLE else View.GONE
        if (::uploadPage.isInitialized) uploadPage.visibility = if (name == "upload") View.VISIBLE else View.GONE
        if (::filesPage.isInitialized) filesPage.visibility = if (name == "files") View.VISIBLE else View.GONE
        if (::profilePage.isInitialized) profilePage.visibility = View.GONE
        updateNavActive(name)
        if (::mainScroll.isInitialized) mainScroll.scrollTo(0, 0)
        if (name == "files") renderHistory()
        if (name == "home") renderOverview()
    }

    private fun renderOverview() {
        if (!::breakdownList.isInitialized || !::recentList.isInitialized) return
        // ---- storage by type ----
        breakdownList.removeAllViews()
        val totalSizeAll = historyCache.sumOf { it.size }
        for (def in folderDefs()) {
            val items = historyCache.filter { categoryOfItem(it) == def.key }
            val sz = items.sumOf { it.size }
            val row = LinearLayout(this)
            row.orientation = LinearLayout.VERTICAL
            row.isClickable = true
            row.setPadding(0, dp(8f), 0, dp(8f))
            row.setOnClickListener {
                selectedFolder = def.key
                showTab("files")
            }
            val top = LinearLayout(this)
            top.orientation = LinearLayout.HORIZONTAL
            top.gravity = Gravity.CENTER_VERTICAL
            row.addView(top)
            val box = iconBox(def.iconRes, 36f, 18f,
                roundBg(Color.argb(32, Color.red(def.color), Color.green(def.color), Color.blue(def.color)), 10f), def.color)
            top.addView(box)
            val info = LinearLayout(this)
            info.orientation = LinearLayout.VERTICAL
            info.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(12f) }
            top.addView(info)
            val nameRow = LinearLayout(this)
            nameRow.orientation = LinearLayout.HORIZONTAL
            nameRow.gravity = Gravity.CENTER_VERTICAL
            val nm = txt(def.label, 13f, C.text, 600)
            nm.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            nameRow.addView(nm)
            nameRow.addView(txt("›", 18f, C.muted2, 700))
            info.addView(nameRow)
            val meta = txt("${items.size} ${if (items.size == 1) "file" else "files"} · ${formatBytes(sz)}", 11f, C.muted, 400)
            val mlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            mlp.topMargin = dp(2f)
            meta.layoutParams = mlp
            info.addView(meta)
            val bar = GradientProgress(this)
            bar.fraction = if (totalSizeAll > 0) (sz.toFloat() / totalSizeAll.toFloat()) else 0f
            bar.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(5f)).apply { topMargin = dp(8f) }
            info.addView(bar)
            breakdownList.addView(row)
        }
        // ---- recent uploads (max 3) ----
        recentList.removeAllViews()
        if (historyCache.isEmpty()) {
            recentList.addView(txt("No uploads yet", 12f, C.muted, 400))
            return
        }
        for (item in historyCache.take(3)) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.isClickable = true
            row.setPadding(0, dp(6f), 0, dp(6f))
            row.setOnClickListener { if (item.url.isNotEmpty()) openPreview(item) }
            val thumb = FrameLayout(this)
            thumb.background = strokeBg(C.surface2, 10f, C.border, 1f)
            thumb.clipToOutline = true
            thumb.layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f))
            row.addView(thumb)
            val m = item.mime.lowercase()
            if (item.provider == "imgbb" || m.startsWith("image/") || m.startsWith("video/")) {
                val iv = ImageView(this)
                iv.scaleType = ImageView.ScaleType.CENTER_CROP
                iv.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                thumb.addView(iv)
                loadRemoteThumb(item.thumb.ifEmpty { item.url }, iv)
                if (m.startsWith("video/")) {
                    val piv = iconView(R.drawable.ic_play, 14f, Color.WHITE)
                    piv.layoutParams = FrameLayout.LayoutParams(dp(14f), dp(14f), Gravity.CENTER)
                    val ov = FrameLayout(this)
                    ov.setBackgroundColor(Color.argb(115, 0, 0, 0))
                    ov.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    ov.addView(piv)
                    thumb.addView(ov)
                }
            } else {
                val fiv = iconView(R.drawable.ic_file, 20f, C.muted)
                fiv.layoutParams = FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.CENTER)
                thumb.addView(fiv)
            }
            val info = LinearLayout(this)
            info.orientation = LinearLayout.VERTICAL
            info.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(12f) }
            row.addView(info)
            val nm = txt(item.name.ifEmpty { "Untitled" }, 13f, C.text, 600)
            nm.maxLines = 1; nm.ellipsize = TextUtils.TruncateAt.END
            info.addView(nm)
            val mt = txt("${formatBytes(item.size)} · ${formatWhen(item.createdAt)}", 11f, C.muted, 400)
            val mtLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            mtLp.topMargin = dp(2f)
            mt.layoutParams = mtLp
            info.addView(mt)
            recentList.addView(row)
        }
    }

    private fun showProfilePage() {
        if (!::profilePage.isInitialized) return
        currentTab = "profile"
        if (::homePage.isInitialized) homePage.visibility = View.GONE
        if (::uploadPage.isInitialized) uploadPage.visibility = View.GONE
        if (::filesPage.isInitialized) filesPage.visibility = View.GONE
        profilePage.visibility = View.VISIBLE
        updateNavActive("")
        if (::mainScroll.isInitialized) mainScroll.scrollTo(0, 0)
        refreshProfileUI()
    }

    private fun loadProfileBitmap(): Bitmap? {
        try {
            val path = localPrefs.getString("profile_photo_path", "") ?: ""
            val f = if (path.isNotEmpty()) File(path) else File(filesDir, "profile_photo.jpg")
            if (!f.exists()) return null
            val bounds = BitmapFactory.Options()
            bounds.inJustDecodeBounds = true
            BitmapFactory.decodeFile(f.absolutePath, bounds)
            var sample = 1
            val md = max(bounds.outWidth, bounds.outHeight)
            while (md / (sample * 2) > 512 && sample < 32) sample *= 2
            val opts = BitmapFactory.Options()
            opts.inSampleSize = sample
            return BitmapFactory.decodeFile(f.absolutePath, opts)
        } catch (e: Exception) { return null }
    }

    private fun applyProfilePhoto(bmp: Bitmap?) {
        val has = bmp != null
        if (::avatarPhotoIv.isInitialized) {
            if (has) { avatarPhotoIv.setImageBitmap(bmp); avatarPhotoIv.visibility = View.VISIBLE; avatarLetter.visibility = View.GONE }
            else { avatarPhotoIv.visibility = View.GONE; avatarLetter.visibility = View.VISIBLE }
        }
        if (::profileHeroPhoto.isInitialized) {
            if (has) { profileHeroPhoto.setImageBitmap(bmp); profileHeroPhoto.visibility = View.VISIBLE; profileHeroLetter.visibility = View.GONE }
            else { profileHeroPhoto.visibility = View.GONE; profileHeroLetter.visibility = View.VISIBLE }
        }
        if (::profileSectionPhoto.isInitialized) {
            if (has) { profileSectionPhoto.setImageBitmap(bmp); profileSectionPhoto.visibility = View.VISIBLE; profileSectionLetter.visibility = View.GONE }
            else { profileSectionPhoto.visibility = View.GONE; profileSectionLetter.visibility = View.VISIBLE }
        }
        if (::removePhotoBtn.isInitialized) removePhotoBtn.visibility = if (has) View.VISIBLE else View.GONE
    }

    private fun refreshProfileUI() {
        if (!::profileNameTv.isInitialized) return
        val email = currentEmail
        val storedName = currentDisplayName.ifEmpty { loadLocalProfileName() }
        val rawName = email.substringBefore("@").replace(Regex("[._-]+"), " ").trim()
        val derivedName = rawName.split(" ").filter { it.isNotEmpty() }.joinToString(" ") {
            it.replaceFirstChar { c -> c.uppercase() }
        }.ifEmpty { "User" }
        val displayName = storedName.ifEmpty { derivedName }
        val initial = (email.firstOrNull()?.uppercase() ?: "U")
        profileNameTv.text = displayName
        if (::profileAccountNameTv.isInitialized) profileAccountNameTv.text = displayName
        profileEmailTv.text = email.ifEmpty { "user@email.com" }
        if (::profileHeroEmailTv.isInitialized) profileHeroEmailTv.text = email.ifEmpty { "user@email.com" }
        if (::profileUidTv.isInitialized) profileUidTv.text = currentUid.ifEmpty { "—" }
        if (::profileHeroLetter.isInitialized) profileHeroLetter.text = initial
        if (::profileSectionLetter.isInitialized) profileSectionLetter.text = initial
        if (::avatarLetter.isInitialized) avatarLetter.text = initial
        applyProfilePhoto(loadProfileBitmap())
    }

    private fun editNameDialog() {
        val current = currentDisplayName.ifEmpty { loadLocalProfileName() }
        val input = makeInput("Your name", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PERSON_NAME, sizeSp = 14f)
        input.setText(if (current.isNotEmpty()) current else profileNameTv.text.toString())
        input.setSelection(input.text.length)
        val wrap = LinearLayout(this)
        wrap.setPadding(dp(20f), dp(8f), dp(20f), 0)
        wrap.addView(input)
        AlertDialog.Builder(this)
            .setTitle("Edit name")
            .setView(wrap)
            .setPositiveButton("Save") { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isEmpty()) {
                    toast("Name cannot be empty", "error")
                    return@setPositiveButton
                }
                if (newName.length > 50) {
                    toast("Name is too long", "error")
                    return@setPositiveButton
                }
                netExecutor.execute {
                    try {
                        ensureToken()
                        val prof = JSONObject()
                        prof.put("name", newName)
                        FirebaseRest.dbPatch("users/$currentUid/profile", idToken, prof)
                        currentDisplayName = newName
                        saveLocalProfileName(newName)
                        runOnUiThread {
                            refreshProfileUI()
                            toast("Name updated", "success")
                        }
                    } catch (e: Exception) {
                        runOnUiThread { toast("Could not save name. Check your connection.", "error") }
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openProfilePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
        intent.addCategory(Intent.CATEGORY_OPENABLE)
        intent.type = "image/*"
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        try {
            startActivityForResult(Intent.createChooser(intent, "Choose profile picture"), REQ_PROFILE_PIC)
        } catch (e: Exception) {
            toast("No file picker available", "error")
        }
    }

    private fun saveProfilePhotoFromUri(uri: Uri) {
        try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) {}
        netExecutor.execute {
            val bmp = decodeSampled(uri, 512)
            if (bmp == null) {
                runOnUiThread { toast("Could not load that image", "error") }
                return@execute
            }
            try {
                val f = File(filesDir, "profile_photo.jpg")
                FileOutputStream(f).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 88, out) }
                localPrefs.edit().putString("profile_photo_path", f.absolutePath).apply()
                runOnUiThread {
                    refreshProfileUI()
                    toast("Profile picture updated", "success")
                }
            } catch (e: Exception) {
                runOnUiThread { toast("Could not save profile picture", "error") }
            }
        }
    }

    private fun clearProfilePhoto() {
        try { File(filesDir, "profile_photo.jpg").delete() } catch (e: Exception) {}
        localPrefs.edit().remove("profile_photo_path").apply()
        refreshProfileUI()
        toast("Profile picture removed", "info")
    }

    private fun sendResetForCurrentEmail() {
        val email = currentEmail
        if (email.isEmpty()) { toast("Enter your email first", "error"); return }
        netExecutor.execute {
            try {
                FirebaseRest.sendPasswordReset(email)
                runOnUiThread { toast("Password reset email sent", "success") }
            } catch (e: FirebaseRest.ApiException) {
                runOnUiThread { toast(prettyAuthError(e.code) ?: (e.message ?: "Reset failed"), "error") }
            } catch (e: Exception) {
                runOnUiThread { toast(prettyAuthError(e.message) ?: (e.message ?: "Reset failed"), "error") }
            }
        }
    }

    private fun submitChangePassword() {
        if (!::currentPassInput.isInitialized) return
        val current = currentPassInput.text.toString()
        val newPass = newPassInput.text.toString()
        val confirm = confirmPassInput.text.toString()
        if (newPass.length < 6) { toast("Password must be at least 6 characters", "error"); return }
        if (newPass != confirm) { toast("New passwords do not match", "error"); return }
        if (newPass == current) { toast("New password must be different from current password", "error"); return }
        changePassBtn.isEnabled = false
        changePassBtn.text = "Updating..."
        netExecutor.execute {
            try {
                val auth = try {
                    FirebaseRest.signIn(currentEmail, current)
                } catch (e: Exception) {
                    runOnUiThread {
                        changePassBtn.isEnabled = true
                        changePassBtn.text = "Update password"
                        toast("Current password is incorrect", "error")
                    }
                    return@execute
                }
                saveSession(auth.uid.ifEmpty { currentUid }, currentEmail, auth.idToken, auth.refreshToken, auth.expiresAt)
                val updated = FirebaseRest.updatePassword(auth.idToken, newPass)
                saveSession(
                    updated.uid.ifEmpty { currentUid },
                    updated.email.ifEmpty { currentEmail },
                    updated.idToken.ifEmpty { auth.idToken },
                    updated.refreshToken.ifEmpty { auth.refreshToken },
                    if (updated.expiresAt > 0) updated.expiresAt else auth.expiresAt
                )
                runOnUiThread {
                    currentPassInput.text?.clear()
                    newPassInput.text?.clear()
                    confirmPassInput.text?.clear()
                    changePassBtn.isEnabled = true
                    changePassBtn.text = "Update password"
                    toast("Password updated successfully", "success")
                }
            } catch (e: FirebaseRest.ApiException) {
                runOnUiThread {
                    changePassBtn.isEnabled = true
                    changePassBtn.text = "Update password"
                    toast(prettyAuthError(e.code) ?: (e.message ?: "Password update failed"), "error")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    changePassBtn.isEnabled = true
                    changePassBtn.text = "Update password"
                    toast(prettyAuthError(e.message) ?: (e.message ?: "Password update failed"), "error")
                }
            }
        }
    }

    private fun filteredHistory(): List<HistoryItem> {
        return historyCache.filter { i ->
            val term = searchTerm
            val matchSearch = term.isEmpty() ||
                i.name.lowercase().contains(term) ||
                i.url.lowercase().contains(term) ||
                i.mime.lowercase().contains(term) ||
                i.format.lowercase().contains(term)
            val mime = i.mime.lowercase()
            val matchFilter = when (currentFilter) {
                "image" -> mime.startsWith("image/") || i.provider == "imgbb"
                "video" -> mime.startsWith("video/")
                "audio" -> mime.startsWith("audio/")
                "other" -> !mime.startsWith("image/") && !mime.startsWith("video/") && !mime.startsWith("audio/") && i.provider != "imgbb"
                else -> true
            }
            matchSearch && matchFilter
        }
    }

    private fun formatWhen(ms: Long): String {
        if (ms <= 0L) return ""
        return try {
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))
        } catch (e: Exception) { "" }
    }

    private fun loadRemoteThumb(url: String, iv: ImageView) {
        if (url.isEmpty()) return
        iv.tag = url
        synchronized(thumbCache) { thumbCache[url]?.let { iv.setImageBitmap(it); return } }
        netExecutor.execute {
            try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000; conn.readTimeout = 20000
                conn.setRequestProperty("User-Agent", "CloudifyAndroid/1.0")
                conn.connect()
                val bounds = BitmapFactory.Options(); bounds.inJustDecodeBounds = true
                conn.inputStream.use { BitmapFactory.decodeStream(it, null, bounds) }
                // second request with sampling (streams cannot be rewound; small thumbs page)
                val conn2 = URL(url).openConnection() as HttpURLConnection
                conn2.connectTimeout = 15000; conn2.readTimeout = 20000
                conn2.setRequestProperty("User-Agent", "CloudifyAndroid/1.0")
                conn2.connect()
                val opts = BitmapFactory.Options()
                var sample = 1
                val maxDim = max(bounds.outWidth, bounds.outHeight)
                while (maxDim / (sample * 2) > dp(96f) && sample < 32) sample *= 2
                opts.inSampleSize = sample
                val bmp = conn2.inputStream.use { BitmapFactory.decodeStream(it, null, opts) }
                conn2.disconnect()
                if (bmp != null) {
                    synchronized(thumbCache) {
                        if (thumbCache.size > 80) thumbCache.clear()
                        thumbCache[url] = bmp
                    }
                    runOnUiThread { if (iv.tag == url) iv.setImageBitmap(bmp) }
                }
            } catch (e: Exception) {}
        }
    }

    private fun renderHistory() {
        if (!::resultList.isInitialized) return
        // folder cards meta
        for (def in folderDefs()) {
            val items = historyCache.filter { categoryOfItem(it) == def.key }
            folderMetaViews[def.key]?.text =
                "${items.size} ${if (items.size == 1) "file" else "files"} · ${formatBytes(items.sumOf { it.size })}"
        }
        val folder = selectedFolder
        val items: List<HistoryItem>
        if (folder != null) {
            val def = folderDef(folder)
            val folderItems = historyCache.filter { categoryOfItem(it) == folder }
            if (::foldersGrid.isInitialized) foldersGrid.visibility = View.GONE
            if (::folderHeader.isInitialized) {
                folderHeader.visibility = View.VISIBLE
                folderNameTv.text = def.label
                folderMetaTv.text = "${folderItems.size} ${if (folderItems.size == 1) "file" else "files"} · ${formatBytes(folderItems.sumOf { it.size })}"
            }
            if (::filesListTitle.isInitialized) {
                filesListTitle.text = if (searchTerm.isNotEmpty()) "Search results" else "Files in ${def.label}"
            }
            if (::emptyTitleTv.isInitialized) {
                emptyTitleTv.text = if (searchTerm.isNotEmpty()) "No files match your search" else "No files in this folder"
            }
            items = folderItems.filter { matchesSearch(it) }
        } else {
            if (::foldersGrid.isInitialized) foldersGrid.visibility = View.VISIBLE
            if (::folderHeader.isInitialized) folderHeader.visibility = View.GONE
            if (::filesListTitle.isInitialized) {
                filesListTitle.text = if (searchTerm.isNotEmpty()) "Search results" else "All files"
            }
            if (::emptyTitleTv.isInitialized) emptyTitleTv.text = "No uploads found"
            items = filteredHistory()
        }
        resultList.removeAllViews()
        if (items.isEmpty()) {
            emptyState.visibility = View.VISIBLE
            return
        }
        emptyState.visibility = View.GONE
        for (item in items) {
            resultList.addView(buildHistoryRow(item))
        }
    }

    private fun sepDot(): View {
        val d = View(this)
        val g = GradientDrawable(); g.shape = GradientDrawable.OVAL; g.setColor(C.muted2)
        d.background = g
        d.layoutParams = LinearLayout.LayoutParams(dp(3f), dp(3f)).apply { setMargins(dp(6f), 0, dp(6f), 0) }
        return d
    }

    private fun buildHistoryRow(item: HistoryItem): LinearLayout {
        val cardCol = card()
        cardCol.setPadding(dp(14f), dp(14f), dp(14f), dp(14f))
        val clp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        clp.bottomMargin = dp(12f)
        cardCol.layoutParams = clp

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        cardCol.addView(row)

        val mimeStr = item.mime.lowercase()
        val isImg = item.provider == "imgbb" || mimeStr.startsWith("image/")
        val isVid = mimeStr.startsWith("video/")
        val hasThumb = isImg || isVid
        val thumbBox = FrameLayout(this)
        thumbBox.background = strokeBg(C.surface2, 12f, C.border, 1f)
        thumbBox.clipToOutline = true
        thumbBox.layoutParams = LinearLayout.LayoutParams(dp(56f), dp(56f))
        thumbBox.isClickable = true
        thumbBox.setOnClickListener { if (item.url.isNotEmpty()) openPreview(item) }
        row.addView(thumbBox)
        if (hasThumb) {
            val iv = ImageView(this)
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            iv.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            thumbBox.addView(iv)
            loadRemoteThumb(item.thumb.ifEmpty { item.url }, iv)
            if (isVid) {
                val overlay = FrameLayout(this)
                overlay.setBackgroundColor(Color.argb(115, 0, 0, 0))
                overlay.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                val piv = iconView(R.drawable.ic_play, 16f, Color.WHITE)
                piv.layoutParams = FrameLayout.LayoutParams(dp(16f), dp(16f), Gravity.CENTER)
                overlay.addView(piv)
                thumbBox.addView(overlay)
            }
        } else {
            val col = LinearLayout(this)
            col.orientation = LinearLayout.VERTICAL
            col.gravity = Gravity.CENTER
            col.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            val fiv = iconView(R.drawable.ic_file, 22f, C.muted)
            fiv.layoutParams = LinearLayout.LayoutParams(dp(22f), dp(22f))
            col.addView(fiv)
            val ext = (item.format.ifEmpty { fileExt(item.name) }).uppercase().ifEmpty { "FILE" }
            val et = txt(ext, 8f, C.muted, 700)
            val elp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            elp.topMargin = dp(2f)
            et.layoutParams = elp
            col.addView(et)
            thumbBox.addView(col)
        }

        val mid = LinearLayout(this)
        mid.orientation = LinearLayout.VERTICAL
        val midLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        midLp.leftMargin = dp(12f)
        mid.layoutParams = midLp
        row.addView(mid)

        val nameTv = txt(item.name.ifEmpty { "Untitled" }, 14f, C.text, 600)
        nameTv.maxLines = 1
        nameTv.ellipsize = TextUtils.TruncateAt.END
        nameTv.typeface = fontFor(item.name, 600)
        mid.addView(nameTv)

        val metaRow = LinearLayout(this)
        metaRow.orientation = LinearLayout.HORIZONTAL
        metaRow.gravity = Gravity.CENTER_VERTICAL
        val mm = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        mm.topMargin = dp(5f)
        metaRow.layoutParams = mm
        mid.addView(metaRow)
        metaRow.addView(txt(formatBytes(item.size), 11f, C.muted, 400))
        metaRow.addView(sepDot())
        val provText = if (item.provider == "cloudinary") "Cloudinary" else "ImgBB"
        val provColor = if (item.provider == "cloudinary") C.violet else C.emerald
        val pill = txt(provText, 9f, provColor, 700)
        pill.isSingleLine = true
        pill.background = roundBg(Color.argb(32, Color.red(provColor), Color.green(provColor), Color.blue(provColor)), 999f)
        pill.setPadding(dp(7f), dp(2f), dp(7f), dp(2f))
        metaRow.addView(pill)
        metaRow.addView(sepDot())
        val whenTv = txt(formatWhen(item.createdAt), 11f, C.muted, 400)
        whenTv.maxLines = 1
        whenTv.ellipsize = TextUtils.TruncateAt.END
        whenTv.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        metaRow.addView(whenTv)

        // actions row: Copy (primary, compact) + Open / Rename / Delete icon buttons
        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        actions.gravity = Gravity.CENTER_VERTICAL
        val aLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42f))
        aLp.topMargin = dp(10f)
        actions.layoutParams = aLp
        cardCol.addView(actions)

        val copyBtn = LinearLayout(this)
        copyBtn.orientation = LinearLayout.HORIZONTAL
        copyBtn.gravity = Gravity.CENTER
        copyBtn.background = brandGradBg(10f)
        copyBtn.isClickable = true
        copyBtn.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        val copyIcon = iconView(R.drawable.ic_copy, 14f, Color.WHITE)
        copyBtn.addView(copyIcon)
        val copyLabel = txt("Copy Link", 12f, Color.WHITE, 700)
        val clblp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        clblp.leftMargin = dp(6f)
        copyLabel.layoutParams = clblp
        copyBtn.addView(copyLabel)
        actions.addView(copyBtn)
        copyBtn.setOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("link", item.url))
            copyIcon.visibility = View.GONE
            copyLabel.text = "✓ Copied"
            copyBtn.background = roundBg(C.emerald, 10f)
            mainHandler.postDelayed({
                copyIcon.visibility = View.VISIBLE
                copyLabel.text = "Copy Link"
                copyBtn.background = brandGradBg(10f)
            }, 1500L)
        }

        fun actionBtn(res: Int, color: Int, bg: android.graphics.drawable.Drawable, desc: String, click: () -> Unit) {
            val b = FrameLayout(this)
            b.background = bg
            b.isClickable = true
            b.contentDescription = desc
            b.layoutParams = LinearLayout.LayoutParams(dp(42f), ViewGroup.LayoutParams.MATCH_PARENT).apply { leftMargin = dp(8f) }
            val iv = iconView(res, 17f, color)
            iv.layoutParams = FrameLayout.LayoutParams(dp(17f), dp(17f), Gravity.CENTER)
            b.addView(iv)
            b.setOnClickListener { click() }
            actions.addView(b)
        }
        actionBtn(R.drawable.ic_external, C.text, strokeBg(C.surface2, 10f, C.border, 1f), "Open file") {
            if (item.url.isNotEmpty()) openPreview(item)
        }
        actionBtn(R.drawable.ic_edit, C.muted, strokeBg(C.surface2, 10f, C.border, 1f), "Rename file") { renameItem(item) }
        actionBtn(R.drawable.ic_trash, C.rose, roundBg(Color.argb(24, 244, 63, 94), 10f), "Delete file") { confirmDeleteItem(item) }
        return cardCol
    }

    private fun formatTimeMs(ms: Int): String {
        if (ms <= 0) return "0:00"
        val totalSec = ms / 1000
        val m = totalSec / 60
        val sec = totalSec % 60
        return String.format(Locale.US, "%d:%02d", m, sec)
    }

    private fun loadPreviewImage(url: String, targetPx: Int, iv: ImageView, spinner: View?) {
        if (spinner != null) spinner.visibility = View.VISIBLE
        netExecutor.execute {
            var bmp: Bitmap? = null
            try {
                val bounds = BitmapFactory.Options()
                bounds.inJustDecodeBounds = true
                (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20000; readTimeout = 30000
                    setRequestProperty("User-Agent", "CloudifyAndroid/1.0")
                    inputStream.use { BitmapFactory.decodeStream(it, null, bounds) }
                    disconnect()
                }
                var sample = 1
                val md = max(bounds.outWidth, bounds.outHeight)
                while (md / (sample * 2) > targetPx && sample < 64) sample *= 2
                val opts = BitmapFactory.Options()
                opts.inSampleSize = sample
                (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20000; readTimeout = 60000
                    setRequestProperty("User-Agent", "CloudifyAndroid/1.0")
                    bmp = inputStream.use { BitmapFactory.decodeStream(it, null, opts) }
                    disconnect()
                }
            } catch (e: Exception) {}
            runOnUiThread {
                spinner?.visibility = View.GONE
                if (bmp != null) iv.setImageBitmap(bmp)
                else toast("Preview failed to load", "error")
            }
        }
    }

    private fun downloadFile(item: HistoryItem) {
        try {
            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val safe = item.name.ifEmpty { "cloudify-file" }.replace(Regex("[/\\\\:*?<>|]"), "_")
            val req = DownloadManager.Request(Uri.parse(item.url))
            req.setTitle(item.name.ifEmpty { "Cloudify file" })
            req.setDescription("Cloudify download")
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Cloudify/" + safe)
            dm.enqueue(req)
            toast("Downloading " + item.name.ifEmpty { "file" }, "info")
        } catch (e: Exception) {
            toast("Download failed: " + (e.message ?: "error"), "error")
        }
    }

    private fun openPreview(item: HistoryItem) {
        if (item.url.isEmpty()) { toast("No link available", "error"); return }
        val cat = categoryOfItem(item)
        val ext = fileExt(item.name).lowercase()
        val dialog = Dialog(this, R.style.DialogTheme)
        var mediaPlayer: MediaPlayer? = null
        var ticker: Runnable? = null
        var pdfRenderer: PdfRenderer? = null
        var pdfFd: ParcelFileDescriptor? = null

        val rootCol = LinearLayout(this)
        rootCol.orientation = LinearLayout.VERTICAL
        rootCol.setBackgroundColor(C.surface)
        rootCol.setPadding(dp(16f), statusBarHeight() + dp(8f), dp(16f), dp(16f))
        rootCol.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        rootCol.addView(head)
        val closeBtn = FrameLayout(this)
        closeBtn.background = strokeBg(C.surface2, 12f, C.border, 1f)
        closeBtn.isClickable = true
        closeBtn.contentDescription = "Close preview"
        closeBtn.layoutParams = LinearLayout.LayoutParams(dp(40f), dp(40f))
        val closeIv = iconView(R.drawable.ic_close, 18f, C.text)
        closeIv.layoutParams = FrameLayout.LayoutParams(dp(18f), dp(18f), Gravity.CENTER)
        closeBtn.addView(closeIv)
        closeBtn.setOnClickListener { dialog.dismiss() }
        head.addView(closeBtn)
        val titleCol = LinearLayout(this)
        titleCol.orientation = LinearLayout.VERTICAL
        titleCol.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(12f); rightMargin = dp(8f) }
        head.addView(titleCol)
        val tTv = txt(item.name.ifEmpty { "Untitled" }, 16f, C.text, 700)
        tTv.maxLines = 1
        tTv.ellipsize = TextUtils.TruncateAt.END
        titleCol.addView(tTv)
        val provText = if (item.provider == "cloudinary") "Cloudinary" else "ImgBB"
        val mTv = txt("${formatBytes(item.size)} · $provText · ${formatWhen(item.createdAt)}", 11f, C.muted, 400)
        val mLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        mLp.topMargin = dp(2f)
        mTv.layoutParams = mLp
        titleCol.addView(mTv)

        fun headIconBtn(res: Int, desc: String, click: () -> Unit) {
            val b = FrameLayout(this)
            b.background = strokeBg(C.surface2, 12f, C.border, 1f)
            b.isClickable = true
            b.contentDescription = desc
            b.layoutParams = LinearLayout.LayoutParams(dp(40f), dp(40f)).apply { leftMargin = dp(8f) }
            val iv = iconView(res, 18f, C.text)
            iv.layoutParams = FrameLayout.LayoutParams(dp(18f), dp(18f), Gravity.CENTER)
            b.addView(iv)
            b.setOnClickListener { click() }
            head.addView(b)
        }
        headIconBtn(R.drawable.ic_copy, "Copy link") {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("link", item.url))
            toast("Link copied", "success")
        }
        headIconBtn(R.drawable.ic_logo_download, "Download") { downloadFile(item) }

        val content = FrameLayout(this)
        content.background = strokeBg(C.surface2, 16f, C.border, 1f)
        content.clipToOutline = true
        content.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(14f) }
        rootCol.addView(content)

        dialog.setOnDismissListener {
            try { ticker?.let { mainHandler.removeCallbacks(it) } } catch (e: Exception) {}
            try { mediaPlayer?.stop() } catch (e: Exception) {}
            try { mediaPlayer?.release() } catch (e: Exception) {}
            mediaPlayer = null
            try { pdfRenderer?.close() } catch (e: Exception) {}
            try { pdfFd?.close() } catch (e: Exception) {}
            pdfRenderer = null; pdfFd = null
        }

        when {
            cat == "photo" -> {
                val spinner = ProgressBar(this)
                spinner.isIndeterminate = true
                try { spinner.indeterminateTintList = ColorStateList.valueOf(C.cyan) } catch (e: Exception) {}
                spinner.layoutParams = FrameLayout.LayoutParams(dp(36f), dp(36f), Gravity.CENTER)
                content.addView(spinner)
                val iv = ImageView(this)
                iv.scaleType = ImageView.ScaleType.FIT_CENTER
                iv.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                content.addView(iv)
                val src = item.display.ifEmpty { item.thumb.ifEmpty { item.url } }
                loadPreviewImage(src, resources.displayMetrics.widthPixels, iv, spinner)
            }
            cat == "video" -> {
                val vv = VideoView(this)
                vv.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER)
                content.addView(vv)
                val mc = android.widget.MediaController(this)
                mc.setAnchorView(vv)
                vv.setMediaController(mc)
                vv.setVideoURI(Uri.parse(item.url))
                vv.setOnPreparedListener { it.start() }
                vv.requestFocus()
            }
            cat == "audio" -> {
                val col = LinearLayout(this)
                col.orientation = LinearLayout.VERTICAL
                col.gravity = Gravity.CENTER_HORIZONTAL
                col.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
                content.addView(col)
                col.addView(iconBox(R.drawable.ic_music, 72f, 34f, brandGradBg(20f), Color.WHITE))
                val playBtn = FrameLayout(this)
                playBtn.background = brandGradBg(999f)
                playBtn.isClickable = true
                playBtn.contentDescription = "Play or pause"
                playBtn.layoutParams = LinearLayout.LayoutParams(dp(60f), dp(60f)).apply { topMargin = dp(22f) }
                val playIv = iconView(R.drawable.ic_play, 24f, Color.WHITE)
                playIv.layoutParams = FrameLayout.LayoutParams(dp(24f), dp(24f), Gravity.CENTER)
                playBtn.addView(playIv)
                col.addView(playBtn)
                val seek = SeekBar(this)
                seek.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    leftMargin = dp(24f); rightMargin = dp(24f); topMargin = dp(18f)
                }
                seek.isEnabled = false
                col.addView(seek)
                val timeRow = LinearLayout(this)
                timeRow.orientation = LinearLayout.HORIZONTAL
                timeRow.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    leftMargin = dp(24f); rightMargin = dp(24f)
                }
                col.addView(timeRow)
                val curTv = txt("0:00", 11f, C.muted, 500)
                curTv.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                timeRow.addView(curTv)
                val durTv = txt("0:00", 11f, C.muted, 500)
                durTv.gravity = Gravity.END
                timeRow.addView(durTv)
                val mp = MediaPlayer()
                mediaPlayer = mp
                var scrubbing = false
                val tick = object : Runnable {
                    override fun run() {
                        try {
                            if (!scrubbing && mp.isPlaying) {
                                seek.progress = mp.currentPosition
                                curTv.text = formatTimeMs(mp.currentPosition)
                            }
                        } catch (e: Exception) {}
                        mainHandler.postDelayed(this, 250L)
                    }
                }
                ticker = tick
                mp.setDataSource(item.url)
                mp.setOnPreparedListener {
                    seek.max = mp.duration
                    durTv.text = formatTimeMs(mp.duration)
                    seek.isEnabled = true
                    mainHandler.post(tick)
                }
                mp.setOnCompletionListener {
                    playIv.setImageResource(R.drawable.ic_play)
                    try { playIv.imageTintList = ColorStateList.valueOf(Color.WHITE) } catch (e: Exception) {}
                    seek.progress = 0
                    curTv.text = "0:00"
                }
                mp.prepareAsync()
                playBtn.setOnClickListener {
                    try {
                        if (mp.isPlaying) {
                            mp.pause()
                            playIv.setImageResource(R.drawable.ic_play)
                        } else {
                            mp.start()
                            playIv.setImageResource(R.drawable.ic_pause)
                        }
                        try { playIv.imageTintList = ColorStateList.valueOf(Color.WHITE) } catch (e: Exception) {}
                    } catch (e: Exception) {}
                }
                seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                        if (fromUser) curTv.text = formatTimeMs(progress)
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) { scrubbing = true }
                    override fun onStopTrackingTouch(sb: SeekBar?) {
                        scrubbing = false
                        try { mp.seekTo(sb?.progress ?: 0) } catch (e: Exception) {}
                    }
                })
            }
            else -> {
                val isPdf = ext == "pdf" || item.mime.lowercase().contains("pdf")
                val isText = item.mime.lowercase().startsWith("text/") ||
                    ext in setOf("txt", "md", "csv", "json", "log")
                val loading = txt(if (isPdf || isText) "Preparing preview…" else "", 13f, C.muted, 500)
                loading.gravity = Gravity.CENTER
                loading.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
                if (isPdf || isText) content.addView(loading)
                val scroll = ScrollView(this)
                scroll.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                scroll.visibility = View.GONE
                content.addView(scroll)
                val scrollCol = LinearLayout(this)
                scrollCol.orientation = LinearLayout.VERTICAL
                scroll.addView(scrollCol)
                val pdfIv = ImageView(this)
                pdfIv.scaleType = ImageView.ScaleType.FIT_CENTER
                pdfIv.adjustViewBounds = true
                pdfIv.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                pdfIv.visibility = View.GONE
                scrollCol.addView(pdfIv)
                val textTv = txt("", 12.5f, C.text, 400)
                textTv.typeface = Typeface.MONOSPACE
                textTv.setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
                textTv.visibility = View.GONE
                scrollCol.addView(textTv)
                val details = LinearLayout(this)
                details.orientation = LinearLayout.VERTICAL
                details.gravity = Gravity.CENTER_HORIZONTAL
                details.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
                details.visibility = if (isPdf || isText) View.GONE else View.VISIBLE
                content.addView(details)
                if (!(isPdf || isText)) {
                    details.addView(iconBox(R.drawable.ic_file, 72f, 34f, brandGradBg(20f), Color.WHITE))
                    val dn = txt(item.name.ifEmpty { "File" }, 15f, C.text, 700)
                    dn.gravity = Gravity.CENTER
                    val dnLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    dnLp.topMargin = dp(14f)
                    dn.layoutParams = dnLp
                    details.addView(dn)
                    val dm2 = txt("${formatBytes(item.size)} · $provText\nPreview is not available for this file type. Download it to open it.", 12f, C.muted, 400)
                    dm2.gravity = Gravity.CENTER
                    val dmLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    dmLp.topMargin = dp(6f); dmLp.leftMargin = dp(20f); dmLp.rightMargin = dp(20f)
                    dm2.layoutParams = dmLp
                    details.addView(dm2)
                    val dlBtn = txt("Download file", 13f, Color.WHITE, 700)
                    dlBtn.gravity = Gravity.CENTER
                    dlBtn.background = primaryGradBg(10f)
                    dlBtn.isClickable = true
                    dlBtn.setPadding(dp(20f), dp(11f), dp(20f), dp(11f))
                    dlBtn.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16f) }
                    dlBtn.setOnClickListener { downloadFile(item) }
                    details.addView(dlBtn)
                }
                var pdfPage = 0
                var pdfCount = 0
                val pageCtl = LinearLayout(this)
                pageCtl.orientation = LinearLayout.HORIZONTAL
                pageCtl.gravity = Gravity.CENTER
                pageCtl.visibility = View.GONE
                pageCtl.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8f) }
                scrollCol.addView(pageCtl)
                val pageLabel = txt("", 12f, C.muted, 600)
                fun renderPdfPage() {
                    val r = pdfRenderer ?: return
                    try {
                        if (pdfCount <= 0) return
                        pdfPage = pdfPage.coerceIn(0, pdfCount - 1)
                        val page = r.openPage(pdfPage)
                        val w = resources.displayMetrics.widthPixels - dp(48f)
                        val ratio = page.height.toFloat() / max(1, page.width).toFloat()
                        val h = (w * ratio).toInt().coerceAtLeast(1)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        page.close()
                        pdfIv.setImageBitmap(bmp)
                        pageLabel.text = "Page ${pdfPage + 1} of $pdfCount"
                    } catch (e: Exception) {}
                }
                val prevP = txt("‹ Prev", 12f, C.cyan, 700)
                prevP.isClickable = true
                prevP.setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
                prevP.setOnClickListener { pdfPage--; renderPdfPage() }
                pageCtl.addView(prevP)
                pageLabel.setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
                pageCtl.addView(pageLabel)
                val nextP = txt("Next ›", 12f, C.cyan, 700)
                nextP.isClickable = true
                nextP.setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
                nextP.setOnClickListener { pdfPage++; renderPdfPage() }
                pageCtl.addView(nextP)
                if (isPdf) {
                    netExecutor.execute {
                        var ok = false
                        try {
                            val conn = URL(item.url).openConnection() as HttpURLConnection
                            conn.connectTimeout = 20000; conn.readTimeout = 60000
                            val tmp = File(cacheDir, "preview_" + item.id + ".pdf")
                            conn.inputStream.use { inp -> FileOutputStream(tmp).use { out -> inp.copyTo(out) } }
                            conn.disconnect()
                            val fd = ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY)
                            pdfFd = fd
                            val renderer = PdfRenderer(fd)
                            pdfRenderer = renderer
                            pdfCount = renderer.pageCount
                            ok = pdfCount > 0
                        } catch (e: Exception) { ok = false }
                        runOnUiThread {
                            loading.visibility = View.GONE
                            if (ok) {
                                scroll.visibility = View.VISIBLE
                                pdfIv.visibility = View.VISIBLE
                                if (pdfCount > 1) pageCtl.visibility = View.VISIBLE
                                renderPdfPage()
                            } else {
                                details.visibility = View.VISIBLE
                            }
                        }
                    }
                } else if (isText) {
                    netExecutor.execute {
                        var text = ""
                        var ok = false
                        try {
                            val conn = URL(item.url).openConnection() as HttpURLConnection
                            conn.connectTimeout = 20000; conn.readTimeout = 60000
                            val bytes = conn.inputStream.use { inp ->
                                val bos = java.io.ByteArrayOutputStream()
                                val buf = ByteArray(8192)
                                var total = 0
                                while (total < 2 * 1024 * 1024) {
                                    val n = inp.read(buf)
                                    if (n <= 0) break
                                    bos.write(buf, 0, n); total += n
                                }
                                bos.toByteArray()
                            }
                            conn.disconnect()
                            text = String(bytes, charset("UTF-8"))
                            ok = text.isNotEmpty()
                        } catch (e: Exception) {}
                        runOnUiThread {
                            loading.visibility = View.GONE
                            if (ok) {
                                scroll.visibility = View.VISIBLE
                                textTv.visibility = View.VISIBLE
                                textTv.text = text
                            } else {
                                details.visibility = View.VISIBLE
                            }
                        }
                    }
                }
            }
        }

        dialog.setContentView(rootCol)
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        dialog.show()
    }

    private fun renameItem(item: HistoryItem) {
        val input = makeInput(item.name, InputType.TYPE_CLASS_TEXT, sizeSp = 14f)
        input.setText(item.name)
        input.setSelection(item.name.length)
        val wrap = LinearLayout(this)
        wrap.setPadding(dp(20f), dp(8f), dp(20f), 0)
        wrap.addView(input)
        AlertDialog.Builder(this)
            .setTitle("ফাইলের নতুন নাম লিখুন:")
            .setView(wrap)
            .setPositiveButton("সেভ করুন") { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty() && newName != item.name) {
                    netExecutor.execute {
                        try {
                            ensureToken()
                            val o = JSONObject(); o.put("name", newName)
                            FirebaseRest.dbPatch("users/$currentUid/uploads/${item.id}", idToken, o)
                            item.name = newName
                            persistHistoryCache()
                            runOnUiThread {
                                renderStats()
                                renderHistory()
                                toast("ফাইলের নাম পরিবর্তন করা হয়েছে", "success")
                            }
                        } catch (e: Exception) {
                            runOnUiThread { toast("নাম পরিবর্তনে সমস্যা হয়েছে", "error") }
                        }
                    }
                }
            }
            .setNegativeButton("বাতিল", null)
            .show()
    }

    private fun confirmDeleteItem(item: HistoryItem) {
        AlertDialog.Builder(this)
            .setMessage("ফাইলটি স্থায়ীভাবে ডিলিট করতে চান?")
            .setPositiveButton("ডিলিট করুন") { _, _ -> deleteItem(item) }
            .setNegativeButton("বাতিল", null)
            .show()
    }

    private fun deleteItem(item: HistoryItem) {
        netExecutor.execute {
            try {
                ensureToken()
                if (item.provider == "cloudinary" && !item.publicId.isNullOrEmpty()) {
                    UploadClient.destroyCloudinary(item.publicId!!, item.resourceType, cldName, cldKey, cldSecret)
                } else if (!item.deleteUrl.isNullOrEmpty()) {
                    try { UploadClient.fetchDeleteUrl(item.deleteUrl!!) } catch (e: Exception) {}
                }
                FirebaseRest.dbDelete("users/$currentUid/uploads/${item.id}", idToken)
                historyCache.removeAll { it.id == item.id }
                persistHistoryCache()
                runOnUiThread {
                    renderStats()
                    renderHistory()
                    toast("ফাইল ডিলিট করা হয়েছে", "success")
                }
            } catch (e: Exception) {
                runOnUiThread { toast("Delete failed: " + (e.message ?: "error"), "error") }
            }
        }
    }
}
