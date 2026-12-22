import { t } from "../i18n";
import { inheritOverlayAccent } from "../utils/accent-scope";
import { el } from "../utils/dom";
import { icon } from "../utils/icons";
import { motionMs } from "../utils/motion";
import { pushOverlay } from "./overlay";
import { drawTabRow } from "./tabs";

interface SheetTab {
  label: string;
  render: () => HTMLElement;
  clearScrim?: boolean;
}

interface SheetOptions {
  initial?: number;
  headerActions?: HTMLElement[];
  onClose?: () => void;
}

let open: { close: () => void } | null = null;

export function openSideSheet(title: string, tabs: SheetTab[], { initial = 0, headerActions = [], onClose }: SheetOptions = {}): () => void {
  open?.close();
  const previous = document.activeElement as HTMLElement | null;
  const panel = el("div", { class: "sheet-panel" });
  const tabBar = el("div", { class: "tabs sheet-tabs", role: "tablist" });
  let current = initial;
  const draw = () => {
    drawTabRow(
      tabBar,
      tabs.map((tab) => tab.label),
      current,
      (i) => ((current = i), draw()),
    );
    panel.replaceChildren(tabs[current].render());
    root.classList.toggle("clear-scrim", tabs[current].clearScrim === true);
  };

  let closed = false;
  const close = () => {
    if (closed) return;
    closed = true;
    onClose?.();
    stopAccent();
    root.classList.add("closing");
    release();
    window.setTimeout(() => root.remove(), motionMs("--dur-med"));
    if (open?.close === close) open = null;
    if (previous?.isConnected) previous.focus?.();
  };

  const aside = el(
    "aside",
    { class: "side-sheet", role: "dialog", "aria-modal": "true", "aria-label": title, tabindex: "-1" },
    el(
      "div",
      { class: "sheet-head" },
      el("h2", {}, title),
      ...headerActions,
      el("button", { class: "icon-btn", title: t("Close"), "aria-label": t("Close"), onClick: close }, icon("close")),
    ),
    tabs.length > 1 ? tabBar : null,
    panel,
  );
  const root = el("div", { class: "sheet-root" }, el("div", { class: "sheet-scrim", onClick: close }), aside);
  const stopAccent = inheritOverlayAccent(root);
  document.body.appendChild(root);
  const release = pushOverlay({ root, panel: aside, onEscape: close });
  open = { close };
  draw();
  aside.focus();
  return close;
}
