import type { ConnectionError } from "../api/bindings";
import { IpcError, errorMessage } from "../api/ipc";
import { t } from "../i18n";
import { store } from "../state/store";

export interface ConnectionHint {
  kind: ConnectionError | null;
  title: string;
  detail: string;
  settings: boolean;
}

export function connectionHint(err: unknown): ConnectionHint {
  if (isTrackerSessionExpired(err)) {
    return { kind: null, title: t("Tracker logged out"), detail: t("Its login had expired. Log in again in Settings → Tracking"), settings: false };
  }
  return connectionHintFor(err instanceof IpcError ? err.connection : null, err);
}

export function isTrackerSessionExpired(err: unknown): boolean {
  return err instanceof IpcError && err.kind === "TrackerSession";
}

function connectionHintFor(kind: ConnectionError | null, err?: unknown): ConnectionHint {
  const title = t("Can't connect to the server");
  switch (kind) {
    case "Unauthorized":
      return {
        kind,
        title: t("Sign in required"),
        detail: store.state.settings.auth === "NONE" ? t("The server is reachable but needs you to sign in. Choose a sign-in method below") : t("The server rejected the username or password"),
        settings: true,
      };
    case "HostNotFound":
      return { kind, title, detail: t("Couldn't find that host. Check the address, or your DNS or VPN"), settings: true };
    case "Unreachable":
      return { kind, title, detail: t("Nothing answered at this address. Check that the server is running and you're on its network"), settings: false };
    case "Timeout":
      return { kind, title, detail: t("The server took too long to respond. Try again in a moment"), settings: false };
    case "Tls":
      return { kind, title, detail: t("A secure connection couldn't be made. Check the server's certificate, or use http://"), settings: true };
    case "NotSuwayomi":
      return { kind, title, detail: t("Something answered, but it isn't Suwayomi. Check the port and path prefix"), settings: true };
    default:
      return { kind: null, title: t("Something went wrong. Try again"), detail: errorMessage(err), settings: false };
  }
}

export function connectionMessage(kind: ConnectionError | null): string {
  if (kind === null) return t("Something went wrong. Try again");
  const hint = connectionHintFor(kind);
  return kind === "Unauthorized" ? hint.title : hint.detail;
}
