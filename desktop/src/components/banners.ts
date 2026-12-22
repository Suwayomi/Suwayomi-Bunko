import { t } from "../i18n";
import { store } from "../state/store";
import { el } from "../utils/dom";
import { icon } from "../utils/icons";

const OFFLINE_BANNER_DELAY_MS = 1500;

let unmount: (() => void) | null = null;

export function mountBanners(host: HTMLElement): void {
  unmount?.();
  const offline = el("div", { class: "app-banner offline", hidden: true, role: "status" }, icon("cloudOff"), el("span", {}, t("Offline")));
  const onDevice = el("div", { class: "app-banner on-device", hidden: true, role: "status" }, icon("offlinePin"), el("span", {}, t("Saved on this computer only")));
  const incognito = el("div", { class: "app-banner incognito", hidden: true, role: "status" }, icon("incognito"), el("span", {}, t("Incognito mode")));
  host.prepend(offline, onDevice, incognito);

  let timer = 0;
  const refresh = () => {
    window.clearTimeout(timer);
    if (store.state.offline) timer = window.setTimeout(() => (offline.hidden = false), OFFLINE_BANNER_DELAY_MS);
    else offline.hidden = true;
    onDevice.hidden = !store.state.settings.on_device_only || store.state.offline;
    incognito.hidden = !store.state.settings.incognito || store.getRoute().page === "reader";
  };
  const unsubscribe = store.select((s) => [s.offline, s.settings.on_device_only, s.settings.incognito] as const, refresh);
  const unsubscribeRoute = store.subscribeRoute(refresh);
  unmount = () => {
    unsubscribe();
    unsubscribeRoute();
    window.clearTimeout(timer);
    offline.remove();
    onDevice.remove();
    incognito.remove();
  };
  refresh();
}
