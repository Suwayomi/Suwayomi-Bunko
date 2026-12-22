import "./styles/fonts.css";
import "./styles/theme-tokens.css";
import "./styles/theme.css";
import "./styles/main.css";

import { errorMessage, events, ipc, on } from "./api/ipc";
import { mountBanners } from "./components/banners";
import { mountRail } from "./components/rail";
import { mountSyncStatusChip } from "./components/sync-status-chip";
import { ACTION_TOAST_MS, showToast } from "./components/toast";
import type { StartScreen } from "./api/bindings";
import { openDialog } from "./components/dialog";
import { emptyState } from "./components/empty-state";
import { overlayBack } from "./components/overlay";
import { applyI18n, initI18n, t, uiLocale } from "./i18n";
import { navRoutes, routeById, type PageId } from "./routes";
import { listenDownloadService, startDownloadService } from "./state/download-service";
import { matchesKey, type KeyAction } from "./state/key-bindings";
import { listenOfflineChapters, startOfflineChapters } from "./state/offline-chapters";
import { listenLibraryUpdates, startLibraryUpdates } from "./state/library-updates";
import { startTrackerOAuth } from "./state/tracker-oauth";
import { startDiscordPresence } from "./state/discord-presence";
import { startServerListeners } from "./state/server-listeners";
import { store } from "./state/store";
import { el, releaseImages } from "./utils/dom";
import { sweep } from "./utils/lifecycle";
import { followTheme } from "./utils/theme";
import { setRelativeDateFormat } from "./utils/relative-date";
import { leaving } from "./state/leaving";

async function renderActiveRoute(content: HTMLElement): Promise<void> {
  const { page, params } = store.getRoute();
  const host = el("div", { class: "page", "data-page": page });
  const previous = Array.from(content.children);
  content.replaceChildren(host);
  sweep();
  previous.forEach(releaseImages);

  const route = routeById.get(page);
  if (!route) {
    host.appendChild(el("p", { class: "muted" }, t("The requested view does not exist.")));
    return;
  }
  await route.render(host, params);
}

function setupShortcuts(): void {
  window.addEventListener("keydown", (ev) => {
    if (ev.defaultPrevented) return;
    const target = navRoutes.find((r) => matchesKey(ev, `nav.${r.id}` as KeyAction));
    if (target) {
      ev.preventDefault();
      store.switchTo(target.id);
      return;
    }
    if (matchesKey(ev, "back") && store.goBack()) ev.preventDefault();
  });
  window.addEventListener("mouseup", (ev) => {
    if (ev.button === 3 && (overlayBack() || store.goBack())) ev.preventDefault();
  });
}

function setupErrorToasts(): void {
  window.addEventListener("unhandledrejection", (ev: PromiseRejectionEvent) => {
    ev.preventDefault();
    showToast({ title: t("Something went wrong"), detail: errorMessage(ev.reason), ok: false });
  });
}

const START_SCREENS: Record<StartScreen, [PageId, Record<string, string>]> = {
  Library: ["library", {}],
  Updates: ["history", {}],
  Schedule: ["schedule", {}],
  Sources: ["browse", { tab: "sources" }],
  Extensions: ["browse", { tab: "extensions" }],
};

async function relocalize(rail: HTMLElement, column: HTMLElement, content: HTMLElement): Promise<void> {
  await initI18n();
  document.documentElement.lang = uiLocale();
  mountRail(rail);
  mountBanners(column);
  await renderActiveRoute(content);
}

let exitDialogOpen = false;

function exitRequested({ confirm }: { confirm: boolean }): void {
  if (!confirm) return exitNow();
  if (exitDialogOpen) return;
  exitDialogOpen = true;
  openDialog({
    title: t("Exit Bunko?"),
    body: [],
    confirm: { label: t("Exit"), onClick: () => ((exitDialogOpen = false), exitNow()) },
    dismissText: t("Cancel"),
    onDismiss: () => (exitDialogOpen = false),
  });
}

function exitNow(): void {
  leaving();
  void ipc.exitApp();
}

async function bootstrap(): Promise<void> {
  const rail = document.getElementById("rail");
  const column = document.getElementById("main-column");
  const content = document.getElementById("content");
  if (!rail || !column || !content) return;

  await Promise.all([
    startServerListeners(),
    listenDownloadService(),
    listenOfflineChapters(),
    listenLibraryUpdates(),
    on(events.serverStatus, ({ offline }) => store.set("offline", offline)),
  ]);
  const initial = await ipc.getState();
  applyI18n(initial.language, initial.strings);
  document.documentElement.lang = uiLocale();
  startDownloadService(initial.downloads);
  startOfflineChapters(initial.offline_chapters);
  startLibraryUpdates(initial.library_updates);
  store.receiveSettings(initial.settings);
  let language = initial.settings.language;
  store.set("offline", initial.offline);
  store.set("serverConfigured", initial.server_configured);
  store.set("platform", initial.platform);
  store.set("version", initial.version);
  followTheme();
  setRelativeDateFormat(store.state.settings.date_format);
  store.select((s) => [s.settings.date_format] as const, (pattern) => setRelativeDateFormat(pattern));
  document.documentElement.dataset.platform = initial.platform;

  const [startPage, startParams] = START_SCREENS[initial.settings.start_screen];
  store.switchTo(startPage, startParams);

  mountRail(rail);
  mountBanners(column);
  await mountSyncStatusChip(column, initial.sync_status);
  setupShortcuts();
  document.addEventListener("visibilitychange", () => document.visibilityState === "hidden" && leaving());
  setupErrorToasts();
  store.subscribeRoute(() => void renderActiveRoute(content));

  await Promise.all([
    on(events.settingsChanged, (settings) => {
      store.receiveSettings(settings);
      if (settings.language !== language) {
        language = settings.language;
        void relocalize(rail, column, content);
      }
    }),
    on(events.exitRequested, exitRequested),
    startTrackerOAuth(),
    on(events.toast, (toast) => showToast({ ...toast, title: t(toast.title), detail: toast.detail === null ? null : t(toast.detail) })),
    on(events.appUpdateFound, ({ release }) =>
      showToast({
        title: t("Bunko update available"),
        detail: release.version,
        ok: true,
        duration: ACTION_TOAST_MS,
        action: { label: t("View"), onClick: () => void ipc.openUrl(release.release_link) },
      }),
    ),
  ]);

  await renderActiveRoute(content);
  document.body.classList.add("ready");
  void startDiscordPresence();
}

function bootstrapFailed(err: unknown): void {
  const content = document.getElementById("content") ?? document.body;
  content.replaceChildren(
    emptyState({
      error: true,
      title: t("Bunko couldn't start"),
      message: errorMessage(err),
      action: { label: t("Reload"), onClick: () => window.location.reload() },
    }),
  );
  document.body.classList.add("ready");
}

bootstrap().catch(bootstrapFailed);
