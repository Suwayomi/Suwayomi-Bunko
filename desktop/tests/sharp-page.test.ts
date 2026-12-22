import assert from "node:assert/strict";
import { afterEach, beforeEach, describe, it, mock } from "node:test";
import { pageSize, pixelAligned, sharpBlob, sharpRequests, sharpSize, stillness, Unscaled, zoomedSize } from "../src/pages/reader/components/sharp-page";
import type { PixelSize } from "../src/utils/images";
import { answer, settled } from "./server";

const STILL_MS = 250;
const size = (width: number, height: number): PixelSize => ({ width, height });
const corner = (left: number, top: number) => ({ left, top });
const box = (left: number, top: number, width: number, height: number) => ({ left, top, right: left + width, bottom: top + height });

describe("sharpSize", () => {
  const natural = size(1000, 1500);

  it("is the painted size while the page is shrunk", () => {
    assert.deepEqual(sharpSize(natural, size(600, 900)), size(600, 900));
    assert.deepEqual(sharpSize(natural, size(1000, 1499)), size(1000, 1499));
  });

  it("is nothing at or above the natural size", () => {
    assert.equal(sharpSize(natural, natural), null);
    assert.equal(sharpSize(natural, size(1200, 1800)), null);
  });

  it("covers a page stretched one way and shrunk the other", () => {
    assert.deepEqual(sharpSize(natural, size(1920, 1080)), size(1920, 1080));
  });

  it("is nothing without a layout", () => {
    assert.equal(sharpSize(natural, null), null);
    assert.equal(sharpSize(natural, size(0, 0)), null);
    assert.equal(sharpSize(natural, size(600, 0)), null);
  });
});

describe("pageSize", () => {
  const page = box(400.65625, 0, 638.6875, 899.984375);

  it("follows the edges the page is painted between, not its width", () => {
    assert.deepEqual(pageSize(page, corner(0, 0), 1), size(638, 900));
    assert.deepEqual(pageSize(page, corner(0, 0), 2), size(1278, 1800));
  });

  it("is the same wherever the frame is on its way across the screen", () => {
    for (const x of [1440, -1440, 733.337, -0.41]) assert.deepEqual(pageSize(box(x + page.left, 0, 638.6875, 899.984375), corner(x, 0), 1), size(638, 900));
  });

  it("isn't thrown off by the last digits of an edge halfway between two pixels", () => {
    const x = 733.337;
    const halfway = box(100.5, 0.5, 1719, 1080);
    const moved = { ...halfway, left: x + halfway.left - 1e-5, right: x + halfway.right + 1e-5 };
    assert.deepEqual(pageSize(moved, corner(x, 0), 1), size(1719, 1080));
  });
});

describe("zoomedSize", () => {
  it("counts device pixels under the zoom", () => {
    assert.deepEqual(zoomedSize(size(600, 900), 1, 1), size(600, 900));
    assert.deepEqual(zoomedSize(size(638.6875, 899.984375), 1.5, 2), size(1916, 2700));
  });
});

describe("pixelAligned", () => {
  it("moves a zoomed page's corner to the nearest device pixel", () => {
    for (const dpr of [1, 2]) {
      for (const scale of [1.002, 1.37, 2.2, 4]) {
        const frame = corner(-431.4, -77.31);
        const page = corner(frame.left + 400.65625 * scale, frame.top + 12.25 * scale);
        const { x, y } = pixelAligned(page, frame, scale, dpr);
        const [left, top] = [(frame.left + x * scale) * dpr, (frame.top + y * scale) * dpr];
        assert.ok(Math.abs(left - Math.round(left)) < 1e-9 && Math.abs(top - Math.round(top)) < 1e-9);
        assert.ok(Math.abs(left - page.left * dpr) <= 0.5 && Math.abs(top - page.top * dpr) <= 0.5);
      }
    }
  });
});

