package bb.geo.net.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.speech.RecognizerIntent
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList

fun MainActivity.toolsQr() {
  try {
    GmsBarcodeScanning.getClient(this).startScan()
      .addOnSuccessListener { b -> b.rawValue?.let { go(it) } }
      .addOnFailureListener { toast("Scanner not available") }
  } catch (e: Exception) {
    toast("QR not available")
  }
}

fun MainActivity.toolsVoice() {
  try {
    startActivityForResult(
      Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM),
      4
    )
  } catch (e: Exception) {
    toast("Voice not available")
  }
}

fun MainActivity.tools() = list("Tools", listOf(
  "Home dashboard", "Network log", "Resource sniffer", "Memory limits", "Data saver",
  "Hosts / Ad block", "Passwords", "Autofill", "Scripts", "WebExt scripts",
  "Site permissions", "Incognito options", "Media tools",
  "Tab groups", "QR scan", "Voice search", "Downloads",
  "Hide bottom bar", "Remote debugging", "Custom DoH",
  "Game mode", "View source", "Glass blur", "Bookmarks", "History",
  "System Autofill settings"
)) { i ->
  when (i) {
    0 -> showHomeDashboard()
    1 -> networkLogMenu()
    2 -> resourceSnifferMenu()
    3 -> memoryMenu()
    4 -> dataSaverMenu()
    5 -> hostsMenu()
    6 -> passwordMenu()
    7 -> autofillForCurrentPage()
    8 -> scriptsMenu()
    9 -> webExtScriptsMenu()
    10 -> sitePermsMenu()
    11 -> incognitoMenu()
    12 -> mediaDetectMenu()
    13 -> {
      val order = tabs.indices.sortedBy { groups[tabs[it]] ?: tabs[it].group }
      list(
        "Groups",
        order.map {
          "[${groups[tabs[it]] ?: tabs[it].group.ifEmpty { "-" }}] " +
            tabs[it].title.ifEmpty { tabs[it].url.ifEmpty { "New" } }.take(30)
        }
      ) { show(order[it]) }
    }
    14 -> toolsQr()
    15 -> toolsVoice()
    16 -> downloadList()
    17 -> {
      bottom.visibility =
        if (bottom.visibility == android.view.View.VISIBLE) android.view.View.GONE
        else android.view.View.VISIBLE
      if (bottom.visibility == android.view.View.GONE) toast("Press Back to show bar")
    }
    18 -> {
      val v = !runtime.settings.remoteDebuggingEnabled
      runtime.settings.remoteDebuggingEnabled = v
      toast("Debugging: $v")
    }
    19 -> ask("DoH URL (https://.../dns-query)") {
      if (it.startsWith("https://")) {
        prefs.edit().putString("doh", it).apply(); doh(it)
      }
    }
    20 -> {
      bottom.visibility = android.view.View.GONE
      window.addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
      toast("Game mode on — Back to show UI")
    }
    21 -> if (tab.url.isNotEmpty()) newTab("view-source:" + tab.url)
    22 -> toggleGlassBlur()
    23 -> saved("marks")
    24 -> saved("history")
    25 -> {
      try {
        startActivity(
          Intent(android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE)
            .setData(Uri.parse("package://bb.geo.net.app"))
        )
      } catch (_: Exception) {
        toast("Settings -> Autofill -> GEO-NET")
      }
    }
  }
}
