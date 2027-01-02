package bb.geo.net.app

import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.provider.MediaStore
import java.io.File
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

private fun fetch(u: String, ref: String, out: OutputStream) {
  val c = URL(u).openConnection() as HttpURLConnection
  c.connectTimeout = 15000
  c.readTimeout = 30000
  if (ref.startsWith("http")) c.setRequestProperty("Referer", ref)
  check(c.responseCode in 200..299) { "HTTP ${c.responseCode}" }
  c.inputStream.use { it.copyTo(out, 65536) }
}

private fun MainActivity.pick(title: String, names: List<String>, on: (Int) -> Unit) {
  AlertDialog.Builder(this).setTitle(title).setItems(names.toTypedArray()) { _, i -> on(i) }
    .setNegativeButton("Cancel", null).show()
}

/** Reads an .m3u or .m3u8 playlist, then shows the choices for it. */
fun MainActivity.hlsDownload(url: String, ref: String = if (tabs.isNotEmpty()) tab.url else "") {
  toast("Reading playlist...")
  Thread {
    try {
      val body = java.io.ByteArrayOutputStream().also { fetch(url, ref, it) }.toString("UTF-8")
      runOnUiThread { playlist(url, ref, body) }
    } catch (e: Exception) {
      runOnUiThread { toast("Stream error: ${e.message}") }
    }
  }.start()
}

private fun MainActivity.playlist(url: String, ref: String, body: String) {
  val lines = body.removePrefix("\uFEFF").lines().map { it.trim() }.filter { it.isNotEmpty() }
  fun abs(x: String) = URL(URL(url), x).toString()
  if (lines.none { it.startsWith("#EXT-X-") }) {
    // Plain .m3u list: choose an entry, then play or download it.
    var name = ""
    val items = mutableListOf<Pair<String, String>>()
    for (l in lines) {
      if (l.startsWith("#EXTINF")) name = l.substringAfterLast(',')
      else if (!l.startsWith("#")) {
        items.add(name.ifBlank { l.substringAfterLast('/') } to abs(l))
        name = ""
      }
    }
    if (items.isEmpty()) return toast("Playlist is empty")
    pick("Playlist", items.map { it.first }) { i ->
      val u = items[i].second
      pick(items[i].first, listOf("Play", "Download")) { a -> if (a == 0) tab.s.loadUri(u) else managed(u) }
    }
    return
  }
  if (lines.any { it.startsWith("#EXT-X-STREAM-INF") }) {
    if (lines.any { it.startsWith("#EXT-X-MEDIA") && "TYPE=AUDIO" in it && "URI=" in it })
      return toast("Separate audio track: download not supported yet")
    val qualities = lines.indices.filter { lines[it].startsWith("#EXT-X-STREAM-INF") }.mapNotNull { i ->
      val next = lines.drop(i + 1).firstOrNull { !it.startsWith("#") } ?: return@mapNotNull null
      val rate = Regex("[:,]BANDWIDTH=(\\d+)").find(lines[i])?.groupValues?.get(1)?.toLong() ?: 0L
      val size = Regex("RESOLUTION=(\\d+x\\d+)").find(lines[i])?.groupValues?.get(1) ?: "Stream"
      Triple("$size  (${rate / 1000} kbps)", rate, abs(next))
    }.sortedByDescending { it.second }
    pick("Download quality", qualities.map { it.first }) { i -> hlsDownload(qualities[i].third, ref) }
    return
  }
  if (lines.any { it.startsWith("#EXT-X-KEY") && "METHOD=NONE" !in it }) return toast("Encrypted stream: not supported")
  if (lines.any { it.startsWith("#EXT-X-BYTERANGE") }) return toast("This stream type is not supported yet")
  if ("#EXT-X-ENDLIST" !in lines) return toast("Live stream: download not supported")
  val init = lines.firstOrNull { it.startsWith("#EXT-X-MAP") }?.substringAfter("URI=\"")?.substringBefore('"')
  val parts = listOfNotNull(init).plus(lines.filter { !it.startsWith("#") }).map { abs(it) }
  saveStream(parts, ref, if (init != null) "mp4" else "ts")
}

private fun MainActivity.saveStream(parts: List<String>, ref: String, ext: String) {
  val name = "stream-${System.currentTimeMillis()}.$ext"
  val id = name.hashCode()
  val nm = getSystemService(NotificationManager::class.java)
  nm.createNotificationChannel(NotificationChannel("hls", "Stream downloads", NotificationManager.IMPORTANCE_LOW))
  fun note(text: String, done: Int) = nm.notify(id, Notification.Builder(this, "hls")
    .setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle(name).setContentText(text)
    .setProgress(if (done < 0) 0 else parts.size, maxOf(done, 0), false).build())
  toast("Downloading $name")
  val app = applicationContext
  Thread {
    val dir = File(app.cacheDir, "hls/$id").apply { mkdirs() }
    val pool = Executors.newFixedThreadPool(8)
    try {
      val done = AtomicInteger()
      parts.mapIndexed { i, u ->
        pool.submit(Callable {
          var tries = 0
          while (true) {
            try { File(dir, "$i").outputStream().use { fetch(u, ref, it) }; break }
            catch (e: Exception) { if (++tries == 3) throw e }
          }
          val n = done.incrementAndGet()
          if (n % maxOf(1, parts.size / 50) == 0) note("$n / ${parts.size}", n)
        })
      }.forEach { it.get() }
      val values = ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, name) }
      val out = app.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
      app.contentResolver.openOutputStream(out)!!.use { o ->
        parts.indices.forEach { i -> File(dir, "$i").inputStream().use { it.copyTo(o) } }
      }
      note("Saved in Downloads", -1)
    } catch (e: Exception) {
      note("Failed: ${e.cause?.message ?: e.message}", -1)
    } finally {
      pool.shutdownNow()
      dir.deleteRecursively()
    }
  }.start()
}
