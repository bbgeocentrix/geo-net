package bb.geo.net.app

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import java.io.File

/** Gecko reads local paths only, so picked content is copied into the app cache. */
private fun Context.newUploadDir() = File(cacheDir, "uploads/${System.nanoTime()}").apply { mkdirs() }

private fun safe(n: String?) = n?.replace('/', '_')?.takeIf { it.isNotBlank() && it != "." && it != ".." } ?: "file"

private fun Context.copyTo(u: Uri, f: File) {
  contentResolver.openInputStream(u)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
}

fun Context.localFile(u: Uri): Uri {
  val name = contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
    ?.use { if (it.moveToFirst()) it.getString(0) else null }
  val f = File(newUploadDir(), safe(name))
  copyTo(u, f)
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
