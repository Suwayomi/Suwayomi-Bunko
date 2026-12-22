import assert from "node:assert/strict";
import { beforeEach, describe, it } from "node:test";
import type { SourceFilter } from "../src/api/bindings";
import { SourceFiltersViewModel } from "../src/pages/sources/browse/filter/view-model";
import { answer, settled } from "./server";
import { toasts } from "./toasts";

const completed = (position: number, value = false): SourceFilter => ({ type: "Checkbox", position, name: "Completed", default: false, value });
const author = (position: number): SourceFilter => ({ type: "Text", position, name: "Author", default: "", value: "" });
const genres = (): SourceFilter => ({ type: "Group", position: 0, name: "Genres", value: [completed(0), author(1)] });
const choose = (filter: SourceFilter, value: boolean | string) => Object.assign(filter, { value });

describe("SourceFiltersViewModel", () => {
  let answers: ((filters: SourceFilter[]) => void)[];
  let refusals: (() => void)[];

  const loaded = async (filters: SourceFilter[]) => {
    const vm = new SourceFiltersViewModel("1");
    answers.shift()!(filters);
    await settled();
    return vm;
  };
  const inGroup = (vm: SourceFiltersViewModel) => (vm.filters.value[0] as Extract<SourceFilter, { type: "Group" }>).value;

  beforeEach(() => {
    answers = [];
    refusals = [];
    toasts.length = 0;
    answer({
      getFilterList: () =>
        new Promise((resolve, reject) => {
          answers.push(resolve);
          refusals.push(() => reject(new Error("unreachable")));
        }),
    });
  });

  it("brings the defaults back before the server answers", async () => {
    const vm = await loaded([genres()]);
    choose(inGroup(vm)[0], true);
    choose(inGroup(vm)[1], "Miura");
    vm.resetFilters();
    assert.deepEqual(vm.filters.value, [genres()]);
  });

  it("keeps what is chosen after a reset, before the server answers", async () => {
    const vm = await loaded([genres()]);
    vm.resetFilters();
    choose(inGroup(vm)[0], true);
    answers.shift()!([genres()]);
    await settled();
    assert.equal(vm.loading.value, false);
    assert.deepEqual(inGroup(vm)[0], completed(0, true));
  });

  it("keeps the defaults when the server can't be asked again", async () => {
    const vm = await loaded([completed(0)]);
    choose(vm.filters.value[0], true);
    vm.resetFilters();
    refusals.at(-1)!();
    await settled();
    assert.deepEqual(vm.filters.value, [completed(0)]);
    assert.equal(vm.loading.value, false);
    assert.equal(toasts.length, 1);
  });

  it("shows the filters a source only offers after a reset", async () => {
    const vm = await loaded([completed(0)]);
    vm.resetFilters();
    answers.shift()!([completed(0), author(1)]);
    await settled();
    assert.deepEqual(vm.filters.value, [completed(0), author(1)]);
    choose(vm.filters.value[1], "Miura");
    vm.resetFilters();
    assert.deepEqual(vm.filters.value, [completed(0), author(1)]);
  });

  it("drops the answer to an earlier request", async () => {
    const vm = await loaded([completed(0)]);
    vm.resetFilters();
    vm.resetFilters();
    const [first, second] = answers;
    second([completed(0), author(1)]);
    first([completed(0)]);
    await settled();
    assert.equal(vm.filters.value.length, 2);
  });
});
