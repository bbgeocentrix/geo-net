package bb.geo.net.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import org.mozilla.geckoview.WebExtension
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object Notify {
  const val CH_PROGRESS = "geo_dl_progress"
  const val CH_COMPLETE = "geo_dl_complete"
  const val CH_GENERAL = "geo_general"

  fun ensureChannels(ctx: Context) {
    if (Build.VERSION.SDK_INT < 26) return
    val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
    fun ch(id: String, name: String, importance: Int, desc: String) {
      if (nm.getNotificationChannel(id) != null) return
      nm.createNotificationChannel(NotificationChannel(id, name, importance).apply {
        description = desc
        enableVibration(importance >= NotificationManager.IMPORTANCE_DEFAULT)
        lightColor = Color.parseColor("#2F8CFF")
      })
    }
    ch(CH_PROGRESS, "Downloads in progress", NotificationManager.IMPORTANCE_LOW, "Ongoing download progress")
    ch(CH_COMPLETE, "Downloads finished", NotificationManager.IMPORTANCE_DEFAULT, "Completed or failed downloads")
    ch(CH_GENERAL, "GEO-NET", NotificationManager.IMPORTANCE_DEFAULT, "General browser alerts")
  }

  private fun base(ctx: Context, channel: String): Notification.Builder {
    return if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, channel)
    else @Suppress("DEPRECATION") Notification.Builder(ctx)
  }

  fun progress(ctx: Context, id: Int, title: String, progress: Int, indeterminate: Boolean = false, info: String? = null) {
    ensureChannels(ctx)
    val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
    val n = base(ctx, CH_PROGRESS)
      .setContentTitle(title)
      .setContentText(info ?: if (indeterminate) "Downloading…" else "$progress%")
      .setStyle(Notification.BigTextStyle().bigText(info ?: "Downloading…"))
      .setSmallIcon(android.R.drawable.stat_sys_download)
      .setOnlyAlertOnce(true)
      .setOngoing(true)
      .setProgress(100, progress.coerceIn(0, 100), indeterminate)
      .setColor(Color.parseColor("#2F8CFF"))
      .build()
    // DownloadService shows the single progress notification.
  }

  fun complete(ctx: Context, id: Int, title: String, ok: Boolean) {
    ensureChannels(ctx)
    val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
    nm.cancel(id)
    val n = base(ctx, CH_COMPLETE)
      .setContentTitle(if (ok) "Download complete" else "Download failed")
      .setContentText(title)
      .setStyle(Notification.BigTextStyle().bigText(title + (jobs.find { it.name == title }?.let {
        "\n${android.text.format.Formatter.formatFileSize(ctx, it.done)} · ${fileKind(it.name, it.mime)}"
      } ?: "")))
      .setContentIntent(android.app.PendingIntent.getActivity(ctx, 0,
        android.content.Intent(ctx, DownloadsActivity::class.java), android.app.PendingIntent.FLAG_IMMUTABLE))
      .setSmallIcon(
        if (ok) android.R.drawable.stat_sys_download_done
        else android.R.drawable.stat_notify_error
      )
      .setAutoCancel(true)
      .setColor(Color.parseColor("#2F8CFF"))
      .build()
    nm.notify(id + 100000, n)
  }

  fun general(ctx: Context, title: String, text: String) {
    ensureChannels(ctx)
    val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
    val n = base(ctx, CH_GENERAL)
      .setContentTitle(title)
      .setContentText(text)
      .setSmallIcon(android.R.drawable.ic_dialog_info)
      .setAutoCancel(true)
      .setColor(Color.parseColor("#2F8CFF"))
      .build()
    nm.notify((System.currentTimeMillis() % 100000).toInt(), n)
  }
}

fun View.applyGlassBlur(radius: Float = 22f) {
  if (Build.VERSION.SDK_INT >= 31) {
    try {
      setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP))
    } catch (_: Exception) {}
  }
}

