package bb.geo.net.app

import android.app.AlertDialog
import org.mozilla.geckoview.*

/** Android may kill a tab's content process in the background, which leaves a black page. */
fun MainActivity.revive(t: Tab) {
  if (t.s.isOpen) return
  val url = t.url
  val state = t.state
  t.s.open(runtime)
  if (state != null) t.s.restoreState(state) else if (url.isNotEmpty()) t.s.loadUri(url)
  if (tabs.isNotEmpty() && t === tab) { view.releaseSession(); view.setSession(t.s) }
}

fun MainActivity.watchMedia(s: GeckoSession) {
  s.mediaSessionDelegate = object : MediaSession.Delegate {
    override fun onPlay(session: GeckoSession, mediaSession: MediaSession) {
      Media.release()
      Media.playing = true
      Media.play = { mediaSession.play() }
      Media.pause = { mediaSession.pause() }
      Media.stop = { mediaSession.stop() }
      session.setPriorityHint(GeckoSession.PRIORITY_HIGH)
      Media.update(applicationContext)
    }
    override fun onPause(session: GeckoSession, mediaSession: MediaSession) {
      if (!Media.playing) return
      Media.playing = false
      Media.update(applicationContext)
    }
    override fun onMetadata(session: GeckoSession, mediaSession: MediaSession, meta: MediaSession.Metadata) {
      Media.title = meta.title ?: "GEO-NET"
      Media.artwork = null
      meta.artwork?.getBitmap(256)?.accept { bmp ->
        Media.artwork = bmp
        if (Media.playing) Media.update(applicationContext)
      }
      if (Media.playing) Media.update(applicationContext)
    }
    override fun onStop(session: GeckoSession, mediaSession: MediaSession) = Media.end(applicationContext)
    override fun onDeactivated(session: GeckoSession, mediaSession: MediaSession) = Media.end(applicationContext)
  }
}

/** Without this delegate GeckoView refuses every extension install. */
fun MainActivity.allowExtensionInstalls() {
  runtime.webExtensionController.setPromptDelegate(object : WebExtensionController.PromptDelegate {
    override fun onInstallPromptRequest(
      extension: WebExtension, permissions: Array<String>, origins: Array<String>,
      dataCollectionPermissions: Array<String>
    ): GeckoResult<WebExtension.PermissionPromptResponse> {
      val result = GeckoResult<WebExtension.PermissionPromptResponse>()
      fun answer(ok: Boolean) { result.complete(WebExtension.PermissionPromptResponse(ok, false, false)) }
      AlertDialog.Builder(this@allowExtensionInstalls)
        .setTitle("Install ${extension.metaData.name ?: extension.id}?")
        .setMessage((permissions + origins).joinToString("\n"))
        .setPositiveButton("Install") { _, _ -> answer(true) }
        .setNegativeButton("Cancel") { _, _ -> answer(false) }
        .setOnCancelListener { answer(false) }
        .showIcons()
      return result
    }
  })
}
