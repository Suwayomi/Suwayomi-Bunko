import assert from "node:assert/strict";
import { describe, it, mock } from "node:test";

import { coverImage, paintedSize } from "../src/utils/images";
import { awayFromScreen, dueIn, onLayoutGrid, readSize, Turns, undoTransform } from "../src/utils/thumbs";

const box = (left: number, top: number, width: number, height: number) => ({ left, top, right: left + width, bottom: top + height });
type Box = ReturnType<typeof box>;

const CARD = { width: 180, height: 270 };
const WIDER = { width: 194, height: 291 };

describe("asking for a size", () => {
  it("asks for the first picture as soon as there is a size", () => {
    assert.equal(dueIn(null, readSize(null, CARD, 1000), 1000), 0);
    assert.equal(dueIn(null, readSize(readSize(null, CARD, 1000), WIDER, 1010), 1010), 0);
  });

  it("asks for nothing while the painted size stays the same", () => {
    const reading = readSize(readSize(null, CARD, 1000), { ...CARD }, 9000);
    assert.equal(dueIn({ ...CARD }, reading, 9000), null);
  });

  it("asks again once a new size has been still for 250 ms", () => {
    let reading = readSize(readSize(null, CARD, 1000), WIDER, 2000);
    assert.equal(dueIn(CARD, reading, 2000), 250);
    reading = readSize(reading, { ...WIDER }, 2100);
    assert.equal(dueIn(CARD, reading, 2100), 150);
    assert.equal(dueIn(CARD, reading, 2250), 0);
    assert.equal(dueIn(CARD, reading, 5000), 0);
  });

  it("starts waiting anew with every other size", () => {
    const dragged = readSize(readSize(readSize(null, CARD, 1000), WIDER, 2000), { width: 196, height: 294 }, 2200);
    assert.equal(dueIn(CARD, dragged, 2250), 200);
  });

  it("asks for nothing when the box is back at the size it had", () => {
    const back = readSize(readSize(readSize(null, CARD, 1000), WIDER, 2000), CARD, 2100);
    assert.equal(dueIn(CARD, back, 2100), null);
  });

  it("replaces a picture taken over from a box of another size at once", () => {
    assert.equal(dueIn({ width: 34, height: 48 }, readSize(null, CARD, 1000), 1000), 0);
  });
});

describe("the size under a transform", () => {
  interface Move {
    scale?: number;
    x?: number;
    y?: number;
  }

  const matrix = ({ scale = 1, x = 0, y = 0 }: Move) => `matrix(${scale}, 0, 0, ${scale}, ${x}, ${y})`;
  const centre = ({ left, top, right, bottom }: Box) => ({ x: (right - left) / 2, y: (bottom - top) / 2 });

  const painted = (of: Box, moved: Box, move: Move): Box => {
    const { scale = 1, x = 0, y = 0 } = move;
    const origin = centre(moved);
    const across = (at: number) => moved.left + origin.x + (at - moved.left - origin.x) * scale + x;
    const down = (at: number) => moved.top + origin.y + (at - moved.top - origin.y) * scale + y;
    return { left: across(of.left), top: down(of.top), right: across(of.right), bottom: down(of.bottom) };
  };

  const atRest = (of: Box, moved: Box, move: Move, dpr = 1) => {
    const origin = centre(moved);
    const undo = undoTransform(painted(moved, moved, move), matrix(move), `${origin.x}px ${origin.y}px`);
    assert.ok(undo);
    return paintedSize(onLayoutGrid(undo(painted(of, moved, move)), dpr), dpr);
  };

  it("is the size at rest for a cover that grows under the pointer", () => {
    const cover = box(400, 60, 180, 270);
    assert.deepEqual(paintedSize(painted(cover, cover, { scale: 1.03 }), 1), { width: 186, height: 278 });
    assert.deepEqual(atRest(cover, cover, { scale: 1.03 }), CARD);
  });

  it("is the size at rest anywhere in a page, a sheet or a card that is still moving", () => {
    const cover = box(120.40625, 80.25, 111.703125, 158.578125);
    const around = box(100, 0, 481, 823);
    for (const move of [{ x: 7.3281 }, { x: 212.2 }, { y: 11.5 }, { scale: 0.6 }, { scale: 0.8437, x: 3.21, y: -4.6 }]) {
      assert.notDeepEqual(paintedSize(painted(cover, around, move), 1), paintedSize(cover, 1), JSON.stringify(move));
      assert.deepEqual(atRest(cover, around, move), paintedSize(cover, 1), JSON.stringify(move));
      assert.deepEqual(atRest(cover, around, move, 2), paintedSize(cover, 2), JSON.stringify(move));
    }
  });

  it("undoes the outer transform before the inner one", () => {
    const card = box(300, 40, 180, 270);
    const press = { scale: 0.98 };
    const hover = { scale: 1.03 };
    const { x, y } = centre(card);
    const seen = painted(painted(card, card, hover), card, press);
    const outer = undoTransform(painted(card, card, press), matrix(press), `${x}px ${y}px`);
    const inner = outer && undoTransform(outer(seen), matrix(hover), `${x}px ${y}px`);
    assert.ok(outer && inner);
    assert.deepEqual(paintedSize(onLayoutGrid(inner(outer(seen)), 1), 1), CARD);
  });

  it("keeps an edge halfway between two pixels where the layout has it", () => {
    const { left, right } = onLayoutGrid({ left: 20.4981, top: 0, right: 132.5019, bottom: 10 }, 1);
    assert.deepEqual([left, right], [20.5, 132.5]);
  });

  it("can't be told from a turned, collapsed or 3D box", () => {
    for (const transform of ["matrix(0.7, 0.7, -0.7, 0.7, 0, 0)", "matrix(0, 0, 0, 0, 0, 0)", "matrix3d(1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1)"]) {
      assert.equal(undoTransform(box(0, 0, 100, 100), transform, "50px 50px"), null, transform);
    }
  });
});

