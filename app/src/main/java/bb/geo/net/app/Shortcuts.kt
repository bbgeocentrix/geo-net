package bb.geo.net.app

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.view.Gravity
import android.widget.*
import java.io.File
import java.net.URL

const val REQ_SHORTCUT_IMAGE = 63

private fun MainActivity.iconFile(key: String): File {
  val dir = File(filesDir, "icons").apply { mkdirs() }
  return File(dir, key.hashCode().toString() + ".png")
}

private fun MainActivity.savePng(bmp: Bitmap, f: File) =
  f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

/** Chosen picture first, then the cached site icon, then fetch it from the site itself. */
fun MainActivity.showSiteImage(view: ImageView, url: String) {
  val own = iconFile(url)
  val host = Uri.parse(url).host ?: url
  val cached = iconFile("host:$host")
  val file = if (own.exists()) own else cached
  val bmp = if (file.exists()) BitmapFactory.decodeFile(file.path) else null
  if (bmp != null) { view.setImageBitmap(bmp); return }
  view.setImageResource(R.drawable.ic_public)
  view.setColorFilter(NEON)
  iconPool.execute {
    if (cached.exists()) {
      BitmapFactory.decodeFile(cached.path)?.let { b -> runOnUiThread { view.clearColorFilter(); view.setImageBitmap(b) } }
      return@execute
    }
    for (path in listOf("/apple-touch-icon.png", "/favicon.ico")) {
      val icon = runCatching {
        val c = URL("https://$host$path").openConnection()
        c.connectTimeout = 4000; c.readTimeout = 4000
        c.getInputStream().use { BitmapFactory.decodeStream(it) }
      }.getOrNull() ?: continue
      runCatching { savePng(icon, cached) }
      runOnUiThread { view.clearColorFilter(); view.setImageBitmap(icon) }
      break
    }
  }
}

/** A home tile: site image above the title. */
fun MainActivity.siteTile(name: String, url: String?): LinearLayout {
  val dp = resources.displayMetrics.density
  val size = (44 * dp).toInt()
  return LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
    background = glassDrawable(28f)
    setPadding(8, (10 * dp).toInt(), 8, (8 * dp).toInt())
    val image = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
    if (url == null) { image.setImageResource(R.drawable.ic_add) } else showSiteImage(image, url)
    addView(image, LinearLayout.LayoutParams(size, size))
    addView(TextView(context).apply {
      text = name; textSize = 11f; maxLines = 2; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
      setPadding(0, (6 * dp).toInt(), 0, 0)
    })
  }
}

/** Title and address form for a new or edited shortcut. */
fun MainActivity.shortcutDialog(name: String, url: String, done: (String, String) -> Unit) {
  fun field(h: String, v: String) = EditText(this).apply {
    hint = h; setText(v); setSingleLine(); setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
  }
  val title = field("Site title", name)
  val address = field("Site address", url)
  val box = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL; setPadding(40, 16, 40, 0); addView(title); addView(address)
  }
  val b = AlertDialog.Builder(this).setTitle("Shortcut").setView(box)
    .setPositiveButton("OK") { _, _ ->
      var u = address.text.toString().trim()
      if (u.isEmpty()) return@setPositiveButton
      if ("://" !in u) u = "https://$u"
      val n = title.text.toString().replace('\t', ' ').trim().ifEmpty { Uri.parse(u).host ?: u }
      done(n, u)
    }
    .setNegativeButton("Cancel", null)
  if (url.isEmpty() && tabs.isNotEmpty() && tab.url.startsWith("http"))
    b.setNeutralButton("Current page") { _, _ -> done(tab.title.replace('\t', ' ').ifEmpty { tab.url }, tab.url) }
  b.showIcons()
}

private var imageFor: String? = null

fun MainActivity.pickShortcutImage(url: String) {
  imageFor = url
  try {
    startActivityForResult(
      Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), REQ_SHORTCUT_IMAGE)
  } catch (_: Exception) { toast("No file picker") }
}

fun MainActivity.saveShortcutImage(data: Uri) {
  val url = imageFor ?: return
  val bmp = runCatching { contentResolver.openInputStream(data)?.use { BitmapFactory.decodeStream(it) } }.getOrNull()
  if (bmp == null) { toast("Could not read image"); return }
  savePng(Bitmap.createScaledBitmap(bmp, 192, 192, true), iconFile(url))
  imageFor = null
  showHomeDashboard()
}

/** Website icon at the start of a list row. */
fun MainActivity.siteIcon(row: TextView, url: String) {
  val holder = object : ImageView(this) {
    override fun setImageBitmap(bm: android.graphics.Bitmap?) { if (bm != null) row.leftIcon(bm) }
  }
  showSiteImage(holder, url)
}
