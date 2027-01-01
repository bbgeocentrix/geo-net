package bb.geo.net.app

import org.json.JSONObject
import org.mozilla.geckoview.*

private var picker: WebExtension? = null
private val ports = java.util.WeakHashMap<GeckoSession, WebExtension.Port>()

fun MainActivity.loadPicker() {
  runtime.webExtensionController.ensureBuiltIn("resource://android/assets/pick/", "pick@geo.net").accept({ e ->
    picker = e
    tabs.forEach { attachPicker(it.s) }
  }, { toast("Element blocker failed to load") })
}

fun attachPicker(s: GeckoSession) {
  val e = picker ?: return
  s.webExtensionController.setMessageDelegate(e, object : WebExtension.MessageDelegate {
    override fun onConnect(port: WebExtension.Port) { ports[s] = port }
  }, "browser")
}

fun MainActivity.pickerCommand(cmd: String) {
  val port = ports[tab.s] ?: return toast("Reload the page, then try again")
  port.postMessage(JSONObject().put("cmd", cmd))
}
