package com.sweet.nowbar.ui

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.sweet.nowbar.model.NowBarActions
import com.sweet.nowbar.service.NowBarNotificationListener
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private val prefs by lazy { getSharedPreferences("nowbar_prefs", Context.MODE_PRIVATE) }
    private lateinit var notifStatusView: TextView
    private var grantNotifBtnRef: android.view.View? = null
    private lateinit var diagStatusView: TextView
    private var lastDiagnosticsReport: String = ""
    private var lastTestScenario: String = ""
    private val testLabResults = mutableListOf<String>()
    private var diagReplyReceived = false
    private val diagHandler = Handler(Looper.getMainLooper())
    private val testLabHandler = Handler(Looper.getMainLooper())

    private val exportSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            val json = exportPrefsToJson()
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
            } ?: error("تعذر فتح الملف للكتابة")
            Toast.makeText(this, "تم تصدير الإعدادات بنجاح ✓", Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(this, "فشل التصدير: ${it.message}", Toast.LENGTH_LONG).show()
        }
    }

    private val importSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            val text = contentResolver.openInputStream(uri)?.use { inp ->
                inp.readBytes().toString(Charsets.UTF_8)
            } ?: error("تعذر قراءة الملف")
            importPrefsFromJson(text)
            pushSettings()
            Toast.makeText(this, "تم استيراد الإعدادات بنجاح ✓", Toast.LENGTH_SHORT).show()
            recreate()
        }.onFailure {
            Toast.makeText(this, "فشل الاستيراد: ${it.message}", Toast.LENGTH_LONG).show()
        }
    }

    private val diagReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == NowBarActions.ACTION_DIAGNOSTICS_REPLY) {
                diagReplyReceived = true
                val sysReport = intent.getStringExtra(NowBarActions.EXTRA_DIAGNOSTICS_TEXT) ?: ""
                updateDiagnosticsUi(sysReport)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val dp = { v: Int -> (v * resources.displayMetrics.density).toInt() }

        window.statusBarColor = Color.BLACK
        data class AppPalette(
            val name: String,
            val bgTop: Int,
            val bgBottom: Int,
            val card: Int,
            val cardBorder: Int,
            val segBg: Int,
            val text: Int,
            val muted: Int,
            val accent: Int,
            val accentSoft: Int,
            val switchOn: Int,
            val switchOff: Int,
            val divider: Int,
            val specularTop: Int,
            val radiusDp: Int,
            val isLight: Boolean,
            val swatchStart: Int,
            val swatchEnd: Int
        )
        val palettes = listOf(
            AppPalette(
                "Liquid Glass", Color.parseColor("#1D3557"), Color.parseColor("#060B14"),
                Color.parseColor("#1CFFFFFF"), Color.parseColor("#38FFFFFF"),
                Color.parseColor("#18FFFFFF"), Color.parseColor("#F8FAFC"), Color.parseColor("#A5B4C8"),
                Color.parseColor("#38BDF8"), Color.parseColor("#2E38BDF8"),
                Color.parseColor("#38BDF8"), Color.parseColor("#33FFFFFF"),
                Color.parseColor("#1AFFFFFF"), Color.parseColor("#4DFFFFFF"), 22, false,
                Color.parseColor("#0EA5E9"), Color.parseColor("#1E293B")
            ),
            AppPalette(
                "iPhone Dark", Color.BLACK, Color.BLACK,
                Color.parseColor("#1C1C1E"), Color.parseColor("#2C2C2E"),
                Color.parseColor("#1C1C1E"), Color.WHITE, Color.parseColor("#8E8E93"),
                Color.parseColor("#0A84FF"), Color.parseColor("#290A84FF"),
                Color.parseColor("#34C759"), Color.parseColor("#39393D"),
                Color.parseColor("#14FFFFFF"), Color.TRANSPARENT, 16, false,
                Color.BLACK, Color.parseColor("#0A84FF")
            ),
            AppPalette(
                "One UI 7", Color.parseColor("#0B101A"), Color.parseColor("#0B101A"),
                Color.parseColor("#172030"), Color.parseColor("#243149"),
                Color.parseColor("#131B29"), Color.parseColor("#F1F5F9"), Color.parseColor("#94A3B8"),
                Color.parseColor("#3B82F6"), Color.parseColor("#2E3B82F6"),
                Color.parseColor("#3B82F6"), Color.parseColor("#334155"),
                Color.parseColor("#12FFFFFF"), Color.parseColor("#14FFFFFF"), 26, false,
                Color.parseColor("#0F172A"), Color.parseColor("#3B82F6")
            ),
            AppPalette(
                "Emerald Mist", Color.parseColor("#0D3B2E"), Color.parseColor("#07130F"),
                Color.parseColor("#B8102C23"), Color.parseColor("#3834D399"),
                Color.parseColor("#B8102C23"), Color.parseColor("#ECFDF5"), Color.parseColor("#AA86EFAC"),
                Color.parseColor("#10B981"), Color.parseColor("#2E10B981"),
                Color.parseColor("#34D399"), Color.parseColor("#29FFFFFF"),
                Color.parseColor("#1F34D399"), Color.parseColor("#38A7F3D0"), 20, false,
                Color.parseColor("#064E3B"), Color.parseColor("#34D399")
            ),
            AppPalette(
                "Sunset Glass", Color.parseColor("#4C1D4B"), Color.parseColor("#110B14"),
                Color.parseColor("#16FFFFFF"), Color.parseColor("#3DFB923C"),
                Color.parseColor("#16FFFFFF"), Color.parseColor("#FFF7ED"), Color.parseColor("#D6B4C4"),
                Color.parseColor("#FB923C"), Color.parseColor("#2EFB923C"),
                Color.parseColor("#FB923C"), Color.parseColor("#2EFFFFFF"),
                Color.parseColor("#18FFFFFF"), Color.parseColor("#44FED7AA"), 22, false,
                Color.parseColor("#4C1D4B"), Color.parseColor("#FB923C")
            ),
            AppPalette(
                "iPhone Light", Color.parseColor("#F2F2F7"), Color.parseColor("#F2F2F7"),
                Color.WHITE, Color.parseColor("#E5E5EA"),
                Color.parseColor("#E5E5EA"), Color.parseColor("#111827"), Color.parseColor("#6B7280"),
                Color.parseColor("#007AFF"), Color.parseColor("#1F007AFF"),
                Color.parseColor("#34C759"), Color.parseColor("#D1D5DB"),
                Color.parseColor("#14000000"), Color.TRANSPARENT, 18, true,
                Color.parseColor("#F2F2F7"), Color.parseColor("#007AFF")
            )
        )
        val curAppTheme = prefs.getInt("app_theme", 0).coerceIn(0, palettes.lastIndex)
        val pal = palettes[curAppTheme]

        window.statusBarColor = pal.bgTop
        window.navigationBarColor = pal.bgBottom
        window.decorView.setBackgroundColor(pal.bgBottom)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.setSystemBarsAppearance(
                if (pal.isLight) android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS else 0,
                android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            )
        }

        val rootBg = if (pal.bgTop != pal.bgBottom) {
            GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(pal.bgTop, pal.bgBottom))
        } else {
            GradientDrawable().apply { setColor(pal.bgBottom) }
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rootBg
            setPadding(dp(18), dp(28), dp(18), dp(28))
        }

        val title = TextView(this).apply {
            text = "SweeT Lock"
            textSize = 31f
            setTextColor(pal.text)
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
            setPadding(dp(4), 0, dp(4), dp(12))
        }

        val subtitle = TextView(this).apply {
            visibility = android.view.View.GONE
        }

        val enableSwitch = MaterialSwitch(this).apply {
            text = "تفعيل NowBar"
            isChecked = prefs.getBoolean("enabled", true)
            setPadding(0, 0, 0, dp(10))
            setOnCheckedChangeListener { _, isChecked ->
                prefs.edit().putBoolean("enabled", isChecked).apply()
                pushSettings()
            }
        }

        val homeSwitch = MaterialSwitch(this).apply {
            text = "إظهار NowBar في الشاشة الرئيسية والتطبيقات"
            isChecked = prefs.getBoolean("show_on_home", false)
            setPadding(0, 0, 0, dp(10))
            setOnCheckedChangeListener { _, isChecked ->
                prefs.edit().putBoolean("show_on_home", isChecked).apply()
                pushSettings()
            }
        }

        val hideDupSwitch = MaterialSwitch(this).apply {
            text = "إخفاء الإشعارات المكررة من شاشة القفل"
            isChecked = prefs.getBoolean("hide_lock_duplicates", true)
            setPadding(0, 0, 0, dp(10))
            setOnCheckedChangeListener { _, isChecked ->
                prefs.edit().putBoolean("hide_lock_duplicates", isChecked).apply()
                pushSettings()
            }
        }

        val hideLockContentSwitch = MaterialSwitch(this).apply {
            text = "إخفاء محتوى الرسائل ومنع الرد قبل فتح القفل (بصمة/وجه)"
            isChecked = prefs.getBoolean("hide_lock_content", true)
            setPadding(0, 0, 0, dp(10))
            setOnCheckedChangeListener { _, isChecked ->
                prefs.edit().putBoolean("hide_lock_content", isChecked).apply()
                pushSettings()
            }
        }

        val statusBarPillSwitch = MaterialSwitch(this).apply {
            text = "كبسولة شريط الحالة بعد القفل (حول الكاميرا)"
            isChecked = prefs.getBoolean("status_bar_pill", true)
            setPadding(0, 0, 0, dp(10))
            setOnCheckedChangeListener { _, isChecked ->
                prefs.edit().putBoolean("status_bar_pill", isChecked).apply()
                pushSettings()
            }
        }

        val aodPeekSwitch = MaterialSwitch(this).apply {
            text = "وضع AOD خفيف لحماية الشاشة (إظهار باهت)"
            isChecked = prefs.getBoolean("aod_peek", false)
            setPadding(0, 0, 0, dp(14))
            setOnCheckedChangeListener { _, isChecked ->
                prefs.edit().putBoolean("aod_peek", isChecked).apply()
                pushSettings()
            }
        }

        val scaleLabel = TextView(this).apply {
            val cur = prefs.getFloat("pill_scale", 1.0f)
            text = "حجم الكبسولة: ${String.format("%.2fx", cur)}"
            textSize = 13.5f
            setPadding(0, dp(4), 0, dp(4))
        }

        val scaleBar = SeekBar(this).apply {
            max = 40
            progress = ((prefs.getFloat("pill_scale", 1.0f) - 0.80f) * 100f).toInt().coerceIn(0, 40)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, p: Int, fromUser: Boolean) {
                    val scale = 0.80f + (p / 100f)
                    scaleLabel.text = "حجم الكبسولة: ${String.format("%.2fx", scale)}"
                    if (fromUser) {
                        prefs.edit().putFloat("pill_scale", scale).apply()
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    pushSettings()
                }
            })
        }

        val themeNames = arrayOf("داكن معتم", "زجاجي شفاف", "ملون خفيف", "تلقائي مع الروم")
        val themeBtn = MaterialButton(this).apply {
            val curTheme = prefs.getInt("pill_theme", 0).coerceIn(0, 3)
            text = "نمط الكبسولة: ${themeNames[curTheme]}"
            setOnClickListener {
                val next = (prefs.getInt("pill_theme", 0) + 1) % themeNames.size
                prefs.edit().putInt("pill_theme", next).apply()
                text = "نمط الكبسولة: ${themeNames[next]}"
                pushSettings()
            }
        }

        notifStatusView = TextView(this).apply {
            textSize = 14f
            setPadding(0, 0, 0, dp(10))
        }

        val grantNotifBtn = MaterialButton(this).apply {
            text = "منح صلاحية قراءة الإشعارات"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }

        grantNotifBtnRef = grantNotifBtn

        val appPickerBtn = MaterialButton(this).apply {
            text = "اختيار التطبيقات (تظهر في NowBar)"
            setOnClickListener {
                startActivity(Intent(this@MainActivity, AppPickerActivity::class.java))
            }
        }

        val testBtn = MaterialButton(this).apply {
            text = "🧪 تشغيل تجربة متعددة (شاشة القفل)"
            setOnClickListener {
                sendTestCards(active = true)
                Toast.makeText(
                    this@MainActivity,
                    "تم إرسال 4 بطاقات تجريبية — اقفل الشاشة وجرّب التقليب!",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        val clearTestBtn = MaterialButton(this).apply {
            text = "🧹 مسح بطاقات التجربة"
            setOnClickListener {
                sendTestCards(active = false)
                Toast.makeText(this@MainActivity, "تم مسح بطاقات التجربة", Toast.LENGTH_SHORT).show()
            }
        }

        diagStatusView = TextView(this).apply {
            textSize = 12f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(Color.parseColor("#D1D1D6"))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0D0D0F"))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), Color.parseColor("#2C2C2E"))
            }
        }

        val diagBtn = MaterialButton(this).apply {
            text = "🔍 فحص وتشخيص الأعطال"
            setOnClickListener { runDiagnostics() }
        }

        val copyDiagBtn = MaterialButton(this).apply {
            text = "📋 نسخ تقرير التشخيص"
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("NowBar Diagnostics", lastDiagnosticsReport))
                Toast.makeText(this@MainActivity, "تم نسخ التقرير", Toast.LENGTH_SHORT).show()
            }
        }

        val restartSysUiBtn = MaterialButton(this).apply {
            text = "🔄 إعادة تشغيل SystemUI (بالروت)"
            setOnClickListener {
                Thread {
                    val ok = runCatching {
                        val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", "killall com.android.systemui || pkill -f com.android.systemui"))
                        proc.waitFor() == 0
                    }.getOrDefault(false)
                    runOnUiThread {
                        Toast.makeText(
                            this@MainActivity,
                            if (ok) "جاري إعادة تشغيل SystemUI..." else "تعذر الحصول على صلاحية الروت (su)",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }.start()
            }
        }

        val exportBtn = MaterialButton(this).apply {
            text = "💾 حفظ الإعدادات (اختر المكان)"
            setOnClickListener {
                exportSettingsLauncher.launch("nowbar_backup.json")
            }
        }

        val importBtn = MaterialButton(this).apply {
            text = "♻️ استرجاع النسخة (اختر الملف)"
            setOnClickListener {
                importSettingsLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            }
        }

        val resetBtn = MaterialButton(this).apply {
            text = "↺ إعادة ضبط الإعدادات"
            setOnClickListener {
                androidx.appcompat.app.AlertDialog.Builder(this@MainActivity)
                    .setTitle("إعادة ضبط الإعدادات")
                    .setMessage("هل تريد إعادة ضبط الإعدادات والموضع للوضع الافتراضي؟")
                    .setPositiveButton("نعم") { _, _ ->
                        prefs.edit().clear().apply()
                        pushSettings()
                        recreate()
                        Toast.makeText(this@MainActivity, "تمت إعادة الضبط", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
            }
        }

        fun makeRow(left: android.view.View, right: android.view.View): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(2), 0, dp(4))
                addView(left, LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(4)
                })
                addView(right, LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(4)
                })
            }
        }

        fun makeSection(label: String): TextView {
            return TextView(this).apply {
                text = label
                textSize = 12.5f
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
                setTextColor(Color.parseColor("#8E8E93"))
                tag = "ios_section"
                setPadding(dp(12), dp(14), dp(12), dp(6))
            }
        }

        fun makeSwitch(label: String, key: String, defaultVal: Boolean, onChanged: ((Boolean) -> Unit)? = null): MaterialSwitch {
            return MaterialSwitch(this).apply {
                text = label
                isChecked = prefs.getBoolean(key, defaultVal)
                setPadding(0, 0, 0, dp(8))
                setOnCheckedChangeListener { v, isChecked ->
                    // #4 Toggle squash-stretch pulse
                    v.animate().cancel()
                    v.scaleX = 1.04f
                    v.scaleY = 0.94f
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(190L)
                        .setInterpolator(com.sweet.nowbar.xposed.SpringTokens.EASE_OUT)
                        .start()
                    onChanged?.invoke(isChecked)
                    prefs.edit().putBoolean(key, isChecked).apply()
                    pushSettings()
                }
            }
        }

        fun makeIntSlider(
            container: LinearLayout,
            titlePrefix: String,
            key: String,
            minVal: Int,
            maxVal: Int,
            defaultVal: Int,
            suffix: String,
            formatter: ((Int) -> String)? = null
        ): (Int) -> Unit {
            val fmt: (Int) -> String = formatter ?: { v -> "$v$suffix" }
            val cur = prefs.getInt(key, defaultVal).coerceIn(minVal, maxVal)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                tag = "ios_slider_row"
                setPadding(0, dp(8), 0, dp(8))
                layoutParams = LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            val lbl = TextView(this).apply {
                text = titlePrefix
                textSize = 14f
                setTextColor(Color.parseColor("#F5F5F7"))
                layoutParams = LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val valLbl = TextView(this).apply {
                text = fmt(cur)
                textSize = 13.5f
                tag = "ios_keep_color"
                setTextColor(Color.parseColor("#0A84FF"))
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
            }
            topRow.addView(lbl)
            topRow.addView(valLbl)

            lateinit var bar: SeekBar
            fun stepBtn(sym: String, delta: Int) = TextView(this).apply {
                text = sym
                textSize = 15f
                gravity = android.view.Gravity.CENTER
                tag = "ios_keep_color"
                setTextColor(Color.parseColor("#0A84FF"))
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#2C2C2E"))
                    setStroke(dp(1), Color.parseColor("#3A3A3C"))
                }
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
                setOnClickListener {
                    val np = (bar.progress + delta).coerceIn(0, maxVal - minVal)
                    bar.progress = np
                    val v = minVal + np
                    valLbl.text = fmt(v)
                    prefs.edit().putInt(key, v).apply()
                    pushSettings()
                }
            }

            bar = SeekBar(this).apply {
                max = maxVal - minVal
                progress = cur - minVal
                layoutParams = LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(6)
                    marginEnd = dp(6)
                }
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, p: Int, fromUser: Boolean) {
                        val v = minVal + p
                        valLbl.text = fmt(v)
                        if (fromUser) prefs.edit().putInt(key, v).apply()
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) { pushSettings() }
                })
            }

            val ctrlRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, 0)
                layoutParams = LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
                addView(stepBtn("-", -1))
                addView(bar)
                addView(stepBtn("+", 1))
            }
            row.addView(topRow)
            row.addView(ctrlRow)
            container.addView(row)
            return { newVal: Int ->
                val clamped = newVal.coerceIn(minVal, maxVal)
                bar.progress = clamped - minVal
                valLbl.text = fmt(clamped)
            }
        }

        fun makeIosCard(): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(6), dp(14), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1C1C1E"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor("#2C2C2E"))
            }
        }
        val tabGeneral = makeIosCard()
        val tabPosition = makeIosCard().apply { visibility = android.view.View.GONE }
        val tabAppearance = makeIosCard().apply { visibility = android.view.View.GONE }
        val tabSystemEvents = makeIosCard().apply { visibility = android.view.View.GONE }
        val tabDiag = makeIosCard().apply { visibility = android.view.View.GONE }

        val tabs = listOf(tabGeneral, tabPosition, tabAppearance, tabSystemEvents, tabDiag)
        val tabNames = listOf("عام", "الموضع", "المظهر", "أحداث النظام", "التشخيص")
        val tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1C1C1E"))
                cornerRadius = dp(12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }
        val tabButtons = mutableListOf<TextView>()
        fun styleSegTab(tv: TextView, active: Boolean) {
            tv.setTextColor(if (active) Color.WHITE else Color.parseColor("#8E8E93"))
            tv.typeface = android.graphics.Typeface.create(
                "sans-serif-medium",
                if (active) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
            )
            tv.background = if (active) GradientDrawable().apply {
                setColor(Color.parseColor("#3A3A3C"))
                cornerRadius = dp(9).toFloat()
            } else null
        }
        for (i in tabNames.indices) {
            val tv = TextView(this).apply {
                text = tabNames[i]
                textSize = 13f
                gravity = android.view.Gravity.CENTER
                setPadding(dp(4), dp(8), dp(4), dp(8))
                setOnClickListener {
                    tabs.forEachIndexed { idx, v -> v.visibility = if (idx == i) android.view.View.VISIBLE else android.view.View.GONE }
                    tabButtons.forEachIndexed { idx, b -> styleSegTab(b, idx == i) }
                }
            }
            styleSegTab(tv, i == 0)
            tabButtons.add(tv)
            tabBar.addView(tv, LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }

        val autoDismissReplySwitch = makeSwitch("إخفاء الإشعار بعد الرد", "auto_dismiss_reply", true)
        val smartPrivacySwitch = makeSwitch("الخصوصية الذكية للتطبيقات", "smart_privacy", false)
        val lockIconModeNames = arrayOf("فوق عند الكاميرا فقط", "داخل الكارت فقط", "فوق الكاميرا + داخل الكارت")
        val lockIconModeBtn = MaterialButton(this).apply {
            val cur = prefs.getInt("lock_icon_mode", 0).coerceIn(0, 2)
            text = "موضع أيقونة القفل: ${lockIconModeNames[cur]}"
            setOnClickListener {
                val next = (prefs.getInt("lock_icon_mode", 0) + 1) % lockIconModeNames.size
                prefs.edit().putInt("lock_icon_mode", next).apply()
                text = "موضع أيقونة القفل: ${lockIconModeNames[next]}"
                pushSettings()
            }
        }
        val hideNativeLockSwitch = makeSwitch("إخفاء أيقونة قفل النظام الأصلية على شاشة القفل", "hide_native_lock", false)
        val faceIdShowLabelSwitch = makeSwitch("إظهار نص (تم الفتح / فشل التعرف) جنب أيقونة Face ID", "faceid_show_label", true)
        val testFaceIdBtn = MaterialButton(this).apply {
            text = "🔐 تجربة الدورة الكاملة حول الكاميرا"
            setOnClickListener {
                sendBroadcast(Intent(NowBarActions.ACTION_TEST_FACE_ID).putExtra(NowBarActions.EXTRA_CMD, "demo"))
                Toast.makeText(this@MainActivity, "بص فوق عند الكاميرا: مقفول ← مسح ← نجاح ← فشل", Toast.LENGTH_SHORT).show()
            }
        }
        val testScanBtn = MaterialButton(this).apply {
            text = "🔍 Scan"
            setOnClickListener {
                sendBroadcast(Intent(NowBarActions.ACTION_TEST_FACE_ID).putExtra(NowBarActions.EXTRA_CMD, "scan"))
            }
        }
        val testOkBtn = MaterialButton(this).apply {
            text = "✅ Success"
            setOnClickListener {
                sendBroadcast(Intent(NowBarActions.ACTION_TEST_FACE_ID).putExtra(NowBarActions.EXTRA_CMD, "success"))
            }
        }
        val testFailBtn = MaterialButton(this).apply {
            text = "❌ Failure"
            setOnClickListener {
                sendBroadcast(Intent(NowBarActions.ACTION_TEST_FACE_ID).putExtra(NowBarActions.EXTRA_CMD, "failure"))
            }
        }

        val miniSizeNames = arrayOf("نحيف (144dp)", "متوسط (168dp)", "كامل (216dp)")
        val miniSizeBtn = MaterialButton(this).apply {
            val cur = prefs.getInt("mini_size_mode", 1).coerceIn(0, 2)
            text = "مقاس كبسولة الشاشة الرئيسية: ${miniSizeNames[cur]}"
            setOnClickListener {
                val next = (prefs.getInt("mini_size_mode", 1) + 1) % miniSizeNames.size
                prefs.edit().putInt("mini_size_mode", next).apply()
                text = "مقاس كبسولة الشاشة الرئيسية: ${miniSizeNames[next]}"
                pushSettings()
            }
        }
        val syncRomPrivacySwitch = makeSwitch("مزامنة خصوصية الروم", "sync_rom_privacy", true)
        val quickAnimSwitch = makeSwitch("أنيميشن سريع", "quick_anim", false)
        val glowBorderSwitch = makeSwitch("حواف مضيئة (Glow)", "glow_border", true)
        val autoExpandSwitch = makeSwitch("توسيع تلقائي للإشعار", "auto_expand", false)
        val hideInFgSwitch = makeSwitch("إخفاء داخل التطبيق نفسه", "hide_in_fg", false)
        val ignoreDndSwitch = makeSwitch("إخفاء في عدم الإزعاج (DND)", "hide_in_dnd", false)
        val ignoreNonRemSwitch = makeSwitch("تجاهل الإشعارات الثابتة", "ignore_non_removable", false)
        var updateSysSubState: ((Boolean) -> Unit)? = null
        val systemEventsSwitch = makeSwitch("أحداث النظام (الكل)", "system_events", true) { enabled ->
            updateSysSubState?.invoke(enabled)
        }
        val sysBtEventsSwitch = makeSwitch("البلوتوث والسماعة", "sys_bt_events", true)
        val sysRingerEventsSwitch = makeSwitch("وضع الصوت والصامت والاهتزاز", "sys_ringer_events", true)
        val sysBatEventsSwitch = makeSwitch("تنبيه البطارية المنخفضة", "sys_bat_events", true)
        val sysChargingEventsSwitch = makeSwitch("كارت الشحن السريع والبطارية", "sys_charging_events", true)
        val chargingOnAodSwitch = makeSwitch("إظهار كارت الشحن على شاشة AOD", "charging_on_aod", true)
        val hideRomChargingAodSwitch = makeSwitch("إخفاء نص الشحن الأصلي على AOD (أثناء ظهور الكارت)", "hide_rom_charging_aod", false)
        val showCameraEventSwitch = makeSwitch("مؤشر استخدام الكاميرا في الشريط", "show_camera_event", true)
        val clearAllNowBtn = MaterialButton(this).apply {
            text = "🧹 مسح كل الكروت الحالية"
            setOnClickListener {
                sendBroadcast(Intent(NowBarActions.ACTION_CLEAR_ALL_LIVE))
                Toast.makeText(this@MainActivity, "تم مسح كل الكروت", Toast.LENGTH_SHORT).show()
            }
        }
        val hideFaceTextSwitch = makeSwitch("إخفاء نص Recognizing face الأصلي أسفل الشاشة", "hide_face_text", false)
        val faceIdHapticsSwitch = makeSwitch("اهتزاز خفيف (Haptics) عند نجاح أو فشل Face ID", "faceid_haptics", true)

        tabGeneral.addView(makeSection("شاشة القفل والتطبيقات"))
        tabGeneral.addView(enableSwitch)
        tabGeneral.addView(homeSwitch)
        tabGeneral.addView(notifStatusView)
        tabGeneral.addView(makeRow(grantNotifBtn, appPickerBtn))
        tabGeneral.addView(makeSection("الإشعارات والخصوصية"))
        tabGeneral.addView(hideDupSwitch)
        tabGeneral.addView(hideLockContentSwitch)
        tabGeneral.addView(smartPrivacySwitch)
        tabGeneral.addView(syncRomPrivacySwitch)
        tabGeneral.addView(autoDismissReplySwitch)
        tabGeneral.addView(ignoreNonRemSwitch)
        tabGeneral.addView(autoExpandSwitch)
        tabGeneral.addView(makeSection("متى تظهر الكبسولة"))
        val alwaysShowPillSwitch = makeSwitch("إبقاء الكبسولة ظاهرة دائمًا", "always_show_pill", false)
        val hideInLandscapeSwitch = makeSwitch("إخفاء في الوضع الأفقي", "hide_in_landscape", true)
        val hideOnShadeSwitch = makeSwitch("إخفاء عند سحب الستارة", "hide_on_shade", true)
        tabGeneral.addView(statusBarPillSwitch)
        tabGeneral.addView(alwaysShowPillSwitch)
        tabGeneral.addView(hideInLandscapeSwitch)
        tabGeneral.addView(hideInFgSwitch)
        tabGeneral.addView(ignoreDndSwitch)
        tabGeneral.addView(hideOnShadeSwitch)
        tabGeneral.addView(makeSection("اللمس والاهتزاز"))
        val invertTapSwitch = makeSwitch("عكس اللمسة (فتح / توسيع)", "invert_tap_actions", false)
        val collapseOutsideSwitch = makeSwitch("إغلاق عند اللمس بالخارج", "collapse_on_outside", true)
        val pillHapticsSwitch = makeSwitch("اللمس والاهتزاز (Haptics)", "pill_haptics", true)
        tabGeneral.addView(invertTapSwitch)
        tabGeneral.addView(collapseOutsideSwitch)
        tabGeneral.addView(pillHapticsSwitch)

        tabPosition.addView(makeSection("الموضع والمقاس"))
        val posSlidersBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = android.view.View.GONE
        }
        val togglePosBtn = MaterialButton(this).apply {
            text = "📐 تعديل الموضع والمقاس (X/Y/Scale)  ⌄"
            setOnClickListener {
                val show = posSlidersBox.visibility != android.view.View.VISIBLE
                posSlidersBox.visibility = if (show) android.view.View.VISIBLE else android.view.View.GONE
                text = if (show) "📐 إخفاء إعدادات الموضع والمقاس  ⌃" else "📐 تعديل الموضع والمقاس (X/Y/Scale)  ⌄"
            }
        }
        tabPosition.addView(togglePosBtn)
        posSlidersBox.addView(miniSizeBtn)
        val setOffsetX = makeIntSlider(posSlidersBox, "الموضع الأفقي (X)", "home_offset_x", -60, 60, 0, "dp")
        val setOffsetY = makeIntSlider(posSlidersBox, "الموضع الرأسي (Y)", "home_offset_y", -15, 40, 0, "dp")
        makeIntSlider(posSlidersBox, "تدوير الحواف", "edge_rounding", 20, 100, 100, "%")
        makeIntSlider(posSlidersBox, "عرض الكارت الموسّع", "max_width_pct", 70, 100, 100, "%")
        val scaleRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            tag = "ios_slider_row"
            setPadding(0, dp(8), 0, dp(8))
            layoutParams = LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val scaleTopRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val scaleTitleLbl = TextView(this).apply {
            text = "حجم الكبسولة"
            textSize = 14f
            setTextColor(Color.parseColor("#F5F5F7"))
            layoutParams = LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val scaleValLbl = TextView(this).apply {
            text = String.format(java.util.Locale.US, "%.2fx", prefs.getFloat("pill_scale", 1.0f))
            textSize = 13.5f
            tag = "ios_keep_color"
            setTextColor(Color.parseColor("#0A84FF"))
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
        }
        scaleTopRow.addView(scaleTitleLbl)
        scaleTopRow.addView(scaleValLbl)
        fun scaleStepBtn(sym: String, delta: Int) = TextView(this).apply {
            text = sym
            textSize = 15f
            gravity = android.view.Gravity.CENTER
            tag = "ios_keep_color"
            setTextColor(Color.parseColor("#0A84FF"))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#2C2C2E"))
                setStroke(dp(1), Color.parseColor("#3A3A3C"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
            setOnClickListener {
                val np = (scaleBar.progress + delta).coerceIn(0, 40)
                scaleBar.progress = np
                val sc = 0.80f + (np / 100f)
                scaleValLbl.text = String.format(java.util.Locale.US, "%.2fx", sc)
                prefs.edit().putFloat("pill_scale", sc).apply()
                pushSettings()
            }
        }
        scaleBar.layoutParams = LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(6)
            marginEnd = dp(6)
        }
        scaleBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, p: Int, fromUser: Boolean) {
                val sc = 0.80f + (p / 100f)
                scaleValLbl.text = String.format(java.util.Locale.US, "%.2fx", sc)
                if (fromUser) prefs.edit().putFloat("pill_scale", sc).apply()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) { pushSettings() }
        })
        val scaleCtrlRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, 0)
            layoutParams = LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
            addView(scaleStepBtn("-", -5))
            addView(scaleBar)
            addView(scaleStepBtn("+", 5))
        }
        scaleRow.addView(scaleTopRow)
        scaleRow.addView(scaleCtrlRow)
        posSlidersBox.addView(scaleRow)
        tabPosition.addView(posSlidersBox)
        val posPreviewSwitch = makeSwitch("إظهار الكبسولة كـ Preview لضبط المكان", "always_show_pill", false)
        tabPosition.addView(posPreviewSwitch)
        val resetCamPosBtn = MaterialButton(this).apply {
            text = "إعادة التموضع لموضع الكاميرا (الافتراضي)"
            setOnClickListener {
                prefs.edit()
                    .putInt("home_offset_x", 0)
                    .putInt("home_offset_y", 0)
                    .putInt("home_x", 0)
                    .putInt("home_y", 12)
                    .putFloat("pill_scale", 1.0f)
                    .apply()
                setOffsetX(0)
                setOffsetY(0)
                scaleBar.progress = 20
                scaleValLbl.text = "1.00x"
                pushSettings()
                Toast.makeText(this@MainActivity, "تمت إعادة الكبسولة لموضع الكاميرا الافتراضي", Toast.LENGTH_SHORT).show()
            }
        }
        tabPosition.addView(resetCamPosBtn)
        tabPosition.addView(makeSection("كبسولة Face ID حول الكاميرا"))
        tabPosition.addView(lockIconModeBtn)
        tabPosition.addView(hideNativeLockSwitch)
        tabPosition.addView(hideFaceTextSwitch)
        tabPosition.addView(faceIdShowLabelSwitch)
        tabPosition.addView(faceIdHapticsSwitch)
        makeIntSlider(tabPosition, "حجم أيقونة Face ID", "faceid_size_dp", 18, 36, 24, "dp")
        makeIntSlider(tabPosition, "إزاحة رأسية لـ Face ID", "faceid_offset_y", 0, 80, 38, "dp")
        makeIntSlider(tabPosition, "اختفاء Face ID بعد الفتح", "faceid_hide_ds", 5, 30, 12, "") { v ->
            String.format(java.util.Locale.US, "%.1fث", v / 10f)
        }

        // 2x3 Visual Theme Swatch Grid (1-tap full-app theme switch)
        val swatchContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        for (rowIdx in 0 until 2) {
            val sRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6) }
            }
            for (colIdx in 0 until 3) {
                val tIdx = rowIdx * 3 + colIdx
                val pItem = palettes[tIdx]
                val isSelected = tIdx == curAppTheme
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = android.view.Gravity.CENTER
                    setPadding(dp(6), dp(8), dp(6), dp(8))
                    background = GradientDrawable().apply {
                        setColor(if (isSelected) pal.accentSoft else pal.segBg)
                        cornerRadius = dp(12).toFloat()
                        setStroke(dp(if (isSelected) 2 else 1), if (isSelected) pal.accent else pal.cardBorder)
                    }
                    layoutParams = LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = if (colIdx > 0) dp(3) else 0
                        marginEnd = if (colIdx < 2) dp(3) else 0
                    }
                    addView(android.view.View(this@MainActivity).apply {
                        background = GradientDrawable(
                            GradientDrawable.Orientation.TL_BR,
                            intArrayOf(pItem.swatchStart, pItem.swatchEnd)
                        ).apply {
                            shape = GradientDrawable.OVAL
                            setStroke(dp(1), Color.parseColor("#55FFFFFF"))
                        }
                        layoutParams = LinearLayout.LayoutParams(dp(24), dp(24))
                    })
                    addView(TextView(this@MainActivity).apply {
                        text = pItem.name
                        textSize = 10.5f
                        tag = "ios_keep_color"
                        setTextColor(pal.text)
                        gravity = android.view.Gravity.CENTER
                        setPadding(0, dp(4), 0, 0)
                        maxLines = 1
                    })
                    setOnClickListener {
                        if (tIdx != curAppTheme) {
                            prefs.edit().putInt("app_theme", tIdx).apply()
                            recreate()
                        }
                    }
                }
                sRow.addView(cell)
            }
            swatchContainer.addView(sRow)
        }
        val previewChargeBtn = MaterialButton(this).apply {
            text = "▶ تجربة شحن"
            setOnClickListener {
                sendBroadcast(
                    Intent(NowBarActions.ACTION_TEST_CHARGING)
                        .putExtra(NowBarActions.EXTRA_TEST_LEVEL, 77)
                        .putExtra(NowBarActions.EXTRA_TEST_FAST, true)
                )
            }
        }
        val previewBtBtn = MaterialButton(this).apply {
            text = "▶ تجربة بلوتوث"
            setOnClickListener {
                sendBroadcast(
                    Intent(NowBarActions.ACTION_TEST_SYSTEM_EVENT)
                        .putExtra(NowBarActions.EXTRA_TITLE, "سماعة بلوتوث متصلة")
                        .putExtra(NowBarActions.EXTRA_TEST_ICON, "bt")
                )
            }
        }
        tabAppearance.addView(makeSection("ثيم التطبيق والحركة"))
        val splitPillSwitch = makeSwitch("الكبسولة المزدوجة لإشعارين معاً (Split Pill)", "split_pill_enabled", true)
        tabAppearance.addView(swatchContainer)
        tabAppearance.addView(splitPillSwitch)
        val expandStyleNames = arrayOf("النقطة (Pill)", "بانر أفقي (Vault)")
        val expandStyleBtn = MaterialButton(this).apply {
            val cur = prefs.getInt("expand_style", 0).coerceIn(0, 1)
            text = "نمط التوسعة: ${expandStyleNames[cur]}"
            setOnClickListener {
                val next = (prefs.getInt("expand_style", 0) + 1) % expandStyleNames.size
                prefs.edit().putInt("expand_style", next).apply()
                text = "نمط التوسعة: ${expandStyleNames[next]}"
                pushSettings()
            }
        }
        tabAppearance.addView(expandStyleBtn)
        val profileNames = arrayOf("عادي", "🎮 لعب (مخفي)", "🌙 ليل (خافت)", "💼 شغل (بانر صامت)")
        val profileBtn = MaterialButton(this).apply {
            val cur = prefs.getInt("smart_profile", 0).coerceIn(0, 3)
            text = "بروفايل ذكي: ${profileNames[cur]}"
            setOnClickListener {
                val next = (prefs.getInt("smart_profile", 0) + 1) % profileNames.size
                prefs.edit().putInt("smart_profile", next).apply()
                text = "بروفايل ذكي: ${profileNames[next]}"
                pushSettings()
            }
        }
        tabAppearance.addView(profileBtn)
        tabAppearance.addView(quickAnimSwitch)
        tabAppearance.addView(glowBorderSwitch)
        makeIntSlider(tabAppearance, "ارتداد النابض (dynamicSpot Spring)", "spring_bounce", 0, 100, 55, "%")
        makeIntSlider(tabAppearance, "سرعة الأنيميشن (Animation Speed)", "anim_speed_pct", 50, 150, 100, "%")
        makeIntSlider(tabAppearance, "أقصى عدد سطور للنص", "max_text_lines", 2, 8, 3, " سطور")
        tabAppearance.addView(makeSection("ما يظهر في الكبسولة"))
        val catSpecs = listOf(
            Triple("calls", "📞 المكالمات", true),
            Triple("media", "♫ الميديا والموسيقى", false),
            Triple("timer", "⏱ التايمر والمنبّه", true),
            Triple("charging", "⚡ الشحن", true),
            Triple("live", "💬 الرسائل والإشعارات", false),
            Triple("maps", "🧭 الخرائط والمشاوير", false),
            Triple("download", "⬇️ التحميلات", false)
        )
        val placeNames = arrayOf("الكل", "القفل فقط", "الرئيسية فقط")
        val catSwitches = mutableMapOf<String, MaterialSwitch>()
        val quickRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(2), 0, dp(6))
        }
        fun applyCatPreset(mode: Int) {
            val ed = prefs.edit()
            for ((k, _, ess) in catSpecs) {
                val en = when (mode) { 0 -> true; 1 -> ess; else -> false }
                ed.putBoolean("cat_$k", en)
                catSwitches[k]?.isChecked = en
            }
            ed.apply()
            pushSettings()
        }
        listOf("الكل" to 0, "الأساسي" to 1, "إخفاء الكل" to 2).forEach { (lbl, m) ->
            quickRow.addView(MaterialButton(this).apply {
                text = lbl
                textSize = 11f
                layoutParams = LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = if (m < 2) dp(4) else 0
                }
                setOnClickListener { applyCatPreset(m) }
            })
        }
        tabAppearance.addView(quickRow)
        for ((k, label, _) in catSpecs) {
            val catCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(11), dp(8), dp(11), dp(9))
                background = GradientDrawable().apply {
                    setColor(pal.segBg)
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(1), pal.cardBorder)
                }
                layoutParams = LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(7) }
            }
            val isOnInit = prefs.getBoolean("cat_$k", true)
            catCard.alpha = if (isOnInit) 1f else 0.48f
            val sw = makeSwitch(label, "cat_$k", true) { on ->
                catCard.alpha = if (on) 1f else 0.48f
            }.apply {
                setPadding(0, 0, 0, dp(4))
                layoutParams = LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            catSwitches[k] = sw
            catCard.addView(sw)

            val chipRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(2) }
            }
            val chips = mutableListOf<TextView>()
            fun paintChips(activePlace: Int) {
                chips.forEachIndexed { idx, tv ->
                    val sel = idx == activePlace
                    tv.setTextColor(if (sel) Color.WHITE else pal.muted)
                    tv.background = GradientDrawable().apply {
                        setColor(if (sel) pal.accent else Color.TRANSPARENT)
                        cornerRadius = dp(99).toFloat()
                        setStroke(dp(1), if (sel) pal.accent else pal.cardBorder)
                    }
                }
            }
            placeNames.forEachIndexed { idx, pName ->
                val chip = TextView(this).apply {
                    text = pName
                    textSize = 10.5f
                    tag = "ios_keep_color"
                    gravity = android.view.Gravity.CENTER
                    typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
                    setPadding(dp(6), dp(5), dp(6), dp(5))
                    layoutParams = LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = if (idx < placeNames.lastIndex) dp(5) else 0
                    }
                    setOnClickListener {
                        prefs.edit().putInt("cat_${k}_place", idx).apply()
                        paintChips(idx)
                        pushSettings()
                    }
                }
                chips.add(chip)
                chipRow.addView(chip)
            }
            paintChips(prefs.getInt("cat_${k}_place", 0).coerceIn(0, 2))
            catCard.addView(chipRow)
            tabAppearance.addView(catCard)
        }
        tabAppearance.addView(makeSection("تخصيص زمن الاختفاء"))
        makeIntSlider(tabAppearance, "إخفاء الكبسولة الموسّعة تلقائياً", "collapse_delay_sec", 0, 30, 5, "") { v ->
            if (v == 0) "أبداً" else "${v}ث"
        }
        tabSystemEvents.addView(makeSection("التحكم العام بأحداث النظام"))
        tabSystemEvents.addView(systemEventsSwitch)
        tabSystemEvents.addView(makeSection("الأحداث الفردية"))
        tabSystemEvents.addView(sysBtEventsSwitch)
        tabSystemEvents.addView(sysRingerEventsSwitch)
        tabSystemEvents.addView(sysBatEventsSwitch)
        tabSystemEvents.addView(sysChargingEventsSwitch)
        tabSystemEvents.addView(chargingOnAodSwitch)
        tabSystemEvents.addView(hideRomChargingAodSwitch)
        tabSystemEvents.addView(showCameraEventSwitch)
        tabSystemEvents.addView(makeSection("معاينة سريعة للأحداث"))
        tabSystemEvents.addView(makeRow(previewChargeBtn, previewBtBtn))
        tabSystemEvents.addView(testFaceIdBtn)
        tabSystemEvents.addView(makeSection("المدة"))
        makeIntSlider(tabSystemEvents, "مدة إشعارات النظام", "system_event_sec", 1, 8, 3, "ث")
        val sysSubSwitches = listOf(sysBtEventsSwitch, sysRingerEventsSwitch, sysBatEventsSwitch, sysChargingEventsSwitch, chargingOnAodSwitch, hideRomChargingAodSwitch, showCameraEventSwitch)
        updateSysSubState = { enabled ->
            sysSubSwitches.forEach { sw ->
                sw.isEnabled = enabled
                sw.alpha = if (enabled) 1f else 0.45f
            }
        }
        updateSysSubState?.invoke(systemEventsSwitch.isChecked)
        makeIntSlider(tabAppearance, "إخفاء الكبسولة الصغيرة تلقائياً", "event_hide_sec", 0, 30, 5, "") { v ->
            if (v == 0) "أبداً" else "${v}ث"
        }

        tabDiag.addView(makeSection("النسخ الاحتياطي والتحكم"))
        tabDiag.addView(makeRow(exportBtn, importBtn))
        tabDiag.addView(makeRow(restartSysUiBtn, resetBtn))
        tabDiag.addView(diagStatusView)

        var mainScroll: ScrollView? = null
        fun makePreviewBtn() = TextView(this).apply {
            text = "▶"
            textSize = 14f
            gravity = android.view.Gravity.CENTER
            tag = "ios_keep_color"
            setTextColor(Color.parseColor("#0A84FF"))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#152A45"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
            setOnClickListener { testBtn.performClick() }
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(title)
            addView(subtitle)
        }
        val hubHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(titleCol)
            addView(makePreviewBtn())
        }

        val subTitleView = TextView(this).apply {
            textSize = 17f
            gravity = android.view.Gravity.CENTER
            tag = "ios_keep_color"
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val hubCard = makeIosCard().apply { setPadding(dp(14), dp(4), dp(14), dp(4)) }
        val backBtn = TextView(this).apply {
            text = "‹ رجوع"
            textSize = 15f
            tag = "ios_keep_color"
            setTextColor(Color.parseColor("#0A84FF"))
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
            setPadding(dp(4), dp(6), dp(8), dp(6))
        }
        val subNavBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            visibility = android.view.View.GONE
            setPadding(0, 0, 0, dp(12))
            addView(backBtn)
            addView(subTitleView)
            addView(makePreviewBtn())
        }

        fun showHub() {
            tabs.forEach { it.visibility = android.view.View.GONE }
            subNavBar.visibility = android.view.View.GONE
            hubHeader.visibility = android.view.View.VISIBLE
            hubCard.visibility = android.view.View.VISIBLE
            backToHub = null
            mainScroll?.scrollTo(0, 0)
        }
        backBtn.setOnClickListener { showHub() }

        val segLabels = arrayOf("🏠 الأساسي", "🎨 الشكل والأحداث", "⚙ النظام والنسخ")
        val tabGroups = listOf(
            listOf(tabGeneral),
            listOf(tabPosition, tabAppearance, tabSystemEvents),
            listOf(tabDiag)
        )
        val segButtons = mutableListOf<TextView>()
        val segContainer = android.widget.FrameLayout(this).apply {
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = GradientDrawable().apply {
                setColor(pal.segBg)
                cornerRadius = dp(15).toFloat()
                setStroke(dp(1), pal.cardBorder)
            }
            layoutParams = LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        val segIndicator = android.view.View(this).apply {
            background = GradientDrawable().apply {
                setColor(pal.accent)
                cornerRadius = dp(11).toFloat()
            }
            layoutParams = android.widget.FrameLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.MATCH_PARENT).apply {
                gravity = android.view.Gravity.TOP or android.view.Gravity.LEFT
            }
        }
        val segBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        segContainer.addView(segIndicator)
        segContainer.addView(segBar)

        val segLeft = com.sweet.nowbar.xposed.SpringTokens.SpringState(0f, com.sweet.nowbar.xposed.SpringTokens.LEADING_STIFFNESS, com.sweet.nowbar.xposed.SpringTokens.LEADING_DAMPING)
        val segRight = com.sweet.nowbar.xposed.SpringTokens.SpringState(0f, com.sweet.nowbar.xposed.SpringTokens.TRAILING_STIFFNESS, com.sweet.nowbar.xposed.SpringTokens.TRAILING_DAMPING)
        var segAnimRunning = false
        var segLastNs = 0L
        var currentSegIdx = 0

        fun paintSegIndicator() {
            val l = kotlin.math.min(segLeft.value, segRight.value)
            val r = kotlin.math.max(segLeft.value, segRight.value)
            val lp = segIndicator.layoutParams as android.widget.FrameLayout.LayoutParams
            lp.width = (r - l).toInt().coerceAtLeast(dp(24))
            segIndicator.layoutParams = lp
            segIndicator.translationX = l
        }

        val segTick = object : Runnable {
            override fun run() {
                val now = System.nanoTime()
                val dt = if (segLastNs == 0L) 0.016f else (now - segLastNs) / 1_000_000_000f
                segLastNs = now
                val a = com.sweet.nowbar.xposed.SpringTokens.stepSpring(segLeft, dt)
                val b = com.sweet.nowbar.xposed.SpringTokens.stepSpring(segRight, dt)
                paintSegIndicator()
                if (a || b) {
                    segIndicator.postOnAnimation(this)
                } else {
                    segAnimRunning = false
                }
            }
        }

        fun selectSegTab(activeIdx: Int, animate: Boolean = true) {
            val prevBtn = segButtons.getOrNull(currentSegIdx)
            val targetBtn = segButtons.getOrNull(activeIdx)
            currentSegIdx = activeIdx
            segButtons.forEachIndexed { j, btn ->
                val on = j == activeIdx
                btn.setTextColor(if (on) Color.WHITE else pal.muted)
                btn.background = null
            }
            if (targetBtn != null) {
                targetBtn.post {
                    val tl = targetBtn.left.toFloat()
                    val tr = targetBtn.right.toFloat()
                    if (!animate || prevBtn == null || segIndicator.width == 0) {
                        segLeft.value = tl; segLeft.target = tl; segLeft.velocity = 0f
                        segRight.value = tr; segRight.target = tr; segRight.velocity = 0f
                        paintSegIndicator()
                    } else {
                        val movingRight = tl > prevBtn.left.toFloat()
                        segLeft.stiffness = if (movingRight) com.sweet.nowbar.xposed.SpringTokens.TRAILING_STIFFNESS else com.sweet.nowbar.xposed.SpringTokens.LEADING_STIFFNESS
                        segLeft.damping = if (movingRight) com.sweet.nowbar.xposed.SpringTokens.TRAILING_DAMPING else com.sweet.nowbar.xposed.SpringTokens.LEADING_DAMPING
                        segRight.stiffness = if (movingRight) com.sweet.nowbar.xposed.SpringTokens.LEADING_STIFFNESS else com.sweet.nowbar.xposed.SpringTokens.TRAILING_STIFFNESS
                        segRight.damping = if (movingRight) com.sweet.nowbar.xposed.SpringTokens.LEADING_DAMPING else com.sweet.nowbar.xposed.SpringTokens.TRAILING_DAMPING
                        segLeft.target = tl
                        segRight.target = tr
                        if (!segAnimRunning) {
                            segAnimRunning = true
                            segLastNs = 0L
                            segIndicator.postOnAnimation(segTick)
                        }
                    }
                }
            }
            val showSet = tabGroups[activeIdx]
            tabs.forEach { v -> v.visibility = if (v in showSet) android.view.View.VISIBLE else android.view.View.GONE }
            prefs.edit().putInt("last_seg_tab", activeIdx).apply()
            mainScroll?.scrollTo(0, 0)
        }
        segLabels.forEachIndexed { idx, label ->
            val btn = TextView(this).apply {
                text = label
                textSize = 11.5f
                gravity = android.view.Gravity.CENTER
                tag = "ios_keep_color"
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
                setPadding(dp(4), dp(9), dp(4), dp(9))
                layoutParams = LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { selectSegTab(idx, animate = true) }
            }
            segButtons.add(btn)
            segBar.addView(btn)
        }
        hubCard.visibility = android.view.View.GONE
        subNavBar.visibility = android.view.View.GONE
        backToHub = null
        val savedTab = prefs.getInt("last_seg_tab", 0).coerceIn(0, segLabels.lastIndex)
        selectSegTab(savedTab, animate = false)
        root.addView(hubHeader)
        root.addView(segContainer)
        root.addView(subNavBar)
        root.addView(hubCard)
        root.addView(tabGeneral)
        root.addView(tabPosition)
        root.addView(tabAppearance)
        root.addView(tabSystemEvents)
        root.addView(tabDiag)

        val iosRed = Color.parseColor("#FF453A")
        val switchTrackColors = android.content.res.ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(pal.switchOn, pal.switchOff)
        )
        val thumbWhite = android.content.res.ColorStateList.valueOf(Color.WHITE)

        fun makeThemedCardBg(open: Boolean): android.graphics.drawable.Drawable {
            val base = GradientDrawable().apply {
                setColor(pal.card)
                cornerRadius = dp(pal.radiusDp).toFloat()
                setStroke(dp(1), if (open) pal.accent else pal.cardBorder)
            }
            return if (pal.specularTop != Color.TRANSPARENT) {
                val spec = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(pal.specularTop, Color.TRANSPARENT)
                ).apply { cornerRadius = dp(pal.radiusDp).toFloat() }
                android.graphics.drawable.LayerDrawable(arrayOf(base, spec))
            } else base
        }

        fun applyIosTheme(view: android.view.View) {
            when (view) {
                is MaterialSwitch -> {
                    view.layoutParams = LinearLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                    view.gravity = android.view.Gravity.CENTER_VERTICAL
                    view.textAlignment = android.view.View.TEXT_ALIGNMENT_VIEW_START
                    view.setTextColor(pal.text)
                    view.textSize = 14f
                    view.trackTintList = switchTrackColors
                    view.thumbTintList = thumbWhite
                    view.trackDecorationTintList = android.content.res.ColorStateList.valueOf(Color.TRANSPARENT)
                    view.setPadding(0, dp(8), 0, dp(8))
                }
                is SeekBar -> {
                    view.progressTintList = android.content.res.ColorStateList.valueOf(pal.accent)
                    view.thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
                    view.progressBackgroundTintList = android.content.res.ColorStateList.valueOf(pal.switchOff)
                }
                is MaterialButton -> {
                    val label = view.text?.toString() ?: ""
                    val isDanger = label.contains("ضبط") || label.contains("إعادة تشغيل")
                    val isAccent = label.contains("حفظ") || label.contains("تجربة") || label.contains("اختيار") || label.contains("صلاحية")
                    val bgColor = when {
                        isDanger -> Color.parseColor("#2A1618")
                        isAccent -> pal.accentSoft
                        else -> pal.segBg
                    }
                    val fgColor = when {
                        isDanger -> iosRed
                        isAccent -> pal.accent
                        else -> pal.text
                    }
                    view.backgroundTintList = android.content.res.ColorStateList.valueOf(bgColor)
                    view.setTextColor(fgColor)
                    view.cornerRadius = dp(12)
                    view.elevation = 0f
                    view.stateListAnimator = null
                    view.textSize = 12f
                    view.isAllCaps = false
                    view.strokeWidth = 0
                }
                is TextView -> {
                    if (view !== title && view !== subtitle && view !== diagStatusView &&
                        view.tag != "ios_keep_color" && !tabButtons.contains(view)) {
                        view.setTextColor(if (view.tag == "ios_section") pal.muted else pal.text)
                    }
                }
            }
            if (view is android.view.ViewGroup) {
                for (idx in 0 until view.childCount) {
                    applyIosTheme(view.getChildAt(idx))
                }
            }
        }
        // Convert every section into a sleek closed iOS Accordion card with auto-collapse siblings!
        fun groupTabIntoAccordions(tab: LinearLayout, startOpenFirst: Boolean = false) {
            val items = (0 until tab.childCount).map { tab.getChildAt(it) }
            tab.removeAllViews()
            tab.background = null
            tab.setPadding(0, 0, 0, 0)
            val groupBodies = mutableListOf<Triple<LinearLayout, LinearLayout, TextView>>()
            var curTitle = "إعدادات"
            var curBody: LinearLayout? = null
            var curCount = 0
            var curBadge: TextView? = null
            fun startGroup(secTitle: String) {
                curTitle = secTitle
                curCount = 0
                val isOpen = startOpenFirst && groupBodies.isEmpty()
                val accCard = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = makeThemedCardBg(isOpen)
                    layoutParams = LinearLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(9) }
                }
                val cntBadge = TextView(this).apply {
                    text = "0"
                    textSize = 10.5f
                    tag = "ios_keep_color"
                    gravity = android.view.Gravity.CENTER
                    minWidth = dp(22)
                    setTextColor(pal.accent)
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    setPadding(dp(8), dp(2), dp(8), dp(2))
                    background = GradientDrawable().apply {
                        setColor(pal.accentSoft)
                        cornerRadius = dp(99).toFloat()
                    }
                }
                val chev = TextView(this).apply {
                    text = if (isOpen) "⌃" else "⌄"
                    textSize = 15f
                    tag = "ios_keep_color"
                    setTextColor(if (isOpen) pal.accent else pal.muted)
                    setPadding(dp(8), 0, 0, 0)
                }
                val head = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    setPadding(dp(14), dp(13), dp(14), dp(13))
                    addView(TextView(this@MainActivity).apply {
                        text = curTitle
                        textSize = 14f
                        tag = "ios_keep_color"
                        setTextColor(pal.text)
                        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
                        layoutParams = LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    addView(cntBadge)
                    addView(chev)
                }
                val body = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), 0, dp(14), dp(10))
                    visibility = if (isOpen) android.view.View.VISIBLE else android.view.View.GONE
                }
                head.setOnClickListener {
                    val opening = body.visibility != android.view.View.VISIBLE
                    groupBodies.forEach { (c, b, ch) ->
                        b.visibility = android.view.View.GONE
                        ch.text = "⌄"
                        ch.setTextColor(pal.muted)
                        c.background = makeThemedCardBg(false)
                    }
                    if (opening) {
                        body.visibility = android.view.View.VISIBLE
                        chev.text = "⌃"
                        chev.setTextColor(pal.accent)
                        accCard.background = makeThemedCardBg(true)
                        // #5 Expand card staggered row reveal
                        for (i in 0 until body.childCount.coerceAtMost(8)) {
                            val row = body.getChildAt(i)
                            row.animate().cancel()
                            row.alpha = 0f
                            row.translationY = dp(8).toFloat()
                            row.animate()
                                .alpha(1f)
                                .translationY(0f)
                                .setStartDelay(i * 30L)
                                .setDuration(210L)
                                .setInterpolator(com.sweet.nowbar.xposed.SpringTokens.EASE_OUT)
                                .start()
                        }
                    }
                }
                accCard.addView(head)
                accCard.addView(body)
                tab.addView(accCard)
                groupBodies.add(Triple(accCard, body, chev))
                curBody = body
                curBadge = cntBadge
            }
            for (child in items) {
                if (child.tag == "ios_section" && child is TextView) {
                    startGroup(child.text?.toString() ?: "إعدادات")
                } else {
                    if (curBody == null) startGroup(curTitle)
                    val b = curBody!!
                    if (b.childCount > 0 && child !is SeekBar && child !is MaterialButton) {
                        b.addView(android.view.View(this).apply {
                            setBackgroundColor(pal.divider)
                            layoutParams = LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, 1).apply {
                                topMargin = dp(1); bottomMargin = dp(1)
                            }
                        })
                    }
                    b.addView(child)
                    curCount++
                    curBadge?.text = "$curCount"
                }
            }
        }
        tabs.forEach { t -> groupTabIntoAccordions(t, startOpenFirst = (t === tabDiag)); applyIosTheme(t) }
        mainScroll = ScrollView(this).apply {
            fitsSystemWindows = true
            background = if (pal.bgTop != pal.bgBottom) {
                GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(pal.bgTop, pal.bgBottom))
            } else {
                GradientDrawable().apply { setColor(pal.bgBottom) }
            }
            addView(root)
        }
        setContentView(mainScroll)
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(NowBarActions.ACTION_DIAGNOSTICS_REPLY)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(diagReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(diagReceiver, filter)
        }
        pushSettings()
        val enabled = isNotificationServiceEnabled()
        notifStatusView.text = if (enabled) {
            "حالة صلاحية الإشعارات: مفعّلة ✓"
        } else {
            "حالة صلاحية الإشعارات: غير مفعّلة ✗"
        }
        grantNotifBtnRef?.visibility = if (enabled) android.view.View.GONE else android.view.View.VISIBLE
        runDiagnostics()
    }

    override fun onPause() {
        super.onPause()
        diagHandler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(diagReceiver) }
    }

    fun isModuleActive(): Boolean = false

    private fun runDiagnostics() {
        diagReplyReceived = false
        updateDiagnosticsUi("جاري فحص SystemUI...")
        sendBroadcast(Intent(NowBarActions.ACTION_PING_DIAGNOSTICS))
        diagHandler.removeCallbacksAndMessages(null)
        diagHandler.postDelayed({
            if (!diagReplyReceived) {
                updateDiagnosticsUi("SystemUI Hook: NO REPLY ✗\n(فعّل الموديول في LSPosed + اختر System UI + أعد تشغيل النظام)")
            }
        }, 1200L)
    }

    private fun updateDiagnosticsUi(systemUiPart: String) {
        val lspActive = isModuleActive()
        val notifOk = isNotificationServiceEnabled()
        val allowedCount = prefs.getStringSet("allowed_apps", emptySet())?.size ?: 0
        val report = buildString {
            append("LSPosed Module: ${if (lspActive) "ACTIVE ✓" else "INACTIVE ✗ (افتح LSPosed وفعّل الزرار الرئيسي!)"}\n")
            append("Notification Listener: ${if (notifOk) "ENABLED ✓" else "DISABLED ✗"}\n")
            append("Selected Apps: $allowedCount\n")
            append("---\n")
            append(systemUiPart)
        }
        lastDiagnosticsReport = report
        diagStatusView.text = report
    }

    private fun pushSettings() {
        sendBroadcast(Intent(NowBarActions.ACTION_SETTINGS_CHANGED).apply {
            putExtra(NowBarActions.EXTRA_ENABLED, prefs.getBoolean("enabled", true))
            putExtra(NowBarActions.EXTRA_SHOW_ON_HOME, prefs.getBoolean("show_on_home", false))
            putExtra(NowBarActions.EXTRA_SHOW_CUSTOM_OVERLAY, true)
            putExtra(NowBarActions.EXTRA_HIDE_LOCK_DUPLICATES, prefs.getBoolean("hide_lock_duplicates", true))
            putExtra(NowBarActions.EXTRA_HIDE_LOCK_CONTENT, prefs.getBoolean("hide_lock_content", true))
            putExtra(NowBarActions.EXTRA_STATUS_BAR_PILL, prefs.getBoolean("status_bar_pill", true))
            putExtra(NowBarActions.EXTRA_AOD_PEEK, prefs.getBoolean("aod_peek", false))
            putExtra(NowBarActions.EXTRA_PILL_SCALE, prefs.getFloat("pill_scale", 1.0f))
            putExtra(NowBarActions.EXTRA_PILL_THEME, prefs.getInt("pill_theme", 0))
            putExtra("expand_style", prefs.getInt("expand_style", 0))
            putExtra("smart_profile", prefs.getInt("smart_profile", 0))
            for (k in arrayOf("calls", "media", "timer", "charging", "live", "maps", "download")) {
                putExtra("cat_$k", prefs.getBoolean("cat_$k", true))
                putExtra("cat_${k}_place", prefs.getInt("cat_${k}_place", 0))
            }
            putExtra(NowBarActions.EXTRA_HOME_OFFSET_X, prefs.getInt("home_offset_x", 0))
            putExtra(NowBarActions.EXTRA_HOME_OFFSET_Y, prefs.getInt("home_offset_y", 0))
            putExtra(NowBarActions.EXTRA_EDGE_ROUNDING, prefs.getInt("edge_rounding", 100))
            putExtra(NowBarActions.EXTRA_MAX_WIDTH_PCT, prefs.getInt("max_width_pct", 100))
            putExtra(NowBarActions.EXTRA_MAX_TEXT_LINES, prefs.getInt("max_text_lines", 3))
            putExtra(NowBarActions.EXTRA_SHOW_AS_NOTCH, prefs.getBoolean("show_as_notch", false))
            putExtra(NowBarActions.EXTRA_QUICK_ANIM, prefs.getBoolean("quick_anim", false))
            putExtra(NowBarActions.EXTRA_SPRING_BOUNCE, prefs.getInt("spring_bounce", 55))
            putExtra(NowBarActions.EXTRA_ANIM_SPEED_PCT, prefs.getInt("anim_speed_pct", 100))
            putExtra(NowBarActions.EXTRA_GLOW_BORDER, prefs.getBoolean("glow_border", true))
            putExtra(NowBarActions.EXTRA_AUTO_COLOR, prefs.getBoolean("auto_color", true))
            putExtra(NowBarActions.EXTRA_AUTO_EXPAND, prefs.getBoolean("auto_expand", false))
            putExtra(NowBarActions.EXTRA_HIDE_IN_FG, prefs.getBoolean("hide_in_fg", false))
            putExtra(NowBarActions.EXTRA_HIDE_IN_DND, prefs.getBoolean("hide_in_dnd", false))
            putExtra(NowBarActions.EXTRA_HIDE_IN_LANDSCAPE, prefs.getBoolean("hide_in_landscape", true))
            putExtra(NowBarActions.EXTRA_ALWAYS_SHOW_PILL, prefs.getBoolean("always_show_pill", false))
            putExtra(NowBarActions.EXTRA_INVERT_TAP_ACTIONS, prefs.getBoolean("invert_tap_actions", false))
            putExtra(NowBarActions.EXTRA_COLLAPSE_ON_OUTSIDE, prefs.getBoolean("collapse_on_outside", true))
            putExtra(NowBarActions.EXTRA_SYS_CHARGING_EVENTS, prefs.getBoolean("sys_charging_events", true))
            putExtra("charging_on_aod", prefs.getBoolean("charging_on_aod", true))
            putExtra("hide_rom_charging_aod", prefs.getBoolean("hide_rom_charging_aod", false))
            putExtra(NowBarActions.EXTRA_SPLIT_PILL_ENABLED, prefs.getBoolean("split_pill_enabled", true))
            putExtra(NowBarActions.EXTRA_PILL_HAPTICS, prefs.getBoolean("pill_haptics", true))
            putExtra(NowBarActions.EXTRA_HOME_X, prefs.getInt("home_x", 0))
            putExtra(NowBarActions.EXTRA_HOME_Y, prefs.getInt("home_y", 12))
            putExtra(NowBarActions.EXTRA_LOCK_POSITION_DRAG, prefs.getBoolean("lock_position_drag", false))
            putExtra(NowBarActions.EXTRA_HIDE_ON_SHADE, prefs.getBoolean("hide_on_shade", true))
            putExtra(NowBarActions.EXTRA_SYSTEM_EVENTS, prefs.getBoolean("system_events", true))
            putExtra(NowBarActions.EXTRA_LOCK_ICON_MODE, prefs.getInt("lock_icon_mode", 0))
            putExtra(NowBarActions.EXTRA_AUTO_DISMISS_REPLY, prefs.getBoolean("auto_dismiss_reply", true))
            putExtra(NowBarActions.EXTRA_SMART_PRIVACY, prefs.getBoolean("smart_privacy", false))
            putExtra(NowBarActions.EXTRA_HIDE_NATIVE_LOCK, prefs.getBoolean("hide_native_lock", false))
            putExtra(NowBarActions.EXTRA_FACEID_SIZE_DP, prefs.getInt("faceid_size_dp", 24))
            putExtra(NowBarActions.EXTRA_FACEID_OFFSET_Y, prefs.getInt("faceid_offset_y", 38))
            putExtra(NowBarActions.EXTRA_FACEID_SHOW_LABEL, prefs.getBoolean("faceid_show_label", true))
            putExtra(NowBarActions.EXTRA_MINI_SIZE_MODE, prefs.getInt("mini_size_mode", 1))
            putExtra(NowBarActions.EXTRA_SHOW_CAMERA_EVENT, prefs.getBoolean("show_camera_event", true))
            putExtra(NowBarActions.EXTRA_SYSTEM_EVENT_SEC, prefs.getInt("system_event_sec", 3))
            putExtra(NowBarActions.EXTRA_SYS_BT_EVENTS, prefs.getBoolean("sys_bt_events", true))
            putExtra(NowBarActions.EXTRA_SYS_RINGER_EVENTS, prefs.getBoolean("sys_ringer_events", true))
            putExtra(NowBarActions.EXTRA_SYS_BAT_EVENTS, prefs.getBoolean("sys_bat_events", true))
            putExtra(NowBarActions.EXTRA_COLLAPSE_DELAY_SEC, prefs.getInt("collapse_delay_sec", 4))
            putExtra(NowBarActions.EXTRA_EVENT_HIDE_SEC, prefs.getInt("event_hide_sec", 5))
            putExtra(NowBarActions.EXTRA_FACEID_HIDE_DS, prefs.getInt("faceid_hide_ds", 12))
            putExtra(NowBarActions.EXTRA_HIDE_FACE_TEXT, prefs.getBoolean("hide_face_text", false))
            putExtra(NowBarActions.EXTRA_FACEID_HAPTICS, prefs.getBoolean("faceid_haptics", true))
            putExtra(NowBarActions.EXTRA_USE_MONET_ACCENT, prefs.getBoolean("use_monet_accent", false))
            putExtra(NowBarActions.EXTRA_SYNC_ROM_PRIVACY, prefs.getBoolean("sync_rom_privacy", true))
            val hideLockApps = prefs.getStringSet("hide_lock_apps", emptySet()) ?: emptySet()
            putStringArrayListExtra(NowBarActions.EXTRA_HIDE_LOCK_APPS, ArrayList(hideLockApps))
        })
        val allowed = prefs.getStringSet("allowed_apps", emptySet()) ?: emptySet()
        sendBroadcast(Intent(NowBarActions.ACTION_ALLOWED_APPS_CHANGED).apply {
            putStringArrayListExtra(NowBarActions.EXTRA_ALLOWED_APPS, ArrayList(allowed))
        })
    }

    private fun sendTestCards(active: Boolean) {
        val samples = listOf(
            Triple("test_wa", "com.whatsapp", Triple("WhatsApp", "Ahmed", "ازيك يا بطل، فاضي النهاردة؟")),
            Triple("test_tg", "org.telegram.messenger", Triple("Telegram", "Tech Channel", "تحديث جديد متاح للتحميل الآن 🚀")),
            Triple("test_uber", "com.ubercab", Triple("Uber", "الكابتن في الطريق", "يصل خلال 3 دقائق - سيارة بيضاء"))
        )
        for ((key, pkg, info) in samples) {
            sendBroadcast(Intent(NowBarActions.ACTION_LIVE_APP_UPDATE).apply {
                putExtra(NowBarActions.EXTRA_NOTIF_KEY, key)
                putExtra(NowBarActions.EXTRA_PACKAGE, pkg)
                putExtra(NowBarActions.EXTRA_ACTIVE, active)
                if (active) {
                    putExtra(NowBarActions.EXTRA_APP_NAME, info.first)
                    putExtra(NowBarActions.EXTRA_TITLE, info.second)
                    putExtra(NowBarActions.EXTRA_TEXT, info.third)
                    putExtra(NowBarActions.EXTRA_HAS_REPLY, key != "test_uber")
                    if (key == "test_uber") {
                        putExtra(NowBarActions.EXTRA_PROGRESS, 65)
                        putExtra(NowBarActions.EXTRA_PROGRESS_MAX, 100)
                    }
                }
            })
        }
        sendBroadcast(Intent(NowBarActions.ACTION_MEDIA_UPDATE).apply {
            putExtra(NowBarActions.EXTRA_ACTIVE, active)
            if (active) {
                putExtra(NowBarActions.EXTRA_TITLE, "Starboy")
                putExtra(NowBarActions.EXTRA_ARTIST, "The Weeknd")
                putExtra(NowBarActions.EXTRA_IS_PLAYING, true)
                putExtra(NowBarActions.EXTRA_PACKAGE, "com.spotify.music")
                putExtra(NowBarActions.EXTRA_DURATION, 230000L)
                putExtra(NowBarActions.EXTRA_POSITION, 95000L)
            }
        })
    }

    private fun exportPrefsToJson(): String {
        val prefsObj = JSONObject()
        for ((k, v) in prefs.all) {
            val entry = JSONObject()
            when (v) {
                is Boolean -> entry.put("t", "b").put("v", v)
                is Int -> entry.put("t", "i").put("v", v)
                is Long -> entry.put("t", "l").put("v", v)
                is Float -> entry.put("t", "f").put("v", v.toDouble())
                is String -> entry.put("t", "s").put("v", v)
                is Set<*> -> {
                    val arr = JSONArray()
                    v.filterIsInstance<String>().forEach { arr.put(it) }
                    entry.put("t", "ss").put("v", arr)
                }
                else -> continue
            }
            prefsObj.put(k, entry)
        }
        return JSONObject()
            .put("version", 1)
            .put("prefs", prefsObj)
            .toString(2)
    }

    private fun importPrefsFromJson(jsonText: String) {
        val root = JSONObject(jsonText)
        val prefsObj = root.optJSONObject("prefs") ?: error("ملف JSON غير صالح")
        val editor = prefs.edit().clear()
        val keys = prefsObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val entry = prefsObj.optJSONObject(k) ?: continue
            when (entry.optString("t")) {
                "b" -> editor.putBoolean(k, entry.optBoolean("v"))
                "i" -> editor.putInt(k, entry.optInt("v"))
                "l" -> editor.putLong(k, entry.optLong("v"))
                "f" -> editor.putFloat(k, entry.optDouble("v").toFloat())
                "s" -> editor.putString(k, entry.optString("v"))
                "ss" -> {
                    val arr = entry.optJSONArray("v") ?: JSONArray()
                    val set = mutableSetOf<String>()
                    for (i in 0 until arr.length()) {
                        set.add(arr.optString(i))
                    }
                    editor.putStringSet(k, set)
                }
            }
        }
        editor.apply()
    }

    private var backToHub: (() -> Unit)? = null

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        val b = backToHub
        if (b != null) b() else super.onBackPressed()
    }

    private fun isNotificationServiceEnabled(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        val cn = ComponentName(this, NowBarNotificationListener::class.java).flattenToString()
        return flat.contains(cn)
    }
}