describe("awayFromScreen", () => {
  it("is nothing for what is on screen, even in part", () => {
    assert.equal(awayFromScreen(box(100, 100, 180, 270), 1280, 820), 0);
    assert.equal(awayFromScreen(box(-90, 700, 180, 270), 1280, 820), 0);
  });

  it("is the gap to the nearest edge", () => {
    assert.equal(awayFromScreen(box(100, 900, 180, 270), 1280, 820), 80);
    assert.equal(awayFromScreen(box(100, -400, 180, 270), 1280, 820), 130);
    assert.equal(awayFromScreen(box(1300, 100, 180, 270), 1280, 820), 20);
    assert.equal(awayFromScreen(box(-200, 100, 180, 270), 1280, 820), 20);
  });
});

describe("Turns", () => {
  it("goes to the nearest first, a few at a time", () => {
    const turns = new Turns<string>(2);
    turns.want("far", 700);
    turns.want("on screen", 0);
    turns.want("below", 40);
    assert.deepEqual(turns.take(), ["on screen", "below"]);
    assert.deepEqual(turns.take(), []);
    turns.done("on screen");
    assert.deepEqual(turns.take(), ["far"]);
  });

  it("keeps the order of those equally near", () => {
    const turns = new Turns<string>(3);
    for (const name of ["first", "second", "third"]) turns.want(name, 0);
    assert.deepEqual(turns.take(), ["first", "second", "third"]);
  });

  it("goes by the latest distance", () => {
    const turns = new Turns<string>(1);
    turns.want("scrolled off", 0);
    turns.want("scrolled in", 500);
    turns.want("scrolled off", 500);
    turns.want("scrolled in", 0);
    assert.deepEqual(turns.take(), ["scrolled in"]);
  });

  it("passes over what was dropped before its turn", () => {
    const turns = new Turns<string>(1);
    for (const name of ["shown", "scrolled away", "next"]) turns.want(name, 0);
    assert.deepEqual(turns.take(), ["shown"]);
    turns.drop("scrolled away");
    turns.done("shown");
    assert.deepEqual(turns.take(), ["next"]);
    turns.done("next");
    assert.deepEqual(turns.take(), []);
  });
});

