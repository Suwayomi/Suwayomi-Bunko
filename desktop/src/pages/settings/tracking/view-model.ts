import type { Tracker } from "../../../api/bindings";
import { ipc } from "../../../api/ipc";
import { showToast } from "../../../components/toast";
import { t } from "../../../i18n";
import { trackerOAuthResults } from "../../../state/tracker-oauth";
import { StateFlow } from "../../../utils/state-flow";
import { errorToast } from "../../../components/connection-error";

export type TrackersState = { kind: "loading" } | { kind: "failed"; error: unknown } | { kind: "loaded"; trackers: Tracker[] };


export class SettingsTrackingViewModel {
  readonly trackers = new StateFlow<TrackersState>({ kind: "loading" });
  readonly credentialsFor = new StateFlow<Tracker | null>(null);
  private readonly unsubscribe: () => void;

  constructor() {
    this.loadTrackers();
    this.unsubscribe = trackerOAuthResults.subscribe(() => this.loadTrackers());
  }

  loadTrackers(): void {
    if (this.trackers.value.kind !== "loaded") this.trackers.value = { kind: "loading" };
    void ipc.getTrackers().then(
      (trackers) => (this.trackers.value = { kind: "loaded", trackers }),
      (error) => (this.trackers.value = { kind: "failed", error }),
    );
  }

  async login(tracker: Tracker): Promise<void> {
    try {
      const url = await ipc.beginTrackerOauth(tracker);
      if (url) await ipc.openUrl(url);
      else this.credentialsFor.value = tracker;
    } catch (err) {
      errorToast(err);
    }
  }

  dismissCredentials(): void {
    this.credentialsFor.value = null;
  }

  async loginCredentials(tracker: Tracker, username: string, password: string): Promise<void> {
    this.credentialsFor.value = null;
    try {
      const loggedIn = await ipc.loginTrackerCredentials(tracker.id, username, password);
      showToast({
        title: loggedIn ? t("Logged in to {name}", { name: tracker.name }) : t("Couldn't log in to {name}", { name: tracker.name }),
        detail: null,
        ok: loggedIn,
      });
    } catch (err) {
      errorToast(err);
    }
    this.loadTrackers();
  }

  async logout(tracker: Tracker): Promise<void> {
    try {
      await ipc.logoutTracker(tracker.id);
    } catch (err) {
      errorToast(err);
    }
    this.loadTrackers();
  }

  dispose(): void {
    this.unsubscribe();
  }
}