fun View.clearGlassBlur() {
  if (Build.VERSION.SDK_INT >= 31) {
    try { setRenderEffect(null) } catch (_: Exception) {}
  }
}

fun MainActivity.applyChromeGlass() {
  // The bottom bar was removed; nothing else uses the glass tint.
}

fun MainActivity.toggleGlassBlur() {
  val v = !prefs.getBoolean("glass_blur", true)
  prefs.edit().putBoolean("glass_blur", v).apply()
  toast("Glass blur: $v (API 31+)")
  applyChromeGlass()
}

fun MainActivity.looksLikeLogin(url: String): Boolean {
  val u = url.lowercase()
  return listOf("login", "signin", "sign-in", "log-in", "auth", "account/login", "session", "sso", "oauth")
    .any { it in u }
}

fun MainActivity.autofillForCurrentPage() {
  val host = android.net.Uri.parse(tab.url).host?.lowercase() ?: run {
    toast("No host"); return
  }
  val matches = loadCreds().filter {
    host == it.host || host.endsWith("." + it.host) || it.host.endsWith("." + host)
  }
  if (matches.isEmpty()) {
    list("Autofill", listOf("No saved logins for $host", "Add password", "Open password manager")) { i ->
      when (i) {
        1 -> addPasswordDialog()
        2 -> passwordMenu()
      }
    }
    return
  }
  list("Autofill for $host", matches.map { "${it.user}  ·  ****" } + "Add another") { i ->
    if (i == matches.size) { addPasswordDialog(); return@list }
    val c = matches[i]
    list(c.user, listOf(
      "Copy username",
      "Copy password",
      "Try JS fill (username+password)",
      "Copy both (user then pass)"
    )) { a ->
      val cm = getSystemService(android.content.ClipboardManager::class.java)
      when (a) {
        0 -> {
          cm.setPrimaryClip(android.content.ClipData.newPlainText("user", c.user))
          toast("Username copied")
        }
        1 -> {
          cm.setPrimaryClip(android.content.ClipData.newPlainText("pass", c.pass))
          toast("Password copied")
        }
        2 -> tryJsAutofill(c.user, c.pass)
        3 -> {
          cm.setPrimaryClip(android.content.ClipData.newPlainText("user", c.user))
          toast("User copied")
          Handler(Looper.getMainLooper()).postDelayed({
            cm.setPrimaryClip(android.content.ClipData.newPlainText("pass", c.pass))
            toast("Password copied")
          }, 1500)
        }
      }
    }
  }
}

fun MainActivity.tryJsAutofill(user: String, pass: String) {
  fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "")
  val js = """
    (function(){
      function set(el,v){if(!el)return;el.focus();el.value=v;el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));}
      var inputs=[].slice.call(document.querySelectorAll('input'));
      var u=inputs.find(function(i){var t=(i.type||'').toLowerCase();var n=(i.name||i.id||i.autocomplete||'').toLowerCase();
        return t==='email'||t==='text'||t==='tel'||/user|email|login|id/.test(n);});
      var p=inputs.find(function(i){return (i.type||'').toLowerCase()==='password';});
      set(u, "${esc(user)}");
      set(p, "${esc(pass)}");
      return !!(u||p);
    })();
  """.trimIndent()
  injectScript(js)
  toast("Autofill JS sent")
}

fun MainActivity.maybePromptAutofill() {
  if (!prefs.getBoolean("autofill_hint", true)) return
  if (!looksLikeLogin(tab.url)) return
  val host = android.net.Uri.parse(tab.url).host?.lowercase() ?: return
  val has = loadCreds().any { host == it.host || host.endsWith("." + it.host) }
  if (has) {
    Handler(Looper.getMainLooper()).postDelayed({
      try {
        if (tabs.getOrNull(cur)?.url?.contains(host) == true)
          toast("Saved login available — Menu > Autofill")
      } catch (_: Exception) {}
    }, 800)
  }
}

