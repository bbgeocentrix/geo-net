package bb.geo.net.app

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.*
import org.mozilla.geckoview.*
import org.mozilla.geckoview.GeckoSession.PermissionDelegate
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission
import org.mozilla.geckoview.GeckoSession.PromptDelegate

/** key, label, default. Values are "ask", "off" or "allow". */
val SITE_PERMS = listOf(
  Triple("popup", "Pop-up windows", "allow"),
  Triple("camera", "Camera", "ask"),
  Triple("mic", "Microphone", "ask"),
  Triple("location", "Location", "ask"),
  Triple("notify", "Notifications", "ask"),
  Triple("drm", "Protected video (DRM)", "ask"),
  Triple("autoplay", "Autoplay with sound and video", "off"),
  Triple("storage", "Persistent storage", "ask"),
  Triple("cookies", "Cross-site storage access", "ask"))

fun MainActivity.sitePerm(k: String): String =
  prefs.getString("perm_$k", SITE_PERMS.first { it.first == k }.third)!!

private fun label(k: String) = SITE_PERMS.first { it.first == k }.second

/** Android runtime permission to the site setting it belongs to. */
private fun keyFor(permission: String) = when {
  permission.endsWith("CAMERA") -> "camera"
  permission.endsWith("RECORD_AUDIO") -> "mic"
  permission.endsWith("LOCATION") -> "location"
  else -> null
}

const val REQ_SITE_PERMS = 61
const val REQ_SITE_FILE = 62
var androidPermCallback: PermissionDelegate.Callback? = null
var filePick: ((Intent?) -> Unit)? = null

/** Follows the saved setting; "ask" shows a dialog. */
private fun MainActivity.decide(k: String, uri: String, done: (Boolean) -> Unit) {
  when (sitePerm(k)) {
    "allow" -> done(true)
    "off" -> done(false)
    else -> {
      if (isFinishing) { done(false); return }
      var answered = false
      fun answer(ok: Boolean) { if (!answered) { answered = true; done(ok) } }
      AlertDialog.Builder(this).setTitle(label(k))
        .setMessage("Allow ${Uri.parse(uri).host ?: "this site"} to use: ${label(k)}?")
        .setPositiveButton("Allow") { _, _ -> answer(true) }
        .setNegativeButton("Block") { _, _ -> answer(false) }
        .setOnDismissListener { answer(false) }
        .showIcons()
    }
  }
}

fun MainActivity.sitePermissions() = object : PermissionDelegate {
  override fun onAndroidPermissionsRequest(
    session: GeckoSession, permissions: Array<String>?, callback: PermissionDelegate.Callback
  ) {
    val wanted = permissions.orEmpty().filter { p -> keyFor(p)?.let { sitePerm(it) != "off" } ?: true }
    if (wanted.isEmpty()) { callback.reject(); return }
    if (wanted.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) { callback.grant(); return }
    androidPermCallback?.reject()
    androidPermCallback = callback
    requestPermissions(wanted.toTypedArray(), REQ_SITE_PERMS)
  }

  override fun onContentPermissionRequest(session: GeckoSession, perm: ContentPermission): GeckoResult<Int>? {
    val k = when (perm.permission) {
      PermissionDelegate.PERMISSION_GEOLOCATION -> "location"
      PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION -> "notify"
      PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS -> "drm"
      PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE,
      PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE -> "autoplay"
      PermissionDelegate.PERMISSION_PERSISTENT_STORAGE -> "storage"
      PermissionDelegate.PERMISSION_STORAGE_ACCESS -> "cookies"
      else -> return GeckoResult.fromValue(ContentPermission.VALUE_PROMPT)
    }
    val result = GeckoResult<Int>()
    decide(k, perm.uri) { ok ->
      if (ok && k == "notify" && android.os.Build.VERSION.SDK_INT >= 33 &&
        checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
        requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 6)
      result.complete(if (ok) ContentPermission.VALUE_ALLOW else ContentPermission.VALUE_DENY)
    }
    return result
  }

  override fun onMediaPermissionRequest(
    session: GeckoSession, uri: String,
    video: Array<PermissionDelegate.MediaSource>?, audio: Array<PermissionDelegate.MediaSource>?,
    callback: PermissionDelegate.MediaCallback
  ) {
    val cam = video?.firstOrNull()
    val mic = audio?.firstOrNull()
    fun askMic(v: PermissionDelegate.MediaSource?) {
      if (mic == null) { if (v != null) callback.grant(v, null) else callback.reject() }
      else decide("mic", uri) { ok -> if (ok) callback.grant(v, mic) else callback.reject() }
    }
    if (cam == null) askMic(null)
    else decide("camera", uri) { ok -> if (ok) askMic(cam) else callback.reject() }
  }
}

