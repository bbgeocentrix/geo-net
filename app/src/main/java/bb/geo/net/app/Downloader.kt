package bb.geo.net.app

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject

class Job(val url: String, var name: String, val id: String = System.nanoTime().toString()) {
  @Volatile var state = "running"
  var size = -1L
  var done = 0L
  var mime = "application/octet-stream"
  var referer = ""
  var boost = false
  @Volatile private var live = 0
  var uri: Uri? = null
  var started = System.currentTimeMillis()
  var finished = 0L
  val parts = mutableListOf<LongArray>() // next byte, end (exclusive)
  @Volatile var busy = false
  val notifyId = (id.toLong() % 100000).toInt()
  fun temp(c: Context) = File(c.filesDir, "dl_$id")

  private var tick: (() -> Unit)? = null
  private var last = 0L
  private var lastDone = 0L
  @Volatile var info = "Starting…"
  val percent get() = if (size > 0) (done * 100 / size).toInt().coerceIn(0, 100) else 0

  private fun mb(b: Long) = "%.1f MB".format(b / 1048576.0)

  private fun describe(elapsed: Long): String {
    val speed = ((done - lastDone) * 1000 / elapsed.coerceAtLeast(1)).coerceAtLeast(0)
    lastDone = done
    val total = if (size > 0) "$percent% · ${mb(done)} / ${mb(size)}" else mb(done)
    val left = if (size > 0 && speed > 0) " · ${(size - done) / speed / 60}m ${(size - done) / speed % 60}s left" else ""
    return "$total · ${mb(speed)}/s (${"%.1f".format(speed * 8 / 1_000_000.0)} Mbps)$left" + if (live > 1) " · $live connections" else ""
  }
  @Synchronized private fun count(n: Int) {
    done += n
    val now = System.currentTimeMillis()
    if (now - last > 1000) { info = describe(now - last); last = now; tick?.invoke() }
  }

  private fun open(range: String?) = (URL(url).openConnection() as HttpURLConnection).apply {
    connectTimeout = 15000; readTimeout = 30000
    setRequestProperty("Accept-Encoding", "identity")
    setRequestProperty("User-Agent", "Mozilla/5.0 (Android 14; Mobile; rv:140.0) Gecko/140.0 Firefox/140.0")
    if (referer.startsWith("http")) setRequestProperty("Referer", referer)
    if (range != null) setRequestProperty("Range", "bytes=$range")
    if (responseCode >= 400) throw java.io.IOException("HTTP $responseCode")
  }

  private fun copy(i: InputStream, f: RandomAccessFile, part: LongArray?) {
    val b = ByteArray(if (parts.size > 100) 16384 else 262144)
    while (state == "running") {
      val n = i.read(b); if (n < 0) break
      f.write(b, 0, n); count(n)
      if (part != null) part[0] += n.toLong()
    }
  }

  /** Downloads one piece, resuming from its last byte after a dropped connection. */
  private fun fetchPart(act: MainActivity, p: LongArray) {
    var tries = 0
    while (tries < 4 && p[0] < p[1] && state == "running") {
      val before = p[0]
      try {
        val c = open("${p[0]}-${p[1] - 1}")
        if (c.responseCode == 206) RandomAccessFile(temp(act), "rw").use { f ->
          f.seek(p[0]); c.inputStream.use { copy(it, f, p) }
        }
      } catch (_: Exception) {}
      if (p[0] > before) tries = 0 else { tries++; Thread.sleep(700L * tries) }
    }
  }

