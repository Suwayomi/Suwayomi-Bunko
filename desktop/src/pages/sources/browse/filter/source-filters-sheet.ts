import type { SourceFilter } from "../../../../api/bindings";
import { openSideSheet } from "../../../../components/sheet";
import { skeletonLines } from "../../../../components/skeleton";
import { t } from "../../../../i18n";
import { el } from "../../../../utils/dom";
import { icon } from "../../../../utils/icons";
import { activeCountOf, nextTriState, segments } from "./model";
import type { SourceFiltersViewModel } from "./view-model";

const SEARCHABLE_GROUP_SIZE = 12;

type Of<K extends SourceFilter["type"]> = Extract<SourceFilter, { type: K }>;

class Counts {
  private readonly badges: Array<{ node: HTMLElement; filters: readonly SourceFilter[] }> = [];

  badge(filters: readonly SourceFilter[]): HTMLElement {
    const node = el("span", { class: "filter-count" });
    this.badges.push({ node, filters });
    this.refreshOne(node, filters);
    return node;
  }

  refresh(): void {
    for (const { node, filters } of this.badges) this.refreshOne(node, filters);
  }

  private refreshOne(node: HTMLElement, filters: readonly SourceFilter[]): void {
    const count = activeCountOf(filters);
    node.textContent = String(count);
    node.hidden = count === 0;
  }
}

export function filterCountBadge(count: number): HTMLElement {
  return el("span", { class: "filter-count" }, String(count));
}

function checkBoxChip(filter: Of<"Checkbox">, changed: () => void): HTMLElement {
  const node = el("button", { class: "chip filter-chip", type: "button" });
  const draw = () => {
    node.classList.toggle("selected", filter.value);
    node.setAttribute("aria-pressed", String(filter.value));
    node.replaceChildren(...(filter.value ? [icon("check")] : []), filter.name);
  };
  node.addEventListener("click", () => {
    filter.value = !filter.value;
    draw();
    changed();
  });
  draw();
  return node;
}

function triStateChip(filter: Of<"TriState">, changed: () => void): HTMLElement {
  const node = el("button", { class: "chip filter-chip", type: "button" });
  const draw = () => {
    const value = filter.value;
    node.classList.toggle("selected", value === "INCLUDE");
    node.classList.toggle("excluded", value === "EXCLUDE");
    node.setAttribute("aria-label", `${filter.name}: ${value === "INCLUDE" ? t("Include") : value === "EXCLUDE" ? t("Exclude") : t("Ignore")}`);
    node.replaceChildren(
      ...(value === "INCLUDE" ? [icon("check")] : value === "EXCLUDE" ? [icon("remove")] : []),
      el("span", {}, filter.name),
    );
  };
  node.addEventListener("click", () => {
    filter.value = nextTriState(filter.value);
    draw();
    changed();
  });
  draw();
  return node;
}

function filterChips(filters: SourceFilter[], changed: () => void): HTMLElement {
  return el(
    "div",
    { class: "filter-chips" },
    ...filters.map((f) => (f.type === "Checkbox" ? checkBoxChip(f, changed) : f.type === "TriState" ? triStateChip(f, changed) : null)),
  );
}

function selectFilter(filter: Of<"Select">, changed: () => void): HTMLElement {
  const select = el(
    "select",
    {
      class: "input",
      onChange: (ev: Event) => {
        filter.value = Number((ev.target as HTMLSelectElement).value);
        changed();
      },
    },
    ...filter.values.map((value, index) => el("option", { value: String(index), selected: index === filter.value }, value)),
  );
  return el("label", { class: "filter-field" }, el("span", { class: "filter-label" }, filter.name), select);
}

function textFilter(filter: Of<"Text">, changed: () => void, apply: () => void): HTMLElement {
  const input = el("input", { class: "input", type: "text", value: filter.value, placeholder: filter.name });
  input.addEventListener("input", () => {
    filter.value = input.value;
    changed();
  });
  input.addEventListener("keydown", (ev) => {
    if (ev.key !== "Enter") return;
    ev.preventDefault();
    apply();
  });
  return el("label", { class: "filter-field" }, el("span", { class: "filter-label" }, filter.name), input);
}

function sectionHeader(title: string, filters: readonly SourceFilter[], counts: Counts, expanded: boolean, onToggle: () => void): HTMLButtonElement {
  const chevron = icon("chevronDown");
  const node = el(
    "button",
    { class: `filter-section${expanded ? " expanded" : ""}`, type: "button", "aria-expanded": String(expanded) },
    el("span", { class: "filter-section-title" }, title),
    counts.badge(filters),
    chevron,
  );
  node.addEventListener("click", () => {
    const open = !node.classList.contains("expanded");
    node.classList.toggle("expanded", open);
    node.setAttribute("aria-expanded", String(open));
    onToggle();
  });
  return node;
}

