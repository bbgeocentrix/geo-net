browser.webRequest.onHeadersReceived.addListener(d => {
  const h = (d.responseHeaders || []).find(x => x.name.toLowerCase() === "content-type");
  let t = h ? h.value.toLowerCase() : "";
  const path = d.url.split("?")[0].toLowerCase();
  if (path.endsWith(".m3u8") || t.includes("mpegurl")) t = "application/x-mpegURL";
  else if (path.endsWith(".mpd") || t.includes("dash+xml")) t = "application/dash+xml";
  else if (!(d.type === "media" && t.startsWith("video/")) || path.endsWith(".ts") || path.endsWith(".m4s")) return;
  browser.runtime.sendNativeMessage("geovideo", {url: d.url, type: t, page: d.documentUrl || d.originUrl || ""});
}, {urls: ["<all_urls>"]}, ["responseHeaders"]);
