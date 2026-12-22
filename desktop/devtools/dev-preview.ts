import { IMAGE_CONNECTION_HEADER } from "./api/bindings";
import { ipc } from "./api/ipc";
import { openDialog } from "./components/dialog";
import { store } from "./state/store";
import run from "./dev-preview.json";
const P = run as { route: string; params: Record<string, string>; theme: string; steps: Array<[string, string, string?]> };
const STEPS = P.steps;
const errs: string[] = [];
const report = () => {
  let box = document.getElementById("dev-errs");
  if (!box) { box = document.createElement("div"); box.id = "dev-errs"; Object.assign(box.style, { position: "fixed", left: "0", right: "0", bottom: "0", zIndex: "9999", padding: "4px 8px", background: "#b00020", color: "#fff", font: "12px monospace", whiteSpace: "pre-wrap" }); document.body.appendChild(box); }
  box.textContent = errs.length ? `ERR ${errs.length}: ${errs.join(" | ").slice(0, 600)}` : "";
  box.style.display = errs.length ? "block" : "none";
};
window.addEventListener("error", (e) => { errs.push(`${e.message} @${e.filename?.split("/").pop()}:${e.lineno}`); report(); });
window.addEventListener("unhandledrejection", (e) => { errs.push(`rej: ${String((e.reason as Error)?.message ?? e.reason)}`); report(); });
const ce = console.error.bind(console);
console.error = (...a: unknown[]) => { errs.push(`ce: ${a.map(String).join(" ")}`); report(); ce(...a); };
report();
const plog: string[] = [];
const calls: string[] = [];
{
  const calls_ = ipc as unknown as Record<string, (...a: unknown[]) => unknown>;
  for (const [name, call] of Object.entries(calls_)) calls_[name] = (...a: unknown[]) => { calls.push(name + JSON.stringify(a).slice(0, 80)); return call(...a); };
}
const fetches: Array<{ page: string; at: number; head: number; how: string }> = [];
{
  const orig = window.fetch.bind(window);
  window.fetch = (input: RequestInfo | URL, init?: RequestInit) => {
    const page = String(input instanceof Request ? input.url : input).match(/\/page\/(\d+)/)?.[1];
    if (page === undefined) return orig(input, init);
    const rec = { page, at: performance.now(), head: 0, how: "" };
    fetches.push(rec);
    init?.signal?.addEventListener("abort", () => { if (!rec.how || rec.how === "200") rec.how = rec.how ? "aborted" : "abort"; });
    return orig(input, init).then((r) => { rec.head = performance.now() - rec.at; rec.how ||= String(r.status); return r; }, (e) => { rec.head = performance.now() - rec.at; rec.how ||= "fail"; throw e; });
  };
}
let fetchesSeen = 0;
let callsSeen = 0;
const watched: Array<{ sel: string; records: number; obs: MutationObserver }> = [];
const marked: HTMLElement[] = [];
const touch = (n: HTMLElement, type: string, id: number, x: number, y: number) => n.dispatchEvent(new PointerEvent(type, { clientX: x, clientY: y, bubbles: true, cancelable: true, button: type === "pointermove" ? -1 : 0, buttons: type === "pointerup" ? 0 : 1, pointerId: id, isPrimary: id === 11, pointerType: "touch" }));
const later = (ms: number) => new Promise((r) => setTimeout(r, ms));
const touchStep = async (n: HTMLElement, act: string, val: string | undefined) => {
  const r = n.getBoundingClientRect(); const cx = r.left + r.width / 2; const cy = r.top + r.height / 2;
  if (act === "tap" || act === "dbltap") { for (let i = 0; i < (act === "tap" ? 1 : 2); i++) { touch(n, "pointerdown", 11, cx, cy); await later(40); touch(n, "pointerup", 11, cx, cy); await later(80); } }
  else if (act === "press") { touch(n, "pointerdown", 11, cx, cy); await later(Number(val || 700)); n.dispatchEvent(new MouseEvent("contextmenu", { clientX: cx, clientY: cy, bubbles: true, cancelable: true, button: 2 })); touch(n, "pointerup", 11, cx, cy); }
  else if (act === "swipe") { const [dx, dy, ms] = (val ?? "0,0").split(",").map(Number); const steps = Math.max(4, Math.round((ms || 240) / 16)); touch(n, "pointerdown", 11, cx, cy); for (let i = 1; i <= steps; i++) { await later((ms || 240) / steps); touch(n, "pointermove", 11, cx + (dx * i) / steps, cy + (dy * i) / steps); } await later(16); touch(n, "pointerup", 11, cx + dx, cy + dy); }
  else if (act === "pinch") { const k = Number(val || 2); touch(n, "pointerdown", 11, cx - 40, cy); touch(n, "pointerdown", 12, cx + 40, cy); for (let i = 1; i <= 6; i++) { await later(30); const d = 40 * (1 + ((k - 1) * i) / 6); touch(n, "pointermove", 11, cx - d, cy); touch(n, "pointermove", 12, cx + d, cy); } const d = 40 * k; touch(n, "pointerup", 12, cx + d, cy); touch(n, "pointerup", 11, cx - d, cy); }
};
const centre = (n: HTMLElement) => { const r = n.getBoundingClientRect(); return { clientX: r.left + r.width / 2, clientY: r.top + r.height / 2, bubbles: true, cancelable: true, button: 0 }; };
const probe = (label: string) => {
  setTimeout(() => {
    const img = document.querySelector(".pager-page.current img") as HTMLImageElement | null;
    const sep = document.querySelector(".pager-page.current .chapter-separator");
    const pg = document.querySelector(".page-number")?.textContent ?? "";
    const sc = document.querySelector(".reader-viewport [class*=continuous]") as HTMLElement | null;
    const shown = sep && !img ? "SEP(" + (sep.textContent ?? "").slice(0, 60) + ")" : img ? img.src.split("/").slice(-4).join("/") : "none";
    plog.push(label + " -> " + shown + " hud=" + pg + " sub=" + (document.querySelector(".reader-subtitle")?.textContent ?? "") + (sc ? " top=" + Math.round(sc.scrollTop) + " left=" + Math.round(sc.scrollLeft) : "") + " decoded=" + document.querySelectorAll('img.reader-image[src^="blob:"]').length);
    let box = document.getElementById("dev-probe");
    if (!box) { box = document.createElement("div"); box.id = "dev-probe"; Object.assign(box.style, { position: "fixed", left: "0", top: "0", zIndex: "9999", padding: "4px 8px", background: "rgba(0,80,0,.85)", color: "#fff", font: "12px monospace", whiteSpace: "pre", pointerEvents: "none" }); document.body.appendChild(box); }
    const blobs = [...document.querySelectorAll(".pager-page")].map((p) => (p.querySelector("img")?.src.slice(-4) ?? "sep") + (p.classList.contains("current") ? "*" : "") + "@" + (p as HTMLElement).style.transform.replace(/translate[XY]\(calc\((.*)\)\)/, "$1"));
    if (blobs.length) plog.push("   slots " + blobs.join(" "));
    box.textContent = plog.slice(-52).join("\n");
  }, 700);
};
setTimeout(() => {
  if (P.theme) {
    document.documentElement.dataset.theme = P.theme;
    for (const k of ["bg", "surface", "accent", "text"]) document.documentElement.style.removeProperty(`--${k}`);
  }
  store.navigate(P.route as never, P.params);
  { let lastTop = -1; const t0 = performance.now(); const iv = setInterval(() => { const sc = document.querySelector(".reader-viewport .continuous") as HTMLElement | null; const top = sc ? Math.round(sc.scrollTop) : -2; if (top !== lastTop) { lastTop = top; const imgs = [...document.querySelectorAll(".continuous-item img")].length; plog.push("t+" + Math.round(performance.now() - t0) + " top=" + top + " h=" + (sc?.scrollHeight ?? 0) + " imgs=" + imgs); } if (performance.now() - t0 > 7000) clearInterval(iv); }, 50); }
  setTimeout(() => {
    const steps = (window as unknown as { __steps?: Array<[string, string, string?]> }).__steps ?? STEPS;
    probe("start");
    let at = 0;
    for (const [sel, act, val] of steps) {
      if (act === "wait") { at += Number(val || 1) * 1000; continue; }
      at += 1200;
      setTimeout(() => {
        if (act === "trace") { const t0 = performance.now(); let last = ""; const seen: string[] = []; const iv = setInterval(() => { const m = document.querySelector(sel) as HTMLElement | null; const v = m ? getComputedStyle(m).getPropertyValue(val ?? "").trim() : "missing"; if (v !== last) { last = v; seen.push(Math.round(performance.now() - t0) + ":" + v); } if (performance.now() - t0 > 2400) { clearInterval(iv); plog.push(`trace ${val} ` + seen.join(" ")); probe("traced"); } }, 30); return; }
        if (act === "setting") { const [k, v] = (val ?? "").split(/=(.*)/s); store.set("settings", { ...store.state.settings, [k]: JSON.parse(v) }); probe(`setting ${k}`); return; }
        if (act === "watch") { const n = document.querySelector(sel); if (!n) { errs.push(`step: no ${sel}`); report(); return; } const w = { sel, records: 0, obs: new MutationObserver((rs) => (w.records += rs.length)) }; w.obs.observe(n, { childList: true, subtree: true, attributes: val === "attrs" }); watched.push(w); return; }
        if (act === "watched") { for (const w of watched.splice(0)) { w.obs.disconnect(); plog.push(`watched ${w.sel}: ${w.records} mutation records`); } probe("watched"); return; }
        if (act === "ipctime") { const [name, args] = (val ?? "").split("|"); const fn = (ipc as unknown as Record<string, (...a: unknown[]) => Promise<unknown>>)[name]; const t0 = performance.now(); void fn(...(JSON.parse(args || "[]") as unknown[])).then((r) => { plog.push(`ipctime ${name}: ${(performance.now() - t0).toFixed(0)} ms, ${Array.isArray(r) ? r.length + " items, " : ""}${JSON.stringify(r).length} chars`); probe("ipctime"); }, (e) => plog.push(`ipctime ${name} failed ${e}`)); return; }
        if (act === "clicktime") { const n = (val ? ([...document.querySelectorAll(sel)] as HTMLElement[]).find((e) => (e.textContent ?? "").includes(val)) : document.querySelector(sel)) as HTMLElement | null; if (!n) { errs.push(`step: no ${sel}`); report(); return; } const t0 = performance.now(); n.click(); const sync = performance.now() - t0; requestAnimationFrame(() => { const f1 = performance.now() - t0; requestAnimationFrame(() => { plog.push(`clicktime ${sel} ${val ?? ""}: sync ${sync.toFixed(0)} ms, frame ${f1.toFixed(0)} ms, next ${(performance.now() - t0).toFixed(0)} ms`); probe("clicktime"); }); }); return; }
        if (act === "ipcs") { const fresh = calls.slice(callsSeen); callsSeen = calls.length; const by = new Map<string, number>(); for (const c of fresh) { const name = c.slice(0, c.indexOf("[")); by.set(name, (by.get(name) ?? 0) + 1); } const parts = [...by].sort((a, b) => b[1] - a[1]).map(([n, k]) => `${n}×${k}`); plog.push(`ipcs ${fresh.length}${val ? " " + val : ""}:`); for (let i = 0; i < parts.length; i += 6) plog.push("   " + parts.slice(i, i + 6).join(" ")); probe("ipcs"); return; }
        if (act === "typetime") { const box = document.querySelector(sel) as HTMLInputElement | null; if (!box) { errs.push(`step: no ${sel}`); report(); return; } const [text, reps] = (val ?? "").split(","); const n = Math.max(1, Number(reps) || 1); const lens = Array.from({ length: n }, () => [...Array.from({ length: text.length }, (_, i) => i + 1), ...Array.from({ length: text.length }, (_, i) => text.length - 1 - i)]).flat(); void (async () => { let sync = 0; let work = 0; let layout = 0; let worst = 0; for (const len of lens) { const k0 = performance.now(); box.value = text.slice(0, len); box.dispatchEvent(new Event("input", { bubbles: true })); const k1 = performance.now(); const w = await new Promise<number>((r) => requestAnimationFrame((ts) => r(performance.now() - Math.min(ts, k1)))); const l0 = performance.now(); void document.body.offsetHeight; const l = performance.now() - l0; sync += k1 - k0; work += w; layout += l; worst = Math.max(worst, k1 - k0 + w + l); } const k = lens.length; plog.push(`typetime "${text}"×${n}: ${k} keys; per key: sync ${(sync / k).toFixed(2)}, frame work ${(work / k).toFixed(2)}, layout ${(layout / k).toFixed(2)} ms; worst ${worst.toFixed(0)} ms; cards ${document.querySelectorAll(".manga-card:not([hidden]), .manga-row:not([hidden])").length}`); probe("typetime"); })(); return; }
        if (act === "ipc") { const hits = calls.filter((c) => !val || c.includes(val)); plog.push(`ipc ${val ?? ""}: ${hits.length}`); for (const c of hits.slice(-8)) plog.push("   " + c); probe("ipc"); return; }
        if (act === "frames") {
          const n = document.querySelector(sel) as HTMLElement | null;
          const span = Number(val) || 3000;
          let reads = 0;
          const restore: Array<() => void> = [];
          const countMethod = (proto: object, name: string) => { const p = proto as Record<string, (...a: unknown[]) => unknown>; const orig = p[name]; p[name] = function (this: unknown, ...a: unknown[]) { reads++; return orig.apply(this, a); }; restore.push(() => (p[name] = orig)); };
          const countGetter = (proto: object, name: string) => { const d = Object.getOwnPropertyDescriptor(proto, name); if (!d?.get) return; const get = d.get; Object.defineProperty(proto, name, { ...d, get(this: unknown) { reads++; return get.call(this); } }); restore.push(() => Object.defineProperty(proto, name, d)); };
          countMethod(Element.prototype, "getBoundingClientRect");
          for (const g of ["offsetHeight", "offsetWidth", "offsetTop", "offsetLeft"]) countGetter(HTMLElement.prototype, g);
          for (const g of ["clientHeight", "clientWidth"]) countGetter(Element.prototype, g);
          const gaps: number[] = []; const perFrame: number[] = []; const onScroll: number[] = []; const inFrame: number[] = [];
          let scrollAt = 0; let frameAt = 0;
          const before = () => { scrollAt = performance.now(); requestAnimationFrame(() => (frameAt = performance.now())); };
          const after = () => { onScroll.push(performance.now() - scrollAt); requestAnimationFrame(() => inFrame.push(performance.now() - frameAt)); };
          n?.addEventListener("scroll", before, { capture: true });
          n?.addEventListener("scroll", after);
          let last = 0; const t0 = performance.now();
          const stat = (xs: number[]) => { const s = [...xs].sort((a, b) => a - b); const mean = xs.reduce((a, x) => a + x, 0) / (xs.length || 1); return `mean ${mean.toFixed(2)} p95 ${(s[Math.floor(s.length * 0.95)] ?? 0).toFixed(2)} max ${(s[s.length - 1] ?? 0).toFixed(2)}`; };
          const tick = (now: number) => {
            if (last) { gaps.push(now - last); perFrame.push(reads); }
            reads = 0; last = now;
            if (now - t0 < span) { requestAnimationFrame(tick); return; }
            for (const r of restore) r();
            n?.removeEventListener("scroll", before, { capture: true });
            n?.removeEventListener("scroll", after);
            plog.push(`frames ${gaps.length} gap ${stat(gaps)} ms`);
            plog.push(`   reads/frame ${stat(perFrame)}; scrolls ${onScroll.length}`);
            plog.push(`   scroll handler ${stat(onScroll)} ms; its frame ${stat(inFrame)} ms`);
            probe("frames");
          };
          requestAnimationFrame(tick);
          return;
        }
        if (act === "pages") {
          const fresh = fetches.slice(fetchesSeen);
          fetchesSeen = fetches.length;
          const t0 = fresh[0]?.at ?? 0;
          plog.push(`pages ${fresh.length}: ` + fresh.map((f) => `${Number(f.page) + 1}@${Math.round(f.at - t0)}${f.how === "200" ? "" : ":" + (f.how || "open")}`).join(" "));
          probe("pages");
          return;
        }
        if (act === "dialog") { openDialog({ title: val || "Probe", body: [], dismissText: "Cancel" }); probe("dialog"); return; }
        if (act === "fetch") { const t0 = performance.now(); void fetch(val ?? "").then(async (r) => { const head = performance.now() - t0; const n = (await r.arrayBuffer()).byteLength; return `fetch ${r.status} bytes=${n} head=${head.toFixed(1)}ms body=${(performance.now() - t0).toFixed(1)}ms ${r.headers.get(IMAGE_CONNECTION_HEADER) ?? ""}`; }, (e) => `fetch failed ${e}`).then((line) => { plog.push(line); probe("fetched"); }); return; }
        const n = document.querySelector(sel) as HTMLElement | null;
        if (!n) { errs.push(`step: no ${sel}`); report(); return; }
        if (["tap", "dbltap", "press", "swipe", "pinch"].includes(act)) { void touchStep(n, act, val).then(() => probe(act + (val ? ":" + val : ""))); return; }
        if (act === "click") n.click();
        else if (act === "focus") n.focus();
        else if (act === "ctrlclick") n.dispatchEvent(new MouseEvent("click", { bubbles: true, ctrlKey: true }));
        else if (act === "type") { (n as HTMLInputElement).focus(); (n as HTMLInputElement).value = val ?? ""; n.dispatchEvent(new Event("input", { bubbles: true })); n.dispatchEvent(new Event("change", { bubbles: true })); }
        else if (act === "scroll") n.scrollIntoView({ block: "start" });
        else if (act === "key") { let key = val === "S " ? " " : val ?? ""; const mods = { ctrlKey: false, altKey: false, shiftKey: val === "S " }; for (let m = /^(Ctrl|Alt|Shift)\+(?=.)/.exec(key); m; m = /^(Ctrl|Alt|Shift)\+(?=.)/.exec(key)) { mods[`${m[1].toLowerCase()}Key` as keyof typeof mods] = true; key = key.slice(m[0].length); } window.dispatchEvent(new KeyboardEvent("keydown", { key, ...mods, bubbles: true, cancelable: true })); }
        else if (act === "fkey") (document.activeElement ?? document.body).dispatchEvent(new KeyboardEvent("keydown", { key: val ?? "", bubbles: true, cancelable: true }));
        else if (act === "keys") { const [key, count] = (val ?? "").split(","); let left = Number(count) || 10; const tick = () => { window.dispatchEvent(new KeyboardEvent("keydown", { key, bubbles: true, cancelable: true })); if (--left > 0) requestAnimationFrame(tick); }; requestAnimationFrame(tick); }
        else if (act === "wheel") n.dispatchEvent(new WheelEvent("wheel", { deltaY: Number(val), bubbles: true, cancelable: true }));
        else if (act === "clickx") { const r = n.getBoundingClientRect(); const x = r.left + r.width * Number(val); const y = r.top + r.height / 2; for (const t of ["pointerdown", "pointerup", "click"]) n.dispatchEvent(new (t === "click" ? MouseEvent : PointerEvent)(t, { clientX: x, clientY: y, bubbles: true, button: 0, pointerId: 1, isPrimary: true })); }
        else if (act === "clicktext") ([...document.querySelectorAll(sel)] as HTMLElement[]).find((e) => (e.textContent ?? "").includes(val ?? ""))?.click();
        else if (act === "rects") { for (const q of (val ?? "").split("|")) { const e = document.querySelector(q) as HTMLElement | null; const r = e?.getBoundingClientRect(); plog.push(q + " " + (r ? [r.left, r.top, r.width, r.height].map(Math.round).join(",") + " st=" + (e?.getAttribute("style") ?? "") : "missing")); } }
        else if (act === "tops") plog.push("tops " + [...document.querySelectorAll(".continuous-item")].map((e) => Math.round(e.getBoundingClientRect().top)).join(","));
        else if (act === "keyon") { const alt = (val ?? "").startsWith("A+"); n.dispatchEvent(new KeyboardEvent("keydown", { key: alt ? (val ?? "").slice(2) : val ?? "", altKey: alt, bubbles: true, cancelable: true })); }
        else if (act === "drag") { const to = document.querySelector(val ?? "") as HTMLElement | null; const r = to?.getBoundingClientRect(); const dt = new DataTransfer(); if (to && r) { n.dispatchEvent(new DragEvent("dragstart", { bubbles: true, dataTransfer: dt })); to.dispatchEvent(new DragEvent("dragover", { bubbles: true, cancelable: true, clientY: r.bottom - 2, dataTransfer: dt })); to.dispatchEvent(new DragEvent("drop", { bubbles: true, cancelable: true, clientY: r.bottom - 2, dataTransfer: dt })); n.dispatchEvent(new DragEvent("dragend", { bubbles: true, dataTransfer: dt })); } }
        else if (act === "ctx") n.dispatchEvent(new MouseEvent("contextmenu", { bubbles: true, cancelable: true, button: 2 }));
        else if (act === "focused") { const a = document.activeElement as HTMLElement | null; plog.push("focused " + (a && a !== document.body ? `${a.tagName.toLowerCase()}.${a.className} "${(a.textContent ?? "").trim().slice(0, 30)}"` : "none")); }
        else if (act === "count") plog.push(sel + " count=" + document.querySelectorAll(sel).length + (val ? " " + val : ""));
        else if (act === "scrollby") n.scrollBy({ top: Number(val), behavior: "instant" });
        else if (act === "fling") { const [dy, frames] = (val ?? "").split(",").map(Number); let left = frames || 30; const tick = () => { n.scrollBy({ top: dy, behavior: "instant" }); if (--left > 0) requestAnimationFrame(tick); }; requestAnimationFrame(tick); }
        else if (act === "scrollx") { n.scrollBy({ left: Number(val), behavior: "instant" }); plog.push(`sw=${n.scrollWidth} cw=${n.clientWidth} sl=${n.scrollLeft}`); }
        else if (act === "mark") { n.dataset.m = val || "1"; marked.push(n); }
        else if (act === "alive") plog.push("alive=" + marked.filter((e) => e.isConnected).length + "/" + marked.length + (val ? " " + val : ""));
        else if (act === "style") { const cs = getComputedStyle(n); plog.push(sel + " transform=" + cs.transform + (val ? " " + val + "=" + cs.getPropertyValue(val) : "")); }
        else if (act === "input") { (n as HTMLInputElement).value = val ?? ""; n.dispatchEvent(new Event("input", { bubbles: true })); }
        else if (act === "dbl") { const o = centre(n); for (const detail of [1, 2]) { for (const t of ["pointerdown", "pointerup"]) n.dispatchEvent(new PointerEvent(t, { ...o, pointerId: 1, isPrimary: true, pointerType: "mouse" })); n.dispatchEvent(new MouseEvent("click", { ...o, detail })); } n.dispatchEvent(new MouseEvent("dblclick", { ...o, detail: 2 })); }
        else if (act === "getattr") plog.push(sel + " " + val + "=" + n.getAttribute(val ?? ""));
        else if (act === "attr") { const [k, v] = (val ?? "").split("="); n.setAttribute(k, v ?? ""); }
        else if (act === "contrast") { const rgb = (v: string) => { const s = document.createElement("span"); s.style.color = v; n.appendChild(s); const c = getComputedStyle(s).color.match(/[\d.]+/g)!.slice(0, 3).map(Number); s.remove(); return c; }; const lum = (c: number[]) => c.map((x) => { x /= 255; return x <= 0.04045 ? x / 12.92 : ((x + 0.055) / 1.055) ** 2.4; }).reduce((a, x, i) => a + x * [0.2126, 0.7152, 0.0722][i], 0); const [p, q] = (val ?? "--accent|--bg").split("|"); const cs = getComputedStyle(n); const a = rgb(cs.getPropertyValue(p)); const b = rgb(cs.getPropertyValue(q)); const [hi, lo] = [lum(a), lum(b)].sort((x, y) => y - x); plog.push(`${p}=${a.join(",")} ${q}=${b.join(",")} ratio=${((hi + 0.05) / (lo + 0.05)).toFixed(3)}`); }
        else if (act === "ctrlwheel") n.dispatchEvent(new WheelEvent("wheel", { ...centre(n), deltaY: Number(val), ctrlKey: true }));
        else if (act === "shiftwheel") n.dispatchEvent(new WheelEvent("wheel", { ...centre(n), deltaY: Number(val), shiftKey: true }));
        else if (act === "pan") { const o = centre(n); const [dx, dy] = (val ?? "0,0").split(",").map(Number); const p = { ...o, pointerId: 1, isPrimary: true, pointerType: "mouse" }; n.dispatchEvent(new PointerEvent("pointerdown", p)); for (const f of [0.25, 0.5, 0.75, 1]) n.dispatchEvent(new PointerEvent("pointermove", { ...p, clientX: o.clientX + dx * f, clientY: o.clientY + dy * f })); n.dispatchEvent(new PointerEvent("pointerup", { ...p, clientX: o.clientX + dx, clientY: o.clientY + dy })); }
        probe(act + (val ? ":" + val : ""));
      }, at);
    }
  }, 3500);
}, 600);
