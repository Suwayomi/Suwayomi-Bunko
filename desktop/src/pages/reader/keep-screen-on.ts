import { ipc } from "../../api/ipc";
import { store } from "../../state/store";

let readers = 0;
let held: boolean | null = null;

function apply(): void {
  const want = readers > 0 && store.state.settings.reader_keep_screen_on;
  if (want === held) return;
  held = want;
  void ipc.setKeepScreenOn(want).catch(() => (held = null));
}

apply();

export function keepScreenOn(): () => void {
  readers++;
  apply();
  const stop = store.select((s) => [s.settings.reader_keep_screen_on] as const, apply);
  return () => {
    stop();
    readers--;
    apply();
  };
}
