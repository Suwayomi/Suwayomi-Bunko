import assert from "node:assert/strict";
import { beforeEach, describe, it } from "node:test";
import { SettingsBackupViewModel } from "../src/pages/settings/backup/view-model";
import { answer, settled } from "./server";

Object.assign(globalThis, { __TAURI_INTERNALS__: { transformCallback: () => 0 } });

describe("SettingsBackupViewModel", () => {
  let vm: SettingsBackupViewModel;
  let checks: number;
  let restores: number;
  let finishCheck: (missing_sources: string[]) => void;

  const status = () => vm.restoreStatus.value.kind;

  beforeEach(() => {
    vm = new SettingsBackupViewModel();
    vm.dispose();
    checks = restores = 0;
    answer({
      validateBackup: () => {
        checks++;
        return new Promise((resolve) => (finishCheck = (missing_sources) => resolve({ missing_sources, missing_trackers: [] })));
      },
      restoreBackup: async () => {
        restores++;
        return { state: "SUCCESS", completed: 1, total: 1 };
      },
    });
  });

  it("shows the check as running and takes no second file meanwhile", async () => {
    void vm.restoreFile("a.tachibk");
    void vm.restoreFile("a.tachibk");
    assert.deepEqual(vm.restoreStatus.value, { kind: "InProgress", progress: null });
    assert.equal(checks, 1);
    finishCheck([]);
    await settled();
    assert.equal(restores, 1);
    assert.equal(status(), "Success");
  });

  it("runs nothing while it asks about missing sources", async () => {
    const asked: string[] = [];
    vm.onMissingSources = (file) => asked.push(file);
    void vm.restoreFile("a.tachibk");
    assert.equal(status(), "InProgress");
    finishCheck(["A source"]);
    await settled();
    assert.deepEqual(asked, ["a.tachibk"]);
    assert.equal(status(), "Nothing");
    await vm.restoreBackup("a.tachibk");
    assert.equal(status(), "Success");
  });
});