describe("stillness", () => {
  beforeEach(() => mock.timers.enable({ apis: ["setTimeout"] }));
  afterEach(() => mock.timers.reset());

  it("comes to rest once nothing has moved for a while", () => {
    const still = stillness();
    let looks = 0;
    still.onRest(() => looks++);
    still.stir();
    mock.timers.tick(STILL_MS - 1);
    still.stir();
    mock.timers.tick(STILL_MS - 1);
    assert.equal(looks, 0);
    mock.timers.tick(1);
    assert.equal(looks, 1);
    mock.timers.tick(STILL_MS * 4);
    assert.equal(looks, 1);
  });

  it("counts from the end of an animation, whatever else moves meanwhile", () => {
    const still = stillness();
    let looks = 0;
    still.onRest(() => looks++);
    still.stir(400);
    still.stir();
    mock.timers.tick(STILL_MS + 300);
    assert.equal(looks, 0);
    mock.timers.tick(100);
    assert.equal(looks, 1);
  });

  it("comes to rest while a page is only being panned", () => {
    const still = stillness();
    let looks = 0;
    still.onRest(() => looks++);
    still.stir();
    for (let passed = 0; passed < STILL_MS; passed += 10) {
      still.nudge();
      mock.timers.tick(10);
    }
    assert.equal(looks, 1);
    still.nudge();
    mock.timers.tick(STILL_MS);
    assert.equal(looks, 2);
  });

  it("notices a touchpad pinch, until the viewer closes", () => {
    const visualViewport = new EventTarget();
    Object.assign(globalThis, { visualViewport });
    const still = stillness();
    let looks = 0;
    still.onRest(() => looks++);
    visualViewport.dispatchEvent(new Event("resize"));
    mock.timers.tick(STILL_MS);
    assert.equal(looks, 1);
    still.dispose();
    visualViewport.dispatchEvent(new Event("resize"));
    mock.timers.tick(STILL_MS);
    assert.equal(looks, 1);
    Object.assign(globalThis, { visualViewport: undefined });
  });

  it("leaves out a page that is gone, and everything after the viewer closes", () => {
    const still = stillness();
    const looks: string[] = [];
    const leave = still.onRest(() => looks.push("gone"));
    still.onRest(() => looks.push("kept"));
    leave();
    still.stir();
    mock.timers.tick(STILL_MS);
    assert.deepEqual(looks, ["kept"]);
    still.stir();
    still.dispose();
    mock.timers.tick(STILL_MS);
    assert.deepEqual(looks, ["kept"]);
  });
});

