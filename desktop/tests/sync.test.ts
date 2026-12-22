import assert from "node:assert/strict";
import { afterEach, beforeEach, describe, it, mock } from "node:test";
import type { ServerSyncState, ServerSyncStatus, StartSyncResult, SyncSettings } from "../src/api/bindings";
import { IpcError } from "../src/api/ipc";
import { renderSyncSettingsPage } from "../src/pages/settings/sync";
import { SettingsSyncViewModel } from "../src/pages/settings/sync/view-model";
import { sweep } from "../src/utils/lifecycle";
import { FakeElement, showWindow, useFakeDom } from "./dom";
import { answer, settled } from "./server";
import { toasts } from "./toasts";

const COMMANDS = ["getSyncStatus", "startSync"] as const;
const SETTINGS: SyncSettings = {
  enabled: true,
  host: "http://sync.test",
  api_key_set: true,
  interval_minutes: 0,
  manga: true,
  chapters: true,
  categories: true,
  history: true,
  tracking: true,
};

type Command = (typeof COMMANDS)[number];

function run(id: number, state: ServerSyncState): ServerSyncStatus {
  const running = state !== "Success" && state !== "Error";
  return { state, running, start_date: id * 60_000, end_date: running ? null : id * 60_000 + 5_000, error_message: null };
}

function later<T>(): { answer: Promise<T>; arrive: (value: T) => void } {
  let arrive!: (value: T) => void;
  const answer = new Promise<T>((resolve) => (arrive = resolve));
  return { answer, arrive };
}

