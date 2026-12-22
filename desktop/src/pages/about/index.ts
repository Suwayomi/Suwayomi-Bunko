import iconUrl from "../../../src-tauri/icons/128x128.png";
import largeIconUrl from "../../assets/icon.png";
import type { About, AboutApp } from "../../api/bindings";
import { textPreference } from "../../components/settings-form";
import { toolbar } from "../../components/toolbar";
import { t, uiLocale } from "../../i18n";
import { store } from "../../state/store";
import { el } from "../../utils/dom";
import type { ConnectionHint } from "../../utils/connection-hint";
import { icon } from "../../utils/icons";
import { whileConnected } from "../../utils/lifecycle";
import { AboutViewModel } from "./view-model";

function loadingRow(title: string): HTMLElement {
  const row = textPreference({ title, extra: el("span", { class: "line short shimmer" }) });
  row.setAttribute("aria-busy", "true");
  return row;
}

function versionRow(app: AboutApp, vm: AboutViewModel): HTMLElement {
  return textPreference({ title: t("Version"), subtitle: app.debug ? t("{version} (Debug)", { version: app.version }) : app.version, onClick: () => void vm.copyDebugInfo() });
}

function serverRow(about: About | ConnectionHint, vm: AboutViewModel): HTMLElement {
  if ("detail" in about) {
    const row = textPreference({ title: t("Server version"), subtitle: about.title, onClick: () => vm.retryAbout() });
    row.title = about.detail;
    return row;
  }
  const built = about.build_time > 0 ? ` (${new Intl.DateTimeFormat(uiLocale(), { dateStyle: "medium", timeStyle: "short" }).format(new Date(about.build_time * 1000))})` : "";
  return textPreference({ title: t("Server version"), subtitle: `${about.build_type} ${about.version}${built}` });
}

export function renderAboutPage(host: HTMLElement): void {
  const vm = new AboutViewModel();
  let version = loadingRow(t("Version"));
  let server = loadingRow(t("Server version"));
  const github = el("button", { class: "about-link", onClick: () => vm.openRepository() }, icon("external"), el("span", {}, t("GitHub")));
  const drawApp = (app: AboutApp | null) => {
    if (!app) return;
    const next = versionRow(app, vm);
    version.replaceWith(next);
    version = next;
    github.title = app.github_url;
  };
  const drawServer = (about: About | ConnectionHint | null) => {
    const next = about ? serverRow(about, vm) : loadingRow(t("Server version"));
    server.replaceWith(next);
    server = next;
  };
  const body = el(
    "div",
    { class: "more-list about-list" },
    el("div", { class: "about-icon" }, el("img", { src: iconUrl, srcset: `${largeIconUrl} 2x`, alt: "" })),
    el(
      "div",
      { class: "more-group" },
      textPreference({ title: t("Check for updates"), onClick: () => void vm.checkForUpdates() }),
      version,
      server,
      textPreference({ title: t("What's new"), onClick: () => vm.openReleasePage() }),
      textPreference({ title: t("Open source licenses"), onClick: () => store.navigate("licenses") }),
    ),
    el("div", { class: "about-links" }, github),
  );
  drawApp(vm.app.value);
  drawServer(vm.aboutHolder.value);
  whileConnected(host, vm.app.subscribe(drawApp), vm.aboutHolder.subscribe(drawServer), () => vm.dispose());
  host.append(toolbar({ title: t("About"), back: true }).root, el("div", { class: "page-scroll" }, body));
}