describe("a cover on the page", () => {
  type Run = (entries: unknown[]) => void;
  const run: Record<string, Run> = {};
  const observer = (name: string) =>
    class {
      constructor(callback: Run) {
        run[name] = callback;
      }
      observe() {}
      unobserve() {}
    };

  const asked: FakeImage[] = [];
  class FakeImage extends EventTarget {
    box = box(0, 0, CARD.width, CARD.height);
    isConnected = true;
    parentElement = null;
    style = {};
    naturalWidth = 0;
    naturalHeight = 0;
    classes = new Set<string>();
    classList = {
      add: (name: string) => this.classes.add(name),
      remove: (name: string) => this.classes.delete(name),
      toggle: (name: string, on: boolean) => (on ? this.classes.add(name) : this.classes.delete(name)),
    };
    private address = "";
    get src() {
      return this.address;
    }
    set src(address: string) {
      this.address = address;
      asked.push(this);
    }
    setAttribute() {}
    closest() {
      return null;
    }
    querySelectorAll() {
      return [];
    }
    getBoundingClientRect() {
      return this.box;
    }
  }

  let now = 0;
  mock.method(performance, "now", () => now);
  mock.timers.enable({ apis: ["setTimeout"] });
  Object.assign(globalThis, {
    Element: FakeImage,
    Image: FakeImage,
    MutationObserver: observer("added"),
    IntersectionObserver: observer("near"),
    ResizeObserver: observer("resized"),
    document: { createElement: () => new FakeImage() },
    getComputedStyle: () => ({ transform: "none" }),
    requestAnimationFrame: (draw: () => void) => void draw(),
    cancelAnimationFrame: () => undefined,
  });

  const cover = (src: string, onError?: () => void) => coverImage(src, { onError }) as unknown as FakeImage;
  const show = (img: FakeImage) => {
    run.added([{ addedNodes: [img], removedNodes: [] }]);
    run.near([{ target: img, isIntersecting: true }]);
  };
  const arrive = (img: FakeImage, { width, height }: { width: number; height: number }) => {
    img.naturalWidth = width;
    img.naturalHeight = height;
    img.dispatchEvent(new Event("load"));
  };
  const resize = (img: FakeImage, { width, height }: { width: number; height: number }) => {
    img.box = box(0, 0, width, height);
    run.resized([]);
  };
  const wait = (ms: number) => {
    now += ms;
    mock.timers.tick(ms);
  };

  it("is asked for once it is there, at the size it is painted", () => {
    const img = cover("/a");
    assert.equal(img.src, "");
    show(img);
    assert.equal(img.src, "/a?box=180x270&fit=cover");
  });

  it("starts with the picture that is already shown when its card is redrawn", () => {
    const img = cover("/b");
    show(img);
    arrive(img, CARD);
    const again = cover("/b");
    assert.equal(again.src, "/b?box=180x270&fit=cover");
    arrive(again, CARD);
    show(again);
    assert.ok(again.classes.has("fitted"));
  });

  it("is asked for again once a new size has been still, and keeps its picture until then", () => {
    const img = cover("/c");
    show(img);
    arrive(img, CARD);
    resize(img, WIDER);
    wait(249);
    assert.equal(asked.at(-1)?.src, "/c?box=180x270&fit=cover");
    wait(1);
    const next = asked.at(-1)!;
    assert.deepEqual([next.src, img.src], ["/c?box=194x291&fit=cover", "/c?box=180x270&fit=cover"]);
    arrive(next, WIDER);
    assert.equal(img.src, "/c?box=194x291&fit=cover");
  });

  it("fills its box only with a picture of that size", () => {
    const row = { width: 44, height: 44 };
    const card = cover("/d");
    show(card);
    arrive(card, CARD);
    assert.ok(card.classes.has("fitted"));
    const img = cover("/d");
    img.box = box(0, 0, row.width, row.height);
    arrive(img, CARD);
    show(img);
    assert.ok(!img.classes.has("fitted"));
    arrive(img, row);
    assert.ok(img.classes.has("fitted"));
  });

  it("keeps its picture when a request at a new size fails", () => {
    const failed = mock.fn();
    const img = cover("/e", failed);
    show(img);
    arrive(img, CARD);
    resize(img, WIDER);
    wait(250);
    asked.at(-1)!.dispatchEvent(new Event("error"));
    assert.deepEqual([img.src, failed.mock.callCount()], ["/e?box=180x270&fit=cover", 0]);
    const missing = cover("/f", failed);
    show(missing);
    missing.dispatchEvent(new Event("error"));
    assert.equal(failed.mock.callCount(), 1);
  });
});
