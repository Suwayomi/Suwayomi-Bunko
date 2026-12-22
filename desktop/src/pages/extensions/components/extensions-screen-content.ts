import type { Extension } from "../../../api/bindings";
import { openDialog } from "../../../components/dialog";
import { emptyState } from "../../../components/empty-state";
import { t, languageLabel } from "../../../i18n";
import { el } from "../../../utils/dom";
import { imageUrl, coverImage } from "../../../utils/images";
import { patchKeyed, resetKeyed } from "../../../utils/keyed";
import type { ExtensionUI } from "../view-model";
import { connectionErrorState } from "../../../components/connection-error";
import { compareText } from "../../../utils/collate";

interface ExtensionsHandlers {
  installExtension: (extension: Extension) => void;
  updateExtension: (extension: Extension) => void;
  uninstallExtension: (extension: Extension) => void;
  onRetry: () => void;
}

type ExtensionsView = { kind: "loading" } | { kind: "failed"; error: unknown } | { kind: "loaded"; items: ExtensionUI[] };

function extensionIcon(extension: Extension): HTMLElement {
  const img = coverImage(imageUrl(extension.icon_url));
  return el("span", { class: "source-icon cover" }, img);
}

function chip(text: string, tone?: "error" | "primary"): HTMLElement {
  return el("span", { class: `source-chip${tone ? ` ${tone}` : ""}` }, text);
}

function isUninstalling(extension: Extension): boolean {
  return extension.obsolete || (extension.installed && !extension.has_update);
}

function workingLabel(extension: Extension): string {
  if (!extension.installed) return t("Installing…");
  if (extension.obsolete) return t("Uninstalling…");
  if (extension.has_update) return t("Updating…");
  return t("Uninstalling…");
}

function extensionItem(item: Extract<ExtensionUI, { kind: "extension" }>, handlers: ExtensionsHandlers): HTMLElement {
  const { extension, isWorking } = item;
  const status = extension.obsolete
    ? chip(t("Obsolete"), "error")
    : extension.has_update
      ? chip(t("Update available"), "primary")
      : extension.installed
        ? chip(t("Installed"))
        : null;
  const uninstalling = isUninstalling(extension);
  const action = isWorking
    ? el("span", { class: "extension-working", role: "status" }, el("span", { class: "ring tiny waiting", "aria-hidden": "true" }), workingLabel(extension))
    : el(
        "button",
        {
          class: `btn btn-text${uninstalling ? " muted-action" : ""}`,
          onClick: () => {
            if (uninstalling) handlers.uninstallExtension(extension);
            else if (extension.has_update) handlers.updateExtension(extension);
            else handlers.installExtension(extension);
          },
        },
        uninstalling ? t("Uninstall") : extension.has_update ? t("Update") : t("Install"),
      );
  return el(
    "div",
    { class: "source-row extension-row", role: "listitem" },
    el(
      "div",
      { class: "source-main" },
      extensionIcon(extension),
      el(
        "span",
        { class: "source-text" },
        el("span", { class: "source-name", title: extension.pkg_name }, extension.name),
        el(
          "span",
          { class: "source-chips" },
          chip(extension.lang.toUpperCase()),
          chip(`v${extension.version_name}`),
          status,
          extension.is_nsfw ? chip("18+", "error") : null,
        ),
      ),
    ),
    action,
  );
}

function skeleton(count = 8): HTMLElement {
  return el(
    "div",
    { class: "source-list source-skeleton skeleton", "aria-hidden": "true" },
    ...Array.from({ length: count }, () =>
      el(
        "div",
        { class: "source-row" },
        el("span", { class: "source-icon shimmer" }),
        el("span", { class: "source-text" }, el("span", { class: "shimmer line" }), el("span", { class: "shimmer line short" })),
      ),
    ),
  );
}

export function extensionsScreenContent(body: HTMLElement, handlers: ExtensionsHandlers): (view: ExtensionsView) => void {
  const list = el("div", { class: "source-list extension-list", role: "list", "aria-label": t("Extensions") });
  let shown: string | null = null;
  const show = (kind: string, build: () => Node) => {
    if (shown === kind) return;
    shown = kind;
    resetKeyed(list);
    body.replaceChildren(build());
  };
  return (view) => {
    if (view.kind === "loading") return show("loading", () => skeleton());
    if (view.kind === "failed") {
      return show("failed", () => connectionErrorState(view.error, handlers.onRetry));
    }
    if (view.items.length === 0) return show("empty", () => emptyState({ message: t("No extensions found"), icon: "extensionOutline" }));
    show("loaded", () => list);
    patchKeyed(
      list,
      view.items,
      (item) => (item.kind === "header" ? `h:${item.header}` : `e:${item.extension.pkg_name}`),
      (item) => {
        if (item.kind === "header") return item.header;
        const e = item.extension;
        return `${e.name}|${e.version_name}|${e.icon_url}|${e.installed}|${e.has_update}|${e.obsolete}|${e.is_nsfw}|${item.isWorking}`;
      },
      (item) => (item.kind === "header" ? el("h2", { class: "list-section-header" }, item.header) : extensionItem(item, handlers)),
    );
  };
}

export function openLanguageDialog(enabledLangs: string[], availableLangs: string[], setLangs: (langs: string[]) => void): void {
  const checked = new Set(enabledLangs);
  const rank = (code: string) => (code === "all" ? 1 : code === "other" ? 3 : 2);
  const langs = availableLangs
    .map((code) => ({ code, name: code === "other" ? t("Other") : languageLabel(code) }))
    .sort((a, b) => rank(a.code) - rank(b.code) || compareText(a.name, b.name));
  openDialog({
    title: t("Languages"),
    body: [
      el(
        "div",
        { class: "choice-list" },
        ...langs.map(({ code, name }) =>
          el(
            "label",
            { class: "sheet-row" },
            el("input", {
              type: "checkbox",
              class: "checkbox",
              checked: checked.has(code),
              onChange: (ev: Event) => ((ev.target as HTMLInputElement).checked ? checked.add(code) : checked.delete(code)),
            }),
            el("span", {}, name),
            el("span", { class: "muted" }, code),
          ),
        ),
      ),
    ],
    confirm: { label: t("Ok"), onClick: () => setLangs([...checked]) },
    dismissText: t("Cancel"),
  });
}
