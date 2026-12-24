// Runs before the page's own scripts in the HDR view, only on phones whose screen reports HDR.
// WebView tells pages the screen is SDR even when the window is in HDR mode, so sites withhold their HDR streams.
(() => {
  if (window.__pineapple) return;
  const ask = window.matchMedia.bind(window);
  const about = /\((?:video-)?dynamic-range\s*:\s*(high|standard)\s*\)/gi;
  window.__pineapple = { page: ask("(dynamic-range: high)").matches || ask("(video-dynamic-range: high)").matches };
  // An HDR screen matches both "high" and "standard", so either condition is simply true here.
  window.matchMedia = q => ask(String(q).replace(about, "(min-width: 0px)"));
  for (const k of ["colorDepth", "pixelDepth"]) Object.defineProperty(Screen.prototype, k, { get: () => 30, configurable: true });
})();