  fun start(act: MainActivity) {
    state = "running"
    if (busy) return
    busy = true
    DownloadService.keepAlive(act.applicationContext)
    last = System.currentTimeMillis(); lastDone = done; info = "Starting…"
    if (mime.startsWith("hls/")) { thread { runStream(act) }; return }
    tick = { if (state == "running") Notify.progress(act, notifyId, name, percent, size <= 0, info) }
    thread {
      try {
        Notify.progress(act, notifyId, name, 0, true)
        if (parts.isEmpty()) {
          done = 0
          val c = open("0-0")
          mime = c.contentType ?: mime
          val total = c.getHeaderField("Content-Range")?.substringAfter('/')?.toLongOrNull()
          if (c.responseCode == 206 && total != null) {
            size = total
            // Boost uses many small pieces, so fast connections keep taking more work.
            val n = (total / if (boost) 262_144L else 65_536L).toInt().coerceIn(1, if (boost) 1000 else 10)
            for (k in 0 until n) parts.add(longArrayOf(total * k / n, total * (k + 1) / n))
          } else if (boost) act.runOnUiThread { act.toast("This server does not allow boost. Using one connection.") }
          c.disconnect()
        }
        if (parts.isEmpty()) {
          done = 0
          val c = open(null)
          size = c.contentLengthLong
          RandomAccessFile(temp(act), "rw").use { f -> f.setLength(0); c.inputStream.use { copy(it, f, null) } }
        } else {
          val queue = java.util.concurrent.ConcurrentLinkedQueue(parts.filter { it[0] < it[1] })
          val workers = if (boost) minOf(act.prefs.getInt("conns", CONNS_DEFAULT), queue.size).coerceAtLeast(1) else minOf(10, queue.size).coerceAtLeast(1)
          live = workers
          (1..workers).map {
            thread {
              while (state == "running") fetchPart(act, queue.poll() ?: break)
            }
          }.forEach { it.join() }
          // Some servers limit connections: finish any missing pieces one at a time.
          live = 1
          parts.filter { it[0] < it[1] }.forEach { fetchPart(act, it) }
        }
        if (state == "running") {
          if (parts.any { it[0] < it[1] } || (size > 0 && done < size)) viaEngine(act) else publish(act)
        }
      } catch (e: Throwable) {
        val blocked = e.message == "HTTP 403" || e.message == "HTTP 401" || e.message == "HTTP 429"
        if (blocked && state == "running" && runCatching { viaEngine(act) }.isSuccess) { } else {
        if (state == "running") state = "failed"
        act.runOnUiThread { act.toast("Download failed: ${e.message?.take(60)}") }
        }
      }
      busy = false
      if (state == "cancelled" || state == "removed") temp(act).delete()
      try {
        if (state == "done" || state == "failed") Notify.complete(act, notifyId, "$name · ${mb(done)}", state == "done")
        else act.getSystemService(android.app.NotificationManager::class.java).cancel(notifyId)
      } catch (_: Throwable) {}
      Downloads.save(act)
      if (state == "running") act.runOnUiThread { start(act) }
    }
  }

  /** Single connection through the browser engine, which sends the site's cookies. */
  private fun viaEngine(act: MainActivity) {
    parts.clear(); done = 0; lastDone = 0; size = -1
    val request = org.mozilla.geckoview.WebRequest.Builder(url)
    if (referer.startsWith("http")) request.referrer(referer)
    val r = org.mozilla.geckoview.GeckoWebExecutor(act.runtime).fetch(request.build()).poll(30000)!!
    if (r.statusCode >= 400) throw java.io.IOException("HTTP ${r.statusCode}")
    size = r.headers.entries.firstOrNull { it.key.equals("content-length", true) }?.value?.toLongOrNull() ?: -1L
    RandomAccessFile(temp(act), "rw").use { f -> f.setLength(0); r.body!!.use { copy(it, f, null) } }
    if (state == "running") { if (size > 0 && done < size) state = "failed" else publish(act) }
  }

