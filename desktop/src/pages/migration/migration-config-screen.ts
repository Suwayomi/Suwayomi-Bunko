import type { AppSettings } from "../../api/bindings";
import { settingRow, settingsSection, switchSetting, syncWithSettings, type Synced } from "../../components/settings-form";
import { toolbar } from "../../components/toolbar";
import { t, languageLabel, tn } from "../../i18n";
import { matchesKey } from "../../state/key-bindings";
import { store } from "../../state/store";
import { el } from "../../utils/dom";
import { icon } from "../../utils/icons";
import { imageUrl, coverImage } from "../../utils/images";
import { keyedNode, patchKeyed } from "../../utils/keyed";
import { onWindow, whileConnected } from "../../utils/lifecycle";
import { MigrationConfigViewModel, type MigrationTargetSource } from "./migration-config-view-model";
import { MIGRATION_OPTIONS } from "./migration-view-model";

function keywordsPreference(): Synced<AppSettings> & { flush(): void } {
  const keywords = store.state.settings.migration_keywords;
  const input = el("input", { class: "input migration-keywords", value: keywords, placeholder: t("None"), "aria-label": t("Additional search keywords") });
  const flush = () => {
    const typed = input.value.trim();
    if (typed !== store.state.settings.migration_keywords) void store.patchSettings({ migration_keywords: typed });
  };
  input.addEventListener("change", flush);
  input.addEventListener("keydown", (ev) => {
    if (ev.key === "Enter") input.blur();
  });
  return {
    flush,
    node: settingRow(t("Additional search keywords"), null, input).node,
    sync: (s) => {
      if (document.activeElement !== input) input.value = s.migration_keywords;
    },
  };
}

function targetSourceItem(vm: MigrationConfigViewModel, item: MigrationTargetSource, canMoveUp: boolean, canMoveDown: boolean): HTMLElement {
  const { source, selected } = item;
  const img = coverImage(imageUrl(source.icon_url));
  const move = (by: number, label: string, name: "arrowUp" | "arrowDown", enabled: boolean) =>
    el(
      "button",
      {
        class: "icon-btn",
        title: label,
        "aria-label": label,
        disabled: !enabled,
        onClick: (ev: MouseEvent) => {
          ev.preventDefault();
          vm.move(source.id, by);
        },
      },
      icon(name),
    );
  return el(
    "label",
    { class: `migration-target${selected ? " selected" : ""}`, "data-source-id": source.id },
    el("input", { type: "checkbox", checked: selected, onChange: () => vm.toggle(source.id) }),
    el("span", { class: "source-icon small" }, img),
    el("span", { class: "source-text" }, el("span", { class: "source-name" }, source.name), el("span", { class: "muted small" }, languageLabel(source.lang))),
    selected ? move(-1, t("Move up"), "arrowUp", canMoveUp) : null,
    selected ? move(1, t("Move down"), "arrowDown", canMoveDown) : null,
  );
}

export function renderMigrationConfigPage(host: HTMLElement, params: Record<string, string>): void {
  const mangaIds = (params.mangaIds ?? "").split(",").map(Number).filter((n) => Number.isInteger(n) && n >= 0);
  const vm = new MigrationConfigViewModel();
  const count = mangaIds.length;
  const bar = toolbar({ title: tn("Migrate {n} entry", "Migrate {n} entries", count), back: true });
  const form = el("div", { class: "settings-form migration-config" });
  const scroll = el("div", { class: "page-scroll" }, form);
  const fab = el("button", { class: "fab", hidden: true }, icon("arrowForward"), el("span", { class: "fab-label" }, t("Continue")));
  host.append(el("div", { class: "library-screen" }, bar.root, scroll, fab));

  const proceed = () => {
    const sourceIds = vm.selectedIds();
    if (sourceIds.length === 0 || mangaIds.length === 0) return;
    keywords.flush();
    store.replace("migration-list", { mangaIds: mangaIds.join(","), sourceIds: sourceIds.join(",") });
  };
  fab.onclick = proceed;

  const options = MIGRATION_OPTIONS.map((option) => switchSetting(t(option.label), option.key, { hint: option.hint ? t(option.hint) : null }));
  const keywords = keywordsPreference();
  const searchOptions = [
    switchSetting(t("Match based on chapter number"), "migration_by_chapter_number", {
      hint: t("Search every source and pick the match furthest ahead, instead of the first one by source order"),
    }),
    switchSetting(t("Hide entries without a match"), "migration_hide_unmatched"),
    switchSetting(t("Hide matches without newer chapters"), "migration_hide_not_newer"),
  ];
  const targets = el("div", { class: "migration-targets" });
  const targetsState = el("div");
  form.append(
    settingsSection(t("Data to migrate"), ...options),
    settingsSection(t("Options"), keywords, ...searchOptions),
    settingsSection(
      t("Target sources"),
      el(
        "div",
        { class: "chip-scroll migration-quick" },
        el("button", { class: "chip", onClick: () => vm.selectAll() }, t("Select all")),
        el("button", { class: "chip", onClick: () => vm.selectNone() }, t("Select none")),
        el("button", { class: "chip", onClick: () => vm.selectPinned() }, t("Pinned sources")),
      ),
      targetsState,
      targets,
    ),
  );

  function drawSources(): void {
    const state = vm.state;
    fab.hidden = vm.selectedIds().length === 0;
    if (state.kind === "loading") {
      targetsState.replaceChildren(el("div", { class: "source-skeleton skeleton", "aria-hidden": "true" }, ...Array.from({ length: 4 }, () => el("div", { class: "migration-target" }, el("span", { class: "shimmer source-icon small" }), el("span", { class: "shimmer line" })))));
      return;
    }
    targetsState.replaceChildren(...(state.sources.length === 0 ? [el("p", { class: "muted" }, t("No sources to search"))] : []));
    const selectedCount = state.sources.filter((s) => s.selected).length;
    const rows = state.sources.map((item, index) => ({ item, up: item.selected && index > 0, down: item.selected && index < selectedCount - 1 }));
    const focused = (document.activeElement?.closest(".migration-target") as HTMLElement | null)?.dataset.sourceId;
    const button = document.activeElement?.closest("button")?.getAttribute("aria-label");
    patchKeyed(
      targets,
      rows,
      (r) => r.item.source.id,
      (r) => [r.item.selected, r.up, r.down, r.item.source.name, r.item.source.lang, r.item.source.icon_url].join("|"),
      (r) => targetSourceItem(vm, r.item, r.up, r.down),
    );
    if (focused != null) {
      const row = keyedNode(targets, focused) as HTMLElement | undefined;
      const target = (button && row?.querySelector<HTMLElement>(`button[aria-label="${CSS.escape(button)}"]:not(:disabled)`)) || row?.querySelector<HTMLElement>("input");
      if (target && document.activeElement !== target) target.focus({ preventScroll: true });
    }
  }

  const onKey = (ev: KeyboardEvent) => {
    if (matchesKey(ev, "confirm")) {
      ev.preventDefault();
      proceed();
    }
  };
  const stopKeys = onWindow("keydown", onKey);
  whileConnected(
    host,
    vm.subscribe(drawSources),
    stopKeys,
    store.select((s) => [s.settings.migration_sources, s.settings.enabled_langs, s.settings.pinned_sources] as const, drawSources),
    syncWithSettings([...options, keywords, ...searchOptions]),
  );
  drawSources();
}
