// Checks the download button in a real page: node docs/save-button.cjs
const { chromium } = require("playwright"), fs = require("fs"), path = require("path"), assert = require("assert");
const js = fs.readFileSync(path.join(__dirname, "../app/src/main/assets/helper/save.js"), "utf8");
(async () => {
  const b = await chromium.launch(), p = await b.newPage({ viewport: { width: 400, height: 700 } });
  const open = async (attrs, savable = true) => {
    await p.setContent(`<body style="margin:0"><div id=player style="position:relative;width:400px;height:225px;margin-top:40px"><video ${attrs} style="width:100%;height:100%;background:#234"></video><div id=over style="position:absolute;inset:0"></div></div>`);
    await p.evaluate(s => { window.sent = []; window.over = 0; document.querySelector("#over").onclick = () => over++; window.browser = { runtime: { sendMessage: async m => { sent.push(m); return s; } } }; }, savable);
    await p.evaluate(js);
  };
  const button = () => p.evaluate(() => { const h = document.documentElement.lastElementChild; return h?.style.zIndex === "2147483647" && h.style.pointerEvents === "auto" ? h.getBoundingClientRect().toJSON() : null; });
  const saves = () => p.evaluate(() => sent.filter(m => m.type === "save").length);
  await open("controls"); assert(!await button());
  await p.mouse.click(200, 150); await p.waitForTimeout(300);
  let r = await button(); assert(r && Math.abs(r.y - 44) < 2, "in the player's corner");
  if (process.argv[2]) await p.screenshot({ path: process.argv[2] });
  await p.evaluate(() => document.documentElement.lastElementChild.click()); assert.equal(await saves(), 0, "a page can't press it");
  const over = await p.evaluate(() => window.over);
  await p.mouse.click(r.x + 24, r.y + 24); assert.equal(await saves(), 1); assert.equal(await p.evaluate(() => window.over), over, "the player doesn't get the tap");
  await p.waitForTimeout(100); assert(!await button(), "gone after use");
  await p.mouse.click(200, 150); await p.waitForTimeout(200); assert(await button()); await p.waitForTimeout(3700); assert(!await button(), "gone after a while");
  await p.evaluate(() => document.querySelector("#player").requestFullscreen()); await p.mouse.click(200, 150); await p.waitForTimeout(300);
  assert(await p.evaluate(() => document.querySelector("#player").lastElementChild.style.zIndex === "2147483647"), "inside what fills the screen"); await p.evaluate(() => document.exitFullscreen());
  await open("muted loop"); await p.mouse.click(200, 150); await p.waitForTimeout(200); assert(!await button(), "not on decoration");
  await open("controls", false); await p.mouse.click(200, 150); await p.waitForTimeout(200); assert(!await button(), "not when it can't be saved");
  console.log("save button: all good"); await b.close();
})().catch(e => { console.error(e.message); process.exit(1); });