object ExtPack {
  fun buildContentScriptXpi(scripts: List<Pair<String, String>>): ByteArray {
    val combined = scripts.joinToString("\n;\n") { (name, code) ->
      "try{ /* $name */\n$code\n}catch(e){console.error('GEO-NET script', e);}"
    }
    val manifest = """
      {
        "manifest_version": 2,
        "name": "GEO-NET User Scripts",
        "version": "1.0",
        "description": "Injected by GEO-NET",
        "content_scripts": [{
          "matches": ["http://*/*", "https://*/*"],
          "js": ["content.js"],
          "run_at": "document_idle",
          "all_frames": false
        }]
      }
    """.trimIndent()
    val bos = ByteArrayOutputStream()
    ZipOutputStream(bos).use { z ->
      z.putNextEntry(ZipEntry("manifest.json")); z.write(manifest.toByteArray()); z.closeEntry()
      z.putNextEntry(ZipEntry("content.js")); z.write(combined.toByteArray(Charsets.UTF_8)); z.closeEntry()
    }
    return bos.toByteArray()
  }
}

var geoScriptExtId: String? = null

fun MainActivity.installUserScriptsAsExtension() {
  val scripts = loadScripts()
  if (scripts.isEmpty()) { toast("No scripts to pack"); return }
  toast("Building WebExtension…")
  Thread {
    try {
      val xpi = ExtPack.buildContentScriptXpi(scripts)
      val f = File(cacheDir, "geonet_userscripts.xpi")
      f.writeBytes(xpi)
      runOnUiThread {
        val ctrl = runtime.webExtensionController
        ctrl.list().accept { list ->
          val prev = list.orEmpty().filter {
            (it.metaData.name ?: "").contains("GEO-NET User Scripts") || it.id == geoScriptExtId
          }
          fun doInstall() {
            try {
              ctrl.install(f.toURI().toString()).accept({ ext ->
                geoScriptExtId = ext?.id
                prefs.edit().putString("script_ext_id", ext?.id ?: "").apply()
                toast("WebExtension installed (${scripts.size} scripts)")
              }, {
                toast("XPI install failed — use Inject now")
              })
            } catch (e: Exception) {
              toast("Install error — use Inject now")
            }
          }
          if (prev.isEmpty()) doInstall()
          else {
            var left = prev.size
            prev.forEach { ext ->
              ctrl.uninstall(ext).accept({
                left--; if (left <= 0) doInstall()
              }, { left--; if (left <= 0) doInstall() })
            }
          }
        }
      }
    } catch (e: Exception) {
      runOnUiThread { toast("Pack failed: ${e.message?.take(40)}") }
    }
  }.start()
}

fun MainActivity.webExtScriptsMenu() {
  list("WebExtension scripts", listOf(
    "Pack and install scripts as WebExtension",
    "Uninstall GEO-NET script extension",
    "List all extensions",
    "Fallback: inject via javascript now",
    "Auto-inject mode (JS) on/off"
  )) { i ->
    when (i) {
      0 -> installUserScriptsAsExtension()
      1 -> {
        val id = prefs.getString("script_ext_id", null)
        runtime.webExtensionController.list().accept { list ->
          val targets = list.orEmpty().filter {
            it.id == id || (it.metaData.name ?: "").contains("GEO-NET User Scripts")
          }
          if (targets.isEmpty()) toast("None installed")
          else targets.forEach { ext ->
            runtime.webExtensionController.uninstall(ext)
              .accept({ toast("Uninstalled") }, { toast("Uninstall failed") })
          }
        }
      }
      2 -> runtime.webExtensionController.list().accept { list ->
        val x = list.orEmpty()
        if (x.isEmpty()) toast("No extensions")
        else this.list("Extensions", x.map { it.metaData.name ?: it.id }) {}
      }
      3 -> injectAllScripts()
      4 -> {
        val v = !prefs.getBoolean("auto_script", false)
        prefs.edit().putBoolean("auto_script", v).apply()
        toast("Auto JS inject: $v")
      }
    }
  }
}
