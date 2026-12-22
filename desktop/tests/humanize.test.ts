import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { bytesIntoHumanReadable } from "../src/utils/dom";

const text = (bytes: number) => bytesIntoHumanReadable(bytes, "en");

describe("bytesIntoHumanReadable (Android's HumanizeTest)", () => {
  it("counts bytes in SI units, kB lowercase", () => {
    assert.equal(text(0), "0 B");
    assert.equal(text(999), "999 B");
    assert.equal(text(1000), "1.0 kB");
    assert.equal(text(512_000), "512 kB");
    assert.equal(text(24_000_000), "24 MB");
    assert.equal(text(3_000_000_000_000), "3.0 TB");
  });

  it("rounds sizes, not cuts them, with a decimal below ten", () => {
    assert.equal(text(1_949_999_999), "1.9 GB");
    assert.equal(text(1_999_999_999), "2.0 GB");
    assert.equal(text(14_600_000), "15 MB");
    assert.equal(text(999_600), "1.0 MB");
    assert.equal(text(9_960), "10 kB");
  });

  it("keeps a negative count's sign", () => {
    assert.equal(text(-1500), "-1.5 kB");
    assert.equal(text(-9_223_372_036_854_775_808), "-9.2 EB");
  });

  it("writes the decimal the locale's way", () => {
    assert.equal(bytesIntoHumanReadable(1_900_000_000, "de"), "1,9 GB");
  });
});
