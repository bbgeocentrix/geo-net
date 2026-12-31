package bb.geo.net.app

import android.graphics.Color
import android.util.TypedValue
import android.widget.ImageButton
import android.widget.LinearLayout

/** Create a tinted icon button from a vector drawable resource. */
fun MainActivity.iconBtn(drawableRes: Int, contentDesc: String, onClick: () -> Unit): ImageButton {
  val size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 40f, resources.displayMetrics).toInt()
  val pad = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 8f, resources.displayMetrics).toInt()
  return ImageButton(this).apply {
    setImageResource(drawableRes)
    setBackgroundColor(Color.TRANSPARENT)
    setColorFilter(NEON)
    contentDescription = contentDesc
    setPadding(pad, pad, pad, pad)
    layoutParams = LinearLayout.LayoutParams(size, size)
    scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
    setOnClickListener { onClick() }
  }
}

fun MainActivity.iconBtnWeighted(
  drawableRes: Int,
  contentDesc: String,
  onClick: () -> Unit,
  onLong: (() -> Boolean)? = null
): ImageButton {
  val pad = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 10f, resources.displayMetrics).toInt()
  return ImageButton(this).apply {
    setImageResource(drawableRes)
    setBackgroundColor(Color.TRANSPARENT)
    setColorFilter(NEON)
    contentDescription = contentDesc
    setPadding(pad, pad, pad, pad)
    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
    minimumHeight = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 48f, resources.displayMetrics).toInt()
    setOnClickListener { onClick() }
    if (onLong != null) setOnLongClickListener { onLong() }
  }
}
