import { onLeaving } from "../../../state/leaving";
import { store } from "../../../state/store";
import { axisSign, isVertical } from "../../../utils/direction";
import { el } from "../../../utils/dom";
import { chapterSeparator } from "../components/chapter-separator";
import { readerImage, type Held, type Mounted } from "../components/reader-image";
import { stillness } from "../components/sharp-page";
import { readerItemKey, type ReaderItem } from "../model/reader-item";
import type { ReaderPage } from "../model/reader-page";
import { openingIndex, POSITION_SETTLE_MS, type ReaderMenuViewModel } from "../view-model";
import type { ViewerOptions } from "./pager";
import { stripZoom } from "./reader-zoom";

const PAGE_STEP = 0.8;
const NEAR_MARGIN = "100%";
const SHOWN_MARGIN = "-1px";

interface ContinuousOptions extends ViewerOptions {
  maxSize: number;
  padding: number;
  fitSize: boolean;
}

interface Entry {
  node: HTMLElement;
  mounted: Held;
  item: ReaderItem;
}

interface Placed {
  entry: Entry;
  start: number;
  end: number;
}

function stripGeometry(root: HTMLElement, vertical: boolean, reverse: boolean) {
  let order: Entry[] = [];
  const viewportSize = () => (vertical ? root.clientHeight : root.clientWidth);
  const scrollPosition = () => (vertical ? root.scrollTop : root.scrollLeft);
  const scrollBy = (delta: number, smooth: boolean) =>
    root.scrollBy({ [vertical ? "top" : "left"]: delta, behavior: smooth ? "smooth" : "instant" } as ScrollToOptions);
  const origin = () => {
    const v = root.getBoundingClientRect();
    return vertical ? v.top : v.left;
  };
  const place = (entry: Entry, from: number): Placed => {
    const r = entry.node.getBoundingClientRect();
    return vertical ? { entry, start: r.top - from, end: r.bottom - from } : { entry, start: r.left - from, end: r.right - from };
  };
  const onScreen = (i: number): Entry | undefined => order[reverse ? order.length - 1 - i : i];
  const endingBy = (edge: number, from: number) => {
    let low = 0;
    let high = order.length;
    while (low < high) {
      const mid = (low + high) >> 1;
      const entry = onScreen(mid);
      if (entry && place(entry, from).end > edge) high = mid;
      else low = mid + 1;
    }
    return low;
  };
  const inView = (from = origin()): Placed[] => {
    const size = viewportSize();
    const seen: Placed[] = [];
    for (let i = endingBy(0, from); i < order.length; i++) {
      const entry = onScreen(i);
      if (!entry) break;
      const placed = place(entry, from);
      if (placed.start >= size) break;
      seen.push(placed);
    }
    return reverse ? seen.reverse() : seen;
  };
  const setOrder = (entries: Entry[]) => {
    order = entries;
  };
  return { setOrder, viewportSize, scrollPosition, scrollBy, origin, place, onScreen, endingBy, inView };
}

type StripGeometry = ReturnType<typeof stripGeometry>;

function stripAnchor(geometry: StripGeometry) {
  let anchor: { entry: Entry; at: number } | null = null;
  const remember = (from: number): Placed[] => {
    const seen = geometry.inView(from);
    const first = seen.find((placed) => placed.end > 1);
    anchor = first ? { entry: first.entry, at: first.start + geometry.scrollPosition() } : null;
    return seen;
  };
  const hold = (): Placed[] => {
    const from = geometry.origin();
    if (anchor?.entry.node.isConnected) {
      const moved = geometry.place(anchor.entry, from).start + geometry.scrollPosition() - anchor.at;
      if (Math.abs(moved) > 1) geometry.scrollBy(moved, false);
    }
    return remember(from);
  };
  return { remember, hold };
}

function offsetRestore(root: HTMLElement, scrollBy: (delta: number) => void) {
  let unsubscribe: (() => void) | null = null;
  const stop = () => {
    unsubscribe?.();
    unsubscribe = null;
    root.removeEventListener("wheel", stop);
    root.removeEventListener("pointerdown", stop);
  };
  const start = (page: ReaderPage, offset: number) => {
    unsubscribe = page.image.subscribe((image) => {
      if (!image) return;
      stop();
      scrollBy(offset);
    });
    root.addEventListener("wheel", stop, { passive: true });
    root.addEventListener("pointerdown", stop);
  };
  return { start, stop, pending: () => unsubscribe !== null };
}

