import assert from "node:assert/strict";
import { test } from "node:test";
import { hexToHsv, hsvToHex, normalizeHex } from "../src/utils/hsv";

test("a typed colour is read with or without its #, short or long", () => {
  assert.equal(normalizeHex("#ABC"), "#aabbcc");
  assert.equal(normalizeHex(" 2196f3 "), "#2196f3");
  assert.equal(normalizeHex("#12345"), null);
  assert.equal(normalizeHex("red"), null);
});

test("hsv and hex round-trip", () => {
  for (const hex of ["#f44336", "#2196f3", "#000000", "#ffffff", "#9e9e9e", "#cddc39", "#ff2c93"]) {
    assert.equal(hsvToHex(hexToHsv(hex)), hex);
  }
  assert.deepEqual(hexToHsv("#ff0000"), { h: 0, s: 1, v: 1 });
  assert.equal(hsvToHex({ h: 240, s: 1, v: 1 }), "#0000ff");
  assert.equal(hsvToHex({ h: 360, s: 1, v: 1 }), "#ff0000");
});
