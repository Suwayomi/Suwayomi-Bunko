import { ipc } from "../../../api/ipc";
import { el } from "../../../utils/dom";
import { paintedSize, scaledImageUrl, type PixelSize } from "../../../utils/images";

const STILL_MS = 250;
const LAYOUT_STEPS = 64;

type Corner = Pick<DOMRect, "left" | "top">;
type Edges = Pick<DOMRect, "left" | "top" | "right" | "bottom">;

const density = () => window.devicePixelRatio || 1;
const same = (a: PixelSize, b: PixelSize | null | undefined) => a.width === b?.width && a.height === b.height;
const naturalSize = (image: HTMLImageElement): PixelSize => ({ width: image.naturalWidth, height: image.naturalHeight });

export function sharpSize(natural: PixelSize, painted: PixelSize | null): PixelSize | null {
  if (!painted?.width || !painted.height) return null;
  return painted.width < natural.width || painted.height < natural.height ? painted : null;
}

export function pageSize(page: Edges, frame: Corner, dpr = density()): PixelSize | null {
  const inFrame = (edge: number, from: number) => Math.round((edge - from) * LAYOUT_STEPS) / LAYOUT_STEPS;
  return paintedSize(
    { left: inFrame(page.left, frame.left), top: inFrame(page.top, frame.top), right: inFrame(page.right, frame.left), bottom: inFrame(page.bottom, frame.top) },
    dpr,
  );
}

export function zoomedSize(layout: PixelSize, scale: number, dpr = density()): PixelSize {
  return { width: Math.round(layout.width * scale * dpr), height: Math.round(layout.height * scale * dpr) };
}

export function pixelAligned(page: Corner, frame: Corner, scale: number, dpr = density()): { x: number; y: number } {
  const along = (edge: number, from: number) => (Math.round(edge * dpr) / dpr - from) / scale;
  return { x: along(page.left, frame.left), y: along(page.top, frame.top) };
}

export interface Stillness {
  stir: (movingMs?: number) => void;
  nudge: () => void;
  onRest: (look: () => void) => () => void;
  dispose: () => void;
}

export function stillness(): Stillness {
  const looks = new Set<() => void>();
  const watching = new AbortController();
  let movingUntil = 0;
  let timer = 0;
  const rest = () => {
    timer = 0;
    looks.forEach((look) => look());
  };
  const stir = (movingMs = 0) => {
    const now = performance.now();
    movingUntil = Math.max(movingUntil, now + movingMs);
    window.clearTimeout(timer);
    timer = window.setTimeout(rest, movingUntil - now + STILL_MS);
  };
  const watchDensity = () => {
    const moved = () => {
      stir();
      watchDensity();
    };
    window.matchMedia(`(resolution: ${density()}dppx)`).addEventListener("change", moved, { once: true, signal: watching.signal });
  };
  watchDensity();
  window.visualViewport?.addEventListener("resize", () => stir(), { signal: watching.signal });
  return {
    stir,
    nudge: () => {
      if (!timer) stir();
    },
    onRest: (look) => {
      looks.add(look);
      return () => looks.delete(look);
    },
    dispose: () => {
      window.clearTimeout(timer);
      watching.abort();
    },
  };
}

export class Unscaled extends Error {}

interface PictureSource<P> {
  load: (size: PixelSize, signal: AbortSignal) => Promise<P>;
  show: (picture: P | null) => void;
  free: (picture: P) => void;
}

export interface SharpRequests {
  want: (size: PixelSize | null) => void;
  moved: (size: PixelSize | null) => void;
  release: () => void;
}

export function sharpRequests<P>({ load, show, free }: PictureSource<P>): SharpRequests {
  let asked: { size: PixelSize; job: AbortController } | null = null;
  let shown: PixelSize | null = null;
  let refused: PixelSize | null = null;
  let unscaled = false;

  const drop = () => {
    asked?.job.abort();
    asked = null;
  };
  const ask = (size: PixelSize) => {
    const job = new AbortController();
    asked = { size, job };
    load(size, job.signal).then(
      (picture) => {
        if (job.signal.aborted) return free(picture);
        asked = null;
        shown = size;
        show(picture);
      },
      (err: unknown) => {
        if (job.signal.aborted) return;
        asked = null;
        shown = null;
        refused = size;
        unscaled = err instanceof Unscaled;
        show(null);
      },
    );
  };
  const want = (size: PixelSize | null) => {
    if (size && same(size, asked?.size)) return;
    drop();
    if (size && !unscaled && !same(size, refused)) {
      if (!same(size, shown)) ask(size);
    } else if (shown) {
      shown = null;
      show(null);
    }
  };
  return {
    want,
    moved: (size) => {
      if (!size) want(null);
      else if (asked && Math.max(Math.abs(size.width - asked.size.width), Math.abs(size.height - asked.size.height)) > 1) drop();
    },
    release: () => {
      drop();
      shown = null;
    },
  };
}

