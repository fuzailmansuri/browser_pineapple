// A download button on the page's own video player, in any site and any frame. The app does the saving.
(() => {
  let host, video, hideAt = 0, running = false;
  const youTube = /(^|\.)youtube(-nocookie)?\.com$/.test(location.hostname);
  const direct = v => v.currentSrc?.startsWith("http") ? v.currentSrc : null;
  // Moving pictures without sound or controls are decoration, and copy-protected video can't be saved.
  const fits = v => { const r = v.getBoundingClientRect(); return !v.mediaKeys && !(v.muted && v.loop && !v.controls) && r.width >= 200 && r.height >= 110 && r.bottom > 60 && r.top < innerHeight && r.right > 60 && r.left < innerWidth; };

  const make = () => {
    host = document.createElement("div");
    host.style.cssText = "all:initial;position:fixed;left:0;top:0;width:48px;height:48px;z-index:2147483647;opacity:0;transition:opacity 160ms ease-out";
    const root = host.attachShadow({ mode: "closed" }), b = document.createElement("button");
    b.type = "button"; b.setAttribute("aria-label", "Download video");
    b.style.cssText = "all:initial;display:grid;place-items:center;width:48px;height:48px;cursor:pointer;-webkit-tap-highlight-color:transparent";
    // Lucide's download icon.
    b.innerHTML = '<span style="display:grid;place-items:center;width:38px;height:38px;border-radius:12px;background:rgba(18,19,20,.72);transition:transform 120ms ease-out"><svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 15V3"/><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><path d="m7 10 5 5 5-5"/></svg></span>';
    // The player beneath must not take the tap as its own.
    for (const n of ["pointerdown", "pointerup", "mousedown", "mouseup", "touchstart", "touchend"]) host.addEventListener(n, e => { e.stopPropagation(); b.firstChild.style.transform = /down|start/.test(n) ? "scale(.94)" : ""; }, { passive: true });
    host.addEventListener("click", e => {
      e.stopPropagation(); e.preventDefault();
      // Only a finger counts: a page can't press this itself.
      if (!e.isTrusted || !video) return;
      browser.runtime.sendMessage({ type: "save", url: youTube ? null : direct(video) }).catch(() => {});
      hide();
    });
    root.append(b);
  };
  const hide = () => { hideAt = 0; if (host) { host.style.opacity = "0"; host.style.pointerEvents = "none"; } };
  const follow = () => {
    if (!hideAt || performance.now() > hideAt || !video?.isConnected || !fits(video)) { hide(); setTimeout(() => { if (!hideAt) host?.remove(); }, 200); running = false; return; }
    const r = video.getBoundingClientRect();
    host.style.transform = `translate(${Math.max(r.left, 0) + 4}px,${Math.max(r.top, 0) + 4}px)`;
    requestAnimationFrame(follow);
  };
  const show = async v => {
    if (!fits(v)) return;
    if (!await browser.runtime.sendMessage({ type: "savable", url: direct(v), youTube }).catch(() => false)) return;
    video = v; if (!host) make();
    // Whatever fills the screen hides all that isn't inside it. A video that fills it alone can hold nothing.
    const full = document.fullscreenElement, home = full && full !== v && full.contains(v) ? full : document.documentElement;
    if (full === v) return;
    if (host.parentNode !== home) home.append(host);
    host.style.pointerEvents = "auto"; hideAt = performance.now() + 3500;
    requestAnimationFrame(() => { if (hideAt) host.style.opacity = "1"; });
    if (!running) { running = true; follow(); }
  };

  // The stream is often found a moment after the picture starts.
  document.addEventListener("playing", e => { const v = e.target; if (v instanceof HTMLVideoElement) { show(v); setTimeout(() => { if (!v.paused && !hideAt) show(v); }, 1500); } }, true);
  // Players lay their controls over the video, so what counts is where the finger is.
  addEventListener("pointerdown", e => {
    if (!e.isTrusted || e.target === host) return;
    const v = [...document.querySelectorAll("video")].find(v => { const r = v.getBoundingClientRect(); return e.clientX >= r.left && e.clientX <= r.right && e.clientY >= r.top && e.clientY <= r.bottom; });
    if (v) show(v);
  }, { capture: true, passive: true });
})();
