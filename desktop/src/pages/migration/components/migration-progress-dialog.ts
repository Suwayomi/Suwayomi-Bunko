import { openDialog } from "../../../components/dialog";
import { t } from "../../../i18n";
import { el } from "../../../utils/dom";
import type { MigrationProgress } from "../migration-list-view-model";

export function migrationProgressDialog(progress: MigrationProgress = { done: 0, total: 1 }): { close: () => void; update: (p: MigrationProgress) => void } {
  const text = el("p", {});
  const bar = el("progress", { class: "migration-progress", max: "1" }) as HTMLProgressElement;
  const update = (p: MigrationProgress) => {
    text.textContent = p.total > 1 ? t("Migrating {done} of {total}…", { done: p.done, total: p.total }) : t("Migrating…");
    if (p.total > 1) bar.value = p.done / p.total;
    else bar.removeAttribute("value");
  };
  update(progress);
  const close = openDialog({ body: [text, bar], dismissible: false });
  return { close, update };
}