describe("SettingsSyncViewModel", () => {
  let last: ServerSyncStatus | null;
  let result: StartSyncResult;
  let failing: ReadonlySet<Command>;
  let seconds: number;
  let asked: number[];
  let starts: number;

  const reach = (command: Command) => {
    if (failing.has(command)) throw new IpcError(command, "Connection", "unreachable", "Unreachable");
  };
  const getSyncStatus = async () => {
    asked.push(seconds);
    reach("getSyncStatus");
    return last;
  };
  const askedLater = () => asked.filter((second) => second > 0);

  const opened = async () => {
    const vm = new SettingsSyncViewModel();
    await settled();
    return vm;
  };
  const pressed = async (vm: SettingsSyncViewModel) => {
    void vm.sync();
    await settled();
  };
  const pass = async (count: number) => {
    for (let i = 0; i < count; i++) {
      seconds++;
      mock.timers.tick(1000);
      await settled();
    }
  };
  const isRunning = (vm: SettingsSyncViewModel) => vm.status.value?.running === true;

  beforeEach(() => {
    last = run(1, "Success");
    result = "Success";
    failing = new Set();
    seconds = 0;
    asked = [];
    starts = 0;
    toasts.length = 0;
    useFakeDom();
    mock.timers.enable({ apis: ["setTimeout"] });
    answer({
      getSyncSettings: async () => SETTINGS,
      getSyncStatus,
      startSync: async () => {
        reach("startSync");
        starts++;
        return result;
      },
    });
  });
  afterEach(() => mock.timers.reset());

  it("keeps following a sync while the server is away, asking less and less often", async () => {
    last = run(1, "Downloading");
    const vm = await opened();
    failing = new Set(COMMANDS);
    await pass(36);
    assert.deepEqual(askedLater(), [1, 3, 7, 15, 25, 35]);
    assert.deepEqual(vm.status.value, run(1, "Downloading"));

    failing = new Set();
    last = run(1, "Uploading");
    await pass(10);
    assert.deepEqual(vm.status.value, run(1, "Uploading"));
    last = run(1, "Success");
    await pass(30);
    assert.deepEqual(vm.status.value, run(1, "Success"));
    assert.deepEqual(askedLater().slice(6), [45, 46, 47, 57, 67]);
  });

  it("asks every ten seconds while no sync runs, and shows the one the server starts by itself", async () => {
    const vm = await opened();
    await pass(25);
    assert.deepEqual(askedLater(), [10, 20]);

    last = run(2, "Downloading");
    await pass(5);
    assert.deepEqual(vm.status.value, run(2, "Downloading"));
    await pass(2);
    assert.deepEqual(askedLater(), [10, 20, 30, 31, 32]);
  });

  it("shows the running sync soon after the first request failed", async () => {
    last = run(1, "Downloading");
    failing = new Set(COMMANDS);
    const vm = await opened();
    failing = new Set();
    await pass(2);
    assert.deepEqual(vm.status.value, run(1, "Downloading"));
    assert.deepEqual(askedLater(), [2]);
  });

  it("asks less and less often while the server is away and no sync runs", async () => {
    await opened();
    failing = new Set(COMMANDS);
    await pass(45);
    assert.deepEqual(askedLater(), [10, 12, 16, 24, 34, 44]);

    failing = new Set();
    await pass(30);
    assert.deepEqual(askedLater().slice(6), [54, 64, 74]);
  });

  it("passes on only what changed", async () => {
    last = run(1, "Downloading");
    const vm = await opened();
    const shown: Array<ServerSyncStatus | null> = [];
    vm.status.subscribe((status) => shown.push(status));
    const refresh = () => (last = last && { ...last });
    for (let i = 0; i < 5; i++) {
      refresh();
      await pass(1);
    }
    assert.deepEqual(shown, []);

    last = run(1, "Success");
    await pass(1);
    refresh();
    await pass(30);
    assert.deepEqual(shown, [run(1, "Success")]);
  });

  it("shows a sync that begins after the first requests", async () => {
    last = null;
    const vm = await opened();
    await pressed(vm);
    await pass(2);
    assert.ok(isRunning(vm));

    last = run(1, "Downloading");
    await pass(1);
    assert.deepEqual(vm.status.value, run(1, "Downloading"));
    last = run(1, "Success");
    await pass(1);
    assert.deepEqual(vm.status.value, run(1, "Success"));
  });

  it("doesn't take a sync that ended since the page loaded for the new one", async () => {
    const vm = await opened();
    last = run(2, "Success");
    await pressed(vm);
    await pass(1);
    assert.ok(isRunning(vm));

    last = run(3, "Merging");
    await pass(1);
    assert.deepEqual(vm.status.value, run(3, "Merging"));
  });

  it("shows how a sync went that is over before the first request", async () => {
    const vm = await opened();
    await pressed(vm);
    last = run(2, "Success");
    await pass(1);
    assert.deepEqual(vm.status.value, run(2, "Success"));
    await pass(20);
    assert.deepEqual(askedLater(), [1, 11, 21]);
  });

  it("shows a sync that is older than the last one by the server's clock", async () => {
    last = run(5, "Success");
    const vm = await opened();
    await pressed(vm);
    last = run(2, "Downloading");
    await pass(1);
    assert.deepEqual(vm.status.value, run(2, "Downloading"));
  });

  it("waits for the new sync when the running one ends right before the start", async () => {
    const vm = await opened();
    last = run(2, "Uploading");
    await pressed(vm);
    last = run(2, "Success");
    await pass(1);
    assert.ok(isRunning(vm));

    last = run(3, "Downloading");
    await pass(1);
    assert.deepEqual(vm.status.value, run(3, "Downloading"));
  });

  it("waits for a sync that was started elsewhere and doesn't show yet", async () => {
    const vm = await opened();
    result = "SyncInProgress";
    await pressed(vm);
    await pass(1);
    assert.ok(isRunning(vm));

    last = run(2, "Downloading");
    await pass(1);
    assert.deepEqual(vm.status.value, run(2, "Downloading"));
  });

  it("can be pressed again when no sync begins within five seconds", async () => {
    const vm = await opened();
    await pressed(vm);
    await pass(4);
    assert.ok(isRunning(vm));
    await pass(1);
    assert.deepEqual(vm.status.value, run(1, "Success"));
    await pass(20);
    assert.deepEqual(askedLater(), [1, 2, 3, 4, 5, 15, 25]);

    await pressed(vm);
    assert.equal(starts, 2);
    assert.ok(isRunning(vm));
  });

  it("shows a sync that begins after those five seconds", async () => {
    const vm = await opened();
    await pressed(vm);
    await pass(5);
    last = run(2, "Merging");
    await pass(10);
    assert.deepEqual(vm.status.value, run(2, "Merging"));
  });

  it("still waits for the new sync when the server goes away right after the press", async () => {
    const vm = await opened();
    await pressed(vm);
    failing = new Set(COMMANDS);
    await pass(20);
    failing = new Set();
    await pass(6);
    assert.deepEqual(askedLater(), [1, 3, 7, 15, 25, 26]);
    assert.ok(isRunning(vm));

    last = run(2, "Restoring");
    await pass(1);
    assert.deepEqual(vm.status.value, run(2, "Restoring"));
  });

  it("starts the sync even when the last one can't be asked for", async () => {
    const vm = await opened();
    failing = new Set(["getSyncStatus"]);
    await pressed(vm);
    assert.equal(starts, 1);
    assert.equal(toasts.length, 0);

    failing = new Set();
    await pass(1);
    assert.ok(isRunning(vm));
    last = run(2, "Downloading");
    await pass(1);
    assert.deepEqual(vm.status.value, run(2, "Downloading"));
  });

  it("follows the sync that is already running", async () => {
    const vm = await opened();
    last = run(2, "Downloading");
    result = "SyncInProgress";
    await pressed(vm);
    assert.deepEqual(vm.status.value, run(2, "Downloading"));

    last = run(2, "Success");
    await pass(1);
    assert.deepEqual(vm.status.value, run(2, "Success"));
    await pass(20);
    assert.deepEqual(askedLater(), [1, 11, 21]);
  });

  it("asks for the last sync for five seconds at most before starting one", async () => {
    const slow = later<ServerSyncStatus | null>();
    const vm = await opened();
    answer({ getSyncStatus: () => slow.answer });
    await pressed(vm);
    await pass(4);
    assert.equal(starts, 0);
    await pass(1);
    assert.equal(starts, 1);

    slow.arrive(run(2, "Downloading"));
    answer({ getSyncStatus });
    await pass(1);
    assert.ok(isRunning(vm));
    last = run(2, "Downloading");
    await pass(1);
    assert.deepEqual(vm.status.value, run(2, "Downloading"));
  });

  it("shows a sync whose start was never answered", async () => {
    const vm = await opened();
    answer({
      startSync: async () => {
        last = run(2, "Downloading");
        throw new IpcError("startSync", "Connection", "unreachable", "Unreachable");
      },
    });
    await pressed(vm);
    assert.deepEqual(toasts.map((toast) => toast.title), ["Can't connect to the server"]);
    await pass(1);
    assert.deepEqual(vm.status.value, run(2, "Downloading"));
  });

  it("says why a sync can't be started, and shows the last one again", async () => {
    const vm = await opened();
    failing = new Set(COMMANDS);
    await pressed(vm);
    assert.deepEqual(toasts.map((toast) => toast.title), ["Can't connect to the server"]);
    assert.deepEqual(vm.status.value, run(1, "Success"));

    failing = new Set(["startSync"]);
    last = run(2, "Success");
    await pressed(vm);
    assert.equal(toasts.length, 2);
    assert.deepEqual(vm.status.value, run(2, "Success"));
    await pass(20);
    assert.deepEqual(vm.status.value, run(2, "Success"));
    assert.deepEqual(askedLater(), [1, 11]);
  });

  it("says so when SyncYomi was turned off on the server", async () => {
    const vm = await opened();
    result = "SyncDisabled";
    await pressed(vm);
    assert.deepEqual(toasts.map((toast) => toast.title), ["SyncYomi is turned off on the server"]);
    assert.deepEqual(vm.status.value, run(1, "Success"));
    await pass(20);
    assert.deepEqual(vm.status.value, run(1, "Success"));
    assert.deepEqual(askedLater(), [1, 11]);
  });

  it("starts one sync and asks once a second when pressed twice", async () => {
    const vm = await opened();
    void vm.sync();
    await pressed(vm);
    last = run(2, "Downloading");
    await pass(3);
    await pressed(vm);
    await pass(3);
    assert.equal(starts, 1);
    assert.deepEqual(askedLater(), [1, 2, 3, 4, 5, 6]);
  });

  it("asks once a second when pressed between two requests", async () => {
    const vm = await opened();
    await pass(7);
    await pressed(vm);
    last = run(2, "Downloading");
    await pass(5);
    assert.deepEqual(asked, [0, 7, 8, 9, 10, 11, 12]);
  });

  it("ignores what the page asked for before the press", async () => {
    const slow = later<ServerSyncStatus | null>();
    answer({ getSyncStatus: () => slow.answer });
    const vm = await opened();
    answer({ getSyncStatus });
    await pressed(vm);
    slow.arrive(run(1, "Success"));
    await settled();
    assert.ok(isRunning(vm));
  });

  it("stops asking when the page is left", async () => {
    last = run(1, "Downloading");
    const vm = await opened();
    await pass(2);
    vm.dispose();
    await pass(30);
    assert.deepEqual(askedLater(), [1, 2]);
  });

  it("stops asking when the page is left during a request", async () => {
    const slow = later<ServerSyncStatus | null>();
    const vm = await opened();
    await pressed(vm);
    answer({ getSyncStatus: () => slow.answer });
    await pass(1);
    vm.dispose();
    answer({ getSyncStatus });
    slow.arrive(run(2, "Downloading"));
    await pass(30);
    assert.deepEqual(askedLater(), []);
  });

  it("starts the sync even when the page is left right after the press", async () => {
    const vm = await opened();
    void vm.sync();
    vm.dispose();
    await pass(30);
    assert.equal(starts, 1);
    assert.deepEqual(askedLater(), []);
  });

  it("asks nothing while the window is hidden", async () => {
    last = run(1, "Downloading");
    const vm = await opened();
    await pass(2);
    showWindow(false);
    await pass(60);
    assert.deepEqual(askedLater(), [1, 2]);

    last = run(1, "Success");
    showWindow(true);
    await settled();
    assert.deepEqual(vm.status.value, run(1, "Success"));

    showWindow(false);
    await pass(60);
    vm.dispose();
    showWindow(true);
    await pass(60);
    assert.deepEqual(askedLater(), [1, 2, 62]);
  });

  describe("on the page", () => {
    let page: FakeElement;

    beforeEach(async () => {
      last = run(1, "Downloading");
      page = new FakeElement("div");
      renderSyncSettingsPage(page as unknown as HTMLElement);
      await settled();
    });
    afterEach(sweep);

    it("leaves the text and the focus to the field that is being edited", async () => {
      for (const [label, text] of [["SyncYomi address", "http://typed.test"], ["API key", "a new key"]]) {
        const field = page.control(label);
        field.type(text);
        await pass(1);
        last = run(1, "Merging");
        await pass(1);
        assert.ok(page.textContent.includes("Merging…"));
        last = run(1, "Downloading");
        await pass(1);
        assert.ok(field.isFocused());
        assert.equal(field.value, text);
      }
    });

    it("keeps showing the new settings while they are being saved", async () => {
      const saving = later<SyncSettings>();
      answer({ setSyncSettings: () => saving.answer });
      const address = page.control("SyncYomi address");
      const chapters = page.control("Chapters");
      address.type("http://typed.test");
      address.blur();
      chapters.toggle();
      last = run(1, "Merging");
      await pass(1);
      assert.ok(page.textContent.includes("Merging…"));
      assert.equal(address.value, "http://typed.test");
      assert.equal(chapters.checked, false);

      saving.arrive({ ...SETTINGS, host: "http://saved.test", chapters: false });
      await settled();
      assert.equal(address.value, "http://saved.test");
      assert.equal(chapters.checked, false);
    });

    it("offers a sync while none runs and SyncYomi is on", async () => {
      const button = page.control("Sync");
      assert.ok(button.disabled);
      last = run(1, "Success");
      await pass(1);
      assert.ok(page.textContent.includes("Last synced"));
      assert.ok(!button.disabled);

      answer({ setSyncSettings: async () => ({ ...SETTINGS, enabled: false }) });
      page.control("SyncYomi").toggle();
      await settled();
      assert.ok(page.textContent.includes("Turn on SyncYomi"));
      assert.ok(button.disabled);
    });
  });
});
