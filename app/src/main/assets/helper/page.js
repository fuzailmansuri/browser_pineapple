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
  if (e.target instanceof HTMLVideoElement && src?.startsWith("http")) send({ type: "video", url: src });
}, true);
