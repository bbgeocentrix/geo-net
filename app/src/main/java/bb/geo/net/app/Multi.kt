package bb.geo.net.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

val CONNS = listOf(1, 2, 4, 8, 10, 16, 32, 64, 80, 100, 200, 500, 1000)
const val CONNS_DEFAULT = 64

fun Activity.pickMany(title: String, labels: List<String>, first: Int, ok: String = "Delete", done: (Set<Int>) -> Unit) {
  val on = BooleanArray(labels.size) { it == first }
  val d = AlertDialog.Builder(this).setTitle(title)
    .setMultiChoiceItems(labels.toTypedArray(), on) { _, i, c -> on[i] = c }
    .setPositiveButton(ok) { _, _ -> done(on.indices.filter { on[it] }.toSet()) }
    .setNeutralButton("Select all", null).setNegativeButton("Cancel", null).show().also { it.toBottom() }
  d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
    for (i in on.indices) { on[i] = true; d.listView.setItemChecked(i, true) }
  }
}

/** Blue: finished from the start of the file. Green: pieces fetched ahead by boost. */
class SegBar(c: Context, private val j: Job) : View(c) {
  private val p = Paint()
  override fun onDraw(cv: Canvas) {
    val w = width.toFloat()
    fun bar(a: Long, b: Long, color: Int) {
      p.color = color
      if (b > a) cv.drawRect(w * a / j.size, 0f, w * b / j.size, height.toFloat(), p)
    }
    cv.drawColor(0x33FFFFFF)
    if (j.size <= 0) { if (j.state == "running") cv.drawColor(0x882F8CFF.toInt()); return }
    val parts = runCatching { j.parts.toList() }.getOrDefault(emptyList())
    var start = 0L
    var solid = if (parts.isEmpty()) j.done else j.size
    for (x in parts) { if (x[0] < x[1]) { solid = x[0]; break } }
    for (x in parts) { bar(start, x[0], 0xFF00E5A0.toInt()); start = x[1] }
    bar(0, solid.coerceAtMost(j.size), 0xFF2F8CFF.toInt())
  }
}
