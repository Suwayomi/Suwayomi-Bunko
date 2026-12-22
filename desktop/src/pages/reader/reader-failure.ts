import type { ConnectionError } from "../../api/bindings";
import { IpcError } from "../../api/ipc";
import { t } from "../../i18n";
import { connectionMessage } from "../../utils/connection-hint";

export type ReaderFailure =
  | { kind: "OfflinePageMissing" }
  | { kind: "Decode" }
  | { kind: "SourceMissing" }
  | { kind: "Server"; connection: ConnectionError | null; reason?: string };

export function toReaderFailure(err: unknown, sourceMissing = false): ReaderFailure {
  const connection = err instanceof IpcError ? err.connection : null;
  if (connection !== null) return { kind: "Server", connection };
  if (sourceMissing) return { kind: "SourceMissing" };
  return err instanceof IpcError && err.kind === "Server" ? { kind: "Server", connection, reason: err.message } : { kind: "Server", connection };
}

export function failureDetail(failure: ReaderFailure): string | null {
  return failure.kind === "Server" ? (failure.reason ?? null) : null;
}

export function failureMessage(failure: ReaderFailure): string {
  switch (failure.kind) {
    case "OfflinePageMissing":
      return t("This page isn't saved on this computer");
    case "Decode":
      return t("This page couldn't be displayed");
    case "SourceMissing":
      return t("Source not installed");
    case "Server":
      return connectionMessage(failure.connection);
  }
}
