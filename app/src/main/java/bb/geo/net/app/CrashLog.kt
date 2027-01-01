package bb.geo.net.app

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context

/** Saves the last Java crash so it can be copied on the next start. */
fun installCrashLog(c: Context) {
  val app = c.applicationContext
  val before = Thread.getDefaultUncaughtExceptionHandler()
  if (before is CrashSaver) return
  Thread.setDefaultUncaughtExceptionHandler(CrashSaver(app, before))
}

class CrashSaver(private val app: Context, private val next: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
  override fun uncaughtException(t: Thread, e: Throwable) {
    app.getSharedPreferences("geo", 0).edit().putString("last_crash", e.stackTraceToString().take(6000)).commit()
    next?.uncaughtException(t, e)
  }
}

fun MainActivity.showLastCrash() {
  val log = prefs.getString("last_crash", null) ?: return
  prefs.edit().remove("last_crash").apply()
  AlertDialog.Builder(this).setTitle("GEO-NET crashed last time").setMessage(log.take(1500))
    .setPositiveButton("Copy log") { _, _ ->
      getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("crash", log))
    }
    .setNegativeButton("Close", null).showBottom()
}
