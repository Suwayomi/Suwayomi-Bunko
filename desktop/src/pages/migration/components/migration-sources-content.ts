import { emptyState } from "../../../components/empty-state";
import { t, languageLabel, tn } from "../../../i18n";
import { el } from "../../../utils/dom";
import { icon } from "../../../utils/icons";
import { imageUrl, coverImage } from "../../../utils/images";
import { patchKeyed, resetKeyed } from "../../../utils/keyed";
import type { MigrationLibraryState, MigrationSource } from "../migration-library-view-model";
import { connectionErrorState } from "../../../components/connection-error";
import { LOCAL_SOURCE_LANG } from "../../../state/sources";

interface MigrationSourcesHandlers {
  onSourceClick: (item: MigrationSource) => void;
  onRetry: () => void;
}

function sourceIcon(item: MigrationSource): HTMLElement {
  if (!item.source) return el("span", { class: "source-icon missing" }, icon("warning"));
  const img = coverImage(imageUrl(item.source.icon_url));
  return el("span", { class: "source-icon cover" }, img);
}

function migrationSourceItem(item: MigrationSource, handlers: MigrationSourcesHandlers): HTMLElement {
  const source = item.source;
  const facts = [
    source && source.lang !== LOCAL_SOURCE_LANG ? languageLabel(source.lang) : null,
    tn("{n} in library", "{n} in library", item.manga.length),
  ].filter((s): s is string => s != null);
  return el(
    "div",
    { class: "source-row", role: "listitem" },
    el(
      "button",
      { class: "source-main", onClick: () => handlers.onSourceClick(item) },
      sourceIcon(item),
      el(
        "span",
        { class: "source-text" },
        el("span", { class: "source-name" }, source?.name ?? t("Unknown source ({id})", { id: item.sourceId })),
        el(
          "span",
          { class: "migration-source-facts" },
          source ? null : el("span", { class: "error-text" }, t("Not installed")),
          source ? null : " · ",
          facts.join(" · "),
          item.quiet > 0 ? " · " : null,
          item.quiet > 0 ? el("span", { class: "quiet-text" }, tn("{n} quiet", "{n} quiet", item.quiet)) : null,
        ),
      ),
      icon("arrowForward"),
    ),
  );
}

function sourceVersion(item: MigrationSource): string {
  return JSON.stringify([item.source?.name, item.source?.icon_url, item.source?.lang, item.manga.length, item.quiet]);
}

function skeleton(): HTMLElement {
  return el(
    "div",
    { class: "source-list source-skeleton skeleton", "aria-hidden": "true" },
    ...Array.from({ length: 6 }, () =>
      el("div", { class: "source-row" }, el("span", { class: "shimmer source-icon" }), el("span", { class: "source-text" }, el("span", { class: "shimmer line" }), el("span", { class: "shimmer line short" }))),
    ),
  );
}

export function migrationSourcesContent(host: HTMLElement, handlers: MigrationSourcesHandlers): (state: MigrationLibraryState) => void {
  const list = el("div", { class: "source-list", role: "list" });
  return (state) => {
    if (state.kind === "loading") {
      resetKeyed(list);
      host.replaceChildren(skeleton());
      return;
    }
    if (state.kind === "failed") {
      resetKeyed(list);
      host.replaceChildren(connectionErrorState(state.error, handlers.onRetry));
      return;
    }
    if (state.sources.length === 0) {
      resetKeyed(list);
      host.replaceChildren(emptyState({ message: t("No library entries to migrate"), icon: "swap" }));
      return;
    }
    if (list.parentElement !== host) host.replaceChildren(list);
    patchKeyed(list, state.sources, (s) => s.sourceId, sourceVersion, (s) => migrationSourceItem(s, handlers));
  };
}
