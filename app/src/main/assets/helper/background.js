// Private tabs through Tor. The app says when; until Tor is up they lead nowhere rather than out in the open.
let tor = { on: false, port: 0 };
browser.proxy.onRequest.addListener(
  d => !tor.on || !(d.incognito ?? true) ? { type: "direct" }
    // Each tab gets its own name, and Tor gives each name its own path. Port 9 never answers.
    : [{ type: "socks", host: "127.0.0.1", port: tor.port || 9, proxyDNS: true, username: "tab" + d.tabId, password: "pineapple", failoverTimeout: 1 }],
  { urls: ["<all_urls>"] },
);
const app = browser.runtime.connectNative("pineapple");
let saver = true; // The download button on videos can be turned off.
app.onMessage.addListener(m => { if (m.type === "saver") saver = m.on; if (m.type === "tor") { tor = { on: m.on, port: m.port }; app.postMessage({ type: "tor", turn: m.turn }); } });

// Finds the stream behind a page's video on any site, by the playlists the page itself loads.
const KEEP = ["cookie", "referer", "origin", "user-agent", "authorization", "accept-language"];
const sent = new Map();   // request id -> headers, while a request is running
const sites = new Map();  // origin -> headers last sent there, for answers that come from the cache
const tabs = new Map();   // tab id -> { best, parts }
const types = ["xmlhttprequest", "media", "object", "other"];
const all = { urls: ["<all_urls>"], types };

const pick = list => Object.fromEntries((list ?? []).filter(h => KEEP.includes(h.name.toLowerCase()) && h.value).map(h => [h.name, h.value]));

// This fires even when the answer will come from the cache, so a new page always starts clean.
browser.webRequest.onBeforeRequest.addListener(d => {
  if (d.tabId < 0) return;
  if (d.type === "main_frame") { tabs.delete(d.tabId); return; }
  // A YouTube player embedded in another site.
  const id = /^https:\/\/www\.youtube(?:-nocookie)?\.com\/embed\/([\w-]{11})(?:[?#]|$)/.exec(d.url)?.[1];
  if (id) offer(d.tabId, { type: "video", url: "https://www.youtube.com/embed/" + id, kind: "file", hdr: false, headers: {} });
}, { urls: ["<all_urls>"], types: ["main_frame", "sub_frame"] });

browser.webRequest.onSendHeaders.addListener(d => {
  if (d.tabId < 0) return;
  sent.set(d.requestId, d.requestHeaders);
  const site = new URL(d.url).origin;
  sites.delete(site); sites.set(site, pick(d.requestHeaders));
  if (sites.size > 60) sites.delete(sites.keys().next().value);
}, all, ["requestHeaders"]);

const kindOf = d => {
  const type = d.responseHeaders?.find(h => h.name.toLowerCase() === "content-type")?.value?.toLowerCase() ?? "";
  const path = d.url.split(/[?#]/)[0].toLowerCase();
  if (type.includes("mpegurl") || path.endsWith(".m3u8")) return "hls";
  if (type.includes("dash+xml") || path.endsWith(".mpd")) return "dash";
};

const headersFor = (id, url) => sent.has(id) ? pick(sent.get(id)) : sites.get(new URL(url).origin) ?? {};

// Unlike onHeadersReceived, this also fires for cached answers, which a reloaded page often gets.
browser.webRequest.onResponseStarted.addListener(d => {
  if (d.tabId < 0 || d.statusCode >= 300) return;
  const kind = kindOf(d), headers = headersFor(d.requestId, d.url);
  if (kind) inspect(d.tabId, d.url, kind, headers);
  // Plain files are caught here too, because the page's own script can't see into frames.
  else if (d.type === "media" && (/\.(mp4|m4v|mkv|webm|mov|avi|ts|flv)$/i.test(d.url.split(/[?#]/)[0]) || d.responseHeaders?.some(h => h.name.toLowerCase() === "content-type" && /^video\//i.test(h.value ?? ""))))
    offer(d.tabId, { type: "video", url: d.url, kind: "file", hdr: false, headers });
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
  if (m.type === "savable") return Promise.resolve(saver && !!(m.youTube || m.url || best));
  if (m.type === "save" && from.tab) {
    // The tapped video's own file first; a player that feeds its video piece by piece is saved from the stream the page loaded.
    const kind = m.url && (kindOf(m) ?? "file");
    const v = m.url && (kind === "file" || best?.url === m.url || !best) ? { url: m.url, kind, hdr: false, headers: sites.get(new URL(m.url).origin) ?? {} } : best;
    tell(from.tab.id, { ...v, url: v?.url ?? from.tab.url, type: "save" });
    return;
  }
  if (m.type === "found") return Promise.resolve(best);
  if (m.type === "file" && best && best.kind !== "file") return Promise.resolve(best);
  if (m.type === "file") return Promise.resolve({ type: "video", url: m.url, kind: "file", hdr: false, headers: sites.get(new URL(m.url).origin) ?? {} });
});
browser.tabs.onRemoved.addListener(id => tabs.delete(id));
