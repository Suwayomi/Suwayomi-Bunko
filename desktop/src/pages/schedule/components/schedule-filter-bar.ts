import { t } from "../../../i18n";
import { el } from "../../../utils/dom";
import { patchKeyed } from "../../../utils/keyed";
import { dateFormat, dateOfDay, localDateOf } from "../../../utils/relative-date";
import type { CategoryChip, WeekDay } from "../schedule-filters";
import { filterChip } from "../../../components/chip";

interface FilterBarProps {
  week: WeekDay[];
  selectedDay: string | null;
  onSelectDay: (day: string) => void;
  categories: CategoryChip[];
  selectedCategory: number | null;
  onSelectCategory: (id: number | null) => void;
}

function dayCell(day: string, isToday: boolean, onClick: () => void): HTMLElement {
  const date = dateOfDay(day);
  return el(
    "button",
    { class: `day-cell${isToday ? " today" : ""}`, title: dateFormat("full").format(date), onClick },
    el("span", { class: "day-name" }, dateFormat("weekday").format(date)),
    el("span", { class: "day-number" }, String(date.getDate())),
    el("span", { class: "day-count" }),
  );
}

function syncDay(node: Element, day: WeekDay, selected: boolean): void {
  const button = node as HTMLButtonElement;
  button.classList.toggle("selected", selected);
  button.disabled = day.releases === 0 && !selected;
  button.setAttribute("aria-pressed", String(selected));
  const count = button.querySelector(".day-count")!;
  count.classList.toggle("empty", day.releases === 0);
  count.textContent = day.releases > 0 ? String(day.releases) : "";
}

function syncChip(node: Element, selected: boolean): void {
  node.classList.toggle("selected", selected);
  node.setAttribute("aria-pressed", String(selected));
}

type ChipItem = CategoryChip | "all";

interface FilterBar {
  root: HTMLElement;
  update(props: FilterBarProps): void;
}

export function scheduleFilterBar(): FilterBar {
  const strip = el("div", { class: "week-strip" });
  const chips = el("div", { class: "chip-row schedule-chips" });
  const root = el("div", { class: "schedule-filters" }, strip, chips);
  let props: FilterBarProps | null = null;

  const update = (next: FilterBarProps) => {
    props = next;
    const today = localDateOf(Date.now());
    const selectedDay = (day: WeekDay) => day.date === next.selectedDay;
    patchKeyed(
      strip,
      next.week,
      (day) => day.date,
      (day) => `${day.date === today}`,
      (day) => {
        const node = dayCell(day.date, day.date === today, () => props?.onSelectDay(day.date));
        syncDay(node, day, selectedDay(day));
        return node;
      },
      (day, node) => syncDay(node, day, selectedDay(day)),
    );
    chips.hidden = next.categories.length <= 1;
    const isSelected = (chip: ChipItem) => (chip === "all" ? next.selectedCategory == null : next.selectedCategory === chip.id);
    patchKeyed(
      chips,
      chips.hidden ? [] : (["all", ...next.categories] as ChipItem[]),
      (chip) => (chip === "all" ? "all" : String(chip.id)),
      (chip) => (chip === "all" ? t("All") : `${chip.name} · ${chip.count}`),
      (chip) =>
        chip === "all"
          ? filterChip(t("All"), isSelected(chip), () => props?.onSelectCategory(null))
          : filterChip(`${chip.name} · ${chip.count}`, isSelected(chip), () => props?.onSelectCategory(props.selectedCategory === chip.id ? null : chip.id)),
      (chip, node) => syncChip(node, isSelected(chip)),
    );
  };
  return { root, update };
}
