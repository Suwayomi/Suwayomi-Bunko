import { GRID_SIZE_STEP, SETTING_BOUNDS, type SettingsPatch } from "../api/bindings";
import { store } from "../state/store";
import { el } from "../utils/dom";

const [MIN_SIZE, MAX_SIZE] = SETTING_BOUNDS.grid_size;
export const [ADAPTIVE_COLUMNS, MAX_COLUMNS] = SETTING_BOUNDS.grid_columns;
const MIN_COLUMNS = ADAPTIVE_COLUMNS + 1;
const SAVE_AFTER_MS = 400;

const clamp = (value: number, min: number, max: number) => Math.min(max, Math.max(min, value));

function steppedSize(size: number, stops: number): number {
  const stop = Math.round((size - MIN_SIZE) / GRID_SIZE_STEP) + stops;
  return clamp(MIN_SIZE + stop * GRID_SIZE_STEP, MIN_SIZE, MAX_SIZE);
}

export function gridZoom(target: HTMLElement, opts: { columns: boolean }): void {
  let timer = 0;
  const onWheel = (ev: WheelEvent) => {
    if (!ev.ctrlKey) return;
    ev.preventDefault();
    const s = store.state.settings;
    const closer = -Math.sign(ev.deltaY);
    const patch: SettingsPatch =
      opts.columns && s.grid_columns >= MIN_COLUMNS
        ? { grid_columns: clamp(s.grid_columns - closer, MIN_COLUMNS, MAX_COLUMNS) }
        : { grid_size: steppedSize(s.grid_size, closer) };
    if (patch.grid_columns === s.grid_columns || patch.grid_size === s.grid_size) return;
    store.previewSettings(patch);
    window.clearTimeout(timer);
    timer = window.setTimeout(() => void store.patchSettings(patch), SAVE_AFTER_MS);
  };
  target.addEventListener("wheel", onWheel, { passive: false });
}

export function gridSlider(key: "grid_size" | "grid_columns", label: string, opts: { disabled?: boolean; onInput?: (value: number) => void } = {}): HTMLInputElement {
  const [min, max, step] = key === "grid_size" ? [MIN_SIZE, MAX_SIZE, GRID_SIZE_STEP] : [MIN_COLUMNS, MAX_COLUMNS, 1];
  const slider = el("input", {
    type: "range",
    class: "slider",
    min: String(min),
    max: String(max),
    step: String(step),
    value: String(store.state.settings[key]),
    disabled: opts.disabled ?? false,
    "aria-label": label,
  }) as HTMLInputElement;
  slider.addEventListener("input", () => {
    const value = Number(slider.value);
    if (opts.onInput) opts.onInput(value);
    else store.previewSettings({ [key]: value });
  });
  slider.addEventListener("change", () => void store.patchSettings({ [key]: Number(slider.value) }));
  return slider;
}