describe("sharpRequests", () => {
  interface Asked {
    size: PixelSize;
    signal: AbortSignal;
    arrive: (picture: string) => Promise<void>;
    fail: (err?: unknown) => Promise<void>;
  }
  let asked: Asked[];
  let shown: Array<string | null>;
  let freed: string[];

  const requests = () =>
    sharpRequests<string>({
      load: (size, signal) =>
        new Promise((resolve, reject) => {
          asked.push({ size, signal, arrive: (picture) => (resolve(picture), settled()), fail: (err = new Error("no picture")) => (reject(err), settled()) });
        }),
      show: (picture) => shown.push(picture),
      free: (picture) => freed.push(picture),
    });

  beforeEach(() => {
    asked = [];
    shown = [];
    freed = [];
  });

  it("asks once for a size, on its way or shown", async () => {
    const sharp = requests();
    sharp.want(size(600, 900));
    sharp.want(size(600, 900));
    assert.equal(asked.length, 1);
    await asked[0].arrive("a");
    sharp.want(size(600, 900));
    assert.equal(asked.length, 1);
    assert.deepEqual(shown, ["a"]);
  });

  it("asks again when the size has changed, and keeps the old picture until then", async () => {
    const sharp = requests();
    sharp.want(size(600, 900));
    await asked[0].arrive("a");
    sharp.want(size(601, 900));
    assert.deepEqual(asked[1].size, size(601, 900));
    assert.deepEqual(shown, ["a"]);
    await asked[1].arrive("b");
    assert.deepEqual(shown, ["a", "b"]);
  });

  it("drops the request for a size that has been replaced, and frees a late answer", async () => {
    const sharp = requests();
    sharp.want(size(600, 900));
    sharp.want(size(300, 450));
    assert.equal(asked[0].signal.aborted, true);
    await asked[1].arrive("b");
    await asked[0].arrive("a");
    assert.deepEqual(shown, ["b"]);
    assert.deepEqual(freed, ["a"]);
  });

  it("goes back to the original when that is enough", async () => {
    const sharp = requests();
    sharp.want(size(600, 900));
    await asked[0].arrive("a");
    sharp.want(null);
    sharp.want(null);
    assert.deepEqual(shown, ["a", null]);
    sharp.want(size(600, 900));
    assert.equal(asked.length, 2);
    sharp.want(null);
    assert.equal(asked[1].signal.aborted, true);
  });

  it("leaves the original when a picture fails, and doesn't ask for that size again", async () => {
    const sharp = requests();
    sharp.want(size(600, 900));
    await asked[0].arrive("a");
    sharp.want(size(300, 450));
    await asked[1].fail();
    assert.deepEqual(shown, ["a", null]);
    sharp.want(size(300, 450));
    assert.equal(asked.length, 2);
    sharp.want(size(600, 900));
    assert.equal(asked.length, 3);
  });

  it("stops asking for a page that only comes back in its own size", async () => {
    const sharp = requests();
    sharp.want(size(600, 900));
    await asked[0].fail(new Unscaled());
    sharp.want(size(300, 450));
    assert.equal(asked.length, 1);
    assert.deepEqual(shown, [null]);
  });

  it("drops a request the page has outgrown while it moves, but not over one pixel", async () => {
    const sharp = requests();
    sharp.want(size(600, 900));
    sharp.moved(size(601, 899));
    assert.equal(asked[0].signal.aborted, false);
    sharp.moved(size(640, 960));
    assert.equal(asked[0].signal.aborted, true);
    assert.equal(asked.length, 1);
    sharp.want(size(640, 960));
    assert.equal(asked.length, 2);
  });

  it("keeps the shown picture while the page moves, until the original is enough", async () => {
    const sharp = requests();
    sharp.want(size(600, 900));
    await asked[0].arrive("a");
    sharp.moved(size(800, 1200));
    assert.deepEqual(shown, ["a"]);
    sharp.moved(null);
    assert.deepEqual(shown, ["a", null]);
  });

  it("drops everything on release, and a late answer or failure changes nothing", async () => {
    for (const end of ["arrive", "fail"] as const) {
      shown = [];
      asked = [];
      freed = [];
      const sharp = requests();
      sharp.want(size(600, 900));
      sharp.release();
      assert.equal(asked[0].signal.aborted, true);
      await (end === "arrive" ? asked[0].arrive("late") : asked[0].fail());
      assert.deepEqual(shown, []);
      assert.deepEqual(freed, end === "arrive" ? ["late"] : []);
    }
  });
});

describe("sharpBlob", () => {
  const address = "img://localhost/api/v1/manga/1/chapter/2/page/3?box=600x900&fit=fill";
  let cancelled: string[];
  let respond: (response: Response) => void;

  beforeEach(() => {
    cancelled = [];
    answer({ cancelImage: async (url) => void cancelled.push(url) });
    mock.method(
      globalThis,
      "fetch",
      (_address: string, { signal }: { signal: AbortSignal }) =>
        new Promise<Response>((resolve, reject) => {
          respond = resolve;
          signal.addEventListener("abort", () => reject(signal.reason));
        }),
    );
  });
  afterEach(() => mock.restoreAll());

  it("brings the picture", async () => {
    const blob = sharpBlob(address, new AbortController().signal);
    respond(new Response("picture"));
    assert.equal(await (await blob).text(), "picture");
    assert.deepEqual(cancelled, []);
  });

  it("fails on an error answer", async () => {
    const blob = sharpBlob(address, new AbortController().signal);
    respond(new Response(null, { status: 500 }));
    await assert.rejects(blob);
    assert.deepEqual(cancelled, []);
  });

  it("cancels once, while the answer is still to come", async () => {
    const job = new AbortController();
    const blob = sharpBlob(address, job.signal);
    job.abort();
    job.abort();
    assert.deepEqual(cancelled, [address]);
    await assert.rejects(blob);
    assert.deepEqual(cancelled, [address]);
  });

  it("cancels nothing that has been answered or has failed", async () => {
    const answered = new AbortController();
    const blob = sharpBlob(address, answered.signal);
    respond(new Response("picture"));
    await blob;
    answered.abort();
    const failed = new AbortController();
    const refused = sharpBlob(address, failed.signal);
    respond(new Response(null, { status: 502 }));
    await assert.rejects(refused);
    failed.abort();
    assert.deepEqual(cancelled, []);
  });
});
