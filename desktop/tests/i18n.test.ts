import assert from "node:assert/strict";
import { afterEach, describe, it } from "node:test";
import { applyI18n, t, tn } from "../src/i18n";

const ONE = "{n} title";
const OTHER = "{n} titles";

describe("tn", () => {
  afterEach(() => applyI18n("en", {}));

  it("picks the English form by count when the catalog has no entry", () => {
    applyI18n("en", {});
    assert.equal(tn(ONE, OTHER, 1), "1 title");
    assert.equal(tn(ONE, OTHER, 0), "0 titles");
    assert.equal(tn(ONE, OTHER, 2), "2 titles");
  });

  it("writes the count in the UI language", () => {
    applyI18n("en", {});
    assert.equal(tn(ONE, OTHER, 1234), "1,234 titles");
    applyI18n("de", {});
    assert.equal(tn(ONE, OTHER, 1234), "1.234 titles");
  });

  it("reads the catalog's form for the count's plural category", () => {
    applyI18n("pl", {
      [`${OTHER}.one`]: "{n} tytuł",
      [`${OTHER}.few`]: "{n} tytuły",
      [`${OTHER}.many`]: "{n} tytułów",
      [`${OTHER}.other`]: "{n} tytułu",
    });
    assert.equal(tn(ONE, OTHER, 1), "1 tytuł");
    assert.equal(tn(ONE, OTHER, 3), "3 tytuły");
    assert.equal(tn(ONE, OTHER, 22), "22 tytuły");
    assert.equal(tn(ONE, OTHER, 5), "5 tytułów");
    assert.equal(tn(ONE, OTHER, 12), "12 tytułów");
  });

  it("falls back to `.other` when the catalog lacks the count's category", () => {
    applyI18n("pl", { [`${OTHER}.one`]: "{n} tytuł", [`${OTHER}.other`]: "{n} tytułu" });
    assert.equal(tn(ONE, OTHER, 5), "5 tytułu");
    assert.equal(tn(ONE, OTHER, 1), "1 tytuł");
  });

  it("uses `.other` for a language with one form", () => {
    applyI18n("ja", { [`${OTHER}.other`]: "{n} 作品" });
    assert.equal(tn(ONE, OTHER, 1), "1 作品");
    assert.equal(tn(ONE, OTHER, 7), "7 作品");
  });

  it("falls back to the English forms when the language has no entry at all", () => {
    applyI18n("pl", {});
    assert.equal(tn(ONE, OTHER, 1), "1 title");
    assert.equal(tn(ONE, OTHER, 3), "3 titles");
  });

  it("fills other placeholders next to the count", () => {
    applyI18n("en", {});
    assert.equal(tn("{n} chapter in {name}", "{n} chapters in {name}", 2, { name: "Tidebound" }), "2 chapters in Tidebound");
  });
});

describe("t", () => {
  afterEach(() => applyI18n("en", {}));

  it("returns the key when the catalog has no entry, and fills placeholders", () => {
    applyI18n("fr", { Library: "Bibliothèque" });
    assert.equal(t("Library"), "Bibliothèque");
    assert.equal(t("Available · {language}", { language: "Japanese" }), "Available · Japanese");
  });
});
