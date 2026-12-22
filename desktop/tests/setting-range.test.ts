import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { SUWAYOMI_COUNTS, SUWAYOMI_MIN_UPDATE_INTERVAL_HOURS, SUWAYOMI_PORTS, SUWAYOMI_SOURCES_IN_PARALLEL } from "../src/api/bindings";
import { hoursFrom, wholeIn } from "../src/utils/setting-range";

describe("server setting ranges (Android's HostSettingsTest)", () => {
  it("takes a port from 1 to 65535 only", () => {
    assert.equal(wholeIn("4567", SUWAYOMI_PORTS), 4567);
    assert.equal(wholeIn(" 1 ", SUWAYOMI_PORTS), 1);
    assert.equal(wholeIn("65535", SUWAYOMI_PORTS), 65535);
    for (const bad of ["0", "65536", "-1", "80.5", "", "port", "1e3"]) assert.equal(wholeIn(bad, SUWAYOMI_PORTS), null, bad);
  });

  it("takes 1 to 20 sources in parallel", () => {
    assert.equal(wholeIn("20", SUWAYOMI_SOURCES_IN_PARALLEL), 20);
    assert.equal(wholeIn("0", SUWAYOMI_SOURCES_IN_PARALLEL), null);
    assert.equal(wholeIn("21", SUWAYOMI_SOURCES_IN_PARALLEL), null);
  });

  it("takes any whole number from 0 for counts and times", () => {
    assert.equal(wholeIn("0", SUWAYOMI_COUNTS), 0);
    assert.equal(wholeIn("2147483647", SUWAYOMI_COUNTS), 2147483647);
    assert.equal(wholeIn("2147483648", SUWAYOMI_COUNTS), null);
    assert.equal(wholeIn("-3", SUWAYOMI_COUNTS), null);
    assert.equal(wholeIn("99999999999999999999", SUWAYOMI_COUNTS), null);
  });

  it("takes an update interval of 0 or at least the server's minimum", () => {
    const least = SUWAYOMI_MIN_UPDATE_INTERVAL_HOURS;
    assert.equal(hoursFrom("0", least), 0);
    assert.equal(hoursFrom("6", least), 6);
    assert.equal(hoursFrom("12.5", least), 12.5);
    for (const bad of ["5.9", "1", "-6", "", "Infinity", "six"]) assert.equal(hoursFrom(bad, least), null, bad);
  });
});
