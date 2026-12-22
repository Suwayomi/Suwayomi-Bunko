import { ipc } from "../src/api/ipc";
import { store } from "../src/state/store";

export function connectTo(server_url: string): void {
  store.state.settings = { ...store.state.settings, server_url };
}

export function answer(answers: Partial<typeof ipc>): void {
  Object.assign(ipc, answers);
}

export function settled(): Promise<void> {
  return new Promise((resolve) => setImmediate(resolve));
}
