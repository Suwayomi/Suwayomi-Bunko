import type { EventCallback, UnlistenFn } from "@tauri-apps/api/event";
import { commands, type ConnectionError, type ErrorKind } from "./bindings";

export { events } from "./bindings";

export class IpcError extends Error {
  readonly kind: ErrorKind | "Error";
  readonly command: string;
  readonly connection: ConnectionError | null;

  constructor(command: string, kind: ErrorKind | "Error", message: string, connection: ConnectionError | null = null) {
    super(message);
    this.name = "IpcError";
    this.command = command;
    this.kind = kind;
    this.connection = connection;
  }
}

function toIpcError(command: string, raw: unknown): IpcError {
  if (raw instanceof IpcError) return raw;
  if (typeof raw === "string") return new IpcError(command, "Error", raw);
  if (raw && typeof raw === "object") {
    const obj = raw as { kind?: unknown; message?: unknown; connection?: unknown };
    const message = typeof obj.message === "string" ? obj.message : JSON.stringify(raw);
    const kind = typeof obj.kind === "string" ? (obj.kind as ErrorKind) : "Error";
    const connection = typeof obj.connection === "string" ? (obj.connection as ConnectionError) : null;
    return new IpcError(command, kind, message, connection);
  }
  return new IpcError(command, "Error", String(raw));
}

export function errorMessage(err: unknown): string {
  if (err instanceof Error) return err.message;
  if (typeof err === "string") return err;
  return toIpcError("unknown", err).message;
}

type Commands = typeof commands;

export const ipc = Object.fromEntries(
  Object.entries(commands).map(([name, command]) => [
    name,
    (...args: unknown[]) =>
      (command as (...a: unknown[]) => Promise<unknown>)(...args).catch((raw: unknown) => {
        throw toIpcError(name, raw);
      }),
  ]),
) as Commands;

export function on<T>(
  event: { listen: (cb: EventCallback<T>) => Promise<UnlistenFn> },
  handler: (payload: T) => void,
): Promise<UnlistenFn> {
  return event.listen((e) => handler(e.payload));
}

type Thawed<T> = T extends readonly (infer U)[]
  ? Thawed<U>[]
  : T extends object
    ? { -readonly [K in keyof T]: Thawed<T[K]> }
    : T;

export function thaw<T>(value: T): Thawed<T> {
  return structuredClone(value) as Thawed<T>;
}
