(() => {
  const p = window.__pineapple ??= { page: matchMedia("(dynamic-range: high)").matches || matchMedia("(video-dynamic-range: high)").matches };
  if (p.decodes === undefined) {
    p.decodes = null;
    navigator.mediaCapabilities?.decodingInfo({ type: "media-source", video: { contentType: 'video/webm; codecs="vp09.02.51.10.01.09.16.09.00"', width: 1920, height: 1080, bitrate: 8000000, framerate: 30, transferFunction: "pq", colorGamut: "rec2020" } }).then(r => p.decodes = r.supported, () => {});
  }
  const v = [...document.querySelectorAll("video")].find(v => v.readyState >= 2 && v.videoWidth);
  let stream = null, size = null;
  if (v) {
    size = v.videoWidth + "x" + v.videoHeight;
    try { const f = new VideoFrame(v); stream = f.colorSpace.transfer; f.close(); } catch {}
  }
  const labels = document.getElementById("movie_player")?.getAvailableQualityLabels?.() ?? [];
  // The HDR button was the tap; YouTube cannot see it and starts muted.
  if (!p.sound) { const b = document.querySelector(".ytp-unmute"); if (b) { p.sound = true; b.click(); } }
  return { page: p.page, decodes: p.decodes, stream, size, offered: labels.length ? labels.some(l => /HDR/i.test(l)) : null, time: Math.floor(v?.currentTime ?? 0) };
})()
