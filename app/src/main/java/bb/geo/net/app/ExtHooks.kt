package bb.geo.net.app

import android.app.AlertDialog
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebExtension

private val extActions = mutableMapOf<String, WebExtension.Action>()

fun MainActivity.hookExtensions() {
  runtime.webExtensionController.list().accept { l -> l.orEmpty().forEach { hookExtension(it) } }
}

fun MainActivity.hookExtension(ext: WebExtension) {
  if (ext.id == "vid@geo.net" || ext.id == "pick@geo.net") return
  extensionDownloads(ext)
  ext.setTabDelegate(object : WebExtension.TabDelegate {
    override fun onNewTab(source: WebExtension, details: WebExtension.CreateTabDetails): GeckoResult<GeckoSession>? {
      val t = create(false); tabs.add(t); showWhenOpen(t, 0)
      return GeckoResult.fromValue(t.s)
    }
  })
  ext.setActionDelegate(object : WebExtension.ActionDelegate {
    override fun onBrowserAction(extension: WebExtension, session: GeckoSession?, action: WebExtension.Action) {
      if (session == null) extActions[extension.id] = action
    }
    override fun onTogglePopup(extension: WebExtension, action: WebExtension.Action) = popup()
    override fun onOpenPopup(extension: WebExtension, action: WebExtension.Action) = popup()
    private fun popup(): GeckoResult<GeckoSession> {
      val s = GeckoSession()
      s.contentDelegate = object : GeckoSession.ContentDelegate {
        override fun onExternalResponse(session: GeckoSession, response: org.mozilla.geckoview.WebResponse) = confirmDownload(response)
      }
      s.promptDelegate = sitePrompts()
      s.open(runtime)
      val v = GeckoView(this@hookExtension).apply { setSession(s); minimumHeight = 1200 }
      AlertDialog.Builder(this@hookExtension).setView(v)
        .setOnDismissListener { v.releaseSession(); s.close() }.showBottom()
      return GeckoResult.fromValue(s)
    }
  })
}

fun MainActivity.openExtensionPopup(e: WebExtension) {
  extActions[e.id]?.click() ?: toast("This extension has no popup")
}