function autoScroll(vm: ReaderMenuViewModel, vertical: boolean, forward: 1 | -1, scrollBy: (delta: number) => void, zoom: () => number): () => void {
  let frame = 0;
  let last = 0;
  let carry = 0;
  const step = (now: number) => {
    const speed = store.state.settings.reader_auto_scroll_speed;
    if (last) carry += ((now - last) / 1000) * speed * zoom();
    const whole = Math.floor(carry);
    if (whole > 0) scrollBy(whole * forward);
    carry -= whole;
    last = now;
    frame = requestAnimationFrame(step);
  };
  const follow = () => {
    const on = vertical && vm.autoScroll.value && !vm.readerSettingsMenuOpen.value;
    if (on && !frame) {
      last = 0;
      carry = 0;
      frame = requestAnimationFrame(step);
    } else if (!on && frame) {
      cancelAnimationFrame(frame);
      frame = 0;
    }
  };
  const stops = [vm.autoScroll.subscribe(follow), vm.readerSettingsMenuOpen.subscribe(follow)];
  follow();
  return () => {
    for (const stop of stops) stop();
    if (frame) cancelAnimationFrame(frame);
  };
}

export function continuousReader(vm: ReaderMenuViewModel, opts: ContinuousOptions): Mounted {
  const vertical = isVertical(opts.direction);
  const forward = axisSign(opts.direction);
  const reverse = forward < 0;
  const maxSize = opts.maxSize > 0;
  const root = el("div", { class: `continuous ${vertical ? "vertical" : "horizontal"}${reverse ? " reverse" : ""}${opts.fitSize ? " fit" : ""}${maxSize ? " max-size" : ""}`, tabindex: "-1" });
  const list = el("div", { class: "continuous-list" });
  root.append(list);
  if (maxSize) root.style.setProperty("--reader-max-size", `${opts.maxSize}px`);
  root.style.setProperty("--reader-padding", `${opts.padding}px`);

  const geometry = stripGeometry(root, vertical, reverse);
  const anchor = stripAnchor(geometry);
  const restore = offsetRestore(root, (offset) => geometry.scrollBy(offset, false));
  const nodes = new Map<string, Entry>();
  const held = new Map<Element, Held>();
  const holdWhileIntersecting = (entries: IntersectionObserverEntry[]) => {
    for (const entry of entries) held.get(entry.target)?.hold(entry.isIntersecting);
  };
  const near = new IntersectionObserver(holdWhileIntersecting, { root, rootMargin: NEAR_MARGIN });
  const shown = new IntersectionObserver(holdWhileIntersecting, { root, rootMargin: SHOWN_MARGIN });
  const still = stillness();
  const resizes = new ResizeObserver(() => {
    anchor.hold();
    still.stir();
  });
  let pages: ReaderItem[] = [];
  let reported: ReaderItem | null = null;
  let frame = 0;
  let settle = 0;
  let lastScroll = 0;
  let startup = 0;

  const report = (seen: Placed[]) => {
    const last = seen[seen.length - 1];
    if (last && last.entry.item !== reported) {
      reported = last.entry.item;
      vm.progress(last.entry.item);
    }
  };
  const measure = (seen: Placed[]): { item: ReaderItem; offset: number } | null => {
    const lastInView = seen[seen.length - 1];
    return lastInView ? { item: lastInView.entry.item, offset: Math.max(-lastInView.start, 0) / zoom.zoom() } : null;
  };
  let measured: { item: ReaderItem; offset: number } | null = null;
  const onFrame = () => {
    frame = 0;
    const seen = anchor.hold();
    if (restore.pending()) return;
    report(seen);
    measured = measure(seen);
  };
  const saveOffset = () => {
    if (restore.pending()) return;
    const at = root.isConnected ? measure(geometry.inView()) : measured;
    if (at && at.item === vm.currentPage.value) vm.updateLastPageReadOffset(at.offset);
  };
  const settled = () => {
    const wait = lastScroll + POSITION_SETTLE_MS - performance.now();
    settle = wait > 0 ? window.setTimeout(settled, wait) : 0;
    if (!settle) saveOffset();
  };
  const onScroll = () => {
    lastScroll = performance.now();
    if (!settle) settle = window.setTimeout(settled, POSITION_SETTLE_MS);
    if (!frame) frame = requestAnimationFrame(onFrame);
  };

  const mount = (item: ReaderItem): Entry => {
    const mounted: Held =
      item.kind === "page" ? readerImage(item, () => vm.retry(item), { frame: root, still, decoding: "auto" }, false) : chapterSeparator(item, (chapter) => vm.requestPreloadChapter(chapter), false);
    return { node: el("div", { class: `continuous-item kind-${item.kind}` }, mounted.element), mounted, item };
  };
  const drop = (entry: Entry) => {
    entry.mounted.dispose();
    resizes.unobserve(entry.node);
    near.unobserve(entry.node);
    shown.unobserve(entry.node);
    held.delete(entry.node);
    entry.node.remove();
  };
  const render = (next: ReaderItem[]) => {
    pages = next;
    const keys = pages.map(readerItemKey);
    const kept = new Set(keys);
    for (const [key, entry] of nodes) {
      if (kept.has(key)) continue;
      drop(entry);
      nodes.delete(key);
    }
    const created: Entry[] = [];
    let previous: HTMLElement | null = null;
    const order = pages.map((item, i) => {
      let entry = nodes.get(keys[i]);
      if (!entry) {
        entry = mount(item);
        held.set(entry.node, entry.mounted);
        nodes.set(keys[i], entry);
        created.push(entry);
      }
      entry.item = item;
      const expected: ChildNode | null = previous ? previous.nextSibling : list.firstChild;
      if (expected !== entry.node) list.insertBefore(entry.node, expected);
      previous = entry.node;
      return entry;
    });
    geometry.setOrder(order);
    for (const { node, item } of created) {
      resizes.observe(node);
      (item.kind === "page" ? near : shown).observe(node);
    }
    anchor.hold();
  };

  const scrollToItem = (item: ReaderItem, offset: number, smooth: boolean) => {
    const entry = nodes.get(readerItemKey(item));
    if (entry) geometry.scrollBy(geometry.place(entry, geometry.origin()).start + offset, smooth);
  };

  let laidOutZoom = 1;
  const layoutZoom = (next: number, clientX: number, clientY: number) => {
    const v = root.getBoundingClientRect();
    const from = vertical ? v.top : v.left;
    const main = (vertical ? clientY : clientX) - from;
    const cross = vertical ? clientX - v.left : clientY - v.top;
    const candidate = geometry.onScreen(geometry.endingBy(main, from));
    const placed = candidate ? geometry.place(candidate, from) : null;
    const under = placed && placed.start <= main ? placed : null;
    const fraction = under ? (main - under.start) / (under.end - under.start) : 0;
    const crossAt = (vertical ? root.scrollLeft : root.scrollTop) + cross;
    const crossTo = (crossAt * next) / laidOutZoom - cross;
    laidOutZoom = next;
    root.style.setProperty("--reader-zoom", String(next));
    root.classList.toggle("zoomed", next > 1);
    if (vertical) root.scrollLeft = crossTo;
    else root.scrollTop = crossTo;
    if (under) {
      const after = geometry.place(under.entry, from);
      geometry.scrollBy(after.start + fraction * (after.end - after.start) - main, false);
    }
    anchor.remember(from);
  };
  const zoom = stripZoom(root, { onTap: opts.onTap, onLongPress: opts.onLongPress, layout: layoutZoom });

  const stopPages = vm.pages.subscribe(render);
  render(vm.pages.value);
  startup = requestAnimationFrame(() => {
    startup = 0;
    const target = pages[openingIndex(pages, vm.currentPage.value)];
    const offset = vm.currentPageOffset.value;
    if (target?.kind === "page" && target.image.value === null && offset > 0) {
      scrollToItem(target, 0, false);
      restore.start(target, offset);
    } else if (target) {
      scrollToItem(target, offset, false);
    }
    const seen = anchor.remember(geometry.origin());
    if (!restore.pending()) report(seen);
    root.addEventListener("scroll", onScroll, { passive: true });
  });

  const stopMoves = vm.onPageMove((move) => {
    restore.stop();
    if (move.kind === "direction") {
      const step = geometry.viewportSize() * PAGE_STEP * forward;
      geometry.scrollBy(move.moveTo === "Previous" ? -step : step, true);
    } else {
      scrollToItem(move.page, 0, true);
    }
  });

  const stopAuto = autoScroll(vm, vertical, forward, (delta) => geometry.scrollBy(delta, false), () => zoom.zoom());
  const stopLeaving = onLeaving(() => {
    if (!settle) return;
    window.clearTimeout(settle);
    settle = 0;
    saveOffset();
  });

  return {
    element: root,
    dispose: () => {
      window.clearTimeout(settle);
      if (root.isConnected || settle) saveOffset();
      restore.stop();
      zoom.dispose();
      stopPages();
      stopMoves();
      stopAuto();
      stopLeaving();
      if (frame) cancelAnimationFrame(frame);
      if (startup) cancelAnimationFrame(startup);
      root.removeEventListener("scroll", onScroll);
      resizes.disconnect();
      near.disconnect();
      shown.disconnect();
      for (const entry of nodes.values()) entry.mounted.dispose();
      still.dispose();
    },
  };
}
