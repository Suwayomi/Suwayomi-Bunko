import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { ViewerNavigation } from "../src/pages/reader/navigation/viewer-navigation";

const at = (n: ViewerNavigation | null, x: number, y: number) => n?.getAction(x, y, 1000, 1000) ?? "MENU";

describe("ViewerNavigation (Android's ViewerNavigation.of)", () => {
  it("has no tap zones when disabled", () => {
    assert.equal(ViewerNavigation.of("Disabled", "BOTH"), null);
  });

  it("maps the L layout's corners and leaves the middle to the menu", () => {
    const l = ViewerNavigation.of("LNavigation", "NONE");
    assert.deepEqual([at(l, 500, 100), at(l, 100, 500), at(l, 500, 500), at(l, 900, 500), at(l, 500, 900)], ["PREV", "PREV", "MENU", "NEXT", "NEXT"]);
  });

  it("inverts the regions once, as the mode says", () => {
    const plain = ViewerNavigation.of("RightAndLeftNavigation", "NONE");
    const flipped = ViewerNavigation.of("RightAndLeftNavigation", "HORIZONTAL");
    assert.deepEqual([at(plain, 100, 500), at(plain, 900, 500)], ["LEFT", "RIGHT"]);
    assert.deepEqual([at(flipped, 100, 500), at(flipped, 900, 500)], ["RIGHT", "LEFT"]);
    const kindlish = ViewerNavigation.of("KindlishNavigation", "VERTICAL");
    assert.deepEqual([at(kindlish, 900, 100), at(kindlish, 100, 100), at(kindlish, 900, 900)], ["NEXT", "PREV", "MENU"]);
    const edge = ViewerNavigation.of("EdgeNavigation", "BOTH");
    assert.deepEqual([at(edge, 500, 100), at(edge, 500, 900)], ["PREV", "MENU"]);
  });
});
