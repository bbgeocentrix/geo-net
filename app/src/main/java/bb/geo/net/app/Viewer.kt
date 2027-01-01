package bb.geo.net.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.util.LruCache
import android.util.Size
import android.view.*
import android.webkit.WebView
import android.widget.*

fun fileKind(name: String, mime: String): String {
  val e = name.substringAfterLast('.', "").lowercase()
  return when {
    e == "apk" -> "apk"
    e == "pdf" || mime == "application/pdf" -> "pdf"
    e in setOf("html", "htm", "xhtml") || mime == "text/html" -> "html"
    mime.startsWith("video/") || e in setOf("mp4", "mkv", "webm", "3gp", "mov") -> "video"
    mime.startsWith("audio/") || e in setOf("mp3", "m4a", "ogg", "wav", "flac", "aac", "opus") -> "audio"
    mime.startsWith("image/") || e in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp") -> "image"
    mime.startsWith("text/") || e in setOf("txt", "log", "md", "json", "xml", "csv", "srt") -> "txt"
    e in setOf("zip", "rar", "7z", "gz") -> "zip"
    e in setOf("doc", "docx", "xls", "xlsx", "ppt", "pptx") -> "doc"
    else -> "file"
  }
}

fun kindIcon(k: String) = when (k) {
  "video" -> R.drawable.ic_f_video; "audio" -> R.drawable.ic_f_audio; "image" -> R.drawable.ic_f_image
  "pdf" -> R.drawable.ic_f_pdf; "txt" -> R.drawable.ic_f_txt; "html" -> R.drawable.ic_f_html
  "apk" -> R.drawable.ic_f_apk; "zip" -> R.drawable.ic_f_zip; "doc" -> R.drawable.ic_f_doc
  else -> R.drawable.ic_f_file
}

private fun pdfPage(r: PdfRenderer, i: Int, width: Int): Bitmap = r.openPage(i).use { p ->
  val b = Bitmap.createBitmap(width, maxOf(1, width * p.height / p.width), Bitmap.Config.ARGB_8888)
  b.eraseColor(Color.WHITE); p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY); b
}

private val thumbs = LruCache<String, Bitmap>(80)

/** 1:1 thumbnail; the file type icon stays when none can be made. */
fun ImageView.thumb(c: Context, uri: Uri?, kind: String) {
  scaleType = ImageView.ScaleType.CENTER_CROP
  setImageResource(kindIcon(kind))
  if (uri == null || kind !in setOf("image", "video", "audio", "pdf")) return
  val key = uri.toString()
  thumbs.get(key)?.let { setImageBitmap(it); return }
  Thread {
    val b = runCatching {
      if (kind == "pdf") c.contentResolver.openFileDescriptor(uri, "r")!!.use { fd -> PdfRenderer(fd).use { pdfPage(it, 0, 192) } }
      else c.contentResolver.loadThumbnail(uri, Size(192, 192), null)
    }.getOrNull() ?: return@Thread
    thumbs.put(key, b); post { setImageBitmap(b) }
  }.start()
}

