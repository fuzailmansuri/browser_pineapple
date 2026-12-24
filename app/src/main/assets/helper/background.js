// Finds the stream behind a page's video on any site, by the playlists the page itself loads.
const KEEP = ["cookie", "referer", "origin", "user-agent", "authorization", "accept-language"];
const sent = new Map();   // request id -> headers, while a request is running
const files = new Map();  // address of a plain video file -> headers
const tabs = new Map();   // tab id -> { best, parts }
const types = ["main_frame", "sub_frame", "xmlhttprequest", "media", "object", "other"];
const all = { urls: ["<all_urls>"], types };

const pick = list => Object.fromEntries((list ?? []).filter(h => KEEP.includes(h.name.toLowerCase()) && h.value).map(h => [h.name, h.value]));

browser.webRequest.onSendHeaders.addListener(d => {
  if (d.tabId < 0) return;
  if (d.type === "main_frame") { tabs.delete(d.tabId); return; }
  if (d.type === "sub_frame") {
    // A YouTube player embedded in another site.
    const id = /^https:\/\/www\.youtube(?:-nocookie)?\.com\/embed\/([\w-]{11})(?:[?#]|$)/.exec(d.url)?.[1];
    if (id) offer(d.tabId, { type: "video", url: "https://www.youtube.com/embed/" + id, kind: "file", hdr: false, headers: {} });
    return;
  }
  sent.set(d.requestId, d.requestHeaders);
  if (d.type === "media") {
    files.set(d.url, pick(d.requestHeaders));
    if (files.size > 40) files.delete(files.keys().next().value);
  }
}, all, ["requestHeaders"]);

const kindOf = d => {
  const type = d.responseHeaders?.find(h => h.name.toLowerCase() === "content-type")?.value?.toLowerCase() ?? "";
  const path = d.url.split(/[?#]/)[0].toLowerCase();
  if (type.includes("mpegurl") || path.endsWith(".m3u8")) return "hls";
  if (type.includes("dash+xml") || path.endsWith(".mpd")) return "dash";
};

browser.webRequest.onHeadersReceived.addListener(d => {
  const headers = sent.get(d.requestId);
  if (d.tabId < 0 || d.type === "main_frame" || d.statusCode >= 300) return;
  const kind = kindOf(d);
  if (kind) inspect(d.tabId, d.url, kind, pick(headers));
  // Plain files are caught here too, because the page's own script can't see into frames.
  else if (d.type === "media" && d.responseHeaders?.some(h => h.name.toLowerCase() === "content-type" && /^video\//i.test(h.value ?? "")))
    offer(d.tabId, { type: "video", url: d.url, kind: "file", hdr: false, headers: pick(headers) });
}, all, ["responseHeaders"]);
const done = d => { sent.delete(d.requestId); };
browser.webRequest.onCompleted.addListener(done, all);
browser.webRequest.onErrorOccurred.addListener(done, all);

const page = id => tabs.get(id) ?? tabs.set(id, { best: null, parts: new Set() }).get(id);
const tell = (tabId, m) => browser.tabs.sendMessage(tabId, m, { frameId: 0 }).catch(() => {});
/** Remembers a video unless the page already has a proper stream, which is always the better source. */
const offer = (tabId, m) => {
  const tab = page(tabId);
  if (tab.best && tab.best.kind !== "file") return;
  tell(tabId, tab.best = m);
};

const inspect = async (tabId, url, kind, headers) => {
  const tab = page(tabId);
  if (tab.parts.has(url)) return;
  tab.parts.add(url);
  let text;
  try { text = await (await fetch(url, { credentials: "include", cache: "force-cache" })).text(); } catch { return; }
  if (tabs.get(tabId) !== tab) return;
  // Copy-protected streams only play inside their page.
  if (/<(\w+:)?ContentProtection|KEYFORMAT="(com\.apple|com\.microsoft|com\.widevine|urn:uuid)/i.test(text)) return;
  const master = kind === "dash" || text.includes("#EXT-X-STREAM-INF");
  if (kind === "hls") {
    if (!text.includes("#EXTM3U")) return;
    if (master) {
      const lines = text.split(/\r?\n/).filter(l => l && !l.startsWith("#")).concat([...text.matchAll(/URI="([^"]+)"/g)].map(m => m[1]));
      for (const l of lines) try { tab.parts.add(new URL(l, url).href); } catch {}
    }
  }
  // One quality's playlist is only a fallback for the list of all of them.
  if (!master && tab.best?.master) return;
  const hdr = /VIDEO-RANGE=(PQ|HLG)/.test(text) || /TransferCharacteristics"\s+value="(16|18)"/i.test(text);
  tab.best = { type: "video", url, kind, hdr, headers, master };
  tell(tabId, tab.best);
};

browser.runtime.onMessage.addListener((m, from) => {
  const best = tabs.get(from.tab?.id)?.best ?? null;
  if (m.type === "found") return Promise.resolve(best);
  if (m.type === "file" && best && best.kind !== "file") return Promise.resolve(best);
  if (m.type === "file") return Promise.resolve({ type: "video", url: m.url, kind: "file", hdr: false, headers: files.get(m.url) ?? {} });
});
browser.tabs.onRemoved.addListener(id => tabs.delete(id));
