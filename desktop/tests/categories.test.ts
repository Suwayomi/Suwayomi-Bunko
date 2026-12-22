import assert from "node:assert/strict";
import { afterEach, beforeEach, describe, it, mock } from "node:test";
import type { Category } from "../src/api/bindings";
import { IpcError } from "../src/api/ipc";
import { CategoriesScreenViewModel } from "../src/pages/categories/view-model";
import { accountChanged } from "../src/state/server-scope";
import { store } from "../src/state/store";
import { category } from "./fixtures";
import { answer, connectTo, settled } from "./server";
import { toasts } from "./toasts";

const SYNC_DELAY_MS = 1000;
const COMMANDS = ["getCategories", "createCategory", "modifyCategory", "deleteCategory", "reorderCategory"] as const;

type Command = (typeof COMMANDS)[number];

describe("CategoriesScreenViewModel", () => {
  let server: Category[];
  let failing: ReadonlySet<Command>;
  let unanswered: ReadonlySet<Command>;
  let calls: Command[];

  const lost = (command: Command) => new IpcError(command, "Connection", "unreachable", "Unreachable");
  const reach = (command: Command) => {
    if (failing.has(command)) throw lost(command);
    calls.push(command);
  };
  const reply = <T>(command: Command, value: T): T => {
    if (unanswered.has(command)) throw lost(command);
    return value;
  };
  const list = () => server.map((c) => ({ ...c }));
  const names = () => server.map((c) => c.name);
  const count = (command: Command) => calls.filter((c) => c === command).length;

  const opened = async () => {
    const vm = new CategoriesScreenViewModel();
    vm.start();
    await settled();
    return vm;
  };
  const shown = (vm: CategoriesScreenViewModel) => vm.categories.value!.map((c) => c.name);
  const row = (vm: CategoriesScreenViewModel, name: string) => vm.categories.value!.find((c) => c.name === name)!;
  const afterDelay = async () => {
    mock.timers.tick(SYNC_DELAY_MS);
    await settled();
  };
  const closed = async (vm: CategoriesScreenViewModel) => {
    vm.flush();
    await settled();
  };

  beforeEach(() => {
    server = [category(1, "Reading", 1), category(2, "Finished", 2)];
    failing = new Set();
    unanswered = new Set();
    calls = [];
    toasts.length = 0;
    mock.timers.enable({ apis: ["setTimeout"] });
    answer({
      getCategories: async () => {
        reach("getCategories");
        return list();
      },
      createCategory: async (name) => {
        reach("createCategory");
        if (names().includes(name)) throw new Error("'name' must be unique");
        const added = category(server.length + 1, name, server.length + 1);
        server = [...server, added];
        return reply("createCategory", { ...added });
      },
      modifyCategory: async (id, name) => {
        reach("modifyCategory");
        server = server.map((c) => (c.id === id ? { ...c, name } : c));
        return reply("modifyCategory", null);
      },
      deleteCategory: async (id) => {
        reach("deleteCategory");
        server = server.filter((c) => c.id !== id);
        return reply("deleteCategory", null);
      },
      reorderCategory: async (id, position) => {
        reach("reorderCategory");
        const moved = server.find((c) => c.id === id)!;
        const rest = server.filter((c) => c.id !== id);
        server = [...rest.slice(0, position - 1), moved, ...rest.slice(position - 1)].map((c, i) => ({ ...c, order: i + 1 }));
        return list();
      },
    });
  });
  afterEach(() => mock.timers.reset());

  it("sends a change once, a moment after it was made", async () => {
    const vm = await opened();
    vm.renameCategory(row(vm, "Reading"), "Later");
    await afterDelay();
    assert.deepEqual(names(), ["Later", "Finished"]);
    await closed(vm);
    assert.equal(count("modifyCategory"), 1);
    assert.equal(toasts.length, 0);
  });

  it("sends a change again when the screen closes, if the server was away", async () => {
    const vm = await opened();
    failing = new Set(COMMANDS);
    vm.renameCategory(row(vm, "Reading"), "Later");
    vm.deleteCategory(row(vm, "Finished"));
    await afterDelay();
    assert.deepEqual(names(), ["Reading", "Finished"]);
    assert.deepEqual(shown(vm), ["Later"]);
    assert.ok(toasts.length > 0);

    failing = new Set();
    await closed(vm);
    assert.deepEqual(names(), ["Later"]);
  });

  it("sends a change that failed together with the next one", async () => {
    const vm = await opened();
    failing = new Set(COMMANDS);
    vm.renameCategory(row(vm, "Reading"), "Later");
    await afterDelay();

    failing = new Set();
    vm.moveUp(row(vm, "Finished"));
    await afterDelay();
    assert.deepEqual(names(), ["Finished", "Later"]);
    assert.deepEqual(shown(vm), ["Finished", "Later"]);
  });

  it("creates a category once when the connection drops right after", async () => {
    const vm = await opened();
    failing = new Set(["getCategories"]);
    vm.createCategory("Later");
    await afterDelay();
    assert.deepEqual(names(), ["Reading", "Finished", "Later"]);
    assert.equal(toasts.length, 1);

    failing = new Set();
    await closed(vm);
    assert.deepEqual(names(), ["Reading", "Finished", "Later"]);
    assert.equal(count("createCategory"), 1);
    assert.equal(count("deleteCategory"), 0);
    assert.equal(toasts.length, 1);
  });

  it("applies later changes to a category it created before the connection dropped", async () => {
    const vm = await opened();
    failing = new Set(["getCategories"]);
    vm.createCategory("Later");
    vm.createCategory("Dropped");
    await afterDelay();

    failing = new Set();
    vm.renameCategory(row(vm, "Later"), "Someday");
    vm.deleteCategory(row(vm, "Dropped"));
    await afterDelay();
    assert.deepEqual(names(), ["Reading", "Finished", "Someday"]);
    assert.deepEqual(shown(vm), ["Reading", "Finished", "Someday"]);
    assert.equal(count("createCategory"), 2);
  });

  it("deletes a category once when the connection drops right after", async () => {
    const vm = await opened();
    failing = new Set(["getCategories"]);
    vm.deleteCategory(row(vm, "Finished"));
    await afterDelay();

    failing = new Set();
    await closed(vm);
    assert.deepEqual(names(), ["Reading"]);
    assert.equal(count("deleteCategory"), 1);
  });

  it("renames a category back when the connection dropped in between", async () => {
    const vm = await opened();
    failing = new Set(["getCategories"]);
    vm.renameCategory(row(vm, "Reading"), "Later");
    await afterDelay();
    assert.deepEqual(names(), ["Later", "Finished"]);

    failing = new Set();
    vm.renameCategory(row(vm, "Later"), "Reading");
    await afterDelay();
    assert.deepEqual(names(), ["Reading", "Finished"]);
  });

  it("recognizes a category it created when only the answer was lost", async () => {
    for (const change of ["rename", "delete", "nothing"]) {
      server = [category(1, "Reading", 1), category(2, "Finished", 2)];
      const vm = await opened();
      unanswered = new Set(["createCategory"]);
      vm.createCategory("Someday");
      await afterDelay();
      assert.deepEqual(names(), ["Reading", "Finished", "Someday"]);

      unanswered = new Set();
      if (change === "rename") vm.renameCategory(row(vm, "Someday"), "Later");
      if (change === "delete") vm.deleteCategory(row(vm, "Someday"));
      await closed(vm);
      assert.deepEqual(names(), { rename: ["Reading", "Finished", "Later"], delete: ["Reading", "Finished"], nothing: ["Reading", "Finished", "Someday"] }[change]);
      assert.deepEqual(shown(vm), names());
    }
    assert.equal(count("createCategory"), 3);
  });

  it("renames a category back when only the answer was lost", async () => {
    const vm = await opened();
    unanswered = new Set(["modifyCategory"]);
    vm.renameCategory(row(vm, "Reading"), "Later");
    await afterDelay();
    assert.deepEqual(names(), ["Later", "Finished"]);

    unanswered = new Set();
    vm.renameCategory(row(vm, "Later"), "Reading");
    await afterDelay();
    assert.deepEqual(names(), ["Reading", "Finished"]);
  });

  it("keeps a change that never arrived, even if the list loads again", async () => {
    const vm = await opened();
    failing = new Set(["modifyCategory"]);
    vm.renameCategory(row(vm, "Reading"), "Later");
    await afterDelay();
    assert.deepEqual(shown(vm), ["Later", "Finished"]);

    failing = new Set();
    await closed(vm);
    assert.deepEqual(names(), ["Later", "Finished"]);
  });

  it("shows the server's list again when the server refuses a change", async () => {
    const vm = await opened();
    let refusals = 0;
    answer({
      modifyCategory: async () => {
        refusals += 1;
        throw new Error("'name' must be unique");
      },
    });
    vm.renameCategory(row(vm, "Reading"), "Finished");
    await afterDelay();
    assert.deepEqual(shown(vm), ["Reading", "Finished"]);
    assert.equal(toasts.length, 1);
    await closed(vm);
    assert.equal(refusals, 1);
  });

  it("still sends changes after another sign-in on the same server", async () => {
    const vm = await opened();
    store.receiveSettings({ ...store.state.settings, auth: "UI", auth_username: "someone" });
    accountChanged();
    vm.renameCategory(row(vm, "Reading"), "Later");
    await afterDelay();
    assert.deepEqual(names(), ["Later", "Finished"]);
  });

  it("never sends a change to another server", async () => {
    const vm = await opened();
    failing = new Set(COMMANDS);
    vm.deleteCategory(row(vm, "Finished"));
    await afterDelay();

    connectTo("http://other.test");
    failing = new Set();
    await closed(vm);
    assert.deepEqual(calls, ["getCategories"]);
    assert.deepEqual(names(), ["Reading", "Finished"]);
  });

  it("stops when the server changes half way through", async () => {
    const vm = await opened();
    answer({
      deleteCategory: async (id) => {
        reach("deleteCategory");
        server = server.filter((c) => c.id !== id);
        connectTo("http://another.test");
        return null;
      },
    });
    vm.deleteCategory(row(vm, "Reading"));
    vm.deleteCategory(row(vm, "Finished"));
    await afterDelay();
    assert.deepEqual(calls, ["getCategories", "deleteCategory"]);
    assert.deepEqual(names(), ["Finished"]);
  });
});
