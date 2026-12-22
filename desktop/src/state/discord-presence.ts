import { ipc } from "../api/ipc";

const visible = () => document.visibilityState === "visible";

export async function startDiscordPresence(): Promise<void> {
  document.addEventListener("visibilitychange", () => void ipc.setDiscordForeground(visible()));
  await ipc.startDiscordPresence(visible());
}
