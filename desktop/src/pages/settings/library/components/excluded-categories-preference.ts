import type { AppSettings, Category } from "../../../../api/bindings";
import { openDialog } from "../../../../components/dialog";
import { settingRow, type Synced } from "../../../../components/settings-form";
import { t } from "../../../../i18n";
import { store } from "../../../../state/store";
import { el } from "../../../../utils/dom";

function pickDialog(label: string, categories: Category[], excluded: string[]): void {
  const checked = new Set(excluded);
  openDialog({
    title: label,
    body: [
      el(
        "div",
        { class: "choice-list" },
        ...categories.map((c) =>
          el(
            "label",
            { class: "sheet-row" },
            el("input", {
              type: "checkbox",
              class: "checkbox",
              checked: checked.has(String(c.id)),
              onChange: (ev: Event) => ((ev.target as HTMLInputElement).checked ? checked.add(String(c.id)) : checked.delete(String(c.id))),
            }),
            el("span", {}, c.name),
          ),
        ),
      ),
    ],
    confirm: {
      label: t("Ok"),
      onClick: () => void store.patchSettings({ delete_excluded_categories: categories.map((c) => String(c.id)).filter((id) => checked.has(id)) }),
    },
    dismissText: t("Cancel"),
  });
}

export function excludedCategoriesPreference(categories: () => Category[], enabled: (s: AppSettings) => boolean): Synced<AppSettings> {
  const label = t("Excluded categories");
  const row = settingRow(label, null, el("button", { class: "btn btn-tonal", onClick: () => pickDialog(label, categories(), store.state.settings.delete_excluded_categories) }, t("Choose")));
  return {
    node: row.node,
    sync(s) {
      const all = categories();
      const names = all
        .filter((c) => s.delete_excluded_categories.includes(String(c.id)))
        .map((c) => c.name)
        .join(", ");
      row.setHint(names || t("Entries in the picked categories keep their downloads"));
      row.setEnabled(enabled(s) && all.length > 0);
    },
  };
}
