import { DEFAULT_SETTINGS, type AppSettings, type SettingsPatch } from "../api/bindings";
import { errorMessage, ipc, thaw } from "../api/ipc";
import { dismissOverlays } from "../components/overlay";
import { showToast } from "../components/toast";
import { t } from "../i18n";
import type { PageId } from "../routes";
import { keepEqual, sameValues } from "../utils/same";

export interface Route {
  page: PageId;
  params: Record<string, string>;
}

interface StoreState {
  settings: AppSettings;
  offline: boolean;
  serverConfigured: boolean;
  platform: string;
  version: string;
}

type RouteListener = (route: Route) => void;
type StateListener = () => void;

const state: StoreState = {
  settings: thaw(DEFAULT_SETTINGS),
  offline: false,
  serverConfigured: false,
  platform: "linux",
  version: "",
};

const MAX_BACK_STACK = 50;
const SERVER_ADDRESS = ["server_url", "server_port", "server_path_prefix"] as const;

let route: Route = { page: "library", params: {} };
const history: Route[] = [];
const routeListeners = new Set<RouteListener>();
const stateListeners = new Set<StateListener>();
const backHandlers = new Set<() => boolean>();

let frameQueued = false;
function emitState(): void {
  if (frameQueued) return;
  frameQueued = true;
  requestAnimationFrame(() => {
    frameQueued = false;
    for (const l of [...stateListeners]) l();
  });
}

const holdsServerIds = (entry: Route) => Object.keys(entry.params).some((key) => key !== "tab");

function leaveServerScreens(): void {
  history.splice(0, history.length, ...history.filter((entry) => !holdsServerIds(entry)));
  if (route.page === "settings-server") return;
  dismissOverlays();
  if (holdsServerIds(route)) route = history.pop() ?? { page: "library", params: {} };
  for (const l of routeListeners) l(route);
}

function settle(keys: (keyof AppSettings)[], source: AppSettings, shown: AppSettings): void {
  const current = state.settings;
  const next = { ...current };
  let changed = false;
  for (const key of keys) {
    if (!Object.is(current[key], shown[key]) || Object.is(current[key], source[key])) continue;
    (next as Record<string, unknown>)[key] = source[key];
    changed = true;
  }
  if (changed) store.set("settings", keepEqual(current, next));
}

export const store = {
  state,

  set<K extends keyof StoreState>(key: K, value: StoreState[K]): void {
    if (Object.is(state[key], value)) return;
    state[key] = value;
    emitState();
  },

  receiveSettings(settings: AppSettings): void {
    const moved = SERVER_ADDRESS.some((key) => state.settings[key] !== settings[key]);
    store.set("settings", keepEqual(state.settings, settings));
    if (moved) leaveServerScreens();
  },

  previewSettings(patch: SettingsPatch): AppSettings {
    const next = keepEqual(state.settings, { ...state.settings, ...patch } as AppSettings);
    store.set("settings", next);
    return next;
  },

  async patchSettings(patch: SettingsPatch): Promise<boolean> {
    const keys = Object.keys(patch) as (keyof AppSettings)[];
    const before = state.settings;
    const shown = store.previewSettings(patch);
    try {
      settle(keys, await ipc.updateSettings(patch), shown);
      return true;
    } catch (err) {
      settle(keys, before, shown);
      showToast({ title: t("Couldn't save the setting"), detail: errorMessage(err), ok: false });
      return false;
    }
  },

  getRoute(): Route {
    return route;
  },
  navigate(page: PageId, params: Record<string, string> = {}): void {
    history.push(route);
    if (history.length > MAX_BACK_STACK) history.shift();
    route = { page, params };
    for (const l of routeListeners) l(route);
  },
  replace(page: PageId, params: Record<string, string> = {}): void {
    route = { page, params };
    for (const l of routeListeners) l(route);
  },
  switchTo(page: PageId, params: Record<string, string> = {}): void {
    history.length = 0;
    route = { page, params };
    for (const l of routeListeners) l(route);
  },
  rootPage(): PageId {
    return history[0]?.page ?? route.page;
  },
  isOnStack(entry: Route): boolean {
    return entry === route || history.includes(entry);
  },
  canGoBack(): boolean {
    return history.length > 0;
  },
  interceptBack(handler: () => boolean): () => void {
    backHandlers.add(handler);
    return () => backHandlers.delete(handler);
  },
  goBack(force = false): boolean {
    if (!force) for (const handler of [...backHandlers].reverse()) if (handler()) return true;
    const prev = history.pop();
    if (!prev) return false;
    route = prev;
    for (const l of routeListeners) l(route);
    return true;
  },

  subscribeRoute(listener: RouteListener): () => void {
    routeListeners.add(listener);
    return () => routeListeners.delete(listener);
  },
  select<T extends readonly unknown[]>(pick: (s: StoreState) => T, listener: (...values: NoInfer<[...T]>) => void): () => void {
    let seen = pick(state);
    const check = () => {
      const next = pick(state);
      if (sameValues(next, seen)) return;
      seen = next;
      listener(...next);
    };
    stateListeners.add(check);
    return () => stateListeners.delete(check);
  },
};
