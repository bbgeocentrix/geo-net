package bb.geo.net.app

import android.app.assist.AssistStructure
import android.content.SharedPreferences
import android.os.CancellationSignal
import android.service.autofill.*
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import java.util.Locale

/**
 * System AutofillService that fills username/password from GEO-NET saved credentials.
 * Enable: Settings → Passwords & accounts → Autofill service → GEO-NET.
 */
class GeoAutofillService : AutofillService() {

  private fun prefs(): SharedPreferences =
    applicationContext.getSharedPreferences("geo", MODE_PRIVATE)

  private fun loadCreds(): List<Triple<String, String, String>> {
    val raw = prefs().getString("creds_v1", "") ?: ""
    return raw.split("\n").filter { it.isNotEmpty() }.mapNotNull {
      val p = it.split("\t")
      if (p.size >= 3) Triple(p[0].lowercase(Locale.US), p[1], p[2]) else null
    }
  }

  override fun onFillRequest(
    request: FillRequest,
    cancellationSignal: CancellationSignal,
    callback: FillCallback
  ) {
    try {
      val structure = request.fillContexts.lastOrNull()?.structure
      if (structure == null) {
        callback.onSuccess(null); return
      }
      val parsed = parseStructure(structure)
      if (parsed.userIds.isEmpty() && parsed.passIds.isEmpty()) {
        callback.onSuccess(null); return
      }
      val host = parsed.webDomain?.lowercase(Locale.US)
        ?: parsed.packageName?.lowercase(Locale.US)
        ?: ""
      val creds = loadCreds().filter { c ->
        host.isEmpty() || host == c.first || host.endsWith("." + c.first) || c.first.endsWith("." + host)
          || host.contains(c.first)
      }
      if (creds.isEmpty()) {
        // still offer all if domain unknown
        val all = loadCreds()
        if (all.isEmpty()) { callback.onSuccess(null); return }
        callback.onSuccess(buildResponse(parsed, all))
        return
      }
      callback.onSuccess(buildResponse(parsed, creds))
    } catch (e: Exception) {
      callback.onFailure(e.message)
    }
  }

  override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
    try {
      val structure = request.fillContexts.lastOrNull()?.structure
      if (structure == null) { callback.onSuccess(); return }
      val parsed = parseStructure(structure)
      val user = parsed.userValue?.trim().orEmpty()
      val pass = parsed.passValue?.trim().orEmpty()
      val host = (parsed.webDomain ?: "").lowercase(Locale.US)
      if (host.isNotEmpty() && user.isNotEmpty() && pass.isNotEmpty()) {
        val list = loadCreds().toMutableList()
        list.removeAll { it.first == host && it.second == user }
        list.add(Triple(host, user, pass))
        val raw = list.joinToString("\n") { "${it.first}\t${it.second}\t${it.third}" }
        prefs().edit().putString("creds_v1", raw).apply()
      }
      callback.onSuccess()
    } catch (e: Exception) {
      callback.onFailure(e.message)
    }
  }

  private data class Parsed(
    val userIds: MutableList<AutofillId> = mutableListOf(),
    val passIds: MutableList<AutofillId> = mutableListOf(),
    var userValue: String? = null,
    var passValue: String? = null,
    var webDomain: String? = null,
    var packageName: String? = null
  )

  private fun parseStructure(structure: AssistStructure): Parsed {
    val out = Parsed()
    out.packageName = structure.activityComponent?.packageName
    fun walk(node: AssistStructure.ViewNode) {
      val id = node.autofillId
      val hint = ((node.autofillHints?.joinToString("") ?: "") + "" +
        (node.hint ?: "") + "" + (node.htmlInfo?.attributes?.joinToString("") { it.second } ?: "") + "" +
        (node.idEntry ?: "") + "" + (node.text?.toString() ?: "")).lowercase(Locale.US)
      val at = node.autofillType
      if (node.webDomain != null) out.webDomain = node.webDomain
      if (id != null) {
        val isPass = node.inputType.let { it and android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD != 0 } ||
          "password" in hint || "passwd" in hint || node.autofillHints?.any { it.equals("password", true) } == true
        val isUser = !isPass && (
          "user" in hint || "email" in hint || "login" in hint || "username" in hint ||
            node.autofillHints?.any {
              it.equals("username", true) || it.equals("email", true) || it.equals("emailAddress", true)
            } == true ||
            at == android.view.View.AUTOFILL_TYPE_TEXT
          )
        if (isPass) {
          out.passIds.add(id)
          node.autofillValue?.textValue?.let { out.passValue = it.toString() }
        } else if (isUser && out.userIds.size < 3) {
          out.userIds.add(id)
          node.autofillValue?.textValue?.let { out.userValue = it.toString() }
        }
      }
      for (i in 0 until node.childCount) walk(node.getChildAt(i))
    }
    for (i in 0 until structure.windowNodeCount) {
      walk(structure.getWindowNodeAt(i).rootViewNode)
    }
    return out
  }

  private fun buildResponse(parsed: Parsed, creds: List<Triple<String, String, String>>): FillResponse {
    val builder = FillResponse.Builder()
    for ((host, user, pass) in creds.take(5)) {
      val presentation = RemoteViews(packageName, android.R.layout.simple_list_item_1).apply {
        setTextViewText(android.R.id.text1, "$user · $host")
      }
      val set = Dataset.Builder(presentation)
      parsed.userIds.firstOrNull()?.let { set.setValue(it, AutofillValue.forText(user)) }
      parsed.passIds.firstOrNull()?.let { set.setValue(it, AutofillValue.forText(pass)) }
      builder.addDataset(set.build())
    }
    // Enable save UI when both fields present
    if (parsed.userIds.isNotEmpty() && parsed.passIds.isNotEmpty()) {
      builder.setSaveInfo(
        SaveInfo.Builder(
          SaveInfo.SAVE_DATA_TYPE_USERNAME or SaveInfo.SAVE_DATA_TYPE_PASSWORD,
          (parsed.userIds + parsed.passIds).toTypedArray()
        ).build()
      )
    }
    return builder.build()
  }
}