  /** Used for responses the engine already opened (keeps cookies / login). */
  fun stream(act: MainActivity, body: InputStream) {
    busy = true
    DownloadService.keepAlive(act.applicationContext)
    last = System.currentTimeMillis(); lastDone = done; info = "Starting…"
    tick = { if (state == "running") Notify.progress(act, notifyId, name, percent, size <= 0, info) }
    thread {
      try {
        RandomAccessFile(temp(act), "rw").use { f -> body.use { copy(it, f, null) } }
        if (state == "running") { if (size > 0 && done < size) state = "failed" else publish(act) }
      } catch (e: Throwable) {
        if (state == "running") state = "failed"
        act.runOnUiThread { act.toast("Download failed: ${e.message?.take(60)}") }
      }
      busy = false
      if (state == "cancelled") temp(act).delete()
      try {
        if (state == "done" || state == "failed") Notify.complete(act, notifyId, "$name · ${mb(done)}", state == "done")
        else act.getSystemService(android.app.NotificationManager::class.java).cancel(notifyId)
      } catch (_: Throwable) {}
      Downloads.save(act)
    }
  }

  private fun publish(act: MainActivity) {
    if ('.' !in name) android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime.substringBefore(';').trim())
      ?.let { name = "$name.$it" }
    fixName(temp(act).inputStream().use { i -> ByteArray(12).also { i.read(it) } })
    val v = ContentValues().apply {
      put(MediaStore.Downloads.DISPLAY_NAME, name); put(MediaStore.Downloads.MIME_TYPE, mime)
    }
    val u = act.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)!!
    act.contentResolver.openOutputStream(u)!!.use { o -> temp(act).inputStream().use { it.copyTo(o, 262144) } }
    uri = u; temp(act).delete(); finished = System.currentTimeMillis(); state = "done"
  }
}

val jobs = CopyOnWriteArrayList<Job>()

object Downloads {
  @Synchronized fun save(act: MainActivity) {
    val a = JSONArray()
    jobs.forEach { j ->
      a.put(JSONObject().put("url", j.url).put("name", j.name).put("id", j.id).put("boost", j.boost).put("state", j.state)
        .put("size", j.size).put("done", j.done).put("mime", j.mime).put("started", j.started).put("finished", j.finished).put("uri", j.uri?.toString() ?: "")
        .put("parts", JSONArray(j.parts.map { "${it[0]}:${it[1]}" })))
    }
    act.prefs.edit().putString("downloads", a.toString()).apply()
  }

  fun load(act: MainActivity) {
    if (jobs.isNotEmpty()) return
    try {
      val a = JSONArray(act.prefs.getString("downloads", "[]"))
      for (i in 0 until a.length()) {
        val o = a.getJSONObject(i)
        val j = Job(o.getString("url"), o.getString("name"), o.getString("id"))
        j.state = o.getString("state").let { if (it == "running") "paused" else it }
        j.size = o.getLong("size"); j.done = o.getLong("done"); j.mime = o.getString("mime"); j.boost = o.optBoolean("boost")
        j.started = o.optLong("started"); j.finished = o.optLong("finished")
        o.getString("uri").let { if (it.isNotEmpty()) j.uri = Uri.parse(it) }
        val p = o.getJSONArray("parts")
        for (k in 0 until p.length()) j.parts.add(p.getString(k).split(":").map { it.toLong() }.toLongArray())
        // Show the real state of restored downloads instead of "Starting".
        j.info = when (j.state) { "done" -> "Completed"; "paused" -> "Paused · ${j.percent}%"; "failed" -> "Failed"; else -> j.state }
        jobs.add(j)
      }
    } catch (_: Exception) {}
  }
}

fun MainActivity.managed(url: String, suggested: String? = null, boost: Boolean = true) {
  if (url.lowercase().contains(".m3u8") || url.substringBefore('?').lowercase().endsWith(".m3u")) return hlsDownload(url)
  val j = Job(url, suggested ?: android.webkit.URLUtil.guessFileName(url, null, null))
  if (tabs.isNotEmpty()) j.referer = tab.url
  j.boost = boost
  jobs.add(0, j); Downloads.save(this); j.start(this)
  toast("Downloading ${j.name}")
}
