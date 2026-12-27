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
browser.runtime.onMessage.addListener(m => { if (m.type === "video" || m.type === "save") send(m); });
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

// Pilot: tells the app what can be used on the page, and uses it when the app says so. The app decides what is allowed.
const pilot = (() => {
  const USE = 'a[href],button,input,select,textarea,summary,[role=button],[role=link],[role=tab],[role=menuitem],[role=checkbox],[role=radio],[role=switch],[role=option],[role=combobox],[role=textbox],[role=searchbox],[contenteditable=""],[contenteditable=true]';
  const HIDE = /pass(word|code|wort)|contrase|card.?n(umber|o)|cc-|cvv|cvc|security.?code|one-time|otp|\bpin\b|iban|ssn|aadha+r/i;
  let items = [], pointer;
  const wait = ms => new Promise(r => setTimeout(r, ms));
  // Goes into open shadow roots too, where many sites keep their buttons.
  const every = (root, out = []) => {
    for (const e of root.querySelectorAll("*")) {
      if (e.matches(USE)) out.push(e);
      if (e.shadowRoot) every(e.shadowRoot, out);
      if (out.length > 1500) break;
    }
    return out;
  };
  const tidy = s => (s ?? "").replace(/\s+/g, " ").trim();
  const labelOf = e => tidy(e.getAttribute("aria-label") || (e.getAttribute("aria-labelledby") ?? "").split(/\s+/).map(i => i && document.getElementById(i)?.innerText).filter(Boolean).join(" ")
    || (/^(submit|button|reset)$/.test(e.type) && e.tagName === "INPUT" ? e.value : "") || (e.labels?.[0]?.innerText) || e.placeholder || (e.matches("input,select,textarea") ? "" : e.innerText) || e.title || e.querySelector?.("img[alt]")?.alt || e.name).slice(0, 160);
  const secretOf = e => e.matches("input,textarea,[contenteditable],[role=textbox]") && (e.type === "password" || HIDE.test([e.autocomplete, e.name, e.id, labelOf(e)].join(" ")));
  const kindOf = e => {
    const role = e.getAttribute("role"), tag = e.tagName;
    if (tag === "SELECT") return "select";
    if (tag === "TEXTAREA" || e.isContentEditable || role === "textbox") return "textbox";
    if (tag === "INPUT") return { checkbox: "checkbox", radio: "radio", submit: "button", button: "button", image: "button", reset: "button", file: "file", range: "slider", search: "searchbox" }[e.type] ?? (role === "combobox" ? "combobox" : "textbox");
    return role ?? (tag === "A" ? "link" : "button");
  };
  const searchOf = e => {
    const f = e.form ?? e.closest?.("form");
    return e.type === "search" || e.getAttribute("role") === "searchbox" || e.enterKeyHint === "search" || !!e.closest?.("[role=search],search") || f?.getAttribute("role") === "search" || (!!f && f.method === "get" && /^(q|query|search|s|k|wd|keyword|search_query)$/i.test(e.name || f.querySelector("input:not([type=hidden])")?.name || ""));
  };
  const seen = e => { const r = e.getBoundingClientRect(); return r.width > 3 && r.height > 3 && r.bottom > -innerHeight * .3 && r.top < innerHeight * 1.8 && r.right > 0 && r.left < innerWidth && e.checkVisibility({ opacityProperty: true, visibilityProperty: true }); };

  const look = () => {
    items = every(document).filter(e => e !== pointer && !e.disabled && e.type !== "hidden" && seen(e)).slice(0, 130);
    const text = [], limit = innerHeight;
    let size = 0, last = null;
    const walk = document.createTreeWalker(document.body ?? document.documentElement, NodeFilter.SHOW_TEXT);
    for (let n; (n = walk.nextNode()) && size < 9000;) {
      const p = n.parentElement, t = tidy(n.data);
      if (!t || !p || /^(SCRIPT|STYLE|NOSCRIPT|TEXTAREA|OPTION)$/.test(p.tagName)) continue;
      const r = p.getBoundingClientRect();
      // Text nobody can see is left out: it is a favourite place for messages meant to mislead an assistant.
      if (r.bottom < -limit * .3 || r.top > limit * 2.2 || r.width < 2 || r.height < 2 || !p.checkVisibility({ opacityProperty: true, visibilityProperty: true }) || parseFloat(getComputedStyle(p).fontSize) < 6) continue;
      const block = p.closest("p,li,td,th,h1,h2,h3,h4,h5,h6,dt,dd,div,section,article,button,a");
      text.push((block === last ? " " : "\n") + t); size += t.length + 1; last = block;
    }
    const box = document.scrollingElement;
    return {
      type: "seen", title: document.title, text: text.join("").trim(), more: !!box && box.scrollTop + innerHeight * 2 < box.scrollHeight,
      items: items.map((e, id) => {
        const kind = kindOf(e), secret = secretOf(e), search = searchOf(e), f = e.form ?? e.closest("form");
        const presses = e.type === "submit" || e.type === "image";
        return {
          id, kind, secret, search, label: labelOf(e), link: e.tagName === "A" ? e.href : "",
          value: secret ? "" : /checkbox|radio|switch/.test(kind) ? (e.checked ?? e.getAttribute("aria-checked") === "true" ? "on" : "off") : kind === "select" ? tidy(e.selectedOptions[0]?.text) + " (options: " + [...e.options].slice(0, 25).map(o => tidy(o.text)).join(", ") + ")" : /box$/.test(kind) ? tidy(e.value ?? e.innerText).slice(0, 80) : "",
          sends: presses && !!f && !search,
        };
      }),
    };
  };

  // A small pineapple that flies to whatever is about to be used, so nothing happens unseen.
  const fly = async e => {
    if (!pointer) {
      pointer = document.createElement("div");
      pointer.style.cssText = "all:initial;position:fixed;left:0;top:0;width:0;height:0;z-index:2147483647;pointer-events:none";
      pointer.setAttribute("aria-hidden", "true");
      pointer.attachShadow({ mode: "closed" }).innerHTML = `<svg width="44" height="44" viewBox="0 0 44 44" style="position:absolute;left:-6px;top:-6px;filter:drop-shadow(0 4px 8px #0006)"><path d="M6 6l9 26 5-11 11-5z" fill="#ffc928" stroke="#fff" stroke-width="2.5" stroke-linejoin="round"/><path d="M26 27c5-1 9 1 11 6-6 1-10-1-11-6zm-2 3c-1 5 1 9 5 11 2-5 0-10-5-11z" fill="#19b277" stroke="#fff" stroke-width="1.5"/></svg>`;
      pointer.at = [innerWidth / 2, innerHeight + 40];
    }
    if (!pointer.isConnected) document.documentElement.append(pointer);
    const r = e.getBoundingClientRect(), to = [r.left + Math.min(r.width / 2, 120), r.top + r.height / 2], from = pointer.at;
    const still = matchMedia("(prefers-reduced-motion: reduce)").matches;
    const mid = [(from[0] + to[0]) / 2 + (to[1] - from[1]) * .15, (from[1] + to[1]) / 2 - Math.abs(to[0] - from[0]) * .15];
    const at = p => `translate(${p[0]}px,${p[1]}px)`;
    pointer.getAnimations().forEach(a => a.cancel());
    pointer.style.transform = at(to); pointer.at = to;
    if (!still) await Promise.race([pointer.animate([{ transform: at(from) }, { transform: at(mid) }, { transform: at(to) }], { duration: 380, easing: "cubic-bezier(.3,0,.1,1)" }).finished.catch(() => {}), wait(600)]);
    const old = e.style?.outline;
    if (e.style) { e.style.outline = "3px solid #ffc928"; setTimeout(() => { e.style.outline = old; }, 700); }
  };
  const put = (e, text) => {
    e.focus();
    if (e.isContentEditable) { getSelection().selectAllChildren(e); document.execCommand("insertText", false, text); return; }
    // The page's own copy of the setter would hide the change from the page's framework.
    const type = e.tagName === "TEXTAREA" ? HTMLTextAreaElement : HTMLInputElement;
    Object.getOwnPropertyDescriptor(type.prototype, "value").set.call(e, text);
    e.dispatchEvent(new InputEvent("input", { bubbles: true, inputType: "insertText", data: text })); e.dispatchEvent(new Event("change", { bubbles: true }));
  };
  const act = async m => {
    if (m.act === "scroll") { scrollBy({ top: innerHeight * (m.text === "up" ? -.85 : .85), behavior: "instant" }); return "ok"; }
    const e = items[m.id];
    if (!e?.isConnected) return "It is no longer on the page";
    // What the user agreed to and what is there now must be the same thing.
    if (labelOf(e) !== m.label || secretOf(e) !== m.secret) return "It changed before it could be used";
    e.scrollIntoView({ block: "center", behavior: "instant" });
    await fly(e);
    if (m.act === "click") {
      const r = e.getBoundingClientRect(), o = { bubbles: true, cancelable: true, composed: true, clientX: r.left + r.width / 2, clientY: r.top + r.height / 2, button: 0 };
      e.dispatchEvent(new PointerEvent("pointerdown", { ...o, pointerId: 1, isPrimary: true })); e.dispatchEvent(new MouseEvent("mousedown", o)); e.focus?.();
      e.dispatchEvent(new PointerEvent("pointerup", { ...o, pointerId: 1, isPrimary: true })); e.dispatchEvent(new MouseEvent("mouseup", o)); e.click();
      return "ok";
    }
    if (secretOf(e)) return "Only the user may fill this in";
    if (e.tagName === "SELECT") {
      const o = [...e.options].find(o => tidy(o.text).toLowerCase() === m.text.trim().toLowerCase()) ?? [...e.options].find(o => tidy(o.text).toLowerCase().includes(m.text.trim().toLowerCase()));
      if (!o) return "There is no such option";
      e.value = o.value; e.dispatchEvent(new Event("input", { bubbles: true })); e.dispatchEvent(new Event("change", { bubbles: true })); return "ok";
    }
    put(e, m.text);
    if (m.enter) {
      await wait(150);
      const k = { key: "Enter", code: "Enter", keyCode: 13, which: 13, bubbles: true, cancelable: true, composed: true };
      // The engine sends a form for a made-up key press too. Exactly one of the two ways may do it, or a message goes out twice.
      let sent = false; const heard = () => { sent = true; };
      addEventListener("submit", heard, true); addEventListener("beforeunload", heard, true);
      let free = e.dispatchEvent(new KeyboardEvent("keydown", k)); if (free) free = e.dispatchEvent(new KeyboardEvent("keypress", k)); e.dispatchEvent(new KeyboardEvent("keyup", k));
      await wait(80);
      removeEventListener("submit", heard, true); removeEventListener("beforeunload", heard, true);
      if (free && !sent && e.isConnected && e.form && e.tagName === "INPUT") try { e.form.requestSubmit(); } catch { e.form.submit(); }
    }
    return "ok";
  };
  return async m => m.type === "look" ? look() : m.type === "act" ? { type: "acted", result: await act(m).catch(x => String(x)) } : pointer?.remove();
})();
port.onMessage.addListener(async m => {
  if (m.type !== "look" && m.type !== "act" && m.type !== "land") return;
  const r = await pilot(m);
  if (r) port.postMessage({ ...r, turn: m.turn });
});

// Under the glass bar a page's last line would be covered, so pages that scroll get some room after it. Pages that fit the screen are left alone.
port.onMessage.addListener(m => {
  if (m.type !== "room") return;
  const grow = () => { const e = document.documentElement; if (document.scrollingElement?.scrollHeight > innerHeight * 1.2 && !e.style.paddingBottom) e.style.paddingBottom = m.height + "px"; };
  grow(); addEventListener("load", () => setTimeout(grow, 300), { once: true });
});
