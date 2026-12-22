import type { PixelSize } from "./images";

const AT_ONCE = 8;
const TURN_MS = 1000;
const STILL_MS = 250;
const LAYOUT_UNITS = 64;
const WITHIN_A_SCREEN = { rootMargin: "100%", scrollMargin: "100%" };

type Edges = Pick<DOMRect, "left" | "top" | "right" | "bottom">;
type Undo = (box: Edges) => Edges;

interface Picture {
  src: string;
  eager: boolean;
  measure(box: Edges): PixelSize | null;
  address(size: PixelSize): string;
}

interface Reading {
  size: PixelSize;
  since: number;
}

interface Thumb extends Picture {
  img: HTMLImageElement;
  row: Element | null;
  around: Element[];
  reading: Reading | null;
  asked: PixelSize | null;
}

const same = (a: PixelSize, b: PixelSize) => a.width === b.width && a.height === b.height;

export function readSize(last: Reading | null, size: PixelSize, now: number): Reading {
  return last && same(last.size, size) ? last : { size, since: last ? now : -Infinity };
}

export function dueIn(asked: PixelSize | null, { size, since }: Reading, now: number): number | null {
  if (!asked) return 0;
  return same(asked, size) ? null : Math.max(0, since + STILL_MS - now);
}

export function awayFromScreen(box: Edges, width: number, height: number): number {
  return Math.max(0, box.top - height, -box.bottom, box.left - width, -box.right);
}

export function undoTransform(painted: Edges, transform: string, origin: string): Undo | null {
  const values = /^matrix\((.+)\)$/.exec(transform)?.[1] ?? "";
  const [scaleX, skewY, skewX, scaleY, moveX, moveY] = values.split(",").map(Number);
  if (!(scaleX > 0 && scaleY > 0) || skewX || skewY) return null;
  const [originX, originY] = origin.split(" ").map(Number.parseFloat);
  const left = painted.left - moveX - originX * (1 - scaleX);
  const top = painted.top - moveY - originY * (1 - scaleY);
  const x = (at: number) => left + (at - painted.left) / scaleX;
  const y = (at: number) => top + (at - painted.top) / scaleY;
  return (box) => ({ left: x(box.left), top: y(box.top), right: x(box.right), bottom: y(box.bottom) });
}

export function onLayoutGrid({ left, top, right, bottom }: Edges, dpr: number): Edges {
  const units = LAYOUT_UNITS * dpr;
  const snap = (at: number) => Math.round(at * units) / units;
  return { left: snap(left), top: snap(top), right: snap(right), bottom: snap(bottom) };
}

export class Turns<T> {
  private readonly waiting = new Map<T, number>();
  private readonly busy = new Set<T>();
  private readonly atOnce: number;

  constructor(atOnce: number) {
    this.atOnce = atOnce;
  }

  want(item: T, away: number): void {
    this.waiting.set(item, away);
  }

  drop(item: T): void {
    this.waiting.delete(item);
  }

  done(item: T): void {
    this.busy.delete(item);
  }

  take(): T[] {
    const next = [...this.waiting]
      .sort(([, a], [, b]) => a - b)
      .slice(0, Math.max(0, this.atOnce - this.busy.size))
      .map(([item]) => item);
    for (const item of next) {
      this.waiting.delete(item);
      this.busy.add(item);
    }
    return next;
  }
}

const asPainted: Undo = (box) => box;

function undoAround(node: Element, known: Map<Element, Undo | null>): Undo | null {
  const kept = known.get(node);
  if (kept !== undefined) return kept;
  const outer = node.parentElement ? undoAround(node.parentElement, known) : asPainted;
  const { transform, transformOrigin } = getComputedStyle(node);
  let undo = outer;
  if (outer && transform !== "none") {
    const own = undoTransform(outer(node.getBoundingClientRect()), transform, transformOrigin);
    undo = own && ((box) => own(outer(box)));
  }
  known.set(node, undo);
  return undo;
}

function laidOut(img: HTMLImageElement, known: Map<Element, Undo | null>): Edges | null {
  if (img.checkVisibility?.({ contentVisibilityAuto: true }) === false) return null;
  const undo = undoAround(img, known);
  if (!undo) return { left: 0, top: 0, right: img.offsetWidth, bottom: img.offsetHeight };
  const box = img.getBoundingClientRect();
  return undo === asPainted ? box : onLayoutGrid(undo(box), window.devicePixelRatio || 1);
}

function shownSize({ naturalWidth: width, naturalHeight: height }: HTMLImageElement): PixelSize {
  return { width, height };
}

function fit({ img, reading }: Thumb): void {
  img.classList.toggle("fitted", reading !== null && same(reading.size, shownSize(img)));
}

class Thumbs {
  private readonly thumbs = new WeakMap<Element, Thumb>();
  private readonly near = new Set<Thumb>();
  private readonly rows = new Map<Element, Set<Thumb>>();
  private readonly around = new Map<Element, number>();
  private readonly turns = new Turns<Thumb>(AT_ONCE);
  private readonly nearness = new IntersectionObserver((entries) => this.moved(entries), WITHIN_A_SCREEN);
  private readonly sizes = new ResizeObserver(() => this.look());
  private frame = 0;
  private timer = 0;

  constructor() {
    new MutationObserver((records) => this.changed(records)).observe(document.body, { childList: true, subtree: true });
    this.followScale();
    window.visualViewport?.addEventListener("resize", () => this.look());
  }

