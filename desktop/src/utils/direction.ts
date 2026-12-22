import type { Direction } from "../api/bindings";

export function isVertical(direction: Direction): boolean {
  return direction === "Down" || direction === "Up";
}

export function axisSign(direction: Direction): 1 | -1 {
  return direction === "Up" || direction === "Left" ? -1 : 1;
}
