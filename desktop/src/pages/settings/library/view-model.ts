import { SETTING_BOUNDS, type AppSettings, type Category } from "../../../api/bindings";
import { ADAPTIVE_COLUMNS, MAX_COLUMNS } from "../../../components/grid-zoom";
import { ipc } from "../../../api/ipc";
import { N_ } from "../../../i18n";
import { StateFlow } from "../../../utils/state-flow";
import { errorToast } from "../../../components/connection-error";
import type { Choices } from "../../../utils/choices";

const [, DELETE_SLOTS] = SETTING_BOUNDS.delete_after_reading;

export const DELETE_AFTER_READING_CHOICES: Choices<number> = [
  [0, N_("Disabled")],
  [1, N_("Last read chapter")],
  [2, N_("Second to last read chapter")],
  [3, N_("Third to last read chapter")],
  [4, N_("Fourth to last read chapter")],
  [5, N_("Fifth to last read chapter")],
].slice(0, DELETE_SLOTS + 1) as Choices<number>;

export const GRID_COLUMN_CHOICES: Choices<number> = [
  [ADAPTIVE_COLUMNS, N_("Adaptive")],
  ...Array.from({ length: MAX_COLUMNS - ADAPTIVE_COLUMNS }, (_, i): [number, string] => [ADAPTIVE_COLUMNS + i + 1, String(ADAPTIVE_COLUMNS + i + 1)]),
];

export function autoDeleteEnabled(s: AppSettings): boolean {
  return s.delete_after_reading > 0 || s.delete_after_marked_read;
}

export class SettingsLibraryViewModel {
  readonly allCategories = new StateFlow<Category[]>([]);
  private disposed = false;

  constructor() {
    void this.loadCategories();
  }

  get categoriesSize(): number {
    return this.allCategories.value.filter((c) => c.name.toLowerCase() !== "default").length;
  }

  private async loadCategories(): Promise<void> {
    try {
      const categories = await ipc.getCategories();
      if (!this.disposed) this.allCategories.value = categories;
    } catch (err) {
      if (this.disposed) return;
      errorToast(err);
    }
  }

  dispose(): void {
    this.disposed = true;
  }
}
