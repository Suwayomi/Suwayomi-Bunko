import type { NavigationMode, TappingInvertMode } from "../../../api/bindings";
import type { Navigation } from "../model/navigation";

type Rect = { readonly left: number; readonly top: number; readonly right: number; readonly bottom: number };

type Region = { readonly rect: Rect; readonly type: Navigation };

const rect = (left: number, top: number, right: number, bottom: number): Rect => ({ left, top, right, bottom });

const contains = (r: Rect, x: number, y: number) => x >= r.left && x <= r.right && y >= r.top && y <= r.bottom;

function invert(r: Rect, mode: TappingInvertMode): Rect {
  const horizontal = mode === "HORIZONTAL" || mode === "BOTH";
  const vertical = mode === "VERTICAL" || mode === "BOTH";
  if (horizontal && vertical) return rect(100 - r.right, 100 - r.bottom, 100 - r.left, 100 - r.top);
  if (vertical) return rect(r.left, 100 - r.bottom, r.right, 100 - r.top);
  if (horizontal) return rect(100 - r.right, r.top, 100 - r.left, r.bottom);
  return r;
}

const RIGHT_AND_LEFT: readonly Region[] = [
  { rect: rect(0, 0, 33, 100), type: "LEFT" },
  { rect: rect(66, 0, 100, 100), type: "RIGHT" },
];

const KINDLISH: readonly Region[] = [
  { rect: rect(33, 33, 100, 100), type: "NEXT" },
  { rect: rect(0, 33, 33, 100), type: "PREV" },
];

const L_SHAPED: readonly Region[] = [
  { rect: rect(0, 34, 33, 66), type: "PREV" },
  { rect: rect(0, 0, 100, 33), type: "PREV" },
  { rect: rect(67, 34, 100, 66), type: "NEXT" },
  { rect: rect(0, 67, 100, 100), type: "NEXT" },
];

const EDGE: readonly Region[] = [
  { rect: rect(0, 0, 33, 100), type: "NEXT" },
  { rect: rect(33, 66, 66, 100), type: "PREV" },
  { rect: rect(66, 0, 100, 100), type: "NEXT" },
];

const LAYOUTS: Record<NavigationMode, readonly Region[] | null> = {
  Disabled: null,
  RightAndLeftNavigation: RIGHT_AND_LEFT,
  KindlishNavigation: KINDLISH,
  LNavigation: L_SHAPED,
  EdgeNavigation: EDGE,
};

export class ViewerNavigation {
  readonly regions: readonly Region[];

  constructor(layout: readonly Region[], invertMode: TappingInvertMode) {
    this.regions = invertMode === "NONE" ? layout : layout.map((r) => ({ ...r, rect: invert(r.rect, invertMode) }));
  }

  static of(mode: NavigationMode, invertMode: TappingInvertMode): ViewerNavigation | null {
    const layout = LAYOUTS[mode];
    return layout ? new ViewerNavigation(layout, invertMode) : null;
  }

  getAction(x: number, y: number, width: number, height: number): Navigation {
    const realX = Math.trunc(x / (width * 0.01));
    const realY = Math.trunc(y / (height * 0.01));
    return this.regions.find((r) => contains(r.rect, realX, realY))?.type ?? "MENU";
  }
}
