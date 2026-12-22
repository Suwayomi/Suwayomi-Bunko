import type { Direction, ImageSaveTarget, ImageScale, NavigationMode, ReaderBackground, ReaderModeSettings, ReaderModeValues, TappingInvertMode } from "../../../api/bindings";
import { ipc } from "../../../api/ipc";
import { N_ } from "../../../i18n";
import { store } from "../../../state/store";
import { isVertical } from "../../../utils/direction";
import { StateFlow } from "../../../utils/state-flow";
import type { Choices } from "../../../utils/choices";

export const BACKGROUND_CHOICES: Choices<ReaderBackground> = [
  ["Black", N_("Black")],
  ["Gray", N_("Gray")],
  ["White", N_("White")],
  ["System", N_("Automatic")],
];

export const TAPPING_INVERT_CHOICES: Choices<TappingInvertMode> = [
  ["NONE", N_("None")],
  ["HORIZONTAL", N_("Horizontal")],
  ["VERTICAL", N_("Vertical")],
  ["BOTH", N_("Both")],
];

export const IMAGE_SAVE_TARGET_CHOICES: Choices<ImageSaveTarget> = [
  ["Ask", N_("Ask every time")],
  ["Phone", N_("This computer")],
  ["Server", N_("Server")],
];

export const DIRECTION_CHOICES: Choices<Direction> = [
  ["Down", N_("Up to down")],
  ["Left", N_("Right to left")],
  ["Right", N_("Left to right")],
  ["Up", N_("Down to up")],
];

export const IMAGE_SCALE_CHOICES: Choices<ImageScale> = [
  ["FitScreen", N_("Fit Screen")],
  ["Stretch", N_("Stretch")],
  ["FitWidth", N_("Fit to width")],
  ["FitHeight", N_("Fit to height")],
  ["OriginalSize", N_("Original size")],
  ["SmartFit", N_("Smart fit")],
];

export const NAVIGATION_MODE_CHOICES: Choices<NavigationMode> = [
  ["Disabled", N_("Disabled")],
  ["LNavigation", N_("L-shaped")],
  ["KindlishNavigation", N_("Kindle-ish")],
  ["EdgeNavigation", N_("Edge")],
  ["RightAndLeftNavigation", N_("Right and left")],
];

export const PADDING_CHOICES = [0, 8, 16, 32];

export function maxSizeChoices(direction: Direction): number[] {
  return isVertical(direction) ? [0, 500, 700, 900] : [0, 700, 900, 1100];
}

export class SettingsReaderViewModel {
  readonly modeSettings = new StateFlow<ReaderModeSettings[]>([]);
  readonly imageSaveFolder = new StateFlow<string | null>(null);
  private readonly resolved = new Map<string, { values: ReaderModeValues | undefined; settings: ReaderModeSettings }>();
  private disposed = false;
  private resolving = 0;

  constructor() {
    void this.resolveModes();
    void this.resolveImageSaveFolder();
  }

  dispose(): void {
    this.disposed = true;
  }

  setModeValue<K extends keyof ReaderModeValues>(mode: string, key: K, value: NonNullable<ReaderModeValues[K]>): void {
    const all = store.state.settings.reader_mode_preferences;
    void store.patchSettings({ reader_mode_preferences: { ...all, [mode]: { ...(all[mode] ?? {}), [key]: value } } });
  }

  setImageSaveFolder(folder: string): void {
    void store.patchSettings({ reader_image_save_folder: folder });
    void this.resolveImageSaveFolder();
  }

  async resolveModes(): Promise<void> {
    const ticket = ++this.resolving;
    const { reader_modes: modes, reader_mode_preferences: values } = store.state.settings;
    const settings = await Promise.all(
      modes.map(async (mode) => {
        const known = this.resolved.get(mode);
        if (known && known.values === values[mode]) return known.settings;
        const resolved = await ipc.readerModeSettings(mode, values[mode] ?? null);
        this.resolved.set(mode, { values: values[mode], settings: resolved });
        return resolved;
      }),
    );
    if (!this.disposed && ticket === this.resolving) this.modeSettings.value = settings;
  }

  private async resolveImageSaveFolder(): Promise<void> {
    const folder = await ipc.imageSaveFolder().catch(() => null);
    if (!this.disposed) this.imageSaveFolder.value = folder;
  }
}
