import { t } from "../i18n";
import { el } from "../utils/dom";
import { whileConnected } from "../utils/lifecycle";
import type { StateFlow } from "../utils/state-flow";

interface ServiceStatusOptions<S> {
  class: string;
  text: (state: S) => string | null;
  reconnect: () => void;
}

export function serviceStatusLine<S extends { status: string }>(host: HTMLElement, service: StateFlow<S>, opts: ServiceStatusOptions<S>): HTMLElement {
  const line = el("span", { class: opts.class, role: "status" });
  const draw = (state: S) => {
    const value = opts.text(state);
    const stopped = state.status === "STOPPED";
    line.textContent = stopped ? t("Stopped") : (value ?? "");
    line.hidden = !stopped && !value;
    line.classList.toggle("error", stopped);
    line.title = stopped ? t("Reconnect") : "";
    line.onclick = stopped
      ? (ev: MouseEvent) => {
          ev.stopPropagation();
          opts.reconnect();
        }
      : null;
  };
  whileConnected(host, service.collect(draw));
  return line;
}