export async function sharpBlob(address: string, signal: AbortSignal): Promise<Blob> {
  const cancel = () => void ipc.cancelImage(address).catch(() => undefined);
  signal.addEventListener("abort", cancel, { once: true });
  const response = await fetch(address, { signal }).finally(() => signal.removeEventListener("abort", cancel));
  if (!response.ok) throw new Error(String(response.status));
  return response.blob();
}

function free(picture: HTMLImageElement): void {
  URL.revokeObjectURL(picture.src);
  picture.removeAttribute("src");
  picture.remove();
}

async function sharpPicture(address: string, size: PixelSize, decoding: PageView["decoding"], signal: AbortSignal): Promise<HTMLImageElement> {
  const blob = await sharpBlob(scaledImageUrl(address, size, "fill"), signal);
  const picture = el("img", { class: "reader-image-sharp", decoding, src: URL.createObjectURL(blob), alt: "" });
  try {
    await picture.decode();
    if (!same(size, naturalSize(picture))) throw new Unscaled();
    return picture;
  } catch (err) {
    free(picture);
    throw err;
  }
}

export interface PageView {
  frame: HTMLElement;
  still: Stillness;
  decoding: "sync" | "auto";
}

export interface SharpPage {
  zoomed: (scale: number) => void;
  dispose: () => void;
}

export function sharpPage(box: HTMLElement, original: HTMLImageElement, address: string, { frame, still, decoding }: PageView, scale: number): SharpPage {
  const natural = naturalSize(original);
  let layout: PixelSize | null = null;
  let picture: HTMLImageElement | null = null;
  let turn = 0;

  const stretch = () => {
    if (!picture || !layout) return;
    Object.assign(picture.style, { inset: "", width: `${layout.width}px`, height: `${layout.height}px`, transform: "" });
  };
  const place = () => {
    stretch();
    if (!picture || !layout || scale === 1) return;
    const size = naturalSize(picture);
    if (!same(size, zoomedSize(layout, scale))) return;
    const { x, y } = pixelAligned(original.getBoundingClientRect(), frame.getBoundingClientRect(), scale);
    const dpr = density();
    Object.assign(picture.style, { inset: "0 auto auto 0", width: `${size.width / dpr}px`, height: `${size.height / dpr}px`, transform: `translate(${x}px, ${y}px) scale(${1 / scale})` });
  };
  const swap = (next: HTMLImageElement | null) => {
    const last = picture;
    picture = next;
    if (next) {
      place();
      box.append(next);
    }
    box.classList.toggle("sharp", next !== null);
    if (last) free(last);
  };
  const show = (next: HTMLImageElement | null) => {
    const mine = ++turn;
    if (next || !picture) return swap(next);
    void original
      .decode()
      .catch(() => undefined)
      .then(() => {
        if (mine === turn) swap(null);
      });
  };

  const requests = sharpRequests({ load: (size, signal) => sharpPicture(address, size, decoding, signal), show, free });
  const moved = () => {
    if (layout) requests.moved(sharpSize(natural, zoomedSize(layout, scale)));
  };
  const look = () => {
    if (!layout) return;
    const painted = scale === 1 ? pageSize(original.getBoundingClientRect(), frame.getBoundingClientRect()) : zoomedSize(layout, scale);
    requests.want(sharpSize(natural, painted));
    place();
  };
  const resizes = new ResizeObserver(([entry]) => {
    const first = layout === null;
    layout = { width: entry.contentRect.width, height: entry.contentRect.height };
    if (first) return look();
    stretch();
    moved();
  });
  resizes.observe(original);
  const stopLooking = still.onRest(look);

  return {
    zoomed: (next) => {
      if (next === scale) return;
      scale = next;
      stretch();
      moved();
    },
    dispose: () => {
      resizes.disconnect();
      stopLooking();
      requests.release();
      turn++;
      swap(null);
    },
  };
}
