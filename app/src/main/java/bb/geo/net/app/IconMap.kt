package bb.geo.net.app

/** One icon per exact menu label. */
fun exactIcon(label: String): Int? = when (label) {
  "Block element" -> R.drawable.ic_x_block_element
  "Unblock elements" -> R.drawable.ic_x_unblock
  "Extension store" -> R.drawable.ic_x_store
  "Extension manager", "Manage extensions" -> R.drawable.ic_x_modules
  "Block common ads" -> R.drawable.ic_x_no_ads
  "Home page" -> R.drawable.ic_x_dashboard
  "Page tools" -> R.drawable.ic_x_wrench
  "Extras" -> R.drawable.ic_x_sparkle
  "Close tab", "Close" -> R.drawable.ic_x_tab_close
  "Close other tabs" -> R.drawable.ic_x_tabs_clear
  "Duplicate" -> R.drawable.ic_x_duplicate
  "Paste" -> R.drawable.ic_x_paste
  "Set group" -> R.drawable.ic_x_group
  "Remove from group" -> R.drawable.ic_x_ungroup
  "Customize" -> R.drawable.ic_x_palette
  "Export (clipboard)" -> R.drawable.ic_x_upload
  "Import line (host\\tuser\\tpass)" -> R.drawable.ic_x_import
  "Add login" -> R.drawable.ic_x_user_add
  else -> null
}
