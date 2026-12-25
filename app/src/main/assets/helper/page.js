// Tells the app the page's icon, and the address of a playing video when it is a plain file or stream.
const send = m => browser.runtime.sendNativeMessage("pineapple", m).catch(() => {});

const icons = [...document.querySelectorAll('link[rel~="icon"], link[rel="apple-touch-icon"]')]
  .filter(l => l.href.startsWith("http") && !/\.svg(\?|$)/.test(l.href) && l.type !== "image/svg+xml");
const size = l => parseInt(l.sizes?.value) || (l.rel === "apple-touch-icon" ? 180 : 16);
// The smallest icon that is still sharp at tile size.
icons.sort((a, b) => Math.abs(size(a) - 128) - Math.abs(size(b) - 128));
send({ type: "icon", url: icons[0]?.href ?? location.origin + "/favicon.ico" });

document.addEventListener("playing", e => {
  const src = e.target.currentSrc;
  if (e.target instanceof HTMLVideoElement && src?.startsWith("http")) browser.runtime.sendMessage({ type: "file", url: src }).then(send);
}, true);
// A link straight to a video file. The engine opens it even when it can't decode what is inside.
if (/^video\//.test(document.contentType)) browser.runtime.sendMessage({ type: "file", url: location.href }).then(send);
browser.runtime.onMessage.addListener(m => { if (m.type === "video") send(m); });
browser.runtime.sendMessage({ type: "found" }).then(m => { if (m) send(m); }).catch(() => {});

// The page's passages of text: for searching pages by content, and for marking what is new since last time.
const passages = [];
let marked = [], at = -1;
const port = browser.runtime.connectNative("pineapple");
port.onMessage.addListener(m => {
  if (m.type === "time") {
    const v = [...document.querySelectorAll("video")].sort((a, b) => b.clientWidth - a.clientWidth)[0];
    port.postMessage({ type: "time", at: Number.isFinite(v?.duration) ? v.currentTime : 0 });
  }
  if (m.type === "fresh") marked = m.at.map(i => passages[i]).filter(Boolean);
  if (m.type === "next" && marked.length) {
    for (const e of marked) { e.style.setProperty("background-color", "#ffd84d", "important"); e.style.setProperty("color", "#1b1600", "important"); }
    at = (at + 1) % marked.length;
    marked[at].scrollIntoView({ block: "center", behavior: "smooth" });
  }
});

const read = () => {
  // Never record pages where secrets are typed.
  if (document.querySelector('input[type="password"], input[autocomplete^="cc-"], input[autocomplete="one-time-code"]')) return;
  const text = [];
  let size = 0;
  for (const e of (document.querySelector("main, [role=main]") ?? document.body).querySelectorAll("h1,h2,h3,h4,p,li,td,dd,blockquote,pre,figcaption")) {
    if (passages.length >= 500 || size > 30000) break;
    if (e.querySelector("p,li,td,blockquote") || !e.checkVisibility()) continue;
    const t = e.innerText.trim().slice(0, 1500);
    if (t.length < 20) continue;
    passages.push(e); text.push(t); size += t.length;
  }
  if (text.length) port.postMessage({ type: "text", url: location.href, title: document.title, text });
};
// After the page settles, and never in the way of loading it.
const settle = () => setTimeout(() => (window.requestIdleCallback ?? setTimeout)(read), 1200);
if (document.readyState === "complete") settle(); else addEventListener("load", settle, { once: true });

// How long the page took, for the page menu.
const timed = () => setTimeout(() => {
  const paint = performance.getEntriesByName("first-contentful-paint")[0]?.startTime, done = performance.getEntriesByType("navigation")[0]?.loadEventEnd;
  if (paint && done) send({ type: "speed", paint, done });
}, 200);
if (document.readyState === "complete") timed(); else addEventListener("load", timed, { once: true });
