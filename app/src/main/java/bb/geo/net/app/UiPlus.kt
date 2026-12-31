package bb.geo.net.app

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.widget.*
import org.mozilla.geckoview.WebExtensionController

var menuNames = listOf<String>()

private fun MainActivity.column() = LinearLayout(this).apply {
  orientation = LinearLayout.VERTICAL; setPadding(24, 16, 24, 16)
}

fun MainActivity.downloadList() {
  val box = column()
  fun draw() {
    box.removeAllViews()
    if (jobs.isEmpty()) box.addView(TextView(this).apply { text = "No downloads"; setTextColor(Color.WHITE) })
    for (j in jobs) {
      val card = column().apply { background = glassDrawable() }
      card.addView(TextView(this).apply {
        setTextColor(Color.WHITE)
        text = "${j.name}\n${j.state} · ${j.done / 1024} KB" + if (j.size > 0) " / ${j.size / 1024} KB · ${j.done * 100 / j.size}%" else ""
      })
      card.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100; progress = if (j.size > 0) (j.done * 100 / j.size).toInt() else 0
      })
      val row = LinearLayout(this)
      if (j.state != "done") row.addView(styledButton(if (j.state == "running") "Pause" else "Resume") {
        if (j.state == "running") j.state = "paused" else j.start(this)
        Downloads.save(this)
      })
      row.addView(styledButton(if (j.state == "done") "Remove" else "Cancel") {
        if (j.state != "done") {
          j.state = "cancelled"
          if (!j.busy) j.temp(this).delete()
        }
        jobs.remove(j); Downloads.save(this); draw()
      })
      val saved = j.uri
      if (saved != null) {
        row.addView(styledButton("Open") {
          try { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(saved, j.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
          catch (_: Exception) { toast("No app can open this") }
        })
        row.addView(styledButton("Share") {
          startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(j.mime).putExtra(Intent.EXTRA_STREAM, saved).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share"))
        })
      }
      card.addView(row); box.addView(card)
    }
  }
  val d = glassDialog("Downloads", ScrollView(this).apply { addView(box) })
  val tick = object : Runnable {
    override fun run() { if (d.isShowing) { draw(); box.postDelayed(this, 1000) } }
  }
  draw(); box.postDelayed(tick, 1000)
}

fun MainActivity.gridMenu(title: String, names: List<String>, f: (Int) -> Unit) {
  val style = prefs.getInt("menu_style", 0)
  val grid = GridLayout(this).apply { columnCount = if (style == 2) 3 else 1 }
  var d: AlertDialog? = null
  val w = (resources.displayMetrics.widthPixels * 0.27).toInt()
  if (title == "GEO-NET") menuNames = names
  names.forEachIndexed { i, n ->
    if (title == "GEO-NET" && n in hiddenMenu()) return@forEachIndexed
    val b = styledButton(n) { d?.dismiss(); f(i) }
    val icon = when (title) { "GEO-NET" -> i; "Extra Plus" -> 26 + i; else -> -1 }
    if (icon in menuIcons.indices) b.setCompoundDrawablesWithIntrinsicBounds(menuIcons[icon], 0, 0, 0)
    b.textSize = if (style == 1) 18f else 13f
    if (style == 1) b.minHeight = 160
    grid.addView(b, GridLayout.LayoutParams().apply {
      width = if (style == 2) w else (resources.displayMetrics.widthPixels * 0.8).toInt()
      setMargins(6, 6, 6, 6)
    })
  }
  d = glassDialog(title, ScrollView(this).apply { addView(grid) })
}

fun MainActivity.menuLayout() = list("Menu layout", listOf("Small list", "Large list", "Grid")) {
  prefs.edit().putInt("menu_style", it).apply()
}

fun MainActivity.tabGroups() {
  val names = tabs.map { it.group.ifEmpty { "No group" } }.distinct()
  list("Tab groups", names) { g ->
    val inGroup = tabs.filter { it.group.ifEmpty { "No group" } == names[g] }
    gridMenu(names[g], inGroup.map { (it.title.ifEmpty { it.url }).take(30) }) { show(tabs.indexOf(inGroup[it])) }
  }
}

fun MainActivity.extensionManager() {
  runtime.webExtensionController.list().accept { l ->
    val x = l.orEmpty()
    if (x.isEmpty()) toast("No extensions")
    else list("Extensions", x.map { (it.metaData.name ?: it.id) + if (it.metaData.enabled) " (on)" else " (off)" }) { i ->
      val e = x[i]
      val c = runtime.webExtensionController
      list("Extension", listOf(if (e.metaData.enabled) "Disable" else "Enable", "Remove")) { a ->
        if (a == 1) c.uninstall(e)
        else if (e.metaData.enabled) c.disable(e, WebExtensionController.EnableSource.USER)
        else c.enable(e, WebExtensionController.EnableSource.USER)
      }
    }
  }
}
