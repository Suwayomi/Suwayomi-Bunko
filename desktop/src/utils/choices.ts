import type { DisplayMode } from "../api/bindings";
import { N_ } from "../i18n";

export type Choices<T> = Array<[T, string]>;

export const DISPLAY_MODES: Choices<DisplayMode> = [
  ["CompactGrid", N_("Compact grid")],
  ["ComfortableGrid", N_("Comfortable grid")],
  ["CoverOnlyGrid", N_("Cover-only grid")],
  ["List", N_("List")],
];
