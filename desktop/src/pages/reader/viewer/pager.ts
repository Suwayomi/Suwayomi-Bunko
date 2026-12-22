import type { Direction, ImageScale } from "../../../api/bindings";
import { axisSign, isVertical } from "../../../utils/direction";
import { el, reflow } from "../../../utils/dom";
import { motionMs } from "../../../utils/motion";
import { chapterSeparator } from "../components/chapter-separator";
import { readerImage, type Mounted } from "../components/reader-image";
import { stillness } from "../components/sharp-page";
import { readerItemKey, type ReaderItem } from "../model/reader-item";
import { indexOfItem, openingIndex, type ReaderMenuViewModel } from "../view-model";
import { readerZoom, type PageZoom, type Swipe } from "./reader-zoom";

const WHEEL_TURN_GAP_MS = 220;
const FLING_VELOCITY = 400;
const SWIPE_DISTANCE = 0.5;
const EDGE_RESISTANCE = 0.25;

export interface ViewerOptions {
  direction: Direction;
  onTap: (x: number, y: number, width: number, height: number) => void;
  onLongPress: () => void;
}

interface Slot {
  key: string;
  page: HTMLElement;
  content: HTMLElement;
  mounted: Mounted;
  rel: number;
}

function wheelTurns(root: HTMLElement, zoom: () => PageZoom | null, vm: ReaderMenuViewModel): () => void {
  let lastTurn = 0;
  const onWheel = (ev: WheelEvent) => {
    const page = zoom();
    if (ev.ctrlKey || !page) return;
    const delta = Math.abs(ev.deltaY) >= Math.abs(ev.deltaX) ? ev.deltaY : ev.deltaX;
    if (delta === 0) return;
    if (!page.zoomed() && page.canScroll(ev.deltaX, ev.deltaY)) return;
    ev.preventDefault();
    const now = performance.now();
    if (now - lastTurn < WHEEL_TURN_GAP_MS) return;
    lastTurn = now;
    vm.navigate(delta > 0 ? "NEXT" : "PREV");
  };
  root.addEventListener("wheel", onWheel, { passive: false });
  return () => root.removeEventListener("wheel", onWheel);
}

