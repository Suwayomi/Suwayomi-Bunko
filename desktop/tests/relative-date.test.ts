import assert from "node:assert/strict";
import { afterEach, beforeEach, describe, it, mock } from "node:test";
import { applyI18n } from "../src/i18n";
import { relativeDate, setRelativeDateFormat } from "../src/utils/relative-date";
import { dayFrom, NOW, TODAY } from "./fixtures";

describe("relativeDate (Android's RelativeDate.kt)", () => {
  beforeEach(() => {
    applyI18n("en", {});
    mock.timers.enable({ apis: ["Date"], now: NOW });
  });
  afterEach(() => {
    mock.timers.reset();
    setRelativeDateFormat("");
  });

  it("names today, yesterday and tomorrow whatever the format", () => {
    for (const pattern of ["", "dd/MM/yyyy"]) {
      setRelativeDateFormat(pattern);
      assert.deepEqual([dayFrom(TODAY, -1), TODAY, dayFrom(TODAY, 1)].map(relativeDate), ["Yesterday", "Today", "Tomorrow"]);
    }
  });

  it("shows another day with its weekday by default, and the year only when it is not this year", () => {
    assert.equal(relativeDate("2026-12-01"), "Tue, Dec 1");
    assert.equal(relativeDate("2025-12-01"), "Mon, Dec 1, 2025");
  });

  it("shows another day in the user's date format once one is chosen", () => {
    setRelativeDateFormat("dd/MM/yyyy");
    assert.equal(relativeDate("2026-12-01"), "01/12/2026");
    setRelativeDateFormat("yyyy-MM-dd");
    assert.equal(relativeDate("2025-03-09"), "2025-03-09");
  });
});
