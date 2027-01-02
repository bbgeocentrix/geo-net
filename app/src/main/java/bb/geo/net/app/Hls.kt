package bb.geo.net.app

import android.app.AlertDialog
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

private fun fetch(u: String, ref: String, out: OutputStream, range: String? = null) {
  val c = URL(u).openConnection() as HttpURLConnection
  c.connectTimeout = 15000
  c.readTimeout = 30000
  if (ref.startsWith("http")) c.setRequestProperty("Referer", ref)
  if (range != null) c.setRequestProperty("Range", range)
  check(if (range != null) c.responseCode == 206 else c.responseCode in 200..299) { "HTTP ${c.responseCode}" }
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
    val variants = lines.indices.filter { lines[it].startsWith("#EXT-X-STREAM-INF") }.mapNotNull { i ->
      val next = lines.drop(i + 1).firstOrNull { !it.startsWith("#") } ?: return@mapNotNull null
      val rate = attr(lines[i], "BANDWIDTH")?.toLongOrNull() ?: 0L
      Triple("${attr(lines[i], "RESOLUTION") ?: "Stream"}  (${rate / 1000} kbps)", rate, i to abs(next))
    }.sortedByDescending { it.second }
    pick("Download quality", variants.map { it.first }) { n ->
      val (i, video) = variants[n].third
      val group = attr(lines[i], "AUDIO")
      val tracks = lines.filter {
        it.startsWith("#EXT-X-MEDIA") && attr(it, "TYPE") == "AUDIO" && attr(it, "GROUP-ID") == group && attr(it, "URI") != null
      }
      // Separate audio is saved as a second file.
      val audio = tracks.firstOrNull { attr(it, "DEFAULT") == "YES" } ?: tracks.firstOrNull()
      if (audio != null) { toast("Audio is saved as a separate file"); hlsDownload(abs(attr(audio, "URI")!!), ref) }
      hlsDownload(video, ref)
    }
    return
  }
  streamProblem(lines)?.let { return toast(it) }
  val ext = if (lines.any { it.startsWith("#EXT-X-MAP") }) "mp4" else "ts"
  fun begin(mark: String) {
    val job = Job(url, "stream-${System.nanoTime()}.$ext")
    job.referer = ref
    job.mime = mark // marks a stream job, also after an app restart
    jobs.add(0, job)
    Downloads.save(this)
    job.start(this)
    toast("Downloading ${job.name}")
  }
  if ("#EXT-X-ENDLIST" in lines) return begin("hls/$ext")
  val minutes = listOf(5, 15, 60)
  pick("Live stream: record for", minutes.map { "$it minutes" }) { begin("hls/$ext/${minutes[it]}") }
}

private fun attr(line: String, key: String): String? =
  Regex("[:,]$key=(\"[^\"]*\"|[^,]*)").find(line)?.groupValues?.get(1)?.trim('"')

/** Standard HLS AES-128 is supported. DRM (SAMPLE-AES, FairPlay, Widevine) is not. */
private fun streamProblem(lines: List<String>): String? =
  if (lines.any {
      (it.startsWith("#EXT-X-KEY") || it.startsWith("#EXT-X-SESSION-KEY")) && attr(it, "METHOD") != "NONE" &&
        (attr(it, "METHOD") != "AES-128" || (attr(it, "KEYFORMAT") ?: "identity") != "identity")
    }) "DRM-protected stream: not supported" else null

private class Seg(val seq: Long, val url: String, val range: String?, val key: String?, val iv: String?)

private fun segments(base: String, lines: List<String>): List<Seg> {
  fun abs(x: String) = URL(URL(base), x).toString()
  val out = mutableListOf<Seg>()
  var seq = 0L
  var key: String? = null
  var iv: String? = null
  var size: String? = null
  var next = 0L
  fun range(spec: String): String {
    val n = spec.substringBefore('@').toLong()
    val from = spec.substringAfter('@', "").toLongOrNull() ?: next
    next = from + n
    return "bytes=$from-${next - 1}"
  }
  for (l in lines) {
    if (l.startsWith("#EXT-X-MEDIA-SEQUENCE:")) seq = l.substringAfter(':').toLong()
    else if (l.startsWith("#EXT-X-KEY")) {
      key = if (attr(l, "METHOD") == "AES-128") abs(attr(l, "URI")!!) else null
      iv = attr(l, "IV")
    } else if (l.startsWith("#EXT-X-MAP")) {
      out.add(Seg(-1, abs(attr(l, "URI")!!), attr(l, "BYTERANGE")?.let { range(it) }, if (iv != null) key else null, iv))
    } else if (l.startsWith("#EXT-X-BYTERANGE:")) size = l.substringAfter(':')
    else if (!l.startsWith("#")) {
      out.add(Seg(seq++, abs(l), size?.let { range(it) }, key, iv))
      size = null
    }
  }
  return out
}

