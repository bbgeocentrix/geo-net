// Controls added to the site's own full-screen player. The video stays in that player.
document.addEventListener("fullscreenchange", () => {
  document.getElementById("geo-bar")?.remove();
  const box = document.fullscreenElement;
  if (!box || box.tagName === "VIDEO") return;
  const video = () => box.querySelector("video");
  if (!video()) return;
  const bar = document.createElement("div");
  bar.id = "geo-bar";
  bar.style.cssText = "position:absolute;top:8px;left:8px;z-index:2147483647;display:flex;gap:6px";
  const add = (label, run) => {
    const b = document.createElement("button");
    b.textContent = label;
    b.style.cssText = "background:#101820cc;color:#fff;border:0;border-radius:14px;padding:8px 12px;font:13px sans-serif";
    b.addEventListener("click", e => { e.stopPropagation(); const v = video(); if (v) run(v, b); });
    bar.appendChild(b);
  };
  add("-10s", v => v.currentTime -= 10);
  add("+10s", v => v.currentTime += 10);
  add("1x", (v, b) => {
    const s = [1, 1.25, 1.5, 2, 0.5];
    v.playbackRate = s[(s.indexOf(v.playbackRate) + 1) % s.length];
    b.textContent = v.playbackRate + "x";
  });
  add("Zoom", v => v.style.objectFit = v.style.objectFit === "cover" ? "contain" : "cover");
  add("Loop", (v, b) => { v.loop = !v.loop; b.textContent = v.loop ? "Loop on" : "Loop"; });
  box.appendChild(bar);
});

// Report direct media and file links on the page.
const scanFiles = () => {
  const found = new Set();
  document.querySelectorAll("a[href], video[src], audio[src], source[src]").forEach(e => {
    const u = e.href || e.src;
    if (/^https?:.*\.(mp4|mkv|webm|mov|mp3|m4a|aac|ogg|flac|wav|pdf|zip|rar|7z|apk|docx?|xlsx?|pptx?|epub)([?#]|$)/i.test(u)) found.add(u);
  });
  if (found.size) browser.runtime.sendMessage({links: [...found].slice(0, 100)});
};
scanFiles();
setTimeout(scanFiles, 3000);
