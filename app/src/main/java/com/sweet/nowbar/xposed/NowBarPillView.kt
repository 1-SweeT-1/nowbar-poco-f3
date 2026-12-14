package com.sweet.nowbar.xposed

import android.animation.ObjectAnimator
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.transition.ChangeBounds
import android.transition.Fade
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.sweet.nowbar.model.NowBarActions
import com.sweet.nowbar.model.NowBarCard
import kotlin.math.abs

/**
 * Samsung Galaxy S25 One UI 7 style Now Bar pill + stacked card peek + expandable card.
 */
class NowBarPillView(context: Context) : FrameLayout(context) {

    private val cards = mutableListOf<NowBarCard>()
    private var currentIndex = 0
    private var isExpanded = false
    private var allowedVisible = true
    private var isPrivacyLocked = false
    private var lockIconMode = 0 // 0 = camera only, 1 = card only, 2 = both
    private var smartPrivacyEnabled = false
    private var smartPrivacyApps: Set<String> = emptySet()
    private var autoCollapseDelayMs = 4000L
    private var activeReplyNotifKey: String = ""
    private var miniMode = false
    private var miniSizeMode = 1 // 0 = slim (144dp), 1 = medium (168dp), 2 = full (216dp)
    private var isAodMode = false
    private var pillTheme = 0 // 0=dark, 1=glass, 2=tinted, 3=follow system
    private var useMonetAccent = false
    private var romAnimScale = 1.0f
    private var isPowerSaveMode = false
    private var edgeRoundingPct = 100
    private var maxWidthPct = 100
    private var showAsNotch = false
    private var quickAnim = false
    private var springBouncePct = 55
    private var animSpeedPct = 100
    private var glowBorderEnabled = true
    private var autoColor = true
    private var wasChargingActive = false
    private var isDraggingPosition = false
    private var lastRawX = 0f
    private var lastRawY = 0f

    var onPositionDragged: ((dx: Int, dy: Int, finished: Boolean) -> Unit)? = null
    var onFocusRequested: ((Boolean) -> Unit)? = null
    var onUserInteraction: (() -> Unit)? = null
    var onExpandedChanged: ((Boolean) -> Unit)? = null
    var onDismissRequested: (() -> Unit)? = null
    var onCardsChanged: (() -> Unit)? = null
    var onOpenCardRequested: ((PendingIntent?, String, String) -> Unit)? = null

    private val autoCollapseHandler = Handler(Looper.getMainLooper())
    private val autoCollapseRunnable = Runnable { collapse() }
    private val bitmapCache = object : android.util.LruCache<Int, Bitmap>(16) {}
    private val accentCache = HashMap<Int, Int>()
    private val callTickRunnable = object : Runnable {
        override fun run() {
            val call = cards.getOrNull(currentIndex) as? NowBarCard.Call ?: return
            if (visibility == View.VISIBLE) {
                val elapsedSec = ((System.currentTimeMillis() - call.startTimeMs) / 1000L).coerceAtLeast(0L)
                val timerStr = String.format("%02d:%02d", elapsedSec / 60L, elapsedSec % 60L)
                val isSlimMini = !isExpanded && !isAodMode
                compactTitle.text = if (isSlimMini) timerStr else call.callerName
                compactSub.text = if (isExpanded) "${call.statusText} • $timerStr" else timerStr
                autoCollapseHandler.postDelayed(this, 1000L)
            }
        }
    }

    private fun decodeCachedBitmap(bytes: ByteArray?): Bitmap? {
        if (bytes == null || bytes.isEmpty()) return null
        val key = bytes.contentHashCode()
        bitmapCache.get(key)?.let { return it }
        val bmp = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull() ?: return null
        bitmapCache.put(key, bmp)
        return bmp
    }

    private fun getCachedAccent(bytes: ByteArray?, bmp: Bitmap): Int {
        if (bytes == null || bytes.isEmpty()) return extractDarkAccentColor(bmp)
        val key = bytes.contentHashCode()
        accentCache[key]?.let { return it }
        val col = extractDarkAccentColor(bmp)
        if (accentCache.size > 32) accentCache.clear()
        accentCache[key] = col
        return col
    }

    private val appIconCache = HashMap<String, android.graphics.drawable.Drawable?>()

    private fun getCachedAppIcon(pkg: String): android.graphics.drawable.Drawable? {
        if (pkg.isBlank()) return null
        if (appIconCache.containsKey(pkg)) return appIconCache[pkg]
        val d = runCatching { context.packageManager.getApplicationIcon(pkg) }.getOrNull()
        if (appIconCache.size > 48) appIconCache.clear()
        appIconCache[pkg] = d
        return d
    }

    private fun cardPeekBaseColor(card: NowBarCard?): Int = when (card) {
        is NowBarCard.Call -> Color.parseColor("#B012261A")
        is NowBarCard.Media -> Color.parseColor("#B0221638")
        is NowBarCard.Timer -> Color.parseColor("#B02B1F12")
        is NowBarCard.Charging -> Color.parseColor("#B00F2B1D")
        else -> Color.parseColor("#A81C1E26")
    }

    private fun currentCornerRadiusPx(expanded: Boolean): Float =
        dp(if (expanded) 26 else 27).toFloat() * (edgeRoundingPct / 100f)

