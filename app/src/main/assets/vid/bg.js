const FILE_EXT = /\.(mp4|mkv|webm|mov|mp3|m4a|aac|ogg|flac|wav|pdf|zip|rar|7z|apk|docx?|xlsx?|pptx?|epub)$/;
const AUDIO_EXT = /\.(mp3|m4a|aac|ogg|flac|wav)$/;
const VIDEO_EXT = /\.(mp4|mkv|webm|mov)$/;

function report(url, type, page, linked) {
  const path = url.split(/[?#]/)[0].toLowerCase();
  let kind = "";
  if (path.endsWith(".m3u8") || type.includes("mpegurl")) { kind = "stream"; type = "application/x-mpegURL"; }
  else if (path.endsWith(".mpd") || type.includes("dash+xml")) { kind = "stream"; type = "application/dash+xml"; }
  else if (path.endsWith(".ts") || path.endsWith(".m4s")) return;
  else if (type.startsWith("video/") || VIDEO_EXT.test(path)) kind = "video";
  else if (type.startsWith("audio/") || AUDIO_EXT.test(path)) kind = "audio";
  else if (FILE_EXT.test(path)) kind = "file";
  else return;
  browser.runtime.sendNativeMessage("geovideo", {url, type, page, kind, linked});
}

// Media and files the page loads.
browser.webRequest.onHeadersReceived.addListener(d => {
  const h = (d.responseHeaders || []).find(x => x.name.toLowerCase() === "content-type");
  const t = h ? h.value.toLowerCase() : "";
  const path = d.url.split("?")[0].toLowerCase();
  const playlist = /\.(m3u8|mpd)$/.test(path) || t.includes("mpegurl") || t.includes("dash+xml");
  const len = (d.responseHeaders || []).find(x => x.name.toLowerCase() === "content-length");
  if (d.type === "image" && len && +len.value > 60000) {
    browser.runtime.sendNativeMessage("geovideo", {url: d.url, type: t, page: d.documentUrl || "", kind: "image", linked: true});
    return;
  }
  if (!playlist && d.type !== "media" && !FILE_EXT.test(path)) return;
  report(d.url, t, d.documentUrl || d.originUrl || "", false);
}, {urls: ["<all_urls>"]}, ["responseHeaders"]);

// Direct links found by the content script.
browser.runtime.onMessage.addListener((m, sender) => {
  (m.links || []).forEach(u => report(u, "", sender.url || "", true));
});