/** Downloads, resumes or records a stream job on the job's own thread. */
fun Job.runStream(act: MainActivity) {
  val dir = File(act.cacheDir, "hls/$id").apply { mkdirs() }
  val pool = Executors.newFixedThreadPool(8)
  val keys = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()
  fun bytesOf(u: String, range: String? = null) =
    java.io.ByteArrayOutputStream().also { fetch(u, referer, it, range) }.toByteArray()
  fun load(): List<String> =
    String(bytesOf(url)).removePrefix("\uFEFF").lines().map { it.trim() }.filter { it.isNotEmpty() }
  fun save(s: Seg, part: File) {
    if (part.exists()) return
    var tries = 0
    while (true) {
      try {
        var data = bytesOf(s.url, s.range)
        if (s.key != null) {
          val iv = ByteArray(16)
          if (s.iv != null) {
            val hex = s.iv.substring(2).padStart(32, '0')
            for (i in 0 until 16) iv[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
          } else for (i in 0 until 8) iv[15 - i] = (s.seq shr (8 * i)).toByte()
          val c = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding")
          c.init(javax.crypto.Cipher.DECRYPT_MODE,
            javax.crypto.spec.SecretKeySpec(keys.getOrPut(s.key) { bytesOf(s.key) }, "AES"),
            javax.crypto.spec.IvParameterSpec(iv))
          data = c.doFinal(data)
        }
        val tmp = File(part.path + ".tmp")
        tmp.writeBytes(data)
        check(tmp.renameTo(part)) { "Storage error" }
        return
      } catch (e: Exception) { if (++tries == 3) throw e }
    }
  }
  val begin = System.currentTimeMillis()
  var total = 0L
  var count = 0
  fun progress(part: File, of: Int) {
    total += part.length()
    count++
    val speed = total * 1000 / maxOf(1L, System.currentTimeMillis() - begin)
    done = total
    size = if (of > 0) total * of / count else -1L
    info = (if (of > 0) "$percent% · $count/$of parts" else "Recording · $count parts") +
      " · %.1f MB/s (%.1f Mbps)".format(speed / 1048576.0, speed * 8 / 1_000_000.0)
    Notify.progress(act, notifyId, name, percent, of <= 0, info)
  }
  try {
    var lines = load()
    streamProblem(lines)?.let { error(it) }
    val files = mutableListOf<File>()
    val limit = mime.split('/').getOrNull(2)?.toLong()
    if (limit == null) {
      val list = segments(url, lines)
      val tasks = list.mapIndexed { i, s ->
        val part = File(dir, "$i")
        files.add(part)
        pool.submit(Callable { if (state == "running") save(s, part); part })
      }
      tasks.forEach { val part = it.get(); if (state == "running") progress(part, list.size) }
    } else {
      var last = -2L
      val end = begin + limit * 60_000
      while (state == "running") {
        streamProblem(lines)?.let { error(it) }
        for (s in segments(url, lines).filter { it.seq > last || (files.isEmpty() && it.seq == -1L) }) {
          if (state != "running" || System.currentTimeMillis() >= end) break
          val part = File(dir, "${files.size}")
          part.delete()
          save(s, part)
          files.add(part)
          last = maxOf(last, s.seq)
          progress(part, 0)
        }
        if ("#EXT-X-ENDLIST" in lines || System.currentTimeMillis() >= end) break
        Thread.sleep(3000)
        lines = load()
      }
    }
    if (state != "running") return
    val type = if (mime.startsWith("hls/mp4")) "video/mp4" else "video/mp2t"
    val values = ContentValues().apply {
      put(MediaStore.Downloads.DISPLAY_NAME, name)
      put(MediaStore.Downloads.MIME_TYPE, type)
    }
    val out = act.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
    act.contentResolver.openOutputStream(out)!!.use { o -> files.forEach { f -> f.inputStream().use { it.copyTo(o) } } }
    uri = out
    mime = type
    size = done
    finished = System.currentTimeMillis()
    state = "done"
    info = "Completed"
    dir.deleteRecursively()
  } catch (e: Exception) {
    if (state == "running") {
      state = "failed"
      info = "Failed: ${e.cause?.message ?: e.message}"
    }
  } finally {
    pool.shutdownNow()
    busy = false
    act.getSystemService(NotificationManager::class.java).cancel(notifyId)
    Downloads.save(act)
  }
}
