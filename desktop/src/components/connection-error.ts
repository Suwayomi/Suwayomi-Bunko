import { t } from "../i18n";
import { store } from "../state/store";
import { connectionHint } from "../utils/connection-hint";
import { emptyState } from "./empty-state";
import { showToast } from "./toast";

export function errorToast(err: unknown, title?: string): void {
  const hint = connectionHint(err);
  showToast({ title: title ?? hint.title, detail: hint.detail, ok: false });
}

export function connectionErrorState(err: unknown, retry: () => void, title?: string): HTMLElement {
  const hint = connectionHint(err);
  return emptyState({
    error: true,
    title: title ?? hint.title,
    message: hint.detail,
    action: hint.settings ? { label: t("Server settings"), onClick: () => store.navigate("settings-server") } : { label: t("Retry"), onClick: retry },
  });
}
