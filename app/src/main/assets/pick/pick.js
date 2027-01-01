(() => {
  if (window !== window.top) return;
  const host = location.hostname;
  const style = document.createElement("style");
  let rules = [], target = null, panel = null;
  const apply = () => {
    style.textContent = rules.map(r => r + "{display:none!important}").join("\n");
    document.documentElement.appendChild(style);
  };
  browser.storage.local.get(host).then(v => { rules = v[host] || []; apply(); });
  const selector = el => {
    const parts = [];
    for (; el && el !== document.body && el !== document.documentElement; el = el.parentElement) {
      if (el.id) { parts.unshift("#" + CSS.escape(el.id)); return parts.join(">"); }
      let n = 1;
      for (let p = el.previousElementSibling; p; p = p.previousElementSibling) if (p.localName === el.localName) n++;
      parts.unshift(CSS.escape(el.localName) + ":nth-of-type(" + n + ")");
    }
    return "body>" + parts.join(">");
  };
  const mark = el => {
    if (target) target.style.outline = "";
    target = el;
    if (el) el.style.outline = "3px solid #2F8CFF";
  };
  const stop = () => {
    mark(null);
    if (panel) panel.remove();
    panel = null;
    removeEventListener("click", onTap, true);
  };
  const onTap = e => {
    if (panel.contains(e.target)) return;
    e.preventDefault(); e.stopImmediatePropagation();
    if (e.target !== document.body && e.target !== document.documentElement) mark(e.target);
  };
  const start = () => {
    stop();
    panel = document.createElement("div");
    panel.style.cssText = "position:fixed;left:0;right:0;bottom:0;z-index:2147483647;display:flex;background:#101820;padding:8px";
    const button = (text, fn) => {
      const b = document.createElement("button");
      b.textContent = text;
      b.style.cssText = "flex:1;margin:4px;padding:12px;background:#2F8CFF;color:#000;border:0;border-radius:20px";
      b.onclick = fn;
      panel.appendChild(b);
    };
    button("Hide", () => {
      if (!target) return;
      rules.push(selector(target));
      browser.storage.local.set({ [host]: rules });
      apply(); stop();
    });
    button("Wider", () => { if (target && target.parentElement !== document.body) mark(target.parentElement); });
    button("Cancel", stop);
    document.documentElement.appendChild(panel);
    addEventListener("click", onTap, true);
  };
  const connect = () => browser.runtime.connectNative("browser").onMessage.addListener(m => {
    if (m.cmd === "pick") start();
    if (m.cmd === "reset") { rules = []; browser.storage.local.remove(host); apply(); stop(); }
  });
  connect();
  addEventListener("pageshow", e => { if (e.persisted) connect(); });
})();
