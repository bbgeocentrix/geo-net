package bb.geo.net.app

import android.app.Activity
import android.app.AlertDialog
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

/** Built-in viewer for video, audio, image, html, text and PDF.
 *  Tools button shows category options (images / documents). */
class ViewerActivity : Activity() {
  private var pdf: PdfRenderer? = null
  private var textBody: String = ""
  private var web: WebView? = null
  private var textView: TextView? = null

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    val uri = intent.data ?: return finish()
    val name = intent.getStringExtra("name") ?: "file"
    val kind = intent.getStringExtra("kind") ?: "txt"
    title = name

    val root = FrameLayout(this).apply {
      setBackgroundColor(Color.BLACK)
      fitsSystemWindows = true
    }
    setContentView(root)

    // Top tools bar (in-viewer tools options, not system OptionsMenu)
    val toolsBar = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      setBackgroundColor(Color.parseColor("#CC101010"))
      setPadding(16, 24, 16, 16)
      gravity = Gravity.CENTER_VERTICAL
    }
    toolsBar.addView(TextView(this).apply {
      text = name.take(28)
      setTextColor(Color.WHITE)
      textSize = 15f
      setPadding(8, 0, 8, 0)
      layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
    })
    fun toolBtn(label: String, action: () -> Unit) = Button(this).apply {
      text = label
      textSize = 12f
      setTextColor(Color.WHITE)
      setBackgroundColor(Color.parseColor("#2F8CFF"))
      setPadding(20, 8, 20, 8)
      setOnClickListener { action() }
    }
    toolsBar.addView(toolBtn("Tools") { showTools(kind, uri, name) })
    toolsBar.addView(toolBtn("Close") { finish() })
    root.addView(toolsBar, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

    val content = FrameLayout(this)
    root.addView(content, FrameLayout.LayoutParams(-1, -1).apply {
      topMargin = (56 * resources.displayMetrics.density).toInt()
    })

    try {
      when (kind) {
        "video", "audio" -> {
          val v = VideoView(this)
          if (kind == "audio") {
            content.addView(ImageView(this).apply { thumb(context, uri, kind) },
              FrameLayout.LayoutParams(600, 600, Gravity.CENTER))
          }
          content.addView(v, FrameLayout.LayoutParams(-1, if (kind == "audio") 300 else -1,
            if (kind == "audio") Gravity.BOTTOM else Gravity.CENTER))
          mediaControls(content, v)
          val mc = MediaController(this)
          mc.setAnchorView(v)
          v.setMediaController(mc)
          v.setOnPreparedListener { v.start(); mc.show(0) }
          v.setVideoURI(uri)
        }
        "image" -> content.addView(ImageView(this).apply {
          setImageDrawable(ImageDecoder.decodeDrawable(ImageDecoder.createSource(contentResolver, uri)) { d, info, _ ->
            d.setTargetSampleSize(maxOf(1, maxOf(info.size.width, info.size.height) / 2048))
          }.also { (it as? android.graphics.drawable.Animatable)?.start() })
          scaleType = ImageView.ScaleType.FIT_CENTER
        })
        "pdf" -> {
          val r = PdfRenderer(contentResolver.openFileDescriptor(uri, "r")!!)
          pdf = r
          val width = resources.displayMetrics.widthPixels
          content.addView(ListView(this).apply {
            adapter = object : BaseAdapter() {
              override fun getCount() = r.pageCount
              override fun getItem(i: Int) = i
              override fun getItemId(i: Int) = i.toLong()
              override fun getView(i: Int, old: View?, parent: ViewGroup): View =
                ((old as? ImageView) ?: ImageView(this@ViewerActivity).apply { adjustViewBounds = true })
                  .apply { setImageBitmap(pdfPage(r, i, width)) }
            }
          })
        }
        else -> {
          val bytes = contentResolver.openInputStream(uri)!!.use { s ->
            val buf = ByteArray(1_048_576); var n = 0
            while (n < buf.size) {
              val k = s.read(buf, n, buf.size - n)
              if (k < 0) break
              n += k
            }
            buf.copyOf(n)
          }
          textBody = String(bytes)
          if (kind == "html") {
            web = WebView(this).apply {
              settings.javaScriptEnabled = false
              settings.allowFileAccess = false
              loadDataWithBaseURL(null, textBody, "text/html", "utf-8", null)
            }
            content.addView(web)
          } else {
            textView = TextView(this).apply {
              text = textBody
              setTextColor(Color.WHITE)
              setPadding(32, 32, 32, 32)
              setTextIsSelectable(true)
            }
            content.addView(ScrollView(this).apply { addView(textView) })
          }
        }
      }
    } catch (_: Throwable) {
      Toast.makeText(this, "Can't open this file", Toast.LENGTH_LONG).show()
      finish()
    }
  }

  /** Category tools options inside the viewer (not system Options menu). */
  private fun showTools(kind: String, uri: Uri, name: String) {
    val mime = contentResolver.getType(uri) ?: "*/*"
    val items = when (kind) {
      "image" -> listOf("Share", "Open with", "Set wallpaper", "Copy", "Info")
      "pdf", "html", "txt", "doc" -> listOf("Share", "Open with", "Find in page", "Copy all text", "Info")
      "video", "audio" -> listOf("Share", "Open with", "Info")
      else -> listOf("Share", "Open with", "Info")
    }
    AlertDialog.Builder(this)
      .setTitle("Tools · $kind")
      .setItems(items.toTypedArray()) { _, i ->
        when (items[i]) {
          "Share" -> startActivity(Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
              .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share"))
          "Open with" -> startActivity(Intent.createChooser(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
              .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Open with"))
          "Set wallpaper" -> try {
            val bmp = BitmapFactory.decodeStream(contentResolver.openInputStream(uri))
            android.app.WallpaperManager.getInstance(this).setBitmap(bmp)
            Toast.makeText(this, "Wallpaper set", Toast.LENGTH_SHORT).show()
          } catch (_: Exception) {
            Toast.makeText(this, "Failed", Toast.LENGTH_SHORT).show()
          }
          "Copy" -> try {
            val cr = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cr.setPrimaryClip(android.content.ClipData.newUri(contentResolver, name, uri))
            Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
          } catch (_: Exception) {}
          "Copy all text" -> {
            val body = textBody.ifEmpty { textView?.text?.toString() ?: "" }
            if (body.isNotEmpty()) {
              val cr = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
              cr.setPrimaryClip(android.content.ClipData.newPlainText("text", body))
              Toast.makeText(this, "Text copied", Toast.LENGTH_SHORT).show()
            } else Toast.makeText(this, "No text", Toast.LENGTH_SHORT).show()
          }
          "Find in page" -> {
            val input = EditText(this).apply { hint = "Find text"; setSingleLine() }
            AlertDialog.Builder(this).setTitle("Find in page").setView(input)
              .setPositiveButton("Find") { _, _ ->
                val q = input.text.toString()
                if (q.isEmpty()) return@setPositiveButton
                when {
                  web != null -> web!!.findAllAsync(q)
                  textView != null -> {
                    val full = textView!!.text.toString()
                    val idx = full.indexOf(q, ignoreCase = true)
                    if (idx >= 0) {
                      val spanned = android.text.SpannableString(full)
                      spanned.setSpan(
                        android.text.style.BackgroundColorSpan(0xFFFFEB3B.toInt()),
                        idx, idx + q.length,
                        android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                      textView!!.text = spanned
                      textView!!.requestFocus()
                      Toast.makeText(this, "Found at $idx", Toast.LENGTH_SHORT).show()
                    } else Toast.makeText(this, "Not found", Toast.LENGTH_SHORT).show()
                  }
                  else -> Toast.makeText(this, "Find not available for this type", Toast.LENGTH_SHORT).show()
                }
              }.setNegativeButton("Cancel", null).show()
          }
          "Info" -> AlertDialog.Builder(this)
            .setTitle(name)
            .setMessage("Type: $kind\nMIME: $mime\nURI: ${uri.toString().take(120)}")
            .setPositiveButton("OK", null).show()
        }
      }.show()
  }

  override fun onDestroy() {
    pdf?.close()
    web?.destroy()
    super.onDestroy()
  }
}
