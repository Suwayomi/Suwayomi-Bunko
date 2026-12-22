type DurationToken = "--dur-short" | "--dur-med" | "--dur-long" | "--dur-zoom" | "--dur-fade";
type EasingToken = "--ease-std" | "--ease-fast-out-slow-in" | "--ease-emph-decel" | "--ease-emph-accel";

const token = (name: string) => getComputedStyle(document.documentElement).getPropertyValue(name).trim();

export function motionMs(name: DurationToken): number {
  const value = token(name);
  const amount = Number.parseFloat(value);
  if (!Number.isFinite(amount)) return 0;
  return value.endsWith("ms") ? amount : value.endsWith("s") ? amount * 1000 : amount;
}

export function easing(name: EasingToken): (t: number) => number {
  const points = /cubic-bezier\(([^)]*)\)/.exec(token(name))?.[1].split(",").map(Number);
  if (points?.length !== 4 || points.some((p) => !Number.isFinite(p))) return (t) => t;
  const [x1, y1, x2, y2] = points;
  const bezier = (a: number, b: number, s: number) => 3 * a * s * (1 - s) ** 2 + 3 * b * s * s * (1 - s) + s ** 3;
  return (t) => {
    let low = 0;
    let high = 1;
    for (let i = 0; i < 20; i++) {
      const mid = (low + high) / 2;
      if (bezier(x1, x2, mid) < t) low = mid;
      else high = mid;
    }
    return bezier(y1, y2, (low + high) / 2);
  };
}
