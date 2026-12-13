import shutil, subprocess, re
from pathlib import Path

p = Path(r"N:\Unsloth\projcets\nowbar-poco-f3")
f = p / r"app\src\main\java\com\sweet\nowbar\xposed\NowBarPillView.kt"
(p / ".backup_ds").mkdir(exist_ok=True)
shutil.copy2(f, p / ".backup_ds/NowBarPillView.kt.bak2")
s = f.read_text(encoding="utf-8")

decl = '''    private var punchRingProgress = 0f
    private var punchRingColor = Color.parseColor("#30D158")
    private val punchHoleRingView = object : View(context) {
        private val ringPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = dp(2).toFloat()
            strokeCap = android.graphics.Paint.Cap.ROUND
        }
        override fun onDraw(canvas: android.graphics.Canvas) {
            super.onDraw(canvas)
            if (punchRingProgress <= 0.01f) return
            val cx = width / 2f
            val cy = dp(16).toFloat()
            val r = dp(12).toFloat()
            ringPaint.color = Color.argb(55, Color.red(punchRingColor), Color.green(punchRingColor), Color.blue(punchRingColor))
            canvas.drawCircle(cx, cy, r, ringPaint)
            ringPaint.color = punchRingColor
            canvas.drawArc(cx - r, cy - r, cx + r, cy + r, -90f, 360f * punchRingProgress.coerceIn(0f, 1f), false, ringPaint)
        }
    }
    private val dualPillIcon = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) { outline.setOval(0, 0, view.width, view.height) }
        }
        clipToOutline = true
    }
    private val dualPillBubble = FrameLayout(context).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.BLACK)
            setStroke(dp(1), Color.parseColor("#55FFFFFF"))
        }
        elevation = dp(12).toFloat()
        visibility = View.GONE
        addView(dualPillIcon, LayoutParams(dp(20), dp(20), Gravity.CENTER))
        setOnClickListener {
            if (cards.size > 1) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                closeReplyBox()
                currentIndex = (currentIndex + 1) % cards.size
                animateCardSwitch(true)
            }
        }
    }
    private val stackPeek2 = View(context).apply {'''

s = s.replace("    private val stackPeek2 = View(context).apply {", decl, 1)
