package bb.geo.net.app

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.*

class DownloadService : Service() {
  private val handler = Handler(Looper.getMainLooper())
  private var wake: PowerManager.WakeLock? = null
  private val check = object : Runnable {
    override fun run() {
      val active = jobs.filter { it.busy && it.state == "running" }
      if (jobs.none { it.busy }) { stopSelf(); return }
      active.firstOrNull()?.let { j ->
        val more = if (active.size > 1) " (+${active.size - 1} more)" else ""
        getSystemService(NotificationManager::class.java).notify(1, build(j.name + more, j.info, j.percent))
      }
      handler.postDelayed(this, 1000)
    }
  }

  private fun build(title: String, text: String, percent: Int): Notification {
    val open = PendingIntent.getActivity(this, 0, Intent(this, DownloadsActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
    return Notification.Builder(this, "bg").setSmallIcon(R.drawable.ic_download)
      .setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text)).setProgress(100, percent, percent == 0)
      .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).build()
  }

  override fun onBind(i: Intent?): IBinder? = null

  override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
    getSystemService(NotificationManager::class.java)
      .createNotificationChannel(NotificationChannel("bg", "Background downloads", NotificationManager.IMPORTANCE_LOW))
    val j = jobs.firstOrNull { it.busy }
    val n = build(j?.name ?: "GEO-NET", j?.info ?: "Starting…", j?.percent ?: 0)
    try { startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) }
    catch (_: Exception) { stopSelf(); return START_NOT_STICKY }
    if (wake == null) wake = getSystemService(PowerManager::class.java)
      .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "geonet:download").apply { acquire(6 * 60 * 60 * 1000L) }
    handler.removeCallbacks(check); handler.postDelayed(check, 1000)
    return START_NOT_STICKY
  }

  // Android 15+ limits data-sync services; pause cleanly so the user can resume.
  override fun onTimeout(startId: Int, fgsType: Int) {
    jobs.filter { it.state == "running" }.forEach { it.state = "paused" }
    stopSelf()
  }

  override fun onDestroy() {
    handler.removeCallbacks(check)
    wake?.let { if (it.isHeld) it.release() }
    super.onDestroy()
  }

  companion object {
    fun keepAlive(c: Context) {
      try { c.startService(Intent(c, DownloadService::class.java)) } catch (_: Exception) {}
    }
  }
}
