package bb.geo.net.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import java.io.File

/** Gecko reads local paths only, so picked content is copied into the app cache. */
private fun Context.newUploadDir() = File(cacheDir, "uploads/${System.nanoTime()}").apply {
  // Remove copies older than a day so the cache does not keep growing.
  val old = System.currentTimeMillis() - 86_400_000L
  parentFile?.listFiles()?.filter { it.lastModified() < old }?.forEach { it.deleteRecursively() }
  mkdirs()
}

private fun safe(n: String?) = n?.replace('/', '_')?.takeIf { it.isNotBlank() && it != "." && it != ".." } ?: "file"

private fun Context.copyTo(u: Uri, f: File) {
  contentResolver.openInputStream(u)!!.use { i -> f.outputStream().use { i.copyTo(it, 1 shl 20) } }
}

fun Context.localFile(u: Uri): Uri {
  val name = contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
    ?.use { if (it.moveToFirst()) it.getString(0) else null }
  val f = File(newUploadDir(), safe(name))
  val jpeg = f.name.endsWith(".jpg", true) || f.name.endsWith(".jpeg", true)
  if (!(jpeg && getSharedPreferences("geo", 0).getBoolean("upload_compress", false) && shrink(u, f))) copyTo(u, f)
  return Uri.fromFile(f)
}

fun Context.localFolder(tree: Uri): Uri {
  fun walk(id: String, dir: File) {
    dir.mkdirs()
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)
    contentResolver.query(children, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
      Document.COLUMN_MIME_TYPE), null, null, null)!!.use { c ->
      while (c.moveToNext()) {
        val out = File(dir, safe(c.getString(1)))
        if (c.getString(2) == Document.MIME_TYPE_DIR) walk(c.getString(0), out)
        else copyTo(DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)), out)
      }
    }
  }
  val rootId = DocumentsContract.getTreeDocumentId(tree)
  val root = File(newUploadDir(), safe(rootId.substringAfterLast(':').substringAfterLast('/')))
  walk(rootId, root)
  return Uri.fromFile(root)
}

/** Saves a smaller JPEG (longest side 2048 px). Returns false to upload the original instead. */
private fun Context.shrink(u: Uri, f: File): Boolean = try {
  val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, u)) { d, info, _ ->
    val w = info.size.width
    val h = info.size.height
    val k = minOf(1f, 2048f / maxOf(w, h))
    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    d.setTargetSize(maxOf(1, (w * k).toInt()), maxOf(1, (h * k).toInt()))
  }
  val ok = f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
  bmp.recycle()
  ok
} catch (_: Throwable) { false }
