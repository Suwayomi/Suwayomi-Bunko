import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { ALL_KEY_ACTIONS, KEY_ACTIONS, recorderVerdict } from "../src/state/key-bindings";

describe("the key recorder's verdict on a pressed combination", () => {
  it("cancels on a bare Escape for every action, and binds it with a modifier", () => {
    for (const action of ALL_KEY_ACTIONS) assert.equal(recorderVerdict(action, "Escape"), "cancel", action);
    assert.equal(recorderVerdict("back", "Ctrl+Escape"), "assign");
    assert.equal(recorderVerdict("reader.next", "Shift+Escape"), "assign");
  });

  it("leaves a bare Tab and Shift+Tab to move the focus", () => {
    for (const action of ALL_KEY_ACTIONS) {
      assert.equal(recorderVerdict(action, "Tab"), "pass", action);
      assert.equal(recorderVerdict(action, "Shift+Tab"), "pass", action);
    }
    assert.equal(recorderVerdict("nextTab", "Ctrl+Tab"), "assign");
    assert.equal(recorderVerdict("previousTab", "Ctrl+Shift+Tab"), "assign");
  });

  it("refuses a bare Enter or Space outside the reader only", () => {
    for (const action of ALL_KEY_ACTIONS) {
      const expected = KEY_ACTIONS[action].group === "reader" ? "assign" : "refuse";
      assert.equal(recorderVerdict(action, "Enter"), expected, action);
      assert.equal(recorderVerdict(action, "Space"), expected, action);
    }
    assert.equal(recorderVerdict("confirm", "Ctrl+Enter"), "assign");
    assert.equal(recorderVerdict("nav.library", "Shift+Space"), "assign");
  });

  it("keeps every default bindable where it is, except the bare Escape", () => {
    for (const action of ALL_KEY_ACTIONS) {
      for (const combo of KEY_ACTIONS[action].defaults) {
        assert.equal(recorderVerdict(action, combo), combo === "Escape" ? "cancel" : "assign", `${action} ${combo}`);
      }
    }
  });

  it("assigns ordinary keys", () => {
    assert.equal(recorderVerdict("refresh", "F5"), "assign");
    assert.equal(recorderVerdict("reader.left", "A"), "assign");
  });
});