/** Shows the page's own pop-ups: select lists, alerts, confirms, logins, pickers and uploads. */
fun MainActivity.sitePrompts() = object : PromptDelegate {
  /** Builds a dialog whose prompt is answered exactly once. */
  private fun show(
    prompt: PromptDelegate.BasePrompt,
    build: (AlertDialog.Builder, (PromptDelegate.PromptResponse) -> Unit) -> Unit
  ): GeckoResult<PromptDelegate.PromptResponse> {
    val result = GeckoResult<PromptDelegate.PromptResponse>()
    if (isFinishing) { result.complete(prompt.dismiss()); return result }
    var answered = false
    val b = AlertDialog.Builder(this@sitePrompts)
    build(b) { r -> answered = true; result.complete(r) }
    b.setOnDismissListener { if (!answered) { answered = true; result.complete(prompt.dismiss()) } }
    b.showIcons()
    return result
  }

  private fun input(value: String, hidden: Boolean = false) = EditText(this@sitePrompts).apply {
    setText(value); setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
    if (hidden) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
  }

  override fun onChoicePrompt(
    session: GeckoSession, prompt: PromptDelegate.ChoicePrompt
  ): GeckoResult<PromptDelegate.PromptResponse>? {
    // Option groups become a disabled heading followed by their options.
    val rows = mutableListOf<Pair<PromptDelegate.ChoicePrompt.Choice, Boolean>>()
    fun flatten(list: Array<PromptDelegate.ChoicePrompt.Choice>) {
      list.forEach { c ->
        if (c.separator) return@forEach
        val sub = c.items
        rows.add(c to (sub != null))
        if (sub != null) flatten(sub)
      }
    }
    flatten(prompt.choices)
    val labels = rows.map { it.first.label }.toTypedArray()
    return show(prompt) { b, reply ->
      b.setTitle(prompt.title ?: prompt.message ?: "Select")
      if (prompt.type == PromptDelegate.ChoicePrompt.Type.MULTIPLE) {
        val on = BooleanArray(rows.size) { rows[it].first.selected }
        b.setMultiChoiceItems(labels, on) { _, i, v -> on[i] = v }
        b.setPositiveButton("OK") { _, _ ->
          reply(prompt.confirm(rows.indices
            .filter { on[it] && !rows[it].second && !rows[it].first.disabled }
            .map { rows[it].first.id }.toTypedArray()))
        }
      } else {
        val adapter = object : ArrayAdapter<String>(this@sitePrompts, android.R.layout.simple_list_item_1, labels) {
          override fun areAllItemsEnabled() = false
          override fun isEnabled(position: Int) = !rows[position].second && !rows[position].first.disabled
          override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = super.getView(position, convertView, parent) as TextView
            v.setTextColor(if (!isEnabled(position)) Color.GRAY
              else if (rows[position].first.selected) NEON else Color.WHITE)
            return v
          }
        }
        b.setAdapter(adapter) { _, i -> reply(prompt.confirm(rows[i].first.id)) }
      }
      b.setNegativeButton("Cancel", null)
    }
  }

  override fun onAlertPrompt(
    session: GeckoSession, prompt: PromptDelegate.AlertPrompt
  ): GeckoResult<PromptDelegate.PromptResponse>? = show(prompt) { b, _ ->
    b.setTitle(prompt.title ?: "Message").setMessage(prompt.message ?: "").setPositiveButton("OK", null)
  }

  override fun onButtonPrompt(
    session: GeckoSession, prompt: PromptDelegate.ButtonPrompt
  ): GeckoResult<PromptDelegate.PromptResponse>? = show(prompt) { b, reply ->
    b.setTitle(prompt.title ?: "Confirm").setMessage(prompt.message ?: "")
      .setPositiveButton("OK") { _, _ -> reply(prompt.confirm(PromptDelegate.ButtonPrompt.Type.POSITIVE)) }
      .setNegativeButton("Cancel") { _, _ -> reply(prompt.confirm(PromptDelegate.ButtonPrompt.Type.NEGATIVE)) }
  }

  override fun onTextPrompt(
    session: GeckoSession, prompt: PromptDelegate.TextPrompt
  ): GeckoResult<PromptDelegate.PromptResponse>? = show(prompt) { b, reply ->
    val e = input(prompt.defaultValue ?: "")
    b.setTitle(prompt.message ?: "Input").setView(e)
      .setPositiveButton("OK") { _, _ -> reply(prompt.confirm(e.text.toString())) }
      .setNegativeButton("Cancel", null)
  }

  override fun onAuthPrompt(
    session: GeckoSession, prompt: PromptDelegate.AuthPrompt
  ): GeckoResult<PromptDelegate.PromptResponse>? = show(prompt) { b, reply ->
    val onlyPassword = prompt.authOptions.flags and PromptDelegate.AuthPrompt.AuthOptions.Flags.ONLY_PASSWORD != 0
    val user = input(prompt.authOptions.username ?: "").apply { hint = "Username" }
    val pass = input("", true).apply { hint = "Password" }
    val box = LinearLayout(this@sitePrompts).apply {
      orientation = LinearLayout.VERTICAL; setPadding(40, 16, 40, 0)
      if (!onlyPassword) addView(user)
      addView(pass)
    }
    b.setTitle(prompt.title ?: "Sign in").setMessage(prompt.message ?: "").setView(box)
      .setPositiveButton("OK") { _, _ ->
        reply(if (onlyPassword) prompt.confirm(pass.text.toString())
          else prompt.confirm(user.text.toString(), pass.text.toString()))
      }
      .setNegativeButton("Cancel", null)
  }

  override fun onColorPrompt(
    session: GeckoSession, prompt: PromptDelegate.ColorPrompt
  ): GeckoResult<PromptDelegate.PromptResponse>? = show(prompt) { b, reply ->
    val e = input(prompt.defaultValue ?: "#000000")
    b.setTitle("Color (#rrggbb)").setView(e)
      .setPositiveButton("OK") { _, _ ->
        val v = e.text.toString().trim().lowercase()
        if (v.matches(Regex("#[0-9a-f]{6}"))) reply(prompt.confirm(v))
      }
      .setNegativeButton("Cancel", null)
  }

  override fun onDateTimePrompt(
    session: GeckoSession, prompt: PromptDelegate.DateTimePrompt
  ): GeckoResult<PromptDelegate.PromptResponse>? = show(prompt) { b, reply ->
    val format = when (prompt.type) {
      PromptDelegate.DateTimePrompt.Type.MONTH -> "yyyy-MM"
      PromptDelegate.DateTimePrompt.Type.WEEK -> "yyyy-Www"
      PromptDelegate.DateTimePrompt.Type.TIME -> "HH:mm"
      PromptDelegate.DateTimePrompt.Type.DATETIME_LOCAL -> "yyyy-MM-ddTHH:mm"
      else -> "yyyy-MM-dd"
    }
    val e = input(prompt.defaultValue ?: "").apply { hint = format }
    b.setTitle(format).setView(e)
      .setPositiveButton("OK") { _, _ -> reply(prompt.confirm(e.text.toString().trim())) }
      .setNegativeButton("Cancel", null)
  }

  override fun onFilePrompt(
    session: GeckoSession, prompt: PromptDelegate.FilePrompt
  ): GeckoResult<PromptDelegate.PromptResponse>? {
    val result = GeckoResult<PromptDelegate.PromptResponse>()
    val many = prompt.type == PromptDelegate.FilePrompt.Type.MULTIPLE
    val types = prompt.mimeTypes.orEmpty().filter { '/' in it }
    val pick = Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE)
      .setType(types.singleOrNull() ?: "*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, many)
    if (types.size > 1) pick.putExtra(Intent.EXTRA_MIME_TYPES, types.toTypedArray())
    filePick?.invoke(null)
    filePick = { data ->
      filePick = null
      val clip = data?.clipData
      val uris = if (clip != null) (0 until clip.itemCount).map { clip.getItemAt(it).uri }
        else listOfNotNull(data?.data)
      result.complete(
        if (uris.isEmpty()) prompt.dismiss()
        else if (many) prompt.confirm(this@sitePrompts, uris.toTypedArray())
        else prompt.confirm(this@sitePrompts, uris[0]))
    }
    try { startActivityForResult(pick, REQ_SITE_FILE) }
    catch (_: Exception) { toast("No file picker"); filePick?.invoke(null) }
    return result
  }

  override fun onPopupPrompt(
    session: GeckoSession, prompt: PromptDelegate.PopupPrompt
  ): GeckoResult<PromptDelegate.PromptResponse>? {
    val host = tabs.firstOrNull { it.s === session }?.let { Uri.parse(it.url).host }
    if (host != null && host in items("popups"))
      return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.ALLOW))
    val result = GeckoResult<PromptDelegate.PromptResponse>()
    decide("popup", prompt.targetUri ?: "") { ok ->
      result.complete(prompt.confirm(if (ok) AllowOrDeny.ALLOW else AllowOrDeny.DENY))
    }
    return result
  }

  override fun onBeforeUnloadPrompt(
    session: GeckoSession, prompt: PromptDelegate.BeforeUnloadPrompt
  ): GeckoResult<PromptDelegate.PromptResponse>? = show(prompt) { b, reply ->
    b.setTitle("Leave page?").setMessage("Changes you made may not be saved.")
      .setPositiveButton("OK") { _, _ -> reply(prompt.confirm(AllowOrDeny.ALLOW)) }
      .setNegativeButton("Cancel") { _, _ -> reply(prompt.confirm(AllowOrDeny.DENY)) }
  }

  override fun onRepostConfirmPrompt(
    session: GeckoSession, prompt: PromptDelegate.RepostConfirmPrompt
  ): GeckoResult<PromptDelegate.PromptResponse>? = show(prompt) { b, reply ->
    b.setTitle("Send form again?")
      .setPositiveButton("OK") { _, _ -> reply(prompt.confirm(AllowOrDeny.ALLOW)) }
      .setNegativeButton("Cancel") { _, _ -> reply(prompt.confirm(AllowOrDeny.DENY)) }
  }
}

fun MainActivity.siteNotifications() {
  runtime.setWebNotificationDelegate(object : WebNotificationDelegate {
    override fun onShowNotification(notification: WebNotification) {
      if (sitePerm("notify") != "off")
        Notify.general(applicationContext, notification.title ?: "GEO-NET", notification.text ?: "")
    }
  })
}