  add(img: HTMLImageElement, picture: Picture): void {
    const thumb: Thumb = { ...picture, img, row: null, around: [], reading: null, asked: null };
    this.thumbs.set(img, thumb);
    img.addEventListener("load", () => {
      fit(thumb);
      this.pass(thumb);
    });
    img.addEventListener("error", () => this.pass(thumb));
    this.takeOver(thumb);
  }

  private takeOver(thumb: Thumb): void {
    let shown: Thumb | null = null;
    for (const other of this.near) {
      if (other.src === thumb.src && other.img.naturalWidth > (shown?.img.naturalWidth ?? 0)) shown = other;
    }
    if (!shown) return;
    thumb.asked = shownSize(shown.img);
    thumb.img.src = shown.img.src;
  }

  private followScale(): void {
    const scale = window.matchMedia(`(resolution: ${window.devicePixelRatio}dppx)`);
    scale.addEventListener("change", () => (this.look(), this.followScale()), { once: true });
  }

  private changed(records: MutationRecord[]): void {
    for (const { addedNodes, removedNodes } of records) {
      for (const node of [...addedNodes, ...removedNodes]) {
        if (!(node instanceof Element)) continue;
        for (const img of [node, ...node.querySelectorAll("img")]) {
          const thumb = this.thumbs.get(img);
          if (!thumb) continue;
          if (img.isConnected) this.enter(thumb);
          else this.leave(thumb);
        }
      }
    }
    this.advance();
    if (this.near.size > 0) this.frame ||= requestAnimationFrame(() => this.look());
  }

  private enter(thumb: Thumb): void {
    if (thumb.row) return;
    thumb.row = thumb.img.closest('[role="listitem"]') ?? thumb.img;
    if (thumb.eager) {
      this.approach(thumb);
      return;
    }
    const sharing = this.rows.get(thumb.row);
    if (sharing) {
      sharing.add(thumb);
      this.nearness.unobserve(thumb.row);
    } else {
      this.rows.set(thumb.row, new Set([thumb]));
    }
    this.nearness.observe(thumb.row);
  }

  private leave(thumb: Thumb): void {
    if (!thumb.row) return;
    const sharing = this.rows.get(thumb.row);
    sharing?.delete(thumb);
    if (sharing?.size === 0) {
      this.rows.delete(thumb.row);
      this.nearness.unobserve(thumb.row);
    }
    thumb.row = null;
    this.recede(thumb);
    this.turns.done(thumb);
  }

  private moved(entries: IntersectionObserverEntry[]): void {
    for (const { target, isIntersecting } of entries) {
      for (const thumb of this.rows.get(target) ?? []) {
        if (isIntersecting) this.approach(thumb);
        else this.recede(thumb);
      }
    }
    this.look();
    for (const { target, isIntersecting } of entries) (target as HTMLElement).style.contentVisibility = isIntersecting ? "visible" : "";
  }

  private approach(thumb: Thumb): void {
    if (this.near.has(thumb)) return;
    this.near.add(thumb);
    for (let box: Element | null = thumb.img; box; box = box.parentElement) {
      const held = this.around.get(box) ?? 0;
      if (held === 0) this.sizes.observe(box);
      this.around.set(box, held + 1);
      thumb.around.push(box);
    }
  }

  private recede(thumb: Thumb): void {
    this.near.delete(thumb);
    this.turns.drop(thumb);
    for (const box of thumb.around.splice(0)) {
      const held = (this.around.get(box) ?? 1) - 1;
      if (held > 0) {
        this.around.set(box, held);
      } else {
        this.around.delete(box);
        this.sizes.unobserve(box);
      }
    }
  }

  private look(): void {
    cancelAnimationFrame(this.frame);
    window.clearTimeout(this.timer);
    this.frame = this.timer = 0;
    const now = performance.now();
    const { innerWidth, innerHeight } = window;
    const undos = new Map<Element, Undo | null>();
    let next = Infinity;
    for (const thumb of this.near) {
      const box = laidOut(thumb.img, undos);
      const size = box && thumb.measure(box);
      if (!size) {
        this.turns.drop(thumb);
        continue;
      }
      thumb.reading = readSize(thumb.reading, size, now);
      fit(thumb);
      const wait = dueIn(thumb.asked, thumb.reading, now);
      if (wait === 0) {
        this.turns.want(thumb, awayFromScreen(thumb.img.getBoundingClientRect(), innerWidth, innerHeight));
      } else {
        this.turns.drop(thumb);
        next = Math.min(next, wait ?? Infinity);
      }
    }
    if (next < Infinity) this.timer = window.setTimeout(() => this.look(), next);
    this.advance();
  }

  private advance(): void {
    for (const thumb of this.turns.take()) {
      const { size } = thumb.reading!;
      const address = thumb.address(size);
      thumb.asked = size;
      if (thumb.img.naturalWidth > 0) {
        const next = new Image();
        next.addEventListener("load", () => {
          if (thumb.asked === size) thumb.img.src = address;
        });
        next.addEventListener("error", () => this.pass(thumb));
        next.src = address;
      } else {
        thumb.img.src = address;
      }
      window.setTimeout(() => this.pass(thumb), TURN_MS);
    }
  }

  private pass(thumb: Thumb): void {
    this.turns.done(thumb);
    this.advance();
  }
}

let thumbs: Thumbs | null = null;

export function keepSharp(img: HTMLImageElement, picture: Picture): void {
  thumbs ??= new Thumbs();
  thumbs.add(img, picture);
}
