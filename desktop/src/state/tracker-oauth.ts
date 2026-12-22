import type { TrackerOAuthResult } from "../api/bindings";
import { events, on } from "../api/ipc";
import { showToast } from "../components/toast";
import { t } from "../i18n";
import { StateFlow } from "../utils/state-flow";

export const trackerOAuthResults = new StateFlow<TrackerOAuthResult | null>(null);

export async function startTrackerOAuth(): Promise<void> {
  await on(events.trackerOAuthResult, (result) => {
    switch (result.result) {
      case "LoggedIn":
        showToast({ title: t("Logged in to {name}", { name: result.tracker_name }), detail: null, ok: true });
        break;
      case "Expired":
        showToast({ title: t("Login to {name} expired, please try again", { name: result.tracker_name }), detail: null, ok: false });
        break;
      case "Failed":
        showToast({ title: t("Couldn't log in to {name}", { name: result.tracker_name }), detail: result.message, ok: false });
        break;
    }
    trackerOAuthResults.value = result;
  });
}
