import assert from "node:assert/strict";
import { describe, it } from "node:test";

import { paintedSize, scaledImageUrl } from "../src/utils/images";

const box = (left: number, top: number, width: number, height: number) => ({ left, top, right: left + width, bottom: top + height });

describe("paintedSize", () => {
  it("snaps each edge to a device pixel, so the same box can be painted a pixel narrower elsewhere", () => {
    assert.deepEqual(paintedSize(box(400, 0, 180.6, 270), 1), { width: 181, height: 270 });
    assert.deepEqual(paintedSize(box(400.5, 0, 180.6, 270), 1), { width: 180, height: 270 });
  });

  it("counts device pixels", () => {
    assert.deepEqual(paintedSize(box(10, 10, 151.5, 227.5), 2), { width: 303, height: 455 });
  });

  it("has no size for a box that isn't laid out", () => {
    assert.equal(paintedSize(box(0, 0, 0, 0), 1), null);
  });
});

describe("scaledImageUrl", () => {
  it("adds the box and the fit to an address with or without a query", () => {
    assert.equal(scaledImageUrl("img://localhost/a?v=1", { width: 187, height: 281 }, "cover"), "img://localhost/a?v=1&box=187x281&fit=cover");
    assert.equal(scaledImageUrl("img://localhost/a", { width: 900, height: 1350 }, "fill"), "img://localhost/a?box=900x1350&fit=fill");
  });
});
