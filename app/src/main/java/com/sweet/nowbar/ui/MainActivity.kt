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
        window.navigationBarColor = Color.BLACK
        window.decorView.setBackgroundColor(Color.BLACK)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(18), dp(28), dp(18), dp(28))
        }

        val title = TextView(this).apply {
            text = "SweeT Lock"
            textSize = 31f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
            setPadding(dp(4), 0, dp(4), dp(2))
        }

        val subtitle = TextView(this).apply {
            text = "Dynamic Island & Face ID  •  Poco F3"
            textSize = 13f
            setTextColor(Color.parseColor("#8E8E93"))
            setPadding(dp(4), 0, dp(4), dp(16))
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
            text = "📤 تصدير الإعدادات (JSON)"
            setOnClickListener {
                exportSettingsLauncher.launch("nowbar_backup.json")
            }
        }

        val importBtn = MaterialButton(this).apply {
            text = "📥 استيراد الإعدادات (JSON)"
            setOnClickListener {
                importSettingsLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            }
        }

        val resetBtn = MaterialButton(this).apply {
            text = "↺ إعادة ضبط الإعدادات والموقع الافتراضي"
            setOnClickListener {
                prefs.edit()
                    .putBoolean("enabled", true)
                    .putBoolean("show_on_home", false)
                    .putBoolean("hide_lock_duplicates", true)
                    .putBoolean("hide_lock_content", true)
                    .putBoolean("status_bar_pill", true)
                    .putBoolean("aod_peek", false)
                    .putFloat("pill_scale", 1.0f)
                    .putInt("pill_theme", 0)
                    .apply()
                recreate()
                Toast.makeText(this@MainActivity, "تمت إعادة الضبط", Toast.LENGTH_SHORT).show()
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
                setOnCheckedChangeListener { _, isChecked ->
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

        val autoDismissReplySwitch = makeSwitch("إخفاء الإشعار تلقائياً بعد إرسال الرد", "auto_dismiss_reply", true)
        val smartPrivacySwitch = makeSwitch("الخصوصية الذكية (إخفاء نص التطبيقات المخفية دائماً)", "smart_privacy", false)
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
        val syncRomPrivacySwitch = makeSwitch("مزامنة خصوصية شاشة القفل مع إعدادات الروم", "sync_rom_privacy", true)
        val quickAnimSwitch = makeSwitch("أنيميشن سريع (Quick Animations)", "quick_anim", false)
        val glowBorderSwitch = makeSwitch("حواف مضيئة ديناميكية (Glow Border)", "glow_border", true)
        val autoExpandSwitch = makeSwitch("توسيع تلقائي للإشعار الجديد (Auto Expand)", "auto_expand", false)
        val hideInFgSwitch = makeSwitch("إخفاء داخل التطبيق نفسه (Hide in Foreground)", "hide_in_fg", false)
        val ignoreDndSwitch = makeSwitch("تجاهل في وضع عدم الإزعاج (DND)", "hide_in_dnd", false)
        val ignoreNonRemSwitch = makeSwitch("تجاهل الإشعارات الثابتة (عدا المكالمات/الموسيقى)", "ignore_non_removable", false)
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
        val alwaysShowPillSwitch = makeSwitch("إبقاء الكبسولة ظاهرة دائماً (Show Always)", "always_show_pill", false)
        val hideInLandscapeSwitch = makeSwitch("إخفاء في الوضع الأفقي (Hide in Landscape)", "hide_in_landscape", true)
        val hideOnShadeSwitch = makeSwitch("إخفاء الكبسولة عند سحب ستارة الإشعارات (Notification panel)", "hide_on_shade", true)
        tabGeneral.addView(statusBarPillSwitch)
        tabGeneral.addView(alwaysShowPillSwitch)
        tabGeneral.addView(hideInLandscapeSwitch)
        tabGeneral.addView(hideInFgSwitch)
        tabGeneral.addView(ignoreDndSwitch)
        tabGeneral.addView(hideOnShadeSwitch)
        tabGeneral.addView(makeSection("اللمس والاهتزاز"))
        val invertTapSwitch = makeSwitch("عكس اللمسة (ضغطة لفتح التطبيق / مطوّلة للتوسيع)", "invert_tap_actions", false)
        val collapseOutsideSwitch = makeSwitch("إغلاق الكبسولة عند اللمس خارجها", "collapse_on_outside", true)
        val pillHapticsSwitch = makeSwitch("اهتزاز الكبسولة عند اللمس والسحب (Haptics)", "pill_haptics", true)
        tabGeneral.addView(invertTapSwitch)
        tabGeneral.addView(collapseOutsideSwitch)
        tabGeneral.addView(pillHapticsSwitch)

        tabPosition.addView(makeSection("كبسولة شريط الحالة والأبعاد"))
        tabPosition.addView(miniSizeBtn)
        val setOffsetX = makeIntSlider(tabPosition, "الموضع الأفقي (X)", "home_offset_x", -60, 60, 0, "dp")
        val setOffsetY = makeIntSlider(tabPosition, "الموضع الرأسي (Y)", "home_offset_y", -15, 40, 0, "dp")
        makeIntSlider(tabPosition, "تدوير الحواف (Edge Rounding)", "edge_rounding", 20, 100, 100, "%")
        makeIntSlider(tabPosition, "عرض الكارت الموسّع", "max_width_pct", 70, 100, 100, "%")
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
        tabPosition.addView(scaleRow)
        val lockDragSwitch = makeSwitch("قفل سحب الكبسولة بالضغط المطوّل", "lock_position_drag", false)
        tabPosition.addView(lockDragSwitch)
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

        tabAppearance.addView(makeSection("المظهر والأنيميشن"))
        val splitPillSwitch = makeSwitch("الكبسولة المزدوجة لإشعارين معاً (Split Pill)", "split_pill_enabled", true)
        tabAppearance.addView(splitPillSwitch)
        tabAppearance.addView(themeBtn)
        tabAppearance.addView(quickAnimSwitch)
        tabAppearance.addView(glowBorderSwitch)
        makeIntSlider(tabAppearance, "ارتداد النابض (dynamicSpot Spring)", "spring_bounce", 0, 100, 55, "%")
        makeIntSlider(tabAppearance, "سرعة الأنيميشن (Animation Speed)", "anim_speed_pct", 50, 150, 100, "%")
        makeIntSlider(tabAppearance, "أقصى عدد سطور للنص", "max_text_lines", 2, 8, 3, " سطور")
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
        tabSystemEvents.addView(makeSection("مدة العرض"))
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

        tabDiag.addView(makeSection("التشخيص والتحكم بالنظام"))
        tabDiag.addView(makeRow(diagBtn, copyDiagBtn))
        tabDiag.addView(makeRow(testBtn, clearTestBtn))
        tabDiag.addView(clearAllNowBtn)
        tabDiag.addView(testFaceIdBtn)
        val faceIdTestRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(2), 0, dp(4))
            addView(testScanBtn, LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(3) })
            addView(testOkBtn, LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(2); marginEnd = dp(2) })
            addView(testFailBtn, LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(3) })
        }
        tabDiag.addView(faceIdTestRow)
        tabDiag.addView(makeRow(exportBtn, importBtn))
        tabDiag.addView(makeRow(restartSysUiBtn, resetBtn))

        tabDiag.addView(makeSection("مختبر الاختبارات (Test Lab)"))
        val testExpectedView = TextView(this).apply {
            text = "المتوقع: اختر سيناريو لتشغيله وتقييمه"
            textSize = 12f
            setTextColor(Color.parseColor("#A1A1AA"))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#16161A"))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), Color.parseColor("#2C2C2E"))
            }
        }
        fun runTestScenario(name: String, expected: String, intent: Intent) {
            lastTestScenario = name
            testExpectedView.text = "المتوقع ($name): $expected"
            testLabHandler.removeCallbacksAndMessages(null)
            if (intent.action != NowBarActions.ACTION_TEST_CLEAR) {
                sendBroadcast(Intent(NowBarActions.ACTION_TEST_CLEAR))
                testLabHandler.postDelayed({
                    sendBroadcast(intent)
                    diagHandler.postDelayed({ runDiagnostics() }, 350L)
                }, 120L)
            } else {
                sendBroadcast(intent)
                diagHandler.postDelayed({ runDiagnostics() }, 350L)
            }
        }
        val tChargeNormalBtn = MaterialButton(this).apply {
            text = "⚡ شحن عادي 50%"
            setOnClickListener {
                runTestScenario(
                    "شحن عادي 50%",
                    "تظهر كبسولة شحن 50% (5.0W) ثم Hide reason: visible",
                    Intent(NowBarActions.ACTION_TEST_CHARGING)
                        .putExtra(NowBarActions.EXTRA_TEST_LEVEL, 50)
                        .putExtra(NowBarActions.EXTRA_TEST_FAST, false)
                )
            }
        }
        val tChargeFastBtn = MaterialButton(this).apply {
            text = "🚀 شحن سريع 77%"
            setOnClickListener {
                runTestScenario(
                    "شحن سريع 77%",
                    "تظهر كبسولة Turbo 77% (33.0W) بلون/أيقونة الشحن السريع",
                    Intent(NowBarActions.ACTION_TEST_CHARGING)
                        .putExtra(NowBarActions.EXTRA_TEST_LEVEL, 77)
                        .putExtra(NowBarActions.EXTRA_TEST_FAST, true)
                )
            }
        }
        val tChargeFullBtn = MaterialButton(this).apply {
            text = "🔋 شحن Full 100%"
            setOnClickListener {
                runTestScenario(
                    "شحن Full 100%",
                    "تظهر كبسولة Full 100% بدون وقت متبقي",
                    Intent(NowBarActions.ACTION_TEST_CHARGING)
                        .putExtra(NowBarActions.EXTRA_TEST_LEVEL, 100)
                        .putExtra(NowBarActions.EXTRA_TEST_FAST, false)
                )
            }
        }
        val tSysBtBtn = MaterialButton(this).apply {
            text = "🎧 حدث نظام (BT)"
            setOnClickListener {
                runTestScenario(
                    "حدث نظام (BT)",
                    "تظهر كبسولة مؤقتة بأيقونة بلوتوث وتختفي تلقائيًا",
                    Intent(NowBarActions.ACTION_TEST_SYSTEM_EVENT)
                        .putExtra(NowBarActions.EXTRA_TITLE, "سماعة بلوتوث متصلة")
                        .putExtra(NowBarActions.EXTRA_TEST_ICON, "bt")
                )
            }
        }
        val tMediaBtn = MaterialButton(this).apply {
            text = "🎵 ميديا"
            setOnClickListener {
                runTestScenario(
                    "ميديا",
                    "تظهر كبسولة موسيقى Starboy مع Waveform وشريط تقدم",
                    Intent(NowBarActions.ACTION_MEDIA_UPDATE)
                        .putExtra(NowBarActions.EXTRA_ACTIVE, true)
                        .putExtra(NowBarActions.EXTRA_TITLE, "Starboy")
                        .putExtra(NowBarActions.EXTRA_ARTIST, "The Weeknd")
                        .putExtra(NowBarActions.EXTRA_IS_PLAYING, true)
                        .putExtra(NowBarActions.EXTRA_PACKAGE, "com.spotify.music")
                        .putExtra(NowBarActions.EXTRA_DURATION, 230000L)
                        .putExtra(NowBarActions.EXTRA_POSITION, 95000L)
                )
            }
        }
        val tTimerBtn = MaterialButton(this).apply {
            text = "⏱️ تايمر"
            setOnClickListener {
                runTestScenario(
                    "تايمر",
                    "تظهر كبسولة تايمر بالوقت المتبقي 02:30",
                    Intent(NowBarActions.ACTION_TIMER_UPDATE)
                        .putExtra(NowBarActions.EXTRA_ACTIVE, true)
                        .putExtra(NowBarActions.EXTRA_LABEL, "مؤقت تجريبي")
                        .putExtra(NowBarActions.EXTRA_REMAINING, "02:30")
                        .putExtra(NowBarActions.EXTRA_IS_PLAYING, true)
                        .putExtra(NowBarActions.EXTRA_PACKAGE, "com.google.android.deskclock")
                )
            }
        }
        val tCallOngoingBtn = MaterialButton(this).apply {
            text = "📞 مكالمة جارية"
            setOnClickListener {
                runTestScenario(
                    "مكالمة جارية",
                    "تظهر كبسولة مكالمة نشطة بعدّاد وقت واسم المتصل",
                    Intent(NowBarActions.ACTION_CALL_UPDATE)
                        .putExtra(NowBarActions.EXTRA_NOTIF_KEY, "test_call_ongoing")
                        .putExtra(NowBarActions.EXTRA_ACTIVE, true)
                        .putExtra(NowBarActions.EXTRA_TITLE, "أحمد علي")
                        .putExtra(NowBarActions.EXTRA_TEXT, "مكالمة نشطة")
                        .putExtra(NowBarActions.EXTRA_START_TIME, System.currentTimeMillis() - 45000L)
                        .putExtra(NowBarActions.EXTRA_PACKAGE, "com.android.dialer")
                )
            }
        }
        val tCallIncomingBtn = MaterialButton(this).apply {
            text = "📲 مكالمة واردة"
            setOnClickListener {
                runTestScenario(
                    "مكالمة واردة",
                    "تظهر كبسولة مكالمة واردة مع Smart Peek",
                    Intent(NowBarActions.ACTION_CALL_UPDATE)
                        .putExtra(NowBarActions.EXTRA_NOTIF_KEY, "test_call_incoming")
                        .putExtra(NowBarActions.EXTRA_ACTIVE, true)
                        .putExtra(NowBarActions.EXTRA_TITLE, "مكالمة واردة")
                        .putExtra(NowBarActions.EXTRA_TEXT, "مكالمة واردة...")
                        .putExtra(NowBarActions.EXTRA_START_TIME, System.currentTimeMillis())
                        .putExtra(NowBarActions.EXTRA_PACKAGE, "com.android.dialer")
                )
            }
        }
        val tClearBtn = MaterialButton(this).apply {
            text = "🧹 مسح كل الاختبار (TEST_CLEAR)"
            setOnClickListener {
                runTestScenario(
                    "مسح الاختبار",
                    "تختفي كل البطاقات وتتحول Hide reason: no cards",
                    Intent(NowBarActions.ACTION_TEST_CLEAR)
                )
            }
        }
        val copyTestLabBtn = MaterialButton(this).apply {
            text = "📋 نسخ تقرير الاختبارات (${testLabResults.size})"
            setOnClickListener {
                val report = buildString {
                    append("=== NowBar Test Lab Report ===\n")
                    if (testLabResults.isEmpty()) {
                        append("(لا توجد نتائج مسجلة بعد)\n")
                    } else {
                        testLabResults.forEach { append(it).append('\n') }
                    }
                    append("\n--- Last Diagnostics ---\n")
                    append(lastDiagnosticsReport)
                }
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("NowBar Test Lab", report))
                Toast.makeText(this@MainActivity, "تم نسخ تقرير الاختبارات (${testLabResults.size})", Toast.LENGTH_SHORT).show()
            }
        }
        fun recordTestVerdict(verdict: String) {
            val scenario = lastTestScenario.ifBlank { "بدون سيناريو" }
            val hideLine = lastDiagnosticsReport.lines().firstOrNull { it.startsWith("Hide reason:") } ?: "Hide reason: ?"
            testLabResults.add("- [$scenario] => $verdict ($hideLine)")
            copyTestLabBtn.text = "📋 نسخ تقرير الاختبارات (${testLabResults.size})"
            Toast.makeText(this@MainActivity, "تم تسجيل: $scenario ($verdict)", Toast.LENGTH_SHORT).show()
        }
        val markShownBtn = MaterialButton(this).apply {
            text = "✅ ظهر"
            setOnClickListener { recordTestVerdict("ظهر") }
        }
        val markHiddenBtn = MaterialButton(this).apply {
            text = "❌ ما ظهرش"
            setOnClickListener { recordTestVerdict("ما ظهرش") }
        }
        tabDiag.addView(testExpectedView)
        tabDiag.addView(makeRow(tChargeNormalBtn, tChargeFastBtn))
        tabDiag.addView(makeRow(tChargeFullBtn, tSysBtBtn))
        tabDiag.addView(makeRow(tMediaBtn, tTimerBtn))
        tabDiag.addView(makeRow(tCallOngoingBtn, tCallIncomingBtn))
        tabDiag.addView(tClearBtn)
        tabDiag.addView(makeRow(markShownBtn, markHiddenBtn))
        tabDiag.addView(copyTestLabBtn)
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

        val hubItems = listOf(
            Triple("عام والإشعارات", "شاشة القفل، الصلاحيات، والتطبيقات", Pair("🔔", "#FF3B30")),
            Triple("الموضع والحجم", "إحداثيات الكبسولة، التدوير، و Face ID", Pair("↔", "#34C759")),
            Triple("المظهر والأنيميشن", "الحركة، التوهج، وقواعد التجاهل", Pair("✦", "#AF52DE")),
            Triple("أحداث النظام", "الشحن، البلوتوث، الصوت، ومؤشر الكاميرا", Pair("⚙", "#FF9500")),
            Triple("التشخيص والنسخ", "اختبارات حية، نسخ احتياطي، وإعادة تشغيل", Pair("⚡", "#0A84FF"))
        )
        hubItems.forEachIndexed { idx, item ->
            if (idx > 0) {
                hubCard.addView(android.view.View(this).apply {
                    setBackgroundColor(Color.parseColor("#2C2C2E"))
                    layoutParams = LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, 1)
                })
            }
            val badge = TextView(this).apply {
                text = item.third.first
                textSize = 16f
                gravity = android.view.Gravity.CENTER
                tag = "ios_keep_color"
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(item.third.second))
                    cornerRadius = dp(9).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
            }
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(12)
                    marginEnd = dp(8)
                }
                addView(TextView(this@MainActivity).apply {
                    text = item.first
                    textSize = 15.5f
                    tag = "ios_keep_color"
                    setTextColor(Color.parseColor("#F5F5F7"))
                    typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
                })
                addView(TextView(this@MainActivity).apply {
                    text = item.second
                    textSize = 12f
                    tag = "ios_keep_color"
                    setTextColor(Color.parseColor("#8E8E93"))
                })
            }
            val chev = TextView(this).apply {
                text = "‹"
                textSize = 22f
                tag = "ios_keep_color"
                setTextColor(Color.parseColor("#636366"))
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, dp(12), 0, dp(12))
                addView(badge)
                addView(col)
                addView(chev)
                setOnClickListener {
                    hubHeader.visibility = android.view.View.GONE
                    hubCard.visibility = android.view.View.GONE
                    subNavBar.visibility = android.view.View.VISIBLE
                    subTitleView.text = item.first
                    tabs.forEachIndexed { j, v -> v.visibility = if (j == idx) android.view.View.VISIBLE else android.view.View.GONE }
                    backToHub = { showHub() }
                    mainScroll?.scrollTo(0, 0)
                }
            }
            hubCard.addView(row)
        }

        tabs.forEach { it.visibility = android.view.View.GONE }
        root.addView(hubHeader)
        root.addView(subNavBar)
        root.addView(hubCard)
        root.addView(tabGeneral)
        root.addView(tabPosition)
        root.addView(tabAppearance)
        root.addView(tabSystemEvents)
        root.addView(tabDiag)

        val iosBlue = Color.parseColor("#0A84FF")
        val iosGreen = Color.parseColor("#34C759")
        val iosRed = Color.parseColor("#FF453A")
        val switchTrackColors = android.content.res.ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(iosGreen, Color.parseColor("#39393D"))
        )
        val thumbWhite = android.content.res.ColorStateList.valueOf(Color.WHITE)

        fun applyIosTheme(view: android.view.View) {
            when (view) {
                is MaterialSwitch -> {
                    view.layoutParams = LinearLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                    view.gravity = android.view.Gravity.CENTER_VERTICAL
                    view.textAlignment = android.view.View.TEXT_ALIGNMENT_VIEW_START
                    view.setTextColor(Color.parseColor("#F5F5F7"))
                    view.textSize = 14.5f
                    view.trackTintList = switchTrackColors
                    view.thumbTintList = thumbWhite
                    view.trackDecorationTintList = android.content.res.ColorStateList.valueOf(Color.TRANSPARENT)
                    view.setPadding(0, dp(8), 0, dp(8))
                }
                is SeekBar -> {
                    view.progressTintList = android.content.res.ColorStateList.valueOf(iosBlue)
                    view.thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
                    view.progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#3A3A3C"))
                }
                is MaterialButton -> {
                    val label = view.text?.toString() ?: ""
                    val isDanger = label.contains("مسح") || label.contains("ضبط") || label.contains("Failure") || label.contains("إعادة تشغيل")
                    val isSuccess = label.contains("Success") || label.contains("تشغيل") || label.contains("تجربة الدورة")
                    val isAccent = label.contains("صلاحية") || label.contains("اختيار") || label.contains("تصدير") || label.contains("استيراد")
                    val bgColor = when {
                        isDanger -> Color.parseColor("#3A1D20")
                        isSuccess -> Color.parseColor("#163522")
                        isAccent -> Color.parseColor("#152A45")
                        else -> Color.parseColor("#2C2C2E")
                    }
                    val fgColor = when {
                        isDanger -> iosRed
                        isSuccess -> iosGreen
                        isAccent -> iosBlue
                        else -> Color.parseColor("#F5F5F7")
                    }
                    view.backgroundTintList = android.content.res.ColorStateList.valueOf(bgColor)
                    view.setTextColor(fgColor)
                    view.cornerRadius = dp(12)
                    view.elevation = 0f
                    view.stateListAnimator = null
                    view.textSize = 12.5f
                    view.isAllCaps = false
                    view.strokeWidth = 0
                }
                is TextView -> {
                    if (view !== title && view !== subtitle && view !== diagStatusView &&
                        view.currentTextColor != Color.parseColor("#8E8E93") && view.tag != "ios_keep_color" && !tabButtons.contains(view)) {
                        view.setTextColor(Color.parseColor("#E5E5EA"))
                    }
                }
            }
            if (view is android.view.ViewGroup) {
                for (idx in 0 until view.childCount) {
                    applyIosTheme(view.getChildAt(idx))
                }
            }
        }
        fun groupTabIntoIosCards(tab: LinearLayout) {
            val items = (0 until tab.childCount).map { tab.getChildAt(it) }
            tab.removeAllViews()
            tab.background = null
            tab.setPadding(0, 0, 0, 0)
            var card: LinearLayout? = null
            fun ensureCard(): LinearLayout {
                if (card == null) {
                    card = makeIosCard().apply {
                        setPadding(dp(14), dp(6), dp(14), dp(8))
                        layoutParams = LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) }
                    }
                    tab.addView(card)
                }
                return card!!
            }
            for (child in items) {
                if (child.tag == "ios_section") {
                    card = null
                    tab.addView(child)
                } else {
                    val c = ensureCard()
                    val prev = if (c.childCount > 0) c.getChildAt(c.childCount - 1) else null
                    val isBtnRow = { v: android.view.View -> v is LinearLayout && v.tag != "ios_slider_row" }; val needDiv = prev != null && child !is SeekBar && child !is MaterialButton && prev !is MaterialButton && !(isBtnRow(prev) && isBtnRow(child))
                    if (needDiv) {
                        c.addView(android.view.View(this).apply {
                            setBackgroundColor(Color.parseColor("#2C2C2E"))
                            layoutParams = LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, 1).apply { topMargin = dp(2); bottomMargin = dp(2) }
                        })
                    }
                    c.addView(child)
                }
            }
        }
        tabs.forEach { groupTabIntoIosCards(it); applyIosTheme(it) }

        mainScroll = ScrollView(this).apply {
            fitsSystemWindows = true
            setBackgroundColor(Color.BLACK)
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
