import type { Source } from "../../../../api/bindings";
import { emptyState } from "../../../../components/empty-state";
import { t } from "../../../../i18n";
import { store } from "../../../../state/store";
import { el } from "../../../../utils/dom";
import { icon } from "../../../../utils/icons";
import { imageUrl, coverImage } from "../../../../utils/images";
import { patchKeyed, resetKeyed } from "../../../../utils/keyed";
import { sourceItems, type SourceUI, type State } from "../view-model";
import { connectionErrorState } from "../../../../components/connection-error";
import { LOCAL_SOURCE_LANG, enabledLanguages } from "../../../../state/sources";

interface SourceHomeHandlers {
  onSourceClick: (source: Source) => void;
  onLatestClick: (source: Source) => void;
  onTogglePinned: (source: Source) => void;
  onRetry: () => void;
}

function sourceIcon(source: Source): HTMLElement {
  const img = coverImage(imageUrl(source.icon_url));
  return el("span", { class: "source-icon cover" }, img);
}

function sourceItem(item: Extract<SourceUI, { kind: "source" }>, handlers: SourceHomeHandlers): HTMLElement {
  const { source, isPinned } = item;
  const stop = (fn: () => void) => (ev: MouseEvent) => {
    ev.stopPropagation();
    fn();
  };
  return el(
    "div",
    { class: "source-row", role: "listitem" },
    el(
      "button",
      { class: "source-main", onClick: () => handlers.onSourceClick(source) },
      sourceIcon(source),
      el(
        "span",
        { class: "source-text" },
        el("span", { class: "source-name" }, source.name),
        el(
          "span",
          { class: "source-chips" },
          source.lang !== LOCAL_SOURCE_LANG ? el("span", { class: "source-chip" }, source.lang.toUpperCase()) : null,
          source.is_nsfw ? el("span", { class: "source-chip nsfw" }, "18+") : null,
        ),
      ),
    ),
    source.supports_latest ? el("button", { class: "btn btn-text", onClick: stop(() => handlers.onLatestClick(source)) }, t("Latest")) : null,
    el(
      "button",
      {
        class: `icon-btn${isPinned ? " active" : ""}`,
        title: isPinned ? t("Unpin") : t("Pin"),
        "aria-label": isPinned ? t("Unpin") : t("Pin"),
        "aria-pressed": String(isPinned),
        onClick: stop(() => handlers.onTogglePinned(source)),
      },
      icon(isPinned ? "pinFilled" : "pin"),
    ),
  );
}

function skeleton(count = 8): HTMLElement {
  return el(
    "div",
    { class: "source-list source-skeleton skeleton", "aria-hidden": "true" },
    ...Array.from({ length: count }, () =>
      el("div", { class: "source-row" }, el("span", { class: "source-icon shimmer" }), el("span", { class: "source-text" }, el("span", { class: "shimmer line" }), el("span", { class: "shimmer line short" }))),
    ),
  );
}

export function sourceHomeScreenContent(body: HTMLElement, handlers: SourceHomeHandlers): (state: State) => void {
  const list = el("div", { class: "source-list", role: "list", "aria-label": t("Sources") });
  let shown: string | null = null;
  const show = (kind: string, build: () => Node) => {
    if (shown === kind) return;
    shown = kind;
    resetKeyed(list);
    body.replaceChildren(build());
  };
  return (state) => {
    if (state.kind === "loading") return show("loading", () => skeleton());
    if (state.kind === "failed") {
      return show("failed", () => connectionErrorState(state.error, handlers.onRetry));
    }
    const s = store.state.settings;
    const items = sourceItems(state.sources, enabledLanguages(), s.pinned_sources);
    if (items.length === 0) return show("empty", () => emptyState({ message: t("No sources yet. Install an extension to start browsing"), icon: "explore" }));
    show("loaded", () => list);
    patchKeyed(
      list,
      items,
      (item) => (item.kind === "header" ? `h:${item.header}` : `s:${item.source.id}`),
      (item) => (item.kind === "header" ? item.header : `${item.source.name}|${item.source.icon_url}|${item.isPinned}|${item.source.supports_latest}`),
      (item) => (item.kind === "header" ? el("h2", { class: "list-section-header" }, item.header) : sourceItem(item, handlers)),
    );
  };
}
