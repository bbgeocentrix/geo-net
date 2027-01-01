package bb.geo.net.app

import android.app.Dialog
import android.graphics.Color
import android.net.Uri
import android.view.Gravity
import android.widget.*
import org.mozilla.geckoview.*

private val adHosts = listOf("doubleclick.net", "googlesyndication.com", "popads.net", "popcash.net", "propellerads.com",
  "adsterra.com", "exoclick.com", "onclickads.net", "onclkds.com", "clickadu.com", "hilltopads.net", "trafficjunky.net")

fun isAdOrBlocked(url: String): Boolean {
  val h = Uri.parse(url).host?.lowercase() ?: return false
  return HostsEngine.isBlocked(url) || adHosts.any { h == it || h.endsWith(".$it") }
}

private fun warnings(url: String): List<String> {
  val u = Uri.parse(url)
  val h = u.host?.lowercase().orEmpty()
  return listOfNotNull(
    "Not encrypted (http)".takeIf { u.scheme == "http" },
    "Address is a raw IP number".takeIf { h.matches(Regex("[0-9.]+")) },
    "Look-alike characters possible".takeIf { "xn--" in h || h.any { it.code > 127 } },
    "Hidden login name in address".takeIf { u.encodedUserInfo != null },
    "Often-abused domain ending".takeIf { listOf(".zip", ".top", ".xyz", ".click", ".icu", ".tk").any { h.endsWith(it) } },
    "Scam-style words in address".takeIf { Regex("free-?gift|prize|winner|lottery|claim-?now|verify-?account").containsMatchIn(url.lowercase()) })
}

private var asking = false

/** Bottom dialog for a site that wants a new window. done(true) opens it as a tab. */
fun MainActivity.askNewWindow(from: String, url: String, done: (Boolean) -> Unit) {
  if (isAdOrBlocked(url)) { toast("Blocked ad pop-up: ${Uri.parse(url).host}"); done(false); return }
  if (asking || isFinishing) { done(false); return }
  asking = true
  var open = false
  val dp = resources.displayMetrics.density
  val d = Dialog(this)
  fun text(t: String, size: Float, color: Int) = TextView(this).apply {
    text = t; textSize = size; setTextColor(color); setPadding(0, 0, 0, (8 * dp).toInt())
  }
  val w = warnings(url)
  val box = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#101820"))
    val p = (20 * dp).toInt(); setPadding(p, p, p, p)
    addView(text("Open new window?", 18f, neon))
    addView(text("From: ${Uri.parse(from).host ?: "this page"}\nTo: ${Uri.parse(url).host ?: "unknown"}", 14f, Color.WHITE))
    addView(text(url.take(200), 12f, Color.GRAY))
    addView(if (w.isEmpty()) text("No obvious warning signs. This is not a safety guarantee.", 12f, Color.LTGRAY)
      else text("Be careful:\n" + w.joinToString("\n"), 13f, Color.parseColor("#FFB300")).apply { setIcon(R.drawable.ic_x_warning) })
  }
  val row = LinearLayout(this)
  fun button(label: String, ok: Boolean) = row.addView(Button(this).apply {
    text = label; setOnClickListener { open = ok; d.dismiss() }
  }, LinearLayout.LayoutParams(0, -2, 1f))
  button("Cancel", false)
  button("New tab", true)
  box.addView(row)
  d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
  d.setContentView(box)
  d.setOnDismissListener { asking = false; done(open) }
  d.show()
  d.window?.apply { setLayout(-1, -2); setGravity(Gravity.BOTTOM) }
}