/** Built-in viewer for video, audio, image, html, text and PDF. */
class ViewerActivity : Activity() {
  private var pdf: PdfRenderer? = null

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    val uri = intent.data ?: return finish()
    title = intent.getStringExtra("name")
    val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK); fitsSystemWindows = true }
    setContentView(root)
    try {
      when (val kind = intent.getStringExtra("kind") ?: "txt") {
        "video", "audio" -> {
          val v = VideoView(this)
          if (kind == "audio") root.addView(ImageView(this).apply { thumb(context, uri, kind) }, FrameLayout.LayoutParams(600, 600, Gravity.CENTER))
          root.addView(v, FrameLayout.LayoutParams(-1, if (kind == "audio") 300 else -1, if (kind == "audio") Gravity.BOTTOM else Gravity.CENTER))
          mediaControls(root, v)
          val mc = MediaController(this); mc.setAnchorView(v); v.setMediaController(mc)
          v.setOnPreparedListener { v.start(); mc.show(0) }
          v.setVideoURI(uri)
        }
        "image" -> root.addView(ImageView(this).apply {
          setImageDrawable(ImageDecoder.decodeDrawable(ImageDecoder.createSource(contentResolver, uri)) { d, info, _ ->
            d.setTargetSampleSize(maxOf(1, maxOf(info.size.width, info.size.height) / 2048))
          }.also { (it as? android.graphics.drawable.Animatable)?.start() })
        })
        "pdf" -> {
          val r = PdfRenderer(contentResolver.openFileDescriptor(uri, "r")!!); pdf = r
          val width = resources.displayMetrics.widthPixels
          root.addView(ListView(this).apply {
            adapter = object : BaseAdapter() {
              override fun getCount() = r.pageCount
              override fun getItem(i: Int) = i
              override fun getItemId(i: Int) = i.toLong()
              override fun getView(i: Int, old: View?, parent: ViewGroup): View =
                ((old as? ImageView) ?: ImageView(this@ViewerActivity).apply { adjustViewBounds = true }).apply { setImageBitmap(pdfPage(r, i, width)) }
            }
          })
        }
        else -> {
          // Text is capped at 1 MB; downloaded HTML runs with scripts off.
          val bytes = contentResolver.openInputStream(uri)!!.use { s ->
            val buf = ByteArray(1_048_576); var n = 0
            while (n < buf.size) { val k = s.read(buf, n, buf.size - n); if (k < 0) break; n += k }
            buf.copyOf(n)
          }
          val text = String(bytes)
          if (kind == "html") root.addView(WebView(this).apply {
            settings.javaScriptEnabled = false; settings.allowFileAccess = false
            loadDataWithBaseURL(null, text, "text/html", "utf-8", null)
          }) else root.addView(ScrollView(this).apply {
            addView(TextView(context).apply { this.text = text; setTextColor(Color.WHITE); setPadding(32, 32, 32, 32); setTextIsSelectable(true) })
          })
        }
      }
    } catch (_: Throwable) { Toast.makeText(this, "Can't open this file", Toast.LENGTH_LONG).show(); finish() }
  }


  override fun onCreateOptionsMenu(menu: Menu): Boolean {
    val kind = intent.getStringExtra("kind") ?: "txt"
    when (kind) {
      "image" -> {
        menu.add(0, 1, 0, "Share")
        menu.add(0, 2, 0, "Open with")
        menu.add(0, 3, 0, "Set wallpaper")
        menu.add(0, 4, 0, "Copy")
      }
      "pdf", "html", "txt", "doc" -> {
        menu.add(0, 1, 0, "Share")
        menu.add(0, 2, 0, "Open with")
        menu.add(0, 5, 0, "Find in page")
        menu.add(0, 6, 0, "Copy all text")
      }
      else -> {
        menu.add(0, 1, 0, "Share")
        menu.add(0, 2, 0, "Open with")
      }
    }
    return true
  }

  override fun onOptionsItemSelected(item: MenuItem): Boolean {
    val uri = intent.data ?: return false
    val name = intent.getStringExtra("name") ?: "file"
    val mime = contentResolver.getType(uri) ?: "*/*"
    when (item.itemId) {
      1 -> startActivity(Intent.createChooser(
        Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
          .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share"))
      2 -> startActivity(Intent.createChooser(
        Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
          .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Open with"))
      3 -> try {
        val bmp = android.graphics.BitmapFactory.decodeStream(contentResolver.openInputStream(uri))
        android.app.WallpaperManager.getInstance(this).setBitmap(bmp)
        Toast.makeText(this, "Wallpaper set", Toast.LENGTH_SHORT).show()
      } catch (_: Exception) { Toast.makeText(this, "Failed", Toast.LENGTH_SHORT).show() }
      4 -> try {
        val cr = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cr.setPrimaryClip(android.content.ClipData.newUri(contentResolver, name, uri))
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
      } catch (_: Exception) {}
      5, 6 -> Toast.makeText(this, "Use long-press select in text view", Toast.LENGTH_SHORT).show()
    }
    return true
  }

  override fun onDestroy() { pdf?.close(); super.onDestroy() }
}