function sortOptions(filter: Of<"Sort">, changed: () => void): HTMLElement {
  const box = el("div", { class: "filter-sort", role: "radiogroup", "aria-label": filter.name });
  const draw = () => {
    box.replaceChildren(
      ...filter.values.map((name, index) => {
        const selected = filter.value?.index === index;
        const ascending = filter.value?.ascending ?? false;
        return el(
          "button",
          {
            class: `filter-sort-option${selected ? " selected" : ""}`,
            type: "button",
            role: "radio",
            "aria-checked": String(selected),
            onClick: () => {
              filter.value = { index, ascending: selected && !ascending };
              draw();
              changed();
            },
          },
          el("span", {}, name),
          selected ? el("span", { class: "sort-arrow", "aria-label": ascending ? t("Ascending") : t("Descending") }, icon(ascending ? "arrowUpward" : "arrowDownward")) : null,
        );
      }),
    );
  };
  draw();
  return box;
}

function groupBody(group: Of<"Group">, counts: Counts, changed: () => void, apply: () => void): HTMLElement {
  const children = el("div", { class: "filter-group-items" }, ...filterItems(group.value, counts, changed, apply));
  if (group.value.length < SEARCHABLE_GROUP_SIZE) return el("div", { class: "filter-group" }, children);
  const search = el("input", { class: "input filter-search", type: "search", placeholder: t("Search…"), "aria-label": t("Search {name}", { name: group.name }) });
  search.addEventListener("input", () => {
    const query = search.value.trim().toLocaleLowerCase();
    for (const chipNode of children.querySelectorAll<HTMLElement>(".filter-chip, .filter-field, .filter-heading")) {
      chipNode.hidden = query !== "" && !(chipNode.textContent ?? "").toLocaleLowerCase().includes(query);
    }
  });
  search.addEventListener("keydown", (ev) => {
    if (ev.key === "Escape" && search.value !== "") {
      ev.preventDefault();
      ev.stopPropagation();
      search.value = "";
      search.dispatchEvent(new Event("input"));
    }
  });
  return el("div", { class: "filter-group" }, search, children);
}

function filterItems(filters: readonly SourceFilter[], counts: Counts, changed: () => void, apply: () => void): HTMLElement[] {
  const out: HTMLElement[] = [];
  for (const segment of segments(filters)) {
    const head = segment[0];
    switch (head.type) {
      case "Checkbox":
      case "TriState":
        out.push(filterChips(segment, changed));
        break;
      case "Header":
        out.push(el("h3", { class: "filter-heading" }, head.name));
        break;
      case "Separator":
        out.push(el("hr", { class: "filter-divider" }));
        break;
      case "Select":
        out.push(selectFilter(head, changed));
        break;
      case "Text":
        out.push(textFilter(head, changed, apply));
        break;
      case "Group":
      case "Sort": {
        let body: HTMLElement | null = null;
        const wrap = el("div", { class: "filter-expandable" });
        const header = sectionHeader(head.name, head.type === "Group" ? head.value : [head], counts, false, () => {
          if (!body) {
            body = head.type === "Group" ? groupBody(head, counts, changed, apply) : sortOptions(head, changed);
            wrap.append(body);
            counts.refresh();
          } else body.hidden = !body.hidden;
        });
        wrap.prepend(header);
        out.push(wrap);
        break;
      }
    }
  }
  return out;
}

export function openSourceFiltersSheet(vm: SourceFiltersViewModel, onApply: () => void, onReset: () => void): () => void {
  const reset = el("button", { class: "btn btn-text", onClick: () => onReset() }, t("Reset"));
  const apply = el("button", { class: "btn btn-filled", onClick: () => onApply() }, t("Filter"));
  const panel = el("div", { class: "filter-sheet" });
  const draw = () => {
    if (vm.loading.value && vm.filters.value.length === 0) {
      panel.replaceChildren(skeletonLines(6));
      return;
    }
    const counts = new Counts();
    panel.replaceChildren(...filterItems(vm.filters.value, counts, () => counts.refresh(), onApply));
  };
  draw();
  const unsubscribe = [vm.filters.subscribe(draw), vm.loading.subscribe(() => vm.filters.value.length === 0 && draw())];
  vm.setShowingFilters(true);
  return openSideSheet(t("Filter"), [{ label: t("Filter"), render: () => panel }], {
    headerActions: [reset, apply],
    onClose: () => {
      for (const off of unsubscribe) off();
      vm.setShowingFilters(false);
    },
  });
}
