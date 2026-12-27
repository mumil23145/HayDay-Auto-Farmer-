package com.hayday.autofarmer.ui

import android.app.Activity
import android.media.projection.MediaProjectionManager
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.os.Build
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.hayday.autofarmer.automation.FarmAccessibilityService
import com.hayday.autofarmer.storage.FarmConfig
import com.hayday.autofarmer.storage.FarmProfile
import com.hayday.autofarmer.storage.FarmProfileStore
import com.hayday.autofarmer.vision.ScreenAnalysisService

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var farmList: TextView
    private lateinit var config: FarmConfig
    private var profiles: MutableList<FarmProfile> = mutableListOf()
    private var cycleIndex = 0
    private var stageIndex = 0
    private val stages = listOf("فحص الأراضي", "الحصاد", "إعادة الزراعة", "عرض المحصول للبيع")
    private var cycleActive = false
    private val capturePermissionRequest = 7301
    private val captureStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            val message = intent?.getStringExtra(ScreenAnalysisService.EXTRA_STATUS) ?: return
            refreshStatus(message)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        config = FarmConfig.load(this)
        profiles = FarmProfileStore.load(this).toMutableList()
        cycleIndex = FarmProfileStore.loadCycleIndex(this).coerceIn(0, (profiles.size - 1).coerceAtLeast(0))
        buildUi()
        val filter = IntentFilter(ScreenAnalysisService.ACTION_STATUS)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(captureStatusReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(captureStatusReceiver, filter)
        }
    }

    override fun onDestroy() {
        try { unregisterReceiver(captureStatusReceiver) } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
            setBackgroundColor(0xFFF3F7F1.toInt())
        }
        val title = TextView(this).apply {
            text = "🌾 HayDay Auto Farmer"
            textSize = 25f; setTextColor(0xFF183A2A.toInt()); gravity = Gravity.CENTER
        }
        root.addView(title, lp(-1, 60))
        status = TextView(this).apply {
            textSize = 16f; setTextColor(0xFF26382C.toInt()); gravity = Gravity.CENTER
            setPadding(12, 16, 12, 16)
        }
        root.addView(status, lp(-1, -2))
        addButton(root, "إضافة مزرعة / حساب Supercell ID") { addFarmDialog() }
        addButton(root, "إدارة المزارع وترتيبها") { showFarmManager() }
        farmList = TextView(this).apply {
            textSize = 14f; setTextColor(0xFF33483A.toInt()); setPadding(12, 10, 12, 10)
        }
        root.addView(farmList, lp(-1, -2))
        addButton(root, "فتح لعبة Hay Day") { openHayDay() }
        addButton(root, "بدء تحليل شاشة Hay Day (قراءة فقط)") { requestScreenCapture() }
        addButton(root, "إيقاف تحليل الشاشة") { stopScreenCapture() }
        addButton(root, "تفعيل صلاحية التحكم") { openAccessibilitySettings() }
        addButton(root, "بدء دورة المزارع المتعددة") { startGuidedCycle() }
        addButton(root, "تأكيد فتح المزرعة الحالية / التالية") { confirmFarmSwitched() }
        addButton(root, "إنهاء خطوة العمل الحالية") { completeCurrentStage() }
        addButton(root, "إيقاف الدورة") {
            cycleActive = false
            refreshStatus("تم إيقاف دورة تبديل المزارع.")
        }
        val note = TextView(this).apply {
            text = "تنبيه: تحليل الشاشة الحالي للقراءة فقط ويحتاج موافقتك كل مرة. لا ينفذ الحصاد أو الزراعة أو البيع ولا يبدّل Supercell ID تلقائياً. لا تدخل كلمات المرور أو رموز التحقق داخل التطبيق."
            textSize = 13f; setTextColor(0xFF65736A.toInt()); setPadding(8, 16, 8, 0)
        }
        root.addView(note, lp(-1, -2))
        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)
        refreshStatus()
    }

    private fun requestScreenCapture() {
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION") startActivityForResult(manager.createScreenCaptureIntent(), capturePermissionRequest)
    }

    @Deprecated("Uses the system MediaProjection consent dialog")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != capturePermissionRequest) return
        if (resultCode != RESULT_OK || data == null) {
            toast("لم تتم الموافقة على التقاط الشاشة.")
            return
        }
        val serviceIntent = Intent(this, ScreenAnalysisService::class.java).apply {
            action = ScreenAnalysisService.ACTION_START
            putExtra(ScreenAnalysisService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenAnalysisService.EXTRA_RESULT_DATA, data)
        }
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(serviceIntent) else startService(serviceIntent)
        refreshStatus("تم منح الإذن. اترك Hay Day مفتوحة لبدء التحليل.")
    }

    private fun stopScreenCapture() {
        startService(Intent(this, ScreenAnalysisService::class.java).setAction(ScreenAnalysisService.ACTION_STOP))
        refreshStatus("تم طلب إيقاف تحليل الشاشة.")
    }

    private fun addFarmDialog() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 8, 24, 0)
        }
        val farmName = EditText(this).apply { hint = "اسم المزرعة (مثلاً المزرعة 1)" }
        val accountLabel = EditText(this).apply {
            hint = "وصف الحساب للتعرف عليه (اختياري)"
            inputType = InputType.TYPE_CLASS_TEXT
        }
        panel.addView(farmName)
        panel.addView(accountLabel)
        AlertDialog.Builder(this)
            .setTitle("إضافة مزرعة")
            .setMessage("أدخل اسماً محلياً للمزرعة ووصفاً يساعدك على تمييز حساب Supercell ID. لا تدخل البريد أو كلمة المرور أو رمز التحقق.")
            .setView(panel)
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("حفظ") { _, _ ->
                val name = farmName.text.toString().trim()
                if (name.isBlank()) toast("اكتب اسم المزرعة أولاً.") else {
                    profiles.add(FarmProfile(farmName = name, supercellLabel = accountLabel.text.toString().trim()))
                    persistProfiles()
                    refreshStatus("تمت إضافة ${name}.")
                }
            }.show()
    }

    private fun showFarmManager() {
        if (profiles.isEmpty()) { toast("أضف مزرعة واحدة على الأقل."); return }
        val labels = profiles.mapIndexed { i, p -> "${i + 1}. ${p.farmName} — ${p.fieldCount} أرض — ${p.growSeconds} ثانية" + if (p.supercellLabel.isBlank()) "" else " — ${p.supercellLabel}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("المزارع — ترتيب التناوب")
            .setItems(labels) { _, which ->
                val selected = profiles[which]
                AlertDialog.Builder(this)
                    .setTitle(selected.farmName)
                    .setItems(arrayOf("إعدادات ومعايرة هذه المزرعة", "نقل للأعلى", "نقل للأسفل", "حذف المزرعة")) { _, action ->
                        when (action) {
                            0 -> editFarmSettings(selected)
                            1 -> if (which > 0) { profiles.removeAt(which).also { profiles.add(which - 1, it) }; persistProfiles(); refreshStatus() }
                            2 -> if (which < profiles.lastIndex) { profiles.removeAt(which).also { profiles.add(which + 1, it) }; persistProfiles(); refreshStatus() }
                            3 -> AlertDialog.Builder(this).setMessage("حذف ${selected.farmName} من قائمة التناوب؟")
                                .setNegativeButton("إلغاء", null).setPositiveButton("حذف") { _, _ ->
                                    profiles.removeAll { it.id == selected.id }; persistProfiles(); cycleIndex = 0; FarmProfileStore.saveCycleIndex(this, 0); refreshStatus()
                                }.show()
                        }
                    }.setNegativeButton("إغلاق", null).show()
            }.setNegativeButton("إغلاق", null).show()
    }

    private fun startGuidedCycle() {
        if (profiles.size < 2) { toast("أضف مزرعتين على الأقل لبدء التناوب."); return }
        if (FarmAccessibilityService.instance == null) {
            toast("فعّل خدمة إمكانية الوصول أولاً."); return
        }
        cycleActive = true
        cycleIndex = cycleIndex.coerceIn(0, profiles.lastIndex)
        stageIndex = 0
        showCurrentFarmPrompt(first = true)
    }

    private fun confirmFarmSwitched() {
        if (!cycleActive || profiles.isEmpty()) { toast("لا توجد دورة مفعّلة."); return }
        cycleIndex = (cycleIndex + 1) % profiles.size
        FarmProfileStore.saveCycleIndex(this, cycleIndex)
        stageIndex = 0
        showCurrentFarmPrompt(first = false)
    }

    private fun showCurrentFarmPrompt(first: Boolean) {
        if (!cycleActive || profiles.isEmpty()) return
        val farm = profiles[cycleIndex]
        val title = if (first) "ابدأ بالمزرعة المحددة" else "الانتقال إلى المزرعة التالية"
        val body = "المزرعة المطلوبة: ${farm.farmName}" +
            (if (farm.supercellLabel.isBlank()) "" else "\nتمييز الحساب: ${farm.supercellLabel}") +
            "\n\nالخطوة الحالية: ${stages[stageIndex]}.\nافتح قائمة Supercell ID داخل Hay Day واختر الحساب المطلوب يدوياً. بعد ظهور المزرعة والتأكد منها، اضغط زر التأكيد في التطبيق.\n\nعدد الأراضي المسجل: ${farm.fieldCount}. نقاط الأراضي المحفوظة: ${farm.fieldPoints.size}. زمن نمو القمح: ${farm.growSeconds} ثانية."
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(body)
            .setCancelable(false)
            .setNegativeButton("إيقاف الدورة") { _, _ -> cycleActive = false; refreshStatus("تم إيقاف الدورة.") }
            .setPositiveButton("تم فتح المزرعة") { _, _ ->
                refreshStatus("تم تأكيد ${farm.farmName} — ${stages[stageIndex]}")
                if (cycleActive) AlertDialog.Builder(this)
                    .setTitle("تم تسجيل المزرعة")
                    .setMessage("تم تسجيل تأكيد الحساب. أكمل خطوات المزرعة من زر (إنهاء خطوة العمل الحالية). لا يزال تنفيذ الحصاد والزراعة والبيع الآلي قيد التطوير؛ هذه النسخة لا تنفذها بنفسها.")
                    .setPositiveButton("حسناً", null).show()
            }.show()
        refreshStatus("الدورة مفعّلة — ${farm.farmName}")
    }

    private fun editFarmSettings(profile: FarmProfile) {
        val current = profiles.firstOrNull { it.id == profile.id } ?: return
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 8, 24, 0) }
        val fields = EditText(this).apply { hint = "عدد الأراضي (اختياري)"; inputType = InputType.TYPE_CLASS_NUMBER; setText(if (current.fieldCount == 0) "" else current.fieldCount.toString()) }
        val grow = EditText(this).apply { hint = "زمن نمو القمح بالثواني"; inputType = InputType.TYPE_CLASS_NUMBER; setText(current.growSeconds.toString()) }
        val fieldCoords = EditText(this).apply {
            hint = "إحداثيات الأراضي: x,y; x,y; ..."
            setSingleLine(false); minLines = 2
            setText(current.fieldPoints.joinToString("; ") { "${it.x},${it.y}" })
        }
        val seed = EditText(this).apply { hint = "إحداثية البذرة: x,y"; setText(current.seedPoint?.let { "${it.x},${it.y}" } ?: "") }
        val sickle = EditText(this).apply { hint = "إحداثية المنجل: x,y"; setText(current.sicklePoint?.let { "${it.x},${it.y}" } ?: "") }
        panel.addView(fields); panel.addView(grow); panel.addView(fieldCoords); panel.addView(seed); panel.addView(sickle)
        AlertDialog.Builder(this).setTitle("إعدادات ومعايرة ${current.farmName}").setView(panel)
            .setMessage("الإحداثيات مستقلة لكل مزرعة. أدخلها بالبكسل وفق دقة الشاشة الحالية. هذه معايرة أولية يدوية وليست اكتشافاً بصرياً تلقائياً.")
            .setNegativeButton("إلغاء", null).setPositiveButton("حفظ") { _, _ ->
                val count = fields.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: current.fieldCount
                val seconds = grow.text.toString().toIntOrNull()?.coerceIn(30, 3600) ?: current.growSeconds
                val idx = profiles.indexOfFirst { it.id == current.id }
                fun parsePoint(raw: String): Point? {
                    val parts = raw.trim().split(",")
                    if (parts.size != 2) return null
                    val x = parts[0].trim().toIntOrNull() ?: return null
                    val y = parts[1].trim().toIntOrNull() ?: return null
                    if (x < 0 || y < 0) return null
                    return Point(x, y)
                }
                val parsedFields = fieldCoords.text.toString().split(";").mapNotNull { parsePoint(it) }
                val seedPoint = if (seed.text.isBlank()) null else parsePoint(seed.text.toString())
                val sicklePoint = if (sickle.text.isBlank()) null else parsePoint(sickle.text.toString())
                if (seed.text.isNotBlank() && seedPoint == null || sickle.text.isNotBlank() && sicklePoint == null) {
                    toast("صيغة إحداثية البذرة أو المنجل غير صحيحة. استخدم x,y"); return@setPositiveButton
                }
                if (idx >= 0) profiles[idx] = current.copy(fieldCount = count, growSeconds = seconds,
                    fieldPoints = parsedFields, seedPoint = seedPoint, sicklePoint = sicklePoint)
                persistProfiles(); refreshStatus("تم حفظ إعدادات ${current.farmName}.")
            }.show()
    }

    private fun completeCurrentStage() {
        if (!cycleActive || profiles.isEmpty()) { toast("ابدأ دورة المزارع أولاً."); return }
        val farm = profiles[cycleIndex]
        if (stageIndex < stages.lastIndex) {
            stageIndex++
            refreshStatus("${farm.farmName}: ${stages[stageIndex]}")
            AlertDialog.Builder(this).setTitle(farm.farmName).setMessage("الخطوة التالية: ${stages[stageIndex]}\n\nنفّذها داخل اللعبة، ثم اضغط (إنهاء خطوة العمل الحالية) للمتابعة.")
                .setPositiveButton("حسناً", null).show()
        } else {
            val updated = farm.copy(lastCycleAt = System.currentTimeMillis())
            val idx = profiles.indexOfFirst { it.id == farm.id }
            if (idx >= 0) profiles[idx] = updated
            persistProfiles()
            cycleIndex = (cycleIndex + 1) % profiles.size
            FarmProfileStore.saveCycleIndex(this, cycleIndex)
            stageIndex = 0
            showCurrentFarmPrompt(first = false)
        }
    }

    private fun persistProfiles() = FarmProfileStore.save(this, profiles)

    private fun refreshStatus(message: String? = null) {
        status.text = "الحالة: ${message ?: if (cycleActive) "دورة المزارع مفعّلة" else "متوقف"}\nعدد المزارع: ${profiles.size}"
        farmList.text = if (profiles.isEmpty()) "لم تتم إضافة مزارع بعد." else
            "ترتيب المزارع:\n" + profiles.mapIndexed { i, p -> "${i + 1}. ${p.farmName} | ${p.fieldCount} أرض | معاير ${p.fieldPoints.size} | نمو ${p.growSeconds}ث" }.joinToString("\n")
    }

    private fun addButton(root: LinearLayout, label: String, action: () -> Unit) {
        val button = Button(this).apply { text = label; isAllCaps = false; setOnClickListener { action() } }
        root.addView(button, lp(-1, 56))
    }

    private fun openHayDay() {
        val launch = packageManager.getLaunchIntentForPackage(FarmAccessibilityService.HAYDAY_PACKAGE)
        if (launch == null) toast("لم يتم العثور على Hay Day. ثبّت اللعبة أولاً.")
        else startActivity(launch)
    }

    private fun openAccessibilitySettings() = startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    private fun lp(w: Int, h: Int) = LinearLayout.LayoutParams(w, h).apply { bottomMargin = 7 }
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