    // Visible 2-layer stacked card deck underneath front card (One UI 7 Now Bar depth)
    private val stackPeek2 = View(context).apply {
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#6E1C1E26"))
            cornerRadius = dp(26).toFloat()
            setStroke(dp(1), Color.parseColor("#24FFFFFF"))
        }
        visibility = View.GONE
    }
    private val stackPeek = View(context).apply {
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#A81C1E26"))
            cornerRadius = dp(28).toFloat()
            setStroke(dp(1), Color.parseColor("#33FFFFFF"))
        }
        visibility = View.GONE
    }

    // AOD C2+C3 telemetry chips row (Watt / Volt / Temp) shown only above the charging pill in AOD mode.
    private val aodWattChip = TextView(context).apply {
        textSize = 11f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        fontFeatureSettings = "tnum"
        setTextColor(Color.parseColor("#30D158"))
        setPadding(dp(10), dp(4), dp(10), dp(4))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#1430D158"))
            cornerRadius = dp(99).toFloat()
            setStroke(dp(1), Color.parseColor("#6130D158"))
        }
    }
    private val aodVoltChip = TextView(context).apply {
        textSize = 11f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        fontFeatureSettings = "tnum"
        setTextColor(Color.parseColor("#38BDF8"))
        setPadding(dp(10), dp(4), dp(10), dp(4))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#1438BDF8"))
            cornerRadius = dp(99).toFloat()
            setStroke(dp(1), Color.parseColor("#6138BDF8"))
        }
    }
    private val aodTempChip = TextView(context).apply {
        textSize = 11f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        fontFeatureSettings = "tnum"
        setTextColor(Color.parseColor("#FBBF24"))
        setPadding(dp(10), dp(4), dp(10), dp(4))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#14FBBF24"))
            cornerRadius = dp(99).toFloat()
            setStroke(dp(1), Color.parseColor("#61FBBF24"))
        }
    }
    private val aodMetricsRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        visibility = View.GONE
        addView(aodWattChip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) })
        addView(aodVoltChip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) })
        addView(aodTempChip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private val pillRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        clipChildren = false
        clipToPadding = false
    }

    private val splitPillIcon = android.widget.ImageView(context).apply {
        scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
    }
    private val splitPill2Icon = android.widget.ImageView(context).apply {
        scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
    }
    private val splitPill2Count = TextView(context).apply {
        textSize = 11f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        setTextColor(Color.parseColor("#38BDF8"))
        gravity = Gravity.CENTER
        visibility = View.GONE
    }

    private val splitPill = android.widget.FrameLayout(context).apply {
        visibility = View.GONE
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.BLACK)
            setStroke(dp(1), Color.parseColor("#22FFFFFF"))
        }
        setPadding(dp(6), dp(6), dp(6), dp(6))
        addView(splitPillIcon, LayoutParams(dp(18), dp(18), Gravity.CENTER))
        setOnClickListener {
            if (cards.size > 1) {
                onUserInteraction?.invoke()
                scheduleAutoCollapseIfExpanded()
                doHaptic(HapticFeedbackConstants.CLOCK_TICK)
                animateSatelliteSwap(this, (currentIndex + 1) % cards.size)
            }
        }
    }

    private val splitPill2 = android.widget.FrameLayout(context).apply {
        visibility = View.GONE
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.BLACK)
            setStroke(dp(1), Color.parseColor("#22FFFFFF"))
        }
        setPadding(dp(4), dp(4), dp(4), dp(4))
        addView(splitPill2Icon, LayoutParams(dp(18), dp(18), Gravity.CENTER))
        addView(splitPill2Count, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
        setOnClickListener {
            if (cards.size > 2) {
                onUserInteraction?.invoke()
                scheduleAutoCollapseIfExpanded()
                doHaptic(HapticFeedbackConstants.CLOCK_TICK)
                val targetIdx = if (cards.size == 3) (currentIndex + 2) % cards.size else (currentIndex + 1) % cards.size
                animateSatelliteSwap(this, targetIdx)
            }
        }
    }

    private val container = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        minimumWidth = dp(200)
        setPadding(dp(12), dp(7), dp(12), dp(7))
        background = createPillBackground(false, Color.parseColor("#FF12141A"))
        elevation = dp(12).toFloat()
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val r = currentCornerRadiusPx(isExpanded)
                outline.setRoundRect(0, 0, view.width, view.height, r)
            }
        }
        clipToOutline = true
    }

    private val compactRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private val artView = makeRoundedArtView(context, dp(34), dp(17).toFloat()).apply {
        visibility = View.GONE
    }

    private val iconBadge = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        setPadding(dp(6), dp(6), dp(6), dp(6))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#24FFFFFF"))
            shape = GradientDrawable.OVAL
        }
    }

    private val textColumn = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private val compactTitle = TextView(context).apply {
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        maxWidth = dp(175)
    }

    private val compactSub = TextView(context).apply {
        setTextColor(Color.parseColor("#B3FFFFFF"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        maxWidth = dp(175)
    }

    private val waveformView = NowBarWaveformView(context).apply {
        visibility = View.GONE
    }

    private val quickPlayBtn = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        setPadding(dp(6), dp(6), dp(6), dp(6))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#22FFFFFF"))
            shape = GradientDrawable.OVAL
        }
        visibility = View.GONE
        setOnClickListener { sendMediaCmd("toggle") }
    }

    private val privacyLockIcon = AppleFaceIdView(context).apply {
        viewWidthDp = 24f
        compactSquareMode = true
        pillColor = Color.TRANSPARENT
        accentColor = Color.parseColor("#34D17A")
        visibility = View.GONE
    }
    private var unlockAnimActive = false
    private val hideUnlockIconRunnable = Runnable {
        unlockAnimActive = false
        if (!isPrivacyLocked) {
            privacyLockIcon.visibility = View.GONE
        }
    }

    private val dotsIndicator = TextView(context).apply {
        setTextColor(Color.parseColor("#99FFFFFF"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        setPadding(dp(8), 0, dp(2), 0)
        visibility = View.GONE
    }

    // One UI 7 vertical capsule dots indicator (active dot stretches vertically)
    private val verticalDots = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(10), 0, dp(4), 0)
        visibility = View.GONE
    }

    // Slim 2.5dp bottom progress bar for collapsed Media / Charging cards
    private val miniProgressBar = android.widget.ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        progress = 0
        progressTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#34D17A"))
        progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#28FFFFFF"))
        visibility = View.GONE
    }

    private val expandedSection = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        visibility = View.GONE
        setPadding(0, dp(10), 0, dp(4))
    }

    private val expandedInfoText = TextView(context).apply {
        setTextColor(Color.parseColor("#E6FFFFFF"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        maxLines = 3
        ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.CENTER
        setPadding(dp(4), 0, dp(4), dp(4))
        visibility = View.GONE
    }

    private val replyInput = EditText(context).apply {
        hint = "اكتب ردك هنا..."
        setHintTextColor(Color.parseColor("#88FFFFFF"))
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setSingleLine(true)
        setPadding(dp(12), dp(8), dp(12), dp(8))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#26FFFFFF"))
            cornerRadius = dp(18).toFloat()
        }
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                onUserInteraction?.invoke()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private val replySendBtn = LoadingSuccessPillView(context).apply {
        idleText = "إرسال"
        successText = "تم"
        idleBackgroundColor = Color.parseColor("#30D158")
        idleContentColor = Color.BLACK
        successBackgroundColor = Color.parseColor("#34D17A")
        successContentColor = Color.parseColor("#04140A")
        pillHeightDp = 34f
        idleWidthDp = 72f
        successWidthDp = 76f
        textSizeSp = 12.5f
    }

    private val quickRepliesRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        visibility = View.GONE
        setPadding(dp(2), 0, dp(2), dp(6))
    }

    private val replyRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE
        setPadding(dp(4), dp(4), dp(4), dp(8))
    }

    private var isSeekingMedia = false
    private val mediaProgressBar = SeekBar(context).apply {
        max = 1000
        progressTintList = ColorStateList.valueOf(Color.parseColor("#30D158"))
        progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#33FFFFFF"))
        thumbTintList = ColorStateList.valueOf(Color.parseColor("#30D158"))
        setPadding(dp(4), 0, dp(4), 0)
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    onUserInteraction?.invoke()
                    val m = cards.getOrNull(currentIndex) as? NowBarCard.Media ?: return
                    if (m.durationMs > 0L) {
                        val targetMs = ((progress / 1000.0) * m.durationMs).toLong()
                        mediaTimeText.text = "${formatMs(targetMs)} / ${formatMs(m.durationMs)}"
                    }
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                isSeekingMedia = true
                autoCollapseHandler.removeCallbacks(autoCollapseRunnable)
            }
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                isSeekingMedia = false
                val m = cards.getOrNull(currentIndex) as? NowBarCard.Media ?: return
                if (m.durationMs > 0L && seekBar != null) {
                    val targetMs = ((seekBar.progress / 1000.0) * m.durationMs).toLong()
                    context.sendBroadcast(Intent(NowBarActions.ACTION_MEDIA_CONTROL).apply {
                        putExtra(NowBarActions.EXTRA_CMD, "seek")
                        putExtra(NowBarActions.EXTRA_POSITION, targetMs)
                    })
                }
                scheduleAutoCollapseIfExpanded()
            }
        })
    }

    private val mediaTimeText = TextView(context).apply {
        setTextColor(Color.parseColor("#B3FFFFFF"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        setPadding(dp(8), 0, 0, 0)
    }

    private val mediaProgressRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE
        setPadding(dp(4), 0, dp(4), dp(10))
    }

    private val controlsRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onLongPress(e: MotionEvent) {
            if (replyRow.visibility == View.VISIBLE) return
            if (invertTapActions && !isExpanded && cards.isNotEmpty()) {
                onUserInteraction?.invoke()
                doHaptic(HapticFeedbackConstants.LONG_PRESS)
                toggleExpanded()
                return
            }
            if (lockPositionDrag) return
            isDraggingPosition = true
            lastRawX = e.rawX
            lastRawY = e.rawY
            doHaptic(HapticFeedbackConstants.LONG_PRESS)
            container.animate().scaleX(1.06f).scaleY(1.06f).setDuration(120L).start()
        }

        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            if (cards.isEmpty()) return true
            onUserInteraction?.invoke()
            if (invertTapActions && !isExpanded) {
                openCurrentCard()
            } else {
                toggleExpanded()
            }
            return true
        }

        override fun onFling(
            e1: MotionEvent?,
            e2: MotionEvent,
            velocityX: Float,
            velocityY: Float
        ): Boolean {
            if (e1 == null) return false
            val dx = e2.x - e1.x
            val dy = e2.y - e1.y
            val horizontal = abs(dx) > abs(dy) && abs(dx) > dp(28) && abs(velocityX) > 120
            if (horizontal) {
                onUserInteraction?.invoke()
                animateSlideDismiss(dx > 0)
                return true
            }
            val vertical = abs(dy) > abs(dx) && abs(dy) > dp(24) && abs(velocityY) > 110
            if (vertical && cards.size > 1) {
                // Smart gesture guard: avoid interfering with lock-screen bottom unlock swipe
                if (e1.rawY > resources.displayMetrics.heightPixels - dp(42) && dy < 0) {
                    return false
                }
                onUserInteraction?.invoke()
                doHaptic(HapticFeedbackConstants.CLOCK_TICK)
                val forward = dy < 0
                currentIndex = if (forward) {
                    (currentIndex + 1) % cards.size
                } else {
                    (currentIndex - 1 + cards.size) % cards.size
                }
                scheduleAutoCollapseIfExpanded()
                animateCardSwitch(forward)
                return true
            }
            if (isExpanded && vertical && dy > dp(24)) {
                onUserInteraction?.invoke()
                collapse()
                return true
            }
            return false
        }
    })

    init {
        val artLp = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(10) }
        val badgeLp = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(10) }
        val textLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(6)
        }
        val waveLp = LinearLayout.LayoutParams(dp(18), dp(16)).apply { marginStart = dp(8) }
        val playLp = LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginStart = dp(8) }

        val lockLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(6) }

        textColumn.addView(compactTitle)
        textColumn.addView(compactSub)

        compactRow.addView(artView, artLp)
        compactRow.addView(iconBadge, badgeLp)
        compactRow.addView(textColumn, textLp)
        compactRow.addView(privacyLockIcon, lockLp)
        compactRow.addView(waveformView, waveLp)
        compactRow.addView(quickPlayBtn, playLp)
        compactRow.addView(dotsIndicator)
        compactRow.addView(verticalDots)

        mediaProgressRow.addView(
            mediaProgressBar,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        mediaProgressRow.addView(mediaTimeText)

        replyRow.addView(replyInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(8)
        })
        replyRow.addView(replySendBtn)

        expandedSection.addView(expandedInfoText)
        expandedSection.addView(mediaProgressRow)
        expandedSection.addView(quickRepliesRow)
        expandedSection.addView(replyRow)
        expandedSection.addView(controlsRow)

        container.addView(compactRow)
        container.addView(
            miniProgressBar,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)).apply {
                topMargin = dp(4)
                marginStart = dp(6)
                marginEnd = dp(6)
            }
        )
        container.addView(expandedSection)

        val peek2Lp = LayoutParams(dp(192), dp(36), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(0)
        }
        addView(stackPeek2, peek2Lp)

        val peekLp = LayoutParams(dp(220), dp(42), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(7)
        }
        addView(stackPeek, peekLp)

        val mainLp = LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply {
            bottomMargin = dp(15)
        }
        pillRow.addView(splitPill, LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginEnd = dp(6) })
        pillRow.addView(container, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        pillRow.addView(splitPill2, LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginStart = dp(6) })
        addView(aodMetricsRow, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(66)
        })
        addView(pillRow, mainLp)

        setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                if (collapseOnOutside) {
                    closeReplyBox()
                    collapse()
                }
                return@setOnTouchListener false
            }
            if (isDraggingPosition) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - lastRawX).toInt()
                        val dy = (event.rawY - lastRawY).toInt()
                        if (dx != 0 || dy != 0) {
                            lastRawX = event.rawX
                            lastRawY = event.rawY
                            onPositionDragged?.invoke(dx, dy, false)
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        isDraggingPosition = false
                        container.animate().scaleX(1f).scaleY(1f).setDuration(140L).start()
                        onPositionDragged?.invoke(0, 0, true)
                    }
                }
                return@setOnTouchListener true
            }
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                onUserInteraction?.invoke()
                scheduleAutoCollapseIfExpanded()
                container.animate()
                    .scaleX(0.965f)
                    .scaleY(0.965f)
                    .setDuration(85L)
                    .start()
            } else if (event.actionMasked == MotionEvent.ACTION_MOVE) {
                onUserInteraction?.invoke()
                scheduleAutoCollapseIfExpanded()
            } else if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                container.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(110L)
                    .setInterpolator(SpringTokens.EASE_OUT)
                    .start()
            }
            gestureDetector.onTouchEvent(event)
            true
        }
        visibility = View.GONE
    }

    private var previousCardId: String? = null

    private fun cardPriority(card: NowBarCard): Int = when (card) {
        is NowBarCard.Call -> 0
        is NowBarCard.Timer -> 1
        is NowBarCard.SystemEvent -> 2
        is NowBarCard.Media -> if (card.isPlaying) 3 else 6
        is NowBarCard.LiveApp -> 4
        is NowBarCard.Charging -> 5
    }

    private fun updateVerticalDots(total: Int, active: Int) {
        verticalDots.removeAllViews()
        if (total <= 1) {
            verticalDots.visibility = View.GONE
            return
        }
        val count = total.coerceAtMost(5)
        val activeIdx = if (total <= 5) active else ((active * (count - 1)) / (total - 1).coerceAtLeast(1))
        for (i in 0 until count) {
            val isSel = i == activeIdx
            val dot = View(context).apply {
                background = GradientDrawable().apply {
                    setColor(if (isSel) Color.WHITE else Color.parseColor("#55FFFFFF"))
                    cornerRadius = 999f
                }
            }
            verticalDots.addView(
                dot,
                LinearLayout.LayoutParams(dp(4), dp(if (isSel) 11 else 4)).apply {
                    topMargin = if (i == 0) 0 else dp(3)
                }
            )
        }
        verticalDots.visibility = View.VISIBLE
    }

    fun updateCard(card: NowBarCard) {
        val activeCard = cards.getOrNull(currentIndex)
        val activeId = activeCard?.id
        val idx = cards.indexOfFirst { it.id == card.id }
        val isNew = idx < 0
        if (idx >= 0) {
            cards[idx] = card
        } else {
            cards.add(card)
        }
        cards.sortBy { cardPriority(it) }
        val shouldSwitch = isNew && (activeCard == null || cardPriority(card) <= cardPriority(activeCard))
        currentIndex = if (shouldSwitch) {
            if (activeId != null && activeId != card.id) previousCardId = activeId
            cards.indexOfFirst { it.id == card.id }.coerceAtLeast(0)
        } else if (activeId != null) {
            cards.indexOfFirst { it.id == activeId }.coerceAtLeast(0)
        } else {
            0
        }
        render()
        if (isNew) onCardsChanged?.invoke()
    }

    private fun restorePreviousCardIndex(activeWasRemoved: Boolean, activeId: String?) {
        if (!activeWasRemoved && activeId != null) {
            val keptIdx = cards.indexOfFirst { it.id == activeId }
            if (keptIdx >= 0) {
                currentIndex = keptIdx
                return
            }
        }
        val prevId = previousCardId
        if (prevId != null) {
            val prevIdx = cards.indexOfFirst { it.id == prevId }
            previousCardId = null
            if (prevIdx >= 0) {
                currentIndex = prevIdx
                return
            }
        }
        currentIndex = if (currentIndex >= cards.size) 0 else currentIndex.coerceAtLeast(0)
    }

    fun removeCard(id: String) {
        val activeId = cards.getOrNull(currentIndex)?.id
        val removed = cards.removeAll { it.id == id }
        if (previousCardId == id) previousCardId = null
        restorePreviousCardIndex(activeWasRemoved = activeId == id, activeId = activeId)
        render()
        if (removed) onCardsChanged?.invoke()
    }

    // Removes every card matching pred in one pass (one render, one onCardsChanged). Returns how many were removed.
    fun removeCardsWhere(pred: (NowBarCard) -> Boolean): Int {
        val activeId = cards.getOrNull(currentIndex)?.id
        val before = cards.size
        cards.removeAll { pred(it) }
        val removed = before - cards.size
        if (removed == 0) return 0
        if (previousCardId != null && cards.none { it.id == previousCardId }) previousCardId = null
        val activeRemoved = activeId != null && cards.none { it.id == activeId }
        restorePreviousCardIndex(activeWasRemoved = activeRemoved, activeId = activeId)
        render()
        onCardsChanged?.invoke()
        return removed
    }

    private var alwaysShowPill = false

    fun setAlwaysShowPill(enabled: Boolean) {
        if (alwaysShowPill == enabled) return
        alwaysShowPill = enabled
        render()
    }

    private var invertTapActions = false
    private var collapseOnOutside = true

    fun setInvertTapActions(enabled: Boolean) {
        invertTapActions = enabled
    }

    private var splitPillEnabled = true
    private var pillHaptics = true

    fun setCollapseOnOutside(enabled: Boolean) {
        collapseOnOutside = enabled
    }

    fun setSplitPillEnabled(enabled: Boolean) {
        if (splitPillEnabled == enabled) return
        splitPillEnabled = enabled
        render()
    }

    private var lockPositionDrag = false

    fun setPillHaptics(enabled: Boolean) {
        pillHaptics = enabled
    }

    fun setLockPositionDrag(enabled: Boolean) {
        lockPositionDrag = enabled
    }

    private fun doHaptic(feedbackConstant: Int) {
        if (pillHaptics) performHapticFeedback(feedbackConstant)
    }

    private var pendingOpenRunnable: Runnable? = null

    fun setAllowedVisible(allowed: Boolean) {
        if (allowedVisible == allowed) return
        allowedVisible = allowed
        pendingOpenRunnable?.let { removeCallbacks(it) }
        pendingOpenRunnable = null
        if (romAnimScale <= 0.05f || isPowerSaveMode) {
            animate().cancel()
            container.animate().cancel()
            pillRow.animate().cancel()
            compactRow.animate().cancel()
            expandedSection.animate().cancel()
            compactRow.alpha = 1f
            expandedSection.alpha = 1f
            pillRow.alpha = 1f
            pillRow.scaleX = 1f
            pillRow.scaleY = 1f
            alpha = 1f
            render()
            return
        }
        val scale = SpringTokens.durationScale(romAnimScale, animSpeedPct, isPowerSaveMode)
        val exitFadeMs = (SpringTokens.CONTENT_EXIT_MS * scale).toLong().coerceIn(40L, 120L)
        val closeMs = ((if (quickAnim) 160L else 220L) * scale).toLong().coerceIn(90L, 360L)
        val openMs = ((if (quickAnim) 190L else 280L) * scale).toLong().coerceIn(110L, 420L)
        pillRow.pivotX = (pillRow.width / 2f).coerceAtLeast(dp(24).toFloat())
        pillRow.pivotY = if (miniMode) 0f else (pillRow.height / 2f).coerceAtLeast(dp(16).toFloat())
        if (!allowed) {
            animate().cancel()
            container.animate().cancel()
            pillRow.animate().cancel()
            // Fade content first, then shrink UNIFORMLY (scaleX == scaleY) so the pill never looks boxy.
            compactRow.animate().alpha(0f).setDuration(exitFadeMs).setInterpolator(SpringTokens.EASE_OUT).start()
            expandedSection.animate().alpha(0f).setDuration(exitFadeMs).setInterpolator(SpringTokens.EASE_OUT).start()
            pillRow.animate()
                .scaleX(0.28f)
                .scaleY(0.28f)
                .alpha(0f)
                .setStartDelay((exitFadeMs * 0.6f).toLong())
                .setDuration(closeMs)
                .setInterpolator(SpringTokens.EASE_DROP)
                .withEndAction {
                    if (!allowedVisible) {
                        compactRow.alpha = 1f
                        expandedSection.alpha = 1f
                        pillRow.alpha = 1f
                        pillRow.scaleX = 1f
                        pillRow.scaleY = 1f
                        alpha = 1f
                        render()
                    }
                }
                .start()
        } else {
            animate().cancel()
            container.animate().cancel()
            pillRow.animate().cancel()
            compactRow.animate().cancel()
            expandedSection.animate().cancel()
            compactRow.alpha = 1f
            expandedSection.alpha = 1f
            pillRow.alpha = 0f
            pillRow.scaleX = 0.40f
            pillRow.scaleY = 0.40f
            alpha = 1f
            render()
            val openRun = Runnable {
                pendingOpenRunnable = null
                if (!allowedVisible) return@Runnable
                pillRow.pivotX = (pillRow.width / 2f).coerceAtLeast(dp(24).toFloat())
                pillRow.pivotY = if (miniMode) 0f else (pillRow.height / 2f).coerceAtLeast(dp(16).toFloat())
                pillRow.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(openMs)
                    .setInterpolator(SpringTokens.overshoot(springBouncePct, base = 0.35f, range = 0.65f))
                    .start()
            }
            pendingOpenRunnable = openRun
            post(openRun)
        }
    }

    fun getCardCount(): Int = cards.size

    fun hasNonChargingCard(): Boolean = cards.any { it !is NowBarCard.Charging }

    fun hasStatusBarOngoingCard(): Boolean = cards.any {
        it is NowBarCard.Call || it is NowBarCard.Timer || it is NowBarCard.Media ||
            (it is NowBarCard.LiveApp && (it.maxProgress > 0 || it.categoryTag == "maps" || it.categoryTag == "delivery" || it.categoryTag == "download" || it.categoryTag == "alarm"))
    }

    fun setLockIconMode(mode: Int) {
        val clamped = mode.coerceIn(0, 2)
        if (lockIconMode != clamped) {
            lockIconMode = clamped
            render()
        }
    }

    fun setAutoCollapseDelayMs(ms: Long) {
        autoCollapseDelayMs = if (ms <= 0L) 0L else ms.coerceIn(1000L, 30000L)
    }

    fun setSmartPrivacy(enabled: Boolean, apps: Set<String>) {
        if (smartPrivacyEnabled != enabled || smartPrivacyApps != apps) {
            smartPrivacyEnabled = enabled
            smartPrivacyApps = apps
            render()
        }
    }

    fun setPrivacyLocked(locked: Boolean) {
        if (isPrivacyLocked != locked) {
            val wasLocked = isPrivacyLocked
            isPrivacyLocked = locked
            autoCollapseHandler.removeCallbacks(hideUnlockIconRunnable)
            val showInCard = lockIconMode == 1 || lockIconMode == 2
            if (locked) {
                unlockAnimActive = false
                if (showInCard) privacyLockIcon.setState(AppleFaceIdView.State.LOCKED)
                closeReplyBox()
            } else if (wasLocked && showInCard) {
                unlockAnimActive = true
                privacyLockIcon.visibility = View.VISIBLE
                privacyLockIcon.setState(AppleFaceIdView.State.SUCCESS)
                autoCollapseHandler.postDelayed(hideUnlockIconRunnable, 1500L)
            }
            render()
        }
    }

    fun setMiniMode(mini: Boolean) {
        if (miniMode != mini) {
            miniMode = mini
            render()
        }
    }

    fun setMiniSizeMode(mode: Int) {
        val clamped = mode.coerceIn(0, 2)
        if (miniSizeMode != clamped) {
            miniSizeMode = clamped
            render()
        }
    }

    private var expandStyle = 0
    private var profileDimAlpha = 1f
    private var catEnabled: Map<String, Boolean> = emptyMap()
    private var catPlace: Map<String, Int> = emptyMap()
    private var catOnLockScreen = false
    private var catWorkMode = false

    fun setCategoryRules(
        enabled: Map<String, Boolean>,
        place: Map<String, Int>,
        onLock: Boolean,
        workMode: Boolean
    ) {
        if (catEnabled == enabled && catPlace == place && catOnLockScreen == onLock && catWorkMode == workMode) return
        catEnabled = enabled.toMap()
        catPlace = place.toMap()
        catOnLockScreen = onLock
        catWorkMode = workMode
        render()
    }

    private fun cardCategoryKey(card: NowBarCard): String = when (card) {
        is NowBarCard.Call -> "calls"
        is NowBarCard.Media -> "media"
        is NowBarCard.Timer -> "timer"
        is NowBarCard.Charging -> "charging"
        is NowBarCard.LiveApp -> when (card.categoryTag) {
            "maps", "delivery" -> "maps"
            "download" -> "download"
            "alarm" -> "timer"
            else -> "live"
        }
        is NowBarCard.SystemEvent -> "system"
    }

    private fun isCardAllowed(card: NowBarCard): Boolean {
        val key = cardCategoryKey(card)
        if (key == "system") return true
        if (catWorkMode && key !in setOf("calls", "timer", "charging")) return false
        if (catEnabled[key] == false) return false
        val place = catPlace[key] ?: 0 // 0=all, 1=lock only, 2=home only
        return when (place) {
            1 -> catOnLockScreen || isAodMode
            2 -> !catOnLockScreen && !isAodMode
            else -> true
        }
    }

    fun setProfileDimAlpha(a: Float) {
        val clamped = a.coerceIn(0.30f, 1f)
        if (profileDimAlpha != clamped) {
            profileDimAlpha = clamped
            if (!isAodMode) alpha = profileDimAlpha
        }
    }

    fun setExpandStyle(style: Int) {
        val clamped = style.coerceIn(0, 1)
        if (expandStyle != clamped) {
            expandStyle = clamped
            render()
        }
    }

    fun setPillTheme(theme: Int) {
        val clamped = theme.coerceIn(0, 3)
        if (pillTheme != clamped) {
            pillTheme = clamped
            render()
        }
    }

    fun setUseMonetAccent(enabled: Boolean) {
        if (useMonetAccent != enabled) {
            useMonetAccent = enabled
            render()
        }
    }

    fun setRomAnimScale(scale: Float) {
        romAnimScale = scale.coerceIn(0f, 2f)
    }

    fun setPowerSaveMode(enabled: Boolean) {
        if (isPowerSaveMode != enabled) {
            isPowerSaveMode = enabled
            if (enabled) waveformView.setPlaying(false)
            render()
        }
    }

    private fun isSystemLightTheme(): Boolean {
        val mode = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
        return mode != android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    private fun getEffectiveAccentColor(fallback: Int): Int {
        if (!useMonetAccent) return fallback
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            return runCatching {
                context.getColor(android.R.color.system_accent1_500)
            }.getOrDefault(fallback)
        }
        return fallback
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration?) {
        super.onConfigurationChanged(newConfig)
        if (newConfig != null) {
            layoutDirection = newConfig.layoutDirection
        }
        render()
    }

    private var aodShiftStep = 0
    private val aodShiftRunnable = object : Runnable {
        override fun run() {
            if (!isAodMode) return
            if (visibility == View.VISIBLE) {
                val offsets = intArrayOf(0, 1, 1, 0, -1, -1, -1, 0, 1)
                val step = aodShiftStep++
                val sx = offsets[step % offsets.size] * dp(2).toFloat()
                val sy = offsets[(step + 2) % offsets.size] * dp(2).toFloat()
                container.translationX = sx
                container.translationY = sy
            }
            autoCollapseHandler.postDelayed(this, 60_000L)
        }
    }

    fun setAodMode(aod: Boolean) {
        if (isAodMode != aod) {
            isAodMode = aod
            autoCollapseHandler.removeCallbacks(aodShiftRunnable)
            if (aod) {
                isExpanded = false
                animate().cancel()
                alpha = 0f
                aodShiftRunnable.run()
                animate()
                    .alpha(0.34f)
                    .setDuration(220L)
                    .setInterpolator(SpringTokens.EASE_OUT)
                    .start()
            } else {
                stopChargingPulse()
                animate().cancel()
                alpha = profileDimAlpha
                container.translationX = 0f
                container.translationY = 0f
            }
            render()
        }
    }

    private fun animateSlideDismiss(toRight: Boolean) {
        container.animate().cancel()
        container.animate()
            .translationX(dp(if (toRight) 120 else -120).toFloat())
            .alpha(0f)
            .scaleX(0.9f)
            .scaleY(0.9f)
            .setDuration(190L)
            .setInterpolator(SpringTokens.EASE_OUT)
            .withEndAction {
                container.translationX = 0f
                container.scaleX = 1f
                container.scaleY = 1f
                container.alpha = 1f
                onDismissRequested?.invoke()
            }
            .start()
    }

    private var glowColor: Int = 0
    private val glowClearRunnable = Runnable {
        glowColor = 0
        render()
    }
    private var progressAnimator: ObjectAnimator? = null

    fun triggerEdgeGlow(color: Int) {
        if (!glowBorderEnabled) return
        autoCollapseHandler.removeCallbacks(glowClearRunnable)
        glowColor = color
        render()
        autoCollapseHandler.postDelayed(glowClearRunnable, 950L)
    }

    private fun setProgressSmooth(target: Int) {
        val clamped = target.coerceIn(0, 1000)
        progressAnimator?.cancel()
        if (abs(mediaProgressBar.progress - clamped) < 8) {
            mediaProgressBar.progress = clamped
            return
        }
        progressAnimator = ObjectAnimator.ofInt(mediaProgressBar, "progress", mediaProgressBar.progress, clamped).apply {
            duration = 280L
            interpolator = SpringTokens.EASE_OUT
            start()
        }
    }

    fun setPillScale(scale: Float) {
        val s = scale.coerceIn(0.75f, 1.35f)
        scaleX = s
        scaleY = s
    }

    fun setAppearancePrefs(
        edgePct: Int,
        widthPct: Int,
        textLines: Int,
        notch: Boolean,
        quick: Boolean,
        autoCol: Boolean,
        bouncePct: Int = springBouncePct,
        speedPct: Int = animSpeedPct,
        glowBorder: Boolean = glowBorderEnabled
    ) {
        val newEdge = edgePct.coerceIn(20, 100)
        val newWidth = widthPct.coerceIn(70, 100)
        val newLines = textLines.coerceIn(2, 8)
        if (edgeRoundingPct == newEdge && maxWidthPct == newWidth &&
            expandedInfoText.maxLines == newLines && showAsNotch == notch &&
            quickAnim == quick && autoColor == autoCol &&
            springBouncePct == bouncePct.coerceIn(0, 100) && animSpeedPct == speedPct.coerceIn(50, 150) &&
            glowBorderEnabled == glowBorder
        ) return
        edgeRoundingPct = newEdge
        maxWidthPct = newWidth
        expandedInfoText.maxLines = newLines
        showAsNotch = notch
        quickAnim = quick
        autoColor = autoCol
        springBouncePct = bouncePct.coerceIn(0, 100)
        animSpeedPct = speedPct.coerceIn(50, 150)
        glowBorderEnabled = glowBorder
        render()
    }

    fun expandIfCollapsed() {
        if (!isExpanded && cards.isNotEmpty()) {
            toggleExpanded()
        }
    }

    fun getTopCardPackage(): String? = when (val c = cards.getOrNull(currentIndex)) {
        is NowBarCard.LiveApp -> c.packageName
        is NowBarCard.Media -> c.packageName
        is NowBarCard.Call -> c.packageName
        is NowBarCard.Timer -> c.packageName
        else -> null
    }

    private fun buildMorphTransition(expanding: Boolean): TransitionSet {
        // Stagger & timing matched to MorphIslandView tokens, scaled by ROM ANIMATOR_DURATION_SCALE
        val scale = SpringTokens.durationScale(romAnimScale, animSpeedPct, isPowerSaveMode)
        val baseBounds = if (quickAnim) (if (expanding) 185L else 135L) else (if (expanding) 330L else 240L)
        val durBounds = (baseBounds * scale).toLong().coerceAtLeast(0L)
        val durFadeOut = ((if (quickAnim) 55L else 100L) * scale).toLong().coerceAtLeast(0L)
        val durFadeIn = ((if (quickAnim) 95L else 180L) * scale).toLong().coerceAtLeast(0L)
        return TransitionSet().apply {
            ordering = TransitionSet.ORDERING_TOGETHER
            addTransition(ChangeBounds().apply {
                duration = durBounds
                interpolator = if (expanding) SpringTokens.overshoot(springBouncePct, base = 0.45f, range = 1.15f) else SpringTokens.EASE_OUT
            })
            addTransition(Fade(Fade.OUT).apply {
                duration = durFadeOut
            })
            addTransition(Fade(Fade.IN).apply {
                startDelay = if (scale <= 0.05f) 0L else if (expanding) (if (quickAnim) 20L else 45L) else 15L
                duration = durFadeIn
            })
        }
    }

    fun collapse() {
        autoCollapseHandler.removeCallbacks(autoCollapseRunnable)
        closeReplyBox()
        if (isExpanded) {
            container.animate().cancel()
            TransitionManager.beginDelayedTransition(this, buildMorphTransition(false))
            isExpanded = false
            onExpandedChanged?.invoke(false)
            render()
        }
    }

    private fun openCurrentCard() {
        val card = cards.getOrNull(currentIndex) ?: return
        val (pi, key, pkg) = when (card) {
            is NowBarCard.LiveApp -> Triple(card.contentIntent, card.notifKey, card.packageName)
            is NowBarCard.Call -> Triple(card.contentIntent, card.notifKey, card.packageName)
            is NowBarCard.Media -> Triple(null, "", card.packageName)
            is NowBarCard.Timer -> Triple(null, "", card.packageName)
            else -> return
        }
        if (pi == null && key.isEmpty() && pkg.isEmpty()) return
        doHaptic(HapticFeedbackConstants.CLOCK_TICK)
        closeReplyBox()
        val handler = onOpenCardRequested
        if (handler != null) {
            handler.invoke(pi, key, pkg)
        } else if (key.isNotEmpty() || pkg.isNotEmpty()) {
            context.sendBroadcast(Intent(NowBarActions.ACTION_OPEN_LIVE_APP).apply {
                putExtra(NowBarActions.EXTRA_NOTIF_KEY, key)
                putExtra(NowBarActions.EXTRA_PACKAGE, pkg)
            })
        }
        collapse()
    }

    private fun toggleExpanded() {
        if (cards.isEmpty()) return
        val expanding = !isExpanded
        if (!expanding) {
            closeReplyBox()
        }
        container.animate().cancel()
        TransitionManager.beginDelayedTransition(this, buildMorphTransition(expanding))
        isExpanded = expanding
        onExpandedChanged?.invoke(expanding)
        scheduleAutoCollapseIfExpanded()
        render()
        if (expanding) {
            val scale = SpringTokens.durationScale(romAnimScale, animSpeedPct, isPowerSaveMode)
            if (scale > 0f) {
                // #1 Dynamic Menu decoupled axis reveal: width leads height slightly.
                runCatching {
                    container.scaleX = 0.90f
                    container.scaleY = 0.86f
                    val widthDur = (195L * scale).toLong().coerceAtLeast(1L)
                    val heightDur = (255L * scale).toLong().coerceAtLeast(1L)
                    val sxAnim = android.animation.ObjectAnimator.ofFloat(container, View.SCALE_X, 0.90f, 1f).apply {
                        duration = widthDur
                        interpolator = SpringTokens.EASE_WIDTH_LEAD
                    }
                    val syAnim = android.animation.ObjectAnimator.ofFloat(container, View.SCALE_Y, 0.86f, 1f).apply {
                        duration = heightDur
                        startDelay = (22L * scale).toLong()
                        interpolator = SpringTokens.EASE_HEIGHT_TRAIL
                    }
                    sxAnim.start()
                    syAnim.start()
                }
            }
            val ctrlDur = (210L * scale).toLong().coerceAtLeast(0L)
            controlsRow.animate().cancel()
            controlsRow.translationY = dp(8).toFloat()
            controlsRow.animate()
                .translationY(0f)
                .setStartDelay((55L * scale).toLong())
                .setDuration(ctrlDur)
                .setInterpolator(SpringTokens.EASE_OUT)
                .start()
        }
    }

    private fun setOdometerText(tv: TextView, newText: String) {
        if (tv.text?.toString() == newText) return
        val scale = SpringTokens.durationScale(romAnimScale, animSpeedPct, isPowerSaveMode)
        if (scale <= 0f || tv.visibility != View.VISIBLE || tv.width == 0) {
            tv.text = newText
            return
        }
        runCatching {
            val dur = (110L * scale).toLong().coerceAtLeast(1L)
            val shift = dp(6).toFloat()
            tv.animate().cancel()
            tv.animate()
                .translationY(-shift)
                .alpha(0f)
                .setDuration(dur)
                .setInterpolator(SpringTokens.EASE_ACCEL_OUT)
                .withEndAction {
                    tv.text = newText
                    tv.translationY = shift
                    tv.animate()
                        .translationY(0f)
                        .alpha(1f)
                        .setDuration((160L * scale).toLong().coerceAtLeast(1L))
                        .setInterpolator(SpringTokens.EASE_OUT)
                        .start()
                }
                .start()
        }.onFailure { tv.text = newText }
    }

    private val replySuccessRunnable = Runnable {
        replySendBtn.showSuccess(autoResetAfterMs = 900L)
    }
    private val replyCloseRunnable = Runnable {
        replySendBtn.reset()
        replySendBtn.isEnabled = true
        closeReplyBox()
        scheduleAutoCollapseIfExpanded()
    }

    fun closeReplyBox() {
        replyInput.removeCallbacks(replySuccessRunnable)
        replyInput.removeCallbacks(replyCloseRunnable)
        if (replyRow.visibility == View.VISIBLE || quickRepliesRow.visibility == View.VISIBLE) {
            replyRow.visibility = View.GONE
            quickRepliesRow.visibility = View.GONE
            replyInput.setText("")
            replySendBtn.reset()
            replySendBtn.isEnabled = true
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(replyInput.windowToken, 0)
            onFocusRequested?.invoke(false)
            scheduleAutoCollapseIfExpanded()
        }
    }

    private fun dispatchReply(notifKey: String, txt: String) {
        if (txt.isEmpty() || replySendBtn.getState() != LoadingSuccessPillView.State.IDLE) return
        replyInput.removeCallbacks(replySuccessRunnable)
        replyInput.removeCallbacks(replyCloseRunnable)
        replySendBtn.isEnabled = false
        replySendBtn.startLoading()
        context.sendBroadcast(Intent(NowBarActions.ACTION_REPLY_LIVE_APP).apply {
            putExtra(NowBarActions.EXTRA_NOTIF_KEY, notifKey)
            putExtra(NowBarActions.EXTRA_REPLY_TEXT, txt)
        })
        replyInput.postDelayed(replySuccessRunnable, 280L)
        replyInput.postDelayed(replyCloseRunnable, 1050L)
    }

    private fun openReplyBox(notifKey: String) {
        activeReplyNotifKey = notifKey
        onFocusRequested?.invoke(true)
        replySendBtn.reset()
        replySendBtn.isEnabled = true
        quickRepliesRow.removeAllViews()
        val presets = listOf("تمام", "ثواني", "مشغول", "هكلمك")
        for (p in presets) {
            val chip = TextView(context).apply {
                text = p
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setPadding(dp(10), dp(5), dp(10), dp(5))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#24FFFFFF"))
                    cornerRadius = dp(14).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = dp(3)
                    marginEnd = dp(3)
                }
                setOnClickListener {
                    dispatchReply(activeReplyNotifKey, p)
                }
            }
            quickRepliesRow.addView(chip)
        }
        quickRepliesRow.visibility = View.VISIBLE
        replyRow.visibility = View.VISIBLE
        replyInput.requestFocus()
        replyInput.postDelayed({
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(replyInput, InputMethodManager.SHOW_IMPLICIT)
        }, 120L)
        replySendBtn.setOnClickListener {
            val txt = replyInput.text?.toString()?.trim().orEmpty()
            dispatchReply(activeReplyNotifKey, txt)
        }
    }

    private fun scheduleAutoCollapseIfExpanded() {
        autoCollapseHandler.removeCallbacks(autoCollapseRunnable)
        if (isExpanded && replyRow.visibility != View.VISIBLE) {
            if (autoCollapseDelayMs > 0L) autoCollapseHandler.postDelayed(autoCollapseRunnable, autoCollapseDelayMs)
        }
    }

    // Combined Horizontal Swap + Pull & Merge for satellite capsules (splitPill / splitPill2).
    private fun animateSatelliteSwap(dot: View, targetIndex: Int) {
        val scale = SpringTokens.durationScale(romAnimScale, animSpeedPct, isPowerSaveMode)
        val outMs = (130L * scale).toLong().coerceAtLeast(0L)
        val inMs = (220L * scale).toLong().coerceAtLeast(0L)
        val shift = dp(18).toFloat()

        dot.animate().cancel()
        compactRow.animate().cancel()
        container.animate().cancel()

        val isRtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
        val pullSign = if (dot === splitPill2) {
            if (isRtl) 1f else -1f
        } else {
            if (isRtl) -1f else 1f
        }
        val pullDist = pullSign * if (dot === splitPill2) dp(74).toFloat() else dp(36).toFloat()
        val dirShift = if (isRtl) -shift else shift
        dot.animate()
            .translationX(pullDist)
            .scaleX(0.75f)
            .scaleY(0.75f)
            .alpha(0f)
            .setDuration(outMs)
            .setInterpolator(SpringTokens.EASE_DROP)
            .start()
        container.animate()
            .scaleX(1.045f)
            .scaleY(1.045f)
            .setDuration(outMs)
            .setInterpolator(SpringTokens.EASE_OUT)
            .start()
        compactRow.animate()
            .translationX(dirShift)
            .alpha(0f)
            .setDuration(outMs)
            .setInterpolator(SpringTokens.EASE_OUT)
            .withEndAction {
                currentIndex = targetIndex.coerceIn(0, (cards.size - 1).coerceAtLeast(0))
                render()
                compactRow.translationX = -dirShift
                compactRow.alpha = 0f
                compactRow.animate()
                    .translationX(0f)
                    .alpha(1f)
                    .setDuration(inMs)
                    .setInterpolator(SpringTokens.EASE_OUT)
                    .start()
                container.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(inMs)
                    .setInterpolator(SpringTokens.overshoot(springBouncePct, base = 0.35f, range = 0.65f))
                    .start()
                dot.translationX = -pullSign * dp(10).toFloat()
                dot.scaleX = 0.55f
                dot.scaleY = 0.55f
                dot.alpha = 0f
                dot.animate()
                    .translationX(0f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(inMs)
                    .setInterpolator(SpringTokens.overshoot(springBouncePct, base = 0.40f, range = 0.70f))
                    .start()
            }
            .start()
    }

    private fun animateCardSwitch(forward: Boolean) {
        val scale = SpringTokens.durationScale(romAnimScale, animSpeedPct, isPowerSaveMode)
        val outMs = (100L * scale).toLong().coerceAtLeast(0L)
        val inMs = (190L * scale).toLong().coerceAtLeast(0L)
        val shift = dp(if (forward) -14 else 14).toFloat()
        container.animate().cancel()
        compactRow.animate().cancel()
        compactRow.animate()
            .translationY(shift)
            .alpha(0f)
            .setDuration(outMs)
            .setInterpolator(SpringTokens.EASE_OUT)
            .withEndAction {
                render()
                compactRow.translationY = -shift
                compactRow.alpha = 0f
                compactRow.animate()
                    .translationY(0f)
                    .alpha(1f)
                    .setDuration(inMs)
                    .setInterpolator(SpringTokens.EASE_OUT)
                    .start()
                if (stackPeek.visibility == View.VISIBLE) {
                    stackPeek.animate().cancel()
                    stackPeek.scaleX = 0.95f
                    stackPeek.translationY = dp(3).toFloat()
                    stackPeek.animate()
                        .scaleX(1f)
                        .translationY(0f)
                        .setDuration(inMs)
                        .setInterpolator(SpringTokens.EASE_OUT)
                        .start()
                }
            }
            .start()
    }

    private fun playChargingPop() {
        val scale = SpringTokens.durationScale(romAnimScale, animSpeedPct, isPowerSaveMode)
        val popMs = (280L * scale).toLong().coerceAtLeast(0L)
        val badgeMs = (340L * scale).toLong().coerceAtLeast(0L)
        container.animate().cancel()
        iconBadge.animate().cancel()
        container.scaleX = 0.90f
        container.scaleY = 0.90f
        container.alpha = 0.8f
        container.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(popMs)
            .setInterpolator(SpringTokens.pop(SpringTokens.POP_CARD))
            .start()
        iconBadge.scaleX = 1.22f
        iconBadge.scaleY = 1.22f
        iconBadge.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(badgeMs)
            .setInterpolator(SpringTokens.pop(SpringTokens.POP_BADGE))
            .start()
    }

    private fun render() {
        if (!allowedVisible || (cards.isEmpty() && (!alwaysShowPill || isAodMode))) {
            waveformView.setPlaying(false)
            aodMetricsRow.visibility = View.GONE
            visibility = View.GONE
            return
        }
        if (isAodMode) {
            val charging = cards.indexOfFirst { it is NowBarCard.Charging }
            if (charging >= 0) currentIndex = charging
        } else if (cards.isNotEmpty()) {
            val cur = cards.getOrNull(currentIndex)
            if (cur == null || !isCardAllowed(cur)) {
                val nextAllowed = cards.indexOfFirst { isCardAllowed(it) }
                if (nextAllowed >= 0) {
                    currentIndex = nextAllowed
                } else if (!alwaysShowPill) {
                    waveformView.setPlaying(false)
                    aodMetricsRow.visibility = View.GONE
                    visibility = View.GONE
                    return
                }
            }
        }
        if (cards.isEmpty()) {
            waveformView.setPlaying(false)
            visibility = View.VISIBLE
            compactRow.visibility = View.GONE
            expandedSection.visibility = View.GONE
            stackPeek.visibility = View.GONE
            stackPeek2.visibility = View.GONE
            splitPill.visibility = View.GONE
            splitPill2.visibility = View.GONE
            container.minimumWidth = dp(104)
            container.minimumHeight = dp(26)
            container.setPadding(0, 0, 0, 0)
            container.background = createPillBackground(false, Color.BLACK)
            return
        }
        compactRow.visibility = View.VISIBLE
        container.minimumHeight = if (!isExpanded && !miniMode && !isAodMode) dp(54) else 0
        val wasGone = visibility != View.VISIBLE
        visibility = View.VISIBLE
        if (wasGone) {
            container.alpha = 1f
            container.translationY = 0f
            container.scaleX = 1f
            container.scaleY = 1f
        }
        val card = cards[currentIndex]
        if (card !is NowBarCard.Charging || !isAodMode) {
            aodMetricsRow.visibility = View.GONE
        }
        if (card !is NowBarCard.Charging && cards.none { it is NowBarCard.Charging }) {
            wasChargingActive = false
        }

        val isSlimMini = miniMode && !isExpanded && !isAodMode
        val expandedWidthDp = (292 * maxWidthPct / 100f).toInt().coerceIn(210, 320)
        val miniWidthDp = when (miniSizeMode) {
            0 -> 144
            2 -> 216
            else -> 168
        }
        val miniMaxTextDp = when (miniSizeMode) {
            0 -> 108
            2 -> 170
            else -> 132
        }
        container.minimumWidth = dp(if (isExpanded) expandedWidthDp else if (isSlimMini) 96 else 232)
        if (isSlimMini) {
            container.minimumHeight = dp(32)
            container.setPadding(dp(10), dp(4), dp(12), dp(4))
            // Use DIP-based text size inside miniMode so large ROM fontScale never collides with status bar icons
            compactTitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
            compactTitle.typeface = android.graphics.Typeface.DEFAULT_BOLD
            compactTitle.fontFeatureSettings = "tnum"
            compactTitle.maxWidth = dp(miniMaxTextDp)
        } else {
            container.setPadding(dp(15), dp(if (isExpanded) 22 else 8), dp(15), dp(if (isExpanded) 10 else 8))
            compactTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            compactTitle.typeface = android.graphics.Typeface.DEFAULT_BOLD
            compactTitle.fontFeatureSettings = "tnum"
            compactSub.fontFeatureSettings = "tnum"
            compactTitle.maxWidth = dp(176)
            compactSub.maxWidth = dp(176)
        }
        val followLight = false
        compactTitle.setTextColor(if (followLight) Color.parseColor("#14161D") else Color.WHITE)
        compactSub.setTextColor(if (followLight) Color.parseColor("#B314161D") else Color.parseColor("#B3FFFFFF"))
        expandedInfoText.setTextColor(if (followLight) Color.parseColor("#E614161D") else Color.parseColor("#E6FFFFFF"))
        val isSysEventTop = card is NowBarCard.SystemEvent
        val showPeek1 = !isExpanded && !isSlimMini && !isSysEventTop && cards.size > 1
        val showPeek2 = !isExpanded && !isSlimMini && !isSysEventTop && cards.size > 2
        stackPeek.visibility = if (showPeek1) View.VISIBLE else View.GONE
        stackPeek2.visibility = if (showPeek2) View.VISIBLE else View.GONE
        if (showPeek1) {
            val nextCard = cards.getOrNull((currentIndex + 1) % cards.size)
            (stackPeek.background as? GradientDrawable)?.setColor(cardPeekBaseColor(nextCard))
            stackPeek.alpha = 0.80f
            stackPeek.scaleX = 0.96f
        }
        if (showPeek2) {
            val nextCard2 = cards.getOrNull((currentIndex + 2) % cards.size)
            (stackPeek2.background as? GradientDrawable)?.setColor(cardPeekBaseColor(nextCard2))
            stackPeek2.alpha = 0.48f
            stackPeek2.scaleX = 0.91f
        }
        (pillRow.layoutParams as? LayoutParams)?.let { lp ->
            val targetBottom = dp(if (showPeek2) 14 else if (showPeek1) 8 else 2)
            if (lp.bottomMargin != targetBottom) {
                lp.bottomMargin = targetBottom
                pillRow.layoutParams = lp
            }
        }
        dotsIndicator.visibility = View.GONE
        val showSplit = isSlimMini && !isExpanded && !isAodMode && !isSysEventTop && cards.size > 1
        if (splitPillEnabled && showSplit) {
            val sec1 = cards[(currentIndex + 1) % cards.size]
            bindSatelliteIcon(splitPillIcon, sec1)
            splitPill.background = createSatelliteBackground(cardBrandColor(sec1))
            if (splitPill.visibility != View.VISIBLE) {
                splitPill.visibility = View.VISIBLE
                splitPill.scaleX = 0.3f
                splitPill.scaleY = 0.3f
                splitPill.alpha = 0f
                springView(splitPill, androidx.dynamicanimation.animation.DynamicAnimation.SCALE_X, 1f, 260f, 0.65f)
                springView(splitPill, androidx.dynamicanimation.animation.DynamicAnimation.SCALE_Y, 1f, 260f, 0.65f)
                springView(splitPill, androidx.dynamicanimation.animation.DynamicAnimation.ALPHA, 1f, 320f, 0.85f)
            }
            if (cards.size >= 3) {
                if (cards.size == 3) {
                    val sec2 = cards[(currentIndex + 2) % cards.size]
                    splitPill2Count.visibility = View.GONE
                    splitPill2Icon.visibility = View.VISIBLE
                    bindSatelliteIcon(splitPill2Icon, sec2)
                    splitPill2.background = createSatelliteBackground(cardBrandColor(sec2))
                } else {
                    splitPill2Icon.visibility = View.GONE
                    splitPill2Count.visibility = View.VISIBLE
                    splitPill2Count.text = "+${cards.size - 2}"
                    splitPill2.background = createSatelliteBackground(Color.parseColor("#38BDF8"))
                }
                if (splitPill2.visibility != View.VISIBLE) {
                    splitPill2.visibility = View.VISIBLE
                    splitPill2.scaleX = 0.3f
                    splitPill2.scaleY = 0.3f
                    splitPill2.alpha = 0f
                    springView(splitPill2, androidx.dynamicanimation.animation.DynamicAnimation.SCALE_X, 1f, 260f, 0.65f)
                    springView(splitPill2, androidx.dynamicanimation.animation.DynamicAnimation.SCALE_Y, 1f, 260f, 0.65f)
                    springView(splitPill2, androidx.dynamicanimation.animation.DynamicAnimation.ALPHA, 1f, 320f, 0.85f)
                }
            } else {
                splitPill2.visibility = View.GONE
            }
        } else {
            splitPill.visibility = View.GONE
            splitPill2.visibility = View.GONE
        }
        verticalDots.visibility = View.GONE
        // Slim bottom progress bar for collapsed Media / Charging cards
        if (!isExpanded && !isSlimMini && card is NowBarCard.Media && card.durationMs > 0L) {
            miniProgressBar.progress = ((card.positionMs * 100L) / card.durationMs).toInt().coerceIn(0, 100)
            miniProgressBar.progressTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#34D17A"))
            miniProgressBar.visibility = View.VISIBLE
        } else if (!isExpanded && !isSlimMini && card is NowBarCard.Charging) {
            miniProgressBar.progress = card.level.coerceIn(0, 100)
            miniProgressBar.progressTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#34C759"))
            miniProgressBar.visibility = View.VISIBLE
        } else {
            miniProgressBar.visibility = View.GONE
        }

        autoCollapseHandler.removeCallbacks(callTickRunnable)
        if (card !is NowBarCard.LiveApp && !unlockAnimActive) {
            privacyLockIcon.visibility = View.GONE
        }
        when (card) {
            is NowBarCard.SystemEvent -> {
                artView.visibility = View.GONE
                iconBadge.visibility = View.VISIBLE
                val badgeDrawable = when (card.iconType) {
                    "cam" -> NowBarIcons.cameraDot(Color.parseColor("#34D17A"))
                    "bt" -> NowBarIcons.bluetooth(Color.parseColor("#0A84FF"))
                    else -> NowBarIcons.bell(Color.parseColor("#FFD60A"))
                }
                iconBadge.setImageDrawable(badgeDrawable)
                waveformView.setPlaying(false)
                waveformView.visibility = View.GONE
                quickPlayBtn.visibility = View.GONE
                mediaProgressRow.visibility = View.GONE
                val sysColor = when (card.iconType) {
                    "bt", "headset" -> Color.parseColor("#0A84FF")
                    "battery_low" -> Color.parseColor("#FF453A")
                    "ringer" -> Color.parseColor("#FF9F0A")
                    else -> Color.parseColor("#38BDF8")
                }
                container.background = createPillBackground(isExpanded, sysColor)
                compactTitle.text = card.title
                compactSub.text = ""
                // Always slim 1-line pill for SystemEvent so it never covers status bar/prayer widgets
                compactSub.visibility = View.GONE
                dotsIndicator.setPadding(dp(10), 0, dp(2), 0)
                expandedInfoText.visibility = View.GONE
                controlsRow.removeAllViews()
            }

            is NowBarCard.Call -> {
                val bmp = card.iconBytes?.let {
                    runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull()
                }
                if (bmp != null) {
                    val iconSize = dp(if (isExpanded) 42 else if (isSlimMini) 22 else 30)
                    artView.layoutParams = (artView.layoutParams as LinearLayout.LayoutParams).apply {
                        width = iconSize
                        height = iconSize
                        marginEnd = dp(if (isSlimMini) 6 else 10)
                    }
                    artView.setImageBitmap(bmp)
                    artView.visibility = View.VISIBLE
                    iconBadge.visibility = View.GONE
                } else {
                    artView.visibility = View.GONE
                    iconBadge.visibility = View.VISIBLE
                    iconBadge.setImageDrawable(NowBarIcons.bolt(Color.parseColor("#30D158")))
                }
                waveformView.setAccentColor(Color.parseColor("#30D158"))
                waveformView.setPlaying(true)
                waveformView.visibility = View.VISIBLE
                quickPlayBtn.visibility = View.GONE
                mediaProgressRow.visibility = View.GONE
                container.background = createPillBackground(isExpanded, Color.parseColor("#FF12261A"))

                val elapsedSec = ((System.currentTimeMillis() - card.startTimeMs) / 1000L).coerceAtLeast(0L)
                val mm = elapsedSec / 60L
                val ss = elapsedSec % 60L
                val timerStr = String.format("%02d:%02d", mm, ss)

                compactTitle.text = if (isSlimMini) timerStr else card.callerName
                compactSub.text = if (isExpanded) "${card.statusText} • $timerStr" else timerStr
                compactSub.visibility = if (isSlimMini) View.GONE else View.VISIBLE

                expandedInfoText.visibility = View.GONE

                controlsRow.removeAllViews()
                val sameCall = sameAppIndices(card.packageName)
                if (sameCall.size > 1) {
                    controlsRow.addView(createTextChip("‹") {
                        closeReplyBox()
                        stepSameApp(sameCall, false)
                    })
                }
                controlsRow.addView(createTextChip("فتح المكالمة") {
                    closeReplyBox()
                    val handler = onOpenCardRequested
                    if (handler != null) {
                        handler.invoke(card.contentIntent, card.notifKey, card.packageName)
                    } else {
                        context.sendBroadcast(Intent(NowBarActions.ACTION_OPEN_LIVE_APP).apply {
                            putExtra(NowBarActions.EXTRA_NOTIF_KEY, card.notifKey)
                            putExtra(NowBarActions.EXTRA_PACKAGE, card.packageName)
                        })
                    }
                    collapse()
                })
                if (sameCall.size > 1) {
                    controlsRow.addView(createTextChip("›") {
                        closeReplyBox()
                        stepSameApp(sameCall, true)
                    })
                }
                autoCollapseHandler.postDelayed(callTickRunnable, 1000L)
            }
            is NowBarCard.Media -> {
                val bmp = decodeCachedBitmap(card.artBytes)
                if (bmp != null) {
                    val artSize = dp(if (isExpanded) 58 else 34)
                    artView.layoutParams = (artView.layoutParams as LinearLayout.LayoutParams).apply {
                        width = artSize
                        height = artSize
                        marginEnd = dp(10)
                    }
                    artView.setImageBitmap(bmp)
                    artView.visibility = View.VISIBLE
                    iconBadge.visibility = View.GONE
                    val accent = getCachedAccent(card.artBytes, bmp)
                    waveformView.setAccentColor(accent)
                    container.background = createMediaGradientBackground(isExpanded, accent)
                } else {
                    artView.visibility = View.GONE
                    iconBadge.visibility = View.VISIBLE
                    iconBadge.setImageDrawable(NowBarIcons.musicNote())
                    waveformView.setAccentColor(Color.parseColor("#4ECCA3"))
                    container.background = createPillBackground(isExpanded, Color.parseColor("#FF14161D"))
                }

                compactTitle.text = card.title.ifBlank { "Media Playing" }
                compactSub.text = card.artist.ifBlank { card.packageName }
                compactSub.visibility = View.VISIBLE
                waveformView.visibility = View.VISIBLE
                waveformView.setPlaying(card.isPlaying && !isPowerSaveMode && !isAodMode)
                quickPlayBtn.setImageDrawable(if (card.isPlaying) NowBarIcons.pause() else NowBarIcons.play())
                quickPlayBtn.visibility = if (isExpanded) View.GONE else View.VISIBLE
                expandedInfoText.visibility = View.GONE
                if (card.durationMs > 0L) {
                    mediaProgressBar.isEnabled = true
                    if (!isSeekingMedia) {
                        val ratio = ((card.positionMs.toDouble() / card.durationMs.toDouble()) * 1000.0).toInt().coerceIn(0, 1000)
                        setProgressSmooth(ratio)
                        mediaTimeText.text = "${formatMs(card.positionMs)} / ${formatMs(card.durationMs)}"
                    }
                    mediaProgressRow.visibility = View.VISIBLE
                } else {
                    mediaProgressRow.visibility = View.GONE
                }
                buildMediaControls(card)
            }

            is NowBarCard.Timer -> {
                artView.visibility = View.GONE
                iconBadge.visibility = View.VISIBLE
                iconBadge.setImageDrawable(NowBarIcons.timer())
                waveformView.setPlaying(false)
                waveformView.visibility = View.GONE
                quickPlayBtn.visibility = View.GONE
                expandedInfoText.visibility = View.GONE
                mediaProgressRow.visibility = View.GONE
                container.background = createPillBackground(isExpanded, Color.parseColor("#FF241B12"))
                setOdometerText(compactTitle, card.remainingText.ifBlank { "00:00" })
                compactSub.text = card.label.ifBlank { "Timer" }
                compactSub.visibility = if (isSlimMini) View.GONE else View.VISIBLE
                buildOpenAppControl(card.packageName, "Open Clock")
            }

            is NowBarCard.Charging -> {
                artView.visibility = View.GONE
                iconBadge.visibility = View.VISIBLE
                val tempVal = Regex("""[\d.]+""").find(card.tempText)?.value?.toFloatOrNull() ?: 0f
                val wattVal = Regex("""[\d.]+""").find(card.wattText)?.value?.toFloatOrNull() ?: 0f
                val voltVal = Regex("""[\d.]+""").find(card.voltageText)?.value?.toFloatOrNull() ?: 0f
                val isHot = tempVal >= 42f
                val batColor = Color.parseColor(
                    when {
                        isHot -> "#FF453A"
                        card.level < 20 -> "#FF453A"
                        card.level < 50 -> "#FF9F0A"
                        card.level < 80 -> "#30D158"
                        else -> "#34D399"
                    }
                )
                val wColor = Color.parseColor(
                    when {
                        wattVal >= 30f -> "#FACC15"
                        wattVal >= 20f -> "#30D158"
                        wattVal >= 10f -> "#38BDF8"
                        else -> "#94A3B8"
                    }
                )
                val vColor = Color.parseColor(if (voltVal >= 4.45f) "#F97316" else "#60A5FA")
                val tColor = Color.parseColor(
                    when {
                        tempVal >= 42f -> "#FF453A"
                        tempVal >= 37f -> "#FBBF24"
                        tempVal >= 32f -> "#86EFAC"
                        else -> "#67E8F9"
                    }
                )
                if (isAodMode) {
                    iconBadge.setImageDrawable(createChargingRingDrawable(card.level, batColor))
                    iconBadge.layoutParams = (iconBadge.layoutParams as LinearLayout.LayoutParams).apply {
                        width = dp(34)
                        height = dp(34)
                    }
                    setOdometerText(aodWattChip, card.wattText.ifBlank { "—" })
                    setOdometerText(aodVoltChip, card.voltageText.ifBlank { "—" })
                    setOdometerText(aodTempChip, card.tempText.ifBlank { "—" })
                    applyAodChipColor(aodWattChip, wColor, isHot = false)
                    applyAodChipColor(aodVoltChip, vColor, isHot = false)
                    applyAodChipColor(aodTempChip, tColor, isHot = isHot)
                    if (isHot && !lastAodWasHot) {
                        runCatching {
                            val d = dp(3).toFloat()
                            android.animation.ObjectAnimator.ofFloat(aodTempChip, View.TRANSLATION_X, 0f, -d, d, -d * 0.6f, d * 0.6f, 0f).apply {
                                duration = 380L
                                start()
                            }
                        }
                    }
                    lastAodWasHot = isHot
                    val pulseDur = when {
                        wattVal >= 30f -> 900L
                        wattVal >= 20f -> 1350L
                        wattVal >= 10f -> 2100L
                        else -> 3200L
                    }
                    startChargingPulse(pulseDur)
                    aodMetricsRow.visibility = View.VISIBLE
                } else {
                    stopChargingPulse()
                    lastAodWasHot = false
                    aodMetricsRow.visibility = View.GONE
                    iconBadge.setImageDrawable(NowBarIcons.bolt(batColor))
                    iconBadge.layoutParams = (iconBadge.layoutParams as LinearLayout.LayoutParams).apply {
                        width = dp(24)
                        height = dp(24)
                    }
                }
                waveformView.setPlaying(false)
                waveformView.visibility = View.GONE
                quickPlayBtn.visibility = View.GONE
                val radius = currentCornerRadiusPx(isExpanded)
                if (isExpanded) {
                    container.background = createPillBackground(true, batColor)
                    mediaProgressBar.isEnabled = false
                    setProgressSmooth(card.level * 10)
                    mediaTimeText.text = "${card.level}%"
                    mediaProgressRow.visibility = View.VISIBLE
                } else if (isAodMode) {
                    val ringStroke = (batColor and 0x00FFFFFF) or (0x88 shl 24)
                    container.background = GradientDrawable().apply {
                        setColor(Color.BLACK)
                        cornerRadius = radius
                        setStroke(dp(1), ringStroke)
                    }
                    mediaProgressRow.visibility = View.GONE
                } else {
                    container.background = createChargingProgressBackground(card.level, radius)
                    mediaProgressRow.visibility = View.GONE
                }
                val compactMetrics = listOf(card.wattText, card.timeLeftText).filter { it.isNotBlank() }.joinToString(" · ")
                compactTitle.text = "${card.level}% ${card.statusText}"
                compactSub.text = if (isExpanded) "تفاصيل الشحن" else if (isAodMode) card.timeLeftText.ifBlank { if (card.isFastCharging) "Fast Charge" else "Charging" } else compactMetrics.ifBlank { "Battery" }
                compactSub.visibility = View.VISIBLE

                val metricsLine = listOf(
                    card.wattText,
                    card.voltageText,
                    card.currentMaText,
                    card.tempText
                ).filter { it.isNotBlank() }.joinToString(" • ")
                val fullDetails = listOf(metricsLine, card.timeLeftText)
                    .filter { it.isNotBlank() }
                    .joinToString("\n")
                expandedInfoText.text = fullDetails
                expandedInfoText.visibility = if (fullDetails.isNotBlank()) View.VISIBLE else View.GONE

                controlsRow.removeAllViews()
                if (!wasChargingActive) {
                    wasChargingActive = true
                    playChargingPop()
                }
            }

            is NowBarCard.LiveApp -> {
                val bmp = decodeCachedBitmap(card.iconBytes)
                if (bmp != null) {
                    val iconSize = dp(if (isExpanded) 42 else if (isSlimMini) 22 else 30)
                    artView.layoutParams = (artView.layoutParams as LinearLayout.LayoutParams).apply {
                        width = iconSize
                        height = iconSize
                        marginEnd = dp(if (isSlimMini) 6 else 10)
                    }
                    artView.setImageBitmap(bmp)
                    artView.visibility = View.VISIBLE
                    iconBadge.visibility = View.GONE
                    if (autoColor) {
                        val accent = getCachedAccent(card.iconBytes, bmp)
                        container.background = createMediaGradientBackground(isExpanded, accent)
                    } else {
                        container.background = createPillBackground(isExpanded, appBrandColor(card.packageName))
                    }
                } else {
                    val realIcon = getCachedAppIcon(card.packageName)
                    if (realIcon != null) {
                        val iconSize = dp(if (isExpanded) 42 else if (isSlimMini) 22 else 30)
                        artView.layoutParams = (artView.layoutParams as LinearLayout.LayoutParams).apply {
                            width = iconSize
                            height = iconSize
                            marginEnd = dp(if (isSlimMini) 6 else 10)
                        }
                        artView.setImageDrawable(realIcon)
                        artView.visibility = View.VISIBLE
                        iconBadge.visibility = View.GONE
                    } else {
                        artView.visibility = View.GONE
                        iconBadge.visibility = View.VISIBLE
                        iconBadge.setImageDrawable(NowBarIcons.bolt(Color.parseColor("#0A84FF")))
                    }
                    container.background = createPillBackground(isExpanded, appBrandColor(card.packageName))
                }

                waveformView.setPlaying(false)
                waveformView.visibility = View.GONE
                quickPlayBtn.visibility = View.GONE
                val hideForSmartPrivacy = smartPrivacyEnabled && smartPrivacyApps.contains(card.packageName)
                val maskBody = isPrivacyLocked || hideForSmartPrivacy
                val showLockInCard = (lockIconMode == 1 || lockIconMode == 2) && (isPrivacyLocked || unlockAnimActive) && !isSlimMini
                privacyLockIcon.visibility = if (showLockInCard) View.VISIBLE else View.GONE
                if (showLockInCard && isPrivacyLocked && !unlockAnimActive) {
                    privacyLockIcon.setState(AppleFaceIdView.State.LOCKED)
                }

                val prefix = when (card.categoryTag) {
                    "maps" -> "🧭 "
                    "delivery" -> "🚗 "
                    "download" -> "⬇️ "
                    "alarm" -> "⏰ "
                    else -> ""
                }
                compactTitle.text = if (maskBody) card.appName else "$prefix${card.title.ifBlank { card.appName }}"
                val relTime = formatRelativeTime(card.postedAtMs)
                val appWithTime = if (relTime.isNotEmpty()) "${card.appName} • $relTime" else card.appName
                compactSub.text = when {
                    isPrivacyLocked -> "افتح القفل لعرض الرسالة"
                    hideForSmartPrivacy -> "محتوى مخفي (خصوصية)"
                    isExpanded -> appWithTime
                    else -> card.text.ifBlank { card.appName }
                }
                compactSub.visibility = if (isSlimMini) View.GONE else View.VISIBLE

                expandedInfoText.text = when {
                    isPrivacyLocked -> "افتح القفل بالبصمة أو الوجه لعرض الرسالة والرد"
                    hideForSmartPrivacy -> "المحتوى مخفي حسب وضع الخصوصية الذكية"
                    else -> card.text.ifBlank { card.appName }
                }
                expandedInfoText.visibility = View.VISIBLE
                expandedInfoText.isClickable = true
                expandedInfoText.setOnClickListener {
                    doHaptic(HapticFeedbackConstants.CLOCK_TICK)
                    it.animate().scaleX(0.97f).scaleY(0.97f).alpha(0.75f).setDuration(80L).withEndAction {
                        it.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(110L).start()
                    }.start()
                    closeReplyBox()
                    val handler = onOpenCardRequested
                    if (handler != null) {
                        handler.invoke(card.contentIntent, card.notifKey, card.packageName)
                    } else {
                        context.sendBroadcast(Intent(NowBarActions.ACTION_OPEN_LIVE_APP).apply {
                            putExtra(NowBarActions.EXTRA_NOTIF_KEY, card.notifKey)
                            putExtra(NowBarActions.EXTRA_PACKAGE, card.packageName)
                        })
                    }
                    collapse()
                }

                if (!maskBody && card.maxProgress > 0) {
                    mediaProgressBar.isEnabled = false
                    val ratio = ((card.progress.toDouble() / card.maxProgress.toDouble()) * 1000.0).toInt().coerceIn(0, 1000)
                    setProgressSmooth(ratio)
                    val pct = (ratio / 10).coerceIn(0, 100)
                    mediaTimeText.text = "$pct%"
                    mediaProgressRow.visibility = View.VISIBLE
                } else {
                    mediaProgressRow.visibility = View.GONE
                }

                controlsRow.removeAllViews()
                val sameLive = sameAppIndices(card.packageName)
                if (sameLive.size > 1) {
                    controlsRow.addView(createTextChip("‹") {
                        closeReplyBox()
                        stepSameApp(sameLive, false)
                    })
                }
                if (card.hasReply && !isPrivacyLocked) {
                    controlsRow.addView(createTextChip("رد") {
                        autoCollapseHandler.removeCallbacks(autoCollapseRunnable)
                        openReplyBox(card.notifKey)
                    })
                }
                if (card.hasMarkRead && !isPrivacyLocked) {
                    controlsRow.addView(createTextChip("مقروء") {
                        closeReplyBox()
                        context.sendBroadcast(Intent(NowBarActions.ACTION_MARK_READ_LIVE_APP).apply {
                            putExtra(NowBarActions.EXTRA_NOTIF_KEY, card.notifKey)
                        })
                        removeCard(card.id)
                    })
                }
                if (card.otpCode.isNotBlank() && !maskBody) {
                    val otpBtn = CopyButtonPillView(context).apply {
                        idleText = card.otpCode
                        copiedText = "تم"
                        textToCopy = card.otpCode
                        pillHeightDp = 32f
                        horizontalPaddingDp = 12f
                        textSizeSp = 12f
                        onCopied = {
                            onUserInteraction?.invoke()
                            scheduleAutoCollapseIfExpanded()
                        }
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply {
                            marginStart = dp(4)
                            marginEnd = dp(4)
                        }
                    }
                    controlsRow.addView(otpBtn)
                }
                if (sameLive.size > 1) {
                    controlsRow.addView(createTextChip("›") {
                        closeReplyBox()
                        stepSameApp(sameLive, true)
                    })
                }
            }
        }

        val isHorizontalBanner = expandStyle == 1 && isExpanded && !isAodMode
        if (isHorizontalBanner) {
            compactSub.visibility = View.VISIBLE
            compactSub.isSingleLine = true
            val longSub = (compactSub.text?.length ?: 0) > 26
            compactSub.ellipsize = if (longSub) android.text.TextUtils.TruncateAt.MARQUEE else android.text.TextUtils.TruncateAt.END
            compactSub.marqueeRepeatLimit = -1
            compactSub.isSelected = longSub
            // Sleek 3-Zone horizontal Vault banner sizing.
            container.minimumWidth = (resources.displayMetrics.widthPixels * 0.92f).toInt().coerceAtLeast(dp(280))
            container.minimumHeight = dp(60)
            container.setPadding(dp(14), dp(10), dp(14), dp(10))
            // Keep smart controls & reply box accessible inside horizontal banner mode.
            expandedInfoText.visibility = View.GONE
            expandedSection.visibility = View.VISIBLE
        } else {
            // Keep maxWidthPct / collapsed 232dp intact for normal pill mode.
            container.minimumWidth = dp(if (isExpanded) expandedWidthDp else if (isSlimMini) 96 else 232)
            compactSub.isSelected = false
            compactSub.ellipsize = android.text.TextUtils.TruncateAt.END
            if (isSlimMini || (miniMode && !isExpanded)) {
                compactSub.visibility = View.GONE
            }
            expandedSection.visibility = if (isExpanded) View.VISIBLE else View.GONE
        }
    }

    private fun buildMediaControls(card: NowBarCard.Media) {
        controlsRow.removeAllViews()
        controlsRow.addView(createIconButton(NowBarIcons.prev(), false) { sendMediaCmd("prev") })
        controlsRow.addView(
            createIconButton(if (card.isPlaying) NowBarIcons.pause() else NowBarIcons.play(), true) {
                sendMediaCmd("toggle")
            }
        )
        controlsRow.addView(createIconButton(NowBarIcons.next(), false) { sendMediaCmd("next") })
    }

    private fun buildOpenAppControl(pkg: String, label: String) {
        controlsRow.removeAllViews()
        controlsRow.addView(createTextChip(label) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
            }
        })
    }

    private fun createTextChip(label: String, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(dp(16), dp(7), dp(16), dp(7))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2AFFFFFF"))
                cornerRadius = dp(20).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(6)
                marginEnd = dp(6)
            }
            setOnClickListener {
                scheduleAutoCollapseIfExpanded()
                onClick()
            }
        }
    }

    private fun createIconButton(drawable: Drawable, primary: Boolean, onClick: () -> Unit): ImageView {
        val size = dp(if (primary) 42 else 36)
        val pad = dp(if (primary) 10 else 9)
        return ImageView(context).apply {
            setImageDrawable(drawable)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                setColor(Color.parseColor(if (primary) "#3DFFFFFF" else "#20FFFFFF"))
                shape = GradientDrawable.OVAL
            }
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginStart = dp(8)
                marginEnd = dp(8)
            }
            setOnClickListener {
                scheduleAutoCollapseIfExpanded()
                onClick()
            }
        }
    }

    private fun sendMediaCmd(cmd: String) {
        val intent = Intent(NowBarActions.ACTION_MEDIA_CONTROL).apply {
            putExtra(NowBarActions.EXTRA_CMD, cmd)
        }
        context.sendBroadcast(intent)
    }

    private fun bindSatelliteIcon(target: android.widget.ImageView, sec: NowBarCard) {
        val secBytes = when (sec) {
            is NowBarCard.Media -> sec.artBytes
            is NowBarCard.Call -> sec.iconBytes
            is NowBarCard.LiveApp -> sec.iconBytes
            else -> null
        }
        val bmp = secBytes?.let { runCatching { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull() }
        if (bmp != null) {
            target.setImageBitmap(bmp)
        } else {
            target.setImageDrawable(when (sec) {
                is NowBarCard.Media -> NowBarIcons.musicNote()
                is NowBarCard.Timer -> NowBarIcons.timer()
                is NowBarCard.Charging -> NowBarIcons.bolt()
                else -> NowBarIcons.bell()
            })
        }
    }

    private val activeSprings = java.util.WeakHashMap<View, MutableMap<String, androidx.dynamicanimation.animation.SpringAnimation>>()

    private fun springView(
        view: View,
        prop: androidx.dynamicanimation.animation.DynamicAnimation.ViewProperty,
        target: Float,
        stiffness: Float = SpringTokens.DEFAULT_STIFFNESS,
        damping: Float = SpringTokens.DEFAULT_DAMPING
    ) {
        if (isPowerSaveMode || romAnimScale <= 0.05f) {
            runCatching { prop.setValue(view, target) }
            return
        }
        view.post {
            try {
                val key = prop.toString()
                val map = activeSprings.getOrPut(view) { mutableMapOf() }
                map.remove(key)?.cancel()
                val sf = SpringTokens.speedFactor(animSpeedPct)
                val scaledStiffness = (stiffness / (sf * sf)).coerceIn(80f, 1200f)
                val anim = androidx.dynamicanimation.animation.SpringAnimation(view, prop, target).apply {
                    spring.stiffness = scaledStiffness
                    spring.dampingRatio = damping
                }
                map[key] = anim
                anim.start()
            } catch (_: Throwable) {
                runCatching { prop.setValue(view, target) }
            }
        }
    }

    private fun appBrandColor(pkg: String): Int = when {
        pkg.contains("whatsapp", ignoreCase = true) -> Color.parseColor("#25D366")
        pkg.contains("telegram", ignoreCase = true) -> Color.parseColor("#229ED9")
        pkg.contains("spotify", ignoreCase = true) -> Color.parseColor("#1DB954")
        pkg.contains("youtube", ignoreCase = true) -> Color.parseColor("#FF3B30")
        pkg.contains("instagram", ignoreCase = true) -> Color.parseColor("#E1306C")
        pkg.contains("facebook", ignoreCase = true) || pkg.contains("orca", ignoreCase = true) -> Color.parseColor("#1877F2")
        pkg.contains("twitter", ignoreCase = true) || pkg.contains("android.x", ignoreCase = true) -> Color.parseColor("#38BDF8")
        pkg.contains("uber", ignoreCase = true) || pkg.contains("maps", ignoreCase = true) -> Color.parseColor("#0EA5E9")
        else -> Color.parseColor("#181A24")
    }

    private fun createPillBackground(expanded: Boolean, color: Int): android.graphics.drawable.Drawable {
        val baseRadius = currentCornerRadiusPx(expanded)
        // Keep AOD pure #000000 AMOLED for burn-in safety and battery life.
        if (isAodMode) {
            return GradientDrawable().apply {
                setColor(Color.BLACK)
                cornerRadius = baseRadius
                setStroke(dp(1), Color.parseColor("#1EFFFFFF"))
            }
        }
        // Unified per-app tinted frosted glass + 1dp top specular rim across Home, Expanded, and Lock Screen.
        val tint = if (color == 0 || color == Color.BLACK) Color.parseColor("#181A24") else color
        val topTint = Color.argb(
            205,
            (Color.red(tint) * 0.55f + 16f).toInt().coerceAtMost(255),
            (Color.green(tint) * 0.55f + 16f).toInt().coerceAtMost(255),
            (Color.blue(tint) * 0.55f + 20f).toInt().coerceAtMost(255)
        )
        val bottomTint = Color.argb(
            232,
            (Color.red(tint) * 0.16f + 10f).toInt().coerceAtMost(255),
            (Color.green(tint) * 0.16f + 12f).toInt().coerceAtMost(255),
            (Color.blue(tint) * 0.18f + 16f).toInt().coerceAtMost(255)
        )
        val strokeTint = if (glowColor != 0) {
            getEffectiveAccentColor(glowColor)
        } else {
            Color.argb(120, Color.red(tint), Color.green(tint), Color.blue(tint))
        }
        val base = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(topTint, bottomTint)).apply {
            cornerRadius = baseRadius
            setStroke(dp(if (glowColor != 0) 2 else 1), strokeTint)
        }
        val specular = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#3DFFFFFF"), Color.parseColor("#0DFFFFFF"), Color.TRANSPARENT)
        ).apply {
            cornerRadius = baseRadius
        }
        return android.graphics.drawable.LayerDrawable(arrayOf(base, specular))
    }

    private fun formatRelativeTime(postedAtMs: Long): String {
        if (postedAtMs <= 0L) return ""
        val diffMin = ((System.currentTimeMillis() - postedAtMs) / 60_000L).coerceAtLeast(0L)
        return when {
            diffMin < 1L -> "الآن"
            diffMin < 60L -> "منذ ${diffMin}د"
            else -> "منذ ${diffMin / 60L}س"
        }
    }

    private fun sameAppIndices(pkg: String): List<Int> {
        if (pkg.isBlank()) return emptyList()
        return cards.mapIndexedNotNull { idx, c ->
            val p = when (c) {
                is NowBarCard.Call -> c.packageName
                is NowBarCard.LiveApp -> c.packageName
                is NowBarCard.Media -> c.packageName
                is NowBarCard.Timer -> c.packageName
                else -> ""
            }
            if (p == pkg) idx else null
        }
    }

    private fun stepSameApp(indices: List<Int>, forward: Boolean) {
        if (indices.size <= 1) return
        val pos = indices.indexOf(currentIndex).coerceAtLeast(0)
        currentIndex = indices[(pos + if (forward) 1 else -1 + indices.size) % indices.size]
        animateCardSwitch(forward)
    }

    private fun cardBrandColor(card: NowBarCard): Int = when (card) {
        is NowBarCard.Call -> Color.parseColor("#34C759")
        is NowBarCard.Charging -> Color.parseColor("#30D158")
        is NowBarCard.Timer -> Color.parseColor("#FF9F0A")
        is NowBarCard.Media -> appBrandColor(card.packageName).takeIf { it != Color.parseColor("#181A24") } ?: Color.parseColor("#8B5CF6")
        is NowBarCard.LiveApp -> appBrandColor(card.packageName)
        is NowBarCard.SystemEvent -> when (card.iconType) {
            "bt", "headset" -> Color.parseColor("#0A84FF")
            "battery_low" -> Color.parseColor("#FF453A")
            "ringer" -> Color.parseColor("#FF9F0A")
            else -> Color.parseColor("#38BDF8")
        }
    }

    private fun createSatelliteBackground(tint: Int): android.graphics.drawable.Drawable {
        val top = Color.argb(205, (Color.red(tint) * 0.5f + 16f).toInt().coerceAtMost(255), (Color.green(tint) * 0.5f + 16f).toInt().coerceAtMost(255), (Color.blue(tint) * 0.5f + 20f).toInt().coerceAtMost(255))
        val bot = Color.argb(232, (Color.red(tint) * 0.16f + 10f).toInt().coerceAtMost(255), (Color.green(tint) * 0.16f + 12f).toInt().coerceAtMost(255), (Color.blue(tint) * 0.18f + 16f).toInt().coerceAtMost(255))
        val stroke = Color.argb(128, Color.red(tint), Color.green(tint), Color.blue(tint))
        val base = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(top, bot)).apply {
            shape = GradientDrawable.OVAL
            setStroke(dp(1), stroke)
        }
        val spec = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.parseColor("#36FFFFFF"), Color.TRANSPARENT)).apply {
            shape = GradientDrawable.OVAL
        }
        return android.graphics.drawable.LayerDrawable(arrayOf(base, spec))
    }

    private fun createMediaGradientBackground(expanded: Boolean, accentColor: Int): android.graphics.drawable.Drawable =
        createPillBackground(expanded, accentColor)

    private fun extractDarkAccentColor(bitmap: Bitmap): Int {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        var rSum = 0f
        var gSum = 0f
        var bSum = 0f
        var count = 0

        for (i in pixels.indices step 4) {
            val pixel = pixels[i]
            val r = (pixel shr 16 and 0xFF).toFloat()
            val g = (pixel shr 8 and 0xFF).toFloat()
            val b = (pixel and 0xFF).toFloat()

            val brightness = (r + g + b) / 3f
            val max = maxOf(r, maxOf(g, b))
            val min = minOf(r, minOf(g, b))
            val saturation = if (max > 0f) (max - min) / max else 0f

            if (brightness < 140f && saturation > 0.2f) {
                rSum += r
                gSum += g
                bSum += b
                count++
            }
        }

        return if (count > 0) {
            Color.argb(
                255,
                ((rSum / count) * 0.55f).toInt().coerceIn(14, 255),
                ((gSum / count) * 0.55f).toInt().coerceIn(14, 255),
                ((bSum / count) * 0.55f).toInt().coerceIn(14, 255)
            )
        } else {
            Color.parseColor("#FF1E2433")
        }
    }

    private var chargingPulseAnim: android.animation.ObjectAnimator? = null
    private var lastPulseDurMs = 0L
    private var lastAodWasHot = false

    private fun applyAodChipColor(chip: TextView, color: Int, isHot: Boolean) {
        val rgb = color and 0x00FFFFFF
        val bg = rgb or ((if (isHot) 0x2E else 0x1A) shl 24)
        val stroke = rgb or ((if (isHot) 0x9E else 0x6B) shl 24)
        chip.setTextColor(color)
        (chip.background as? GradientDrawable)?.apply {
            setColor(bg)
            setStroke(dp(1), stroke)
        }
    }

    private fun startChargingPulse(durationMs: Long) {
        if (romAnimScale <= 0.05f) {
            stopChargingPulse()
            return
        }
        if (chargingPulseAnim?.isRunning == true && lastPulseDurMs == durationMs) return
        stopChargingPulse()
        lastPulseDurMs = durationMs
        runCatching {
            val a = android.animation.PropertyValuesHolder.ofFloat(View.ALPHA, 0.38f, 1f)
            val sx = android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 0.90f, 1.12f)
            val sy = android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.90f, 1.12f)
            chargingPulseAnim = android.animation.ObjectAnimator.ofPropertyValuesHolder(iconBadge, a, sx, sy).apply {
                duration = durationMs
                repeatMode = android.animation.ValueAnimator.REVERSE
                repeatCount = android.animation.ValueAnimator.INFINITE
                interpolator = android.view.animation.AccelerateDecelerateInterpolator()
                start()
            }
        }
    }

    private fun stopChargingPulse() {
        chargingPulseAnim?.cancel()
        chargingPulseAnim = null
        lastPulseDurMs = 0L
        iconBadge.alpha = 1f
        iconBadge.scaleX = 1f
        iconBadge.scaleY = 1f
    }

    private fun createChargingRingDrawable(level: Int, ringColor: Int): Drawable {
        val trackColor = Color.parseColor("#24FFFFFF")
        val bolt = NowBarIcons.bolt(ringColor)
        return object : Drawable() {
            private val pTrack = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = dp(2.4f.toInt()).coerceAtLeast(2).toFloat()
                color = trackColor
            }
            private val pArc = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
                strokeCap = android.graphics.Paint.Cap.ROUND
                strokeWidth = dp(2.4f.toInt()).coerceAtLeast(2).toFloat()
                color = ringColor
            }
            private val rect = android.graphics.RectF()
            override fun draw(canvas: android.graphics.Canvas) {
                try {
                    val b = bounds
                    val pad = pArc.strokeWidth
                    rect.set(b.left + pad, b.top + pad, b.right - pad, b.bottom - pad)
                    canvas.drawOval(rect, pTrack)
                    val sweep = (level.coerceIn(0, 100) / 100f) * 360f
                    canvas.drawArc(rect, -90f, sweep, false, pArc)
                    val ins = (b.width() * 0.24f).toInt()
                    bolt.setBounds(b.left + ins, b.top + ins, b.right - ins, b.bottom - ins)
                    bolt.draw(canvas)
                } catch (_: Throwable) {}
            }
            override fun setAlpha(alpha: Int) { pArc.alpha = alpha; bolt.alpha = alpha }
            override fun setColorFilter(cf: android.graphics.ColorFilter?) { pArc.colorFilter = cf; bolt.colorFilter = cf }
            override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
        }
    }

    private fun createChargingProgressBackground(level: Int, radiusPx: Float): Drawable {
        val background = GradientDrawable().apply {
            setColor(Color.parseColor("#FF12141A"))
            cornerRadius = radiusPx
            setStroke(dp(1), Color.parseColor("#18FFFFFF"))
        }

        val innerGradient = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                Color.parseColor("#4D30D158"),
                Color.parseColor("#7A34C759")
            )
        ).apply {
            cornerRadius = radiusPx
        }

        val clipDrawable = ClipDrawable(
            innerGradient,
            Gravity.START,
            ClipDrawable.HORIZONTAL
        ).apply {
            setLevel(level.coerceIn(0, 100) * 100)
        }

        return LayerDrawable(arrayOf(background, clipDrawable))
    }

    private fun makeRoundedArtView(context: Context, sizePx: Int, cornerPx: Float): ImageView {
        return ImageView(context).apply {
            layoutParams = ViewGroup.LayoutParams(sizePx, sizePx)
            scaleType = ImageView.ScaleType.CENTER_CROP
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, cornerPx)
                }
            }
            clipToOutline = true
        }
    }

    override fun onDetachedFromWindow() {
        compactSub.isSelected = false
        stopChargingPulse()
        progressAnimator?.cancel()
        progressAnimator = null
        pendingOpenRunnable?.let { removeCallbacks(it) }
        pendingOpenRunnable = null
        replyInput.removeCallbacks(replySuccessRunnable)
        replyInput.removeCallbacks(replyCloseRunnable)
        autoCollapseHandler.removeCallbacks(aodShiftRunnable)
        autoCollapseHandler.removeCallbacks(glowClearRunnable)
        autoCollapseHandler.removeCallbacksAndMessages(null)
        waveformView.setPlaying(false)
        super.onDetachedFromWindow()
    }

    private fun formatMs(ms: Long): String {
        if (ms <= 0L) return "00:00"
        val totalSeconds = ms / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }
}
