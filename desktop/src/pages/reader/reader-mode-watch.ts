import type { ReaderModeSettings } from "../../api/bindings";
import { ipc } from "../../api/ipc";
import { store } from "../../state/store";
import { StateFlow } from "../../utils/state-flow";

export class ReaderModeWatch {
  readonly settings = new StateFlow<ReaderModeSettings | null>(null);
  private request = 0;
  private readonly stops: Array<() => void>;

  constructor(mode: StateFlow<string>) {
    const refresh = () => void this.resolve(mode.value);
    this.stops = [mode.subscribe(refresh), store.select((s) => [s.settings.reader_mode_preferences] as const, refresh)];
    refresh();
  }

  private async resolve(mode: string): Promise<void> {
    const request = ++this.request;
    const values = store.state.settings.reader_mode_preferences[mode] ?? null;
    const settings = await ipc.readerModeSettings(mode, values);
    if (request === this.request) this.settings.value = settings;
  }

  dispose(): void {
    for (const stop of this.stops) stop();
  }
}
