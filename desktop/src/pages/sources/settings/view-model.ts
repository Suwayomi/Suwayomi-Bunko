import type { SourcePreference } from "../../../api/bindings";
import { ipc } from "../../../api/ipc";
import { StateFlow } from "../../../utils/state-flow";
import { withValue, type SettingValue } from "./model";
import { errorToast } from "../../../components/connection-error";


export class SourceSettingsScreenViewModel {
  readonly loading = new StateFlow(true);
  readonly failed = new StateFlow<unknown>(null);
  readonly sourceSettings = new StateFlow<SourcePreference[]>([]);
  private request = 0;

  private readonly sourceId: string;
  constructor(sourceId: string) {
    this.sourceId = sourceId;
    this.getSourceSettings();
  }

  getSourceSettings(): void {
    const request = ++this.request;
    ipc.getSourceSettings(this.sourceId).then(
      (settings) => {
        if (request !== this.request) return;
        this.sourceSettings.value = settings;
        this.failed.value = null;
        this.loading.value = false;
      },
      (error) => {
        if (request !== this.request) return;
        if (this.sourceSettings.value.length > 0) errorToast(error);
        else this.failed.value = error;
        this.loading.value = false;
      },
    );
  }

  preferenceAt(position: number): SourcePreference | undefined {
    return this.sourceSettings.value.find((p) => p.position === position);
  }

  update(preference: SourcePreference, value: SettingValue): void {
    const changed = withValue(preference, value);
    this.sourceSettings.update((list) => list.map((p) => (p.position === preference.position ? changed : p)));
    void ipc.setSourceSetting(this.sourceId, changed).then(
      () => this.getSourceSettings(),
      (error) => {
        errorToast(error);
        this.getSourceSettings();
      },
    );
  }
}
