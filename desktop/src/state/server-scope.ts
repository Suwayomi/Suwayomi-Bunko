import { store } from "./store";

let account = 0;

export function accountChanged(): void {
  account++;
}

function serverAddress(): string {
  const s = store.state.settings;
  return [s.server_url, s.server_port, s.server_path_prefix].join("\n");
}

export function stillOnServer(): () => boolean {
  const address = serverAddress();
  return () => address === serverAddress();
}

export function serverScope(): string {
  const s = store.state.settings;
  return [s.server_url, s.server_port, s.server_path_prefix, s.auth, s.auth_username, account].join("\n");
}