export function pagerReader(vm: ReaderMenuViewModel, scale: ImageScale, opts: ViewerOptions): Mounted {
  const vertical = isVertical(opts.direction);
  const forward = axisSign(opts.direction);
  const root = el("div", { class: `pager ${vertical ? "vertical" : "horizontal"} scale-${scale}`, tabindex: "-1" });
  let pages = vm.pages.value;
  let index = openingIndex(pages, vm.currentPage.value);
  const slots = new Map<string, Slot>();
  const leaving = new Map<Slot, number>();
  let shown: { slot: Slot; zoom: PageZoom } | null = null;
  let drag = 0;
  const still = stillness();
  const resizes = new ResizeObserver(() => still.stir());
  resizes.observe(root);

  const place = (slot: Slot, animate: boolean) => {
    slot.page.style.transition = animate ? "" : "none";
    const offset = `calc(${slot.rel * forward * 100}% + ${drag}px)`;
    slot.page.style.transform = vertical ? `translateY(${offset})` : `translateX(${offset})`;
  };
  const release = (slot: Slot) => {
    slot.mounted.dispose();
    slot.page.remove();
  };
  const mount = (item: ReaderItem): Slot => {
    const content = el("div", { class: "pager-content" });
    const mounted: Mounted =
      item.kind === "page"
        ? readerImage(item, () => vm.retry(item), { frame: content, still, decoding: "sync" })
        : chapterSeparator(item, (chapter) => vm.requestPreloadChapter(chapter));
    content.append(mounted.element);
    return { key: readerItemKey(item), page: el("div", { class: "pager-page" }, content), content, mounted, rel: 0 };
  };

  const swipe: Swipe = {
    move: (along) => {
      const toward = along === 0 ? 0 : -Math.sign(along) * forward;
      drag = toward !== 0 && pages[index + toward] === undefined ? along * EDGE_RESISTANCE : along;
      for (const slot of slots.values()) place(slot, false);
    },
    end: (along, velocity) => {
      const size = vertical ? root.clientHeight : root.clientWidth;
      const turns = Math.abs(velocity) >= FLING_VELOCITY ? Math.sign(velocity) === Math.sign(along) : Math.abs(along) > size * SWIPE_DISTANCE;
      if (turns && along !== 0 && go(index - Math.sign(along) * forward)) return;
      drag = 0;
      for (const slot of slots.values()) place(slot, true);
      still.stir(motionMs("--dur-long"));
    },
  };

  const render = (step: number | null) => {
    const item = pages[index];
    if (!item) return;
    const key = readerItemKey(item);
    const wanted = new Map<string, number>();
    for (const i of [index - 1, index, index + 1]) if (pages[i]) wanted.set(readerItemKey(pages[i]), i);

    for (const [k, slot] of slots) {
      if (wanted.has(k)) continue;
      slots.delete(k);
      if (step !== null && slot === shown?.slot) {
        slot.rel = -step;
        slot.page.classList.remove("current");
        slot.page.inert = true;
        place(slot, true);
        leaving.set(
          slot,
          window.setTimeout(() => {
            leaving.delete(slot);
            release(slot);
          }, motionMs("--dur-long")),
        );
      } else {
        release(slot);
      }
    }
    let entering = false;
    for (const [k, i] of wanted) {
      const rel = i - index;
      let slot = slots.get(k);
      if (!slot) {
        slot = mount(pages[i]);
        slots.set(k, slot);
        root.append(slot.page);
        slot.rel = rel === 0 && step !== null ? step : rel;
        place(slot, false);
        entering ||= slot.rel !== rel;
      }
      slot.rel = rel;
    }

    const current = slots.get(key);
    const turned = current !== undefined && shown?.slot !== current;
    if (turned) current.page.classList.remove("entered");
    if (entering || (turned && step !== null)) reflow(root);
    for (const slot of slots.values()) place(slot, step !== null);
    for (const slot of slots.values()) {
      slot.page.classList.toggle("current", slot === current);
      slot.page.inert = slot !== current;
    }
    if (!turned) return;
    if (step !== null) {
      current.page.classList.add("entered");
      still.stir(motionMs("--dur-long"));
    }
    shown?.zoom.dispose();
    let zoomed = 1;
    shown = {
      slot: current,
      zoom: readerZoom(current.page, current.content, {
        onTap: opts.onTap,
        onLongPress: opts.onLongPress,
        axis: vertical ? "y" : "x",
        swipe,
        onMove: (scale, movingMs) => {
          if (scale === zoomed) return still.nudge();
          zoomed = scale;
          current.mounted.zoomed?.(scale);
          still.stir(movingMs);
        },
      }),
    };
    vm.progress(item);
  };

  const go = (target: number) => {
    if (target < 0 || target >= pages.length || target === index) return false;
    const step = Math.sign(target - index);
    index = target;
    drag = 0;
    render(step);
    return true;
  };

  const stopMoves = vm.onPageMove((move) => {
    if (move.kind === "direction") {
      const current = indexOfItem(pages, vm.currentPage.value);
      if (current < 0) return;
      go(move.moveTo === "Previous" ? current - 1 : current + 1);
    } else {
      go(indexOfItem(pages, move.page));
    }
  });

  const stopPages = vm.pages.subscribe((next) => {
    const current = vm.currentPage.value;
    const before = indexOfItem(pages, current);
    pages = next;
    const after = indexOfItem(pages, current);
    if (after >= 0 && after !== before) index = after;
    if (index >= pages.length) index = Math.max(pages.length - 1, 0);
    render(null);
  });

  const stopWheel = wheelTurns(root, () => shown?.zoom ?? null, vm);

  render(null);
  return {
    element: root,
    dispose: () => {
      stopMoves();
      stopPages();
      stopWheel();
      resizes.disconnect();
      shown?.zoom.dispose();
      for (const slot of slots.values()) release(slot);
      for (const [slot, timer] of leaving) {
        window.clearTimeout(timer);
        release(slot);
      }
      still.dispose();
    },
  };
}
