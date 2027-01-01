package bb.geo.net.app

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.widget.TextView
import org.mozilla.geckoview.WebExtension

val iconPool: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newFixedThreadPool(4)

fun TextView.leftIcon(bmp: Bitmap) {
  val size = (24 * resources.displayMetrics.density).toInt()
  val d = BitmapDrawable(resources, bmp).apply { setBounds(0, 0, size, size) }
  compoundDrawablePadding = size / 2
  setCompoundDrawables(d, null, null, null)
}

fun TextView.extensionIcon(e: WebExtension) {
  e.metaData.icon.getBitmap(64).accept({ if (it != null) leftIcon(it) }, {})
}

private fun MainActivity.titles() = getSharedPreferences("titles", 0)

fun MainActivity.titleOf(url: String) = titles().getString(url, null) ?: prefs.getString("title_$url", null)

/** Keeps titles only for addresses still in history or bookmarks. */
fun MainActivity.rememberTitle(t: Tab, title: String?) {
  if (t.private || title.isNullOrBlank() || !t.url.startsWith("http")) return
  val keep = (items("history") + items("marks")).toHashSet() + t.url
  val edit = titles().edit()
  titles().all.keys.filterNot { it in keep }.forEach { edit.remove(it) }
  edit.putString(t.url, title).apply()
}
