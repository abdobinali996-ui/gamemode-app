package com.abdo.gamemode

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.VpnService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var statusText: TextView
    private lateinit var gameText: TextView
    private lateinit var toggleBtn: Button
    private var gamePkgs: Set<String> = setOf(DEFAULT_GAME)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        gamePkgs = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getStringSet(KEY_GAMES, setOf(DEFAULT_GAME)) ?: setOf(DEFAULT_GAME)
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 48)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val title = TextView(this).apply {
            text = "وضع اللعب"
            textSize = 30f
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
        }
        root.addView(title)

        val desc = TextView(this).apply {
            text = "لما تشغّل وضع اللعب، النت هيتقفل عن كل التطبيقات (واتساب وغيره) " +
                "وهيفضل شغال للألعاب اللي اخترتها بس — عشان مفيش حاجة تسرق الاتصال ولا تقطّع الماتش. " +
                "ولما تقفله كل حاجة بترجع زي ما كانت."
            textSize = 16f
            setPadding(0, 32, 0, 0)
        }
        root.addView(desc)

        gameText = TextView(this).apply {
            textSize = 17f
            setPadding(0, 40, 0, 0)
        }
        root.addView(gameText)

        val changeBtn = Button(this).apply {
            text = "اختيار الألعاب"
            setOnClickListener { showAppPicker() }
        }
        root.addView(changeBtn)

        toggleBtn = Button(this).apply {
            textSize = 20f
            setPadding(0, 40, 0, 40)
            setOnClickListener { onToggle() }
        }
        root.addView(toggleBtn)

        statusText = TextView(this).apply {
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 0)
        }
        root.addView(statusText)

        val note = TextView(this).apply {
            text = "ملحوظة: وانت مشغّله هتلاقي علامة مفتاح فوق في شريط الحالة — ده طبيعي. " +
                "وسجّل دخولك في اللعبة الأول قبل ما تشغّل الوضع لو اللعبة بتطلب تسجيل كل مرة."
            textSize = 14f
            setPadding(0, 40, 0, 0)
        }
        root.addView(note)

        setContentView(root)
        refreshUi()
    }

    private fun labelOf(pkg: String): String {
        return try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (e: Exception) {
            pkg
        }
    }

    private fun isInstalled(pkg: String): Boolean {
        return try {
            packageManager.getPackageInfo(pkg, 0)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun refreshUi() {
        if (!::toggleBtn.isInitialized) return
        val on = GameVpnService.running.get()
        val installed = gamePkgs.filter { isInstalled(it) }
        gameText.text = if (installed.isEmpty()) "الألعاب المسموحة: لم تختر لعبة مثبّتة بعد"
        else "الألعاب المسموحة (${installed.size}): " + installed.joinToString("، ") { labelOf(it) }
        toggleBtn.text = if (on) "إيقاف وضع اللعب" else "تشغيل وضع اللعب"
        statusText.text = if (on) "الحالة: شغال — النت على ألعابك بس"
        else "الحالة: واقف — النت شغال لكل التطبيقات عادي"
    }

    private fun onToggle() {
        if (GameVpnService.running.get()) {
            val intent = Intent(this, GameVpnService::class.java).setAction(GameVpnService.ACTION_STOP)
            startService(intent)
            Handler(Looper.getMainLooper()).postDelayed({ refreshUi() }, 600)
            return
        }
        if (gamePkgs.none { isInstalled(it) }) {
            Toast.makeText(this, "اختار ألعابك الأول من «اختيار الألعاب»", Toast.LENGTH_LONG).show()
            showAppPicker()
            return
        }
        val consent = VpnService.prepare(this)
        if (consent != null) {
            @Suppress("DEPRECATION")
            startActivityForResult(consent, REQ_VPN)
        } else {
            startVpn()
        }
    }

    private fun startVpn() {
        val intent = Intent(this, GameVpnService::class.java)
            .setAction(GameVpnService.ACTION_START)
            .putStringArrayListExtra(GameVpnService.EXTRA_GAME_PKGS, ArrayList(gamePkgs))
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
        Handler(Looper.getMainLooper()).postDelayed({ refreshUi() }, 800)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_VPN) {
            if (resultCode == RESULT_OK) startVpn()
            else Toast.makeText(this, "لازم توافق على إذن الاتصال عشان الوضع يشتغل", Toast.LENGTH_LONG).show()
        }
    }

    private fun showAppPicker() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(intent, 0)
            .mapNotNull { it.activityInfo?.packageName }
            .distinct()
            .filter { it != packageName }
            .sorted()
        val labels = apps.map { labelOf(it) }.toTypedArray()
        val checked = BooleanArray(apps.size) { gamePkgs.contains(apps[it]) }
        AlertDialog.Builder(this)
            .setTitle("اختار الألعاب المسموح لها بالنت")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton("حفظ") { _, _ ->
                gamePkgs = apps.filterIndexed { i, _ -> checked[i] }.toSet()
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putStringSet(KEY_GAMES, gamePkgs).apply()
                refreshUi()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    companion object {
        private const val DEFAULT_GAME = "jp.konami.pesam"
        private const val PREFS = "gm_prefs"
        private const val KEY_GAMES = "game_pkgs"
        private const val REQ_VPN = 100
    }
}
