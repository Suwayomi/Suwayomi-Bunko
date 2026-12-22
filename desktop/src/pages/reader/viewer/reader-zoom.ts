import { easing, motionMs } from "../../../utils/motion";
import { pointerGestures, type TouchGesture, type ZoomOptions } from "./gestures";

const MAX_ZOOM = 4;
const ZOOM_SNAP = 0.01;
const DOUBLE_TAP_ZOOM = 2.2;
const EDGE_EPSILON = 1;
const VELOCITY_WINDOW_MS = 100;
const VELOCITY_SAMPLES = 32;
const WHEEL_LINE_PX = 40;

export interface Swipe {
  move: (along: number) => void;
  end: (along: number, velocity: number) => void;
}

interface PagerZoomOptions extends ZoomOptions {
  axis: "x" | "y";
  swipe: Swipe;
  onMove: (scale: number, movingMs: number) => void;
}

const wheelUnit = (ev: WheelEvent, page: number) =>
  ev.deltaMode === WheelEvent.DOM_DELTA_LINE ? WHEEL_LINE_PX : ev.deltaMode === WheelEvent.DOM_DELTA_PAGE ? page : 1;

const clampZoom = (target: number, from: number) => {
  const next = Math.min(Math.max(target, 1), MAX_ZOOM);
  return next < from && next - 1 < ZOOM_SNAP ? 1 : next;
};

export interface PageZoom {
  zoomed: () => boolean;
  canScroll: (dx: number, dy: number) => boolean;
  dispose: () => void;
}

export function readerZoom(box: HTMLElement, content: HTMLElement, opts: PagerZoomOptions): PageZoom {
  let scale = 1;
  let x = 0;
  let y = 0;
  let intent: "undecided" | "pan" | "swipe" = "undecided";
  let samples: Array<{ at: number; along: number }> = [];

  const clamp = () => {
    const maxX = (box.clientWidth * (scale - 1)) / 2;
    const maxY = (box.clientHeight * (scale - 1)) / 2;
    x = Math.min(Math.max(x, -maxX), maxX);
    y = Math.min(Math.max(y, -maxY), maxY);
  };
  const apply = (animate = false) => {
    clamp();
    content.style.transition = animate ? "transform var(--dur-zoom) var(--ease-fast-out-slow-in)" : "";
    content.style.transform = scale === 1 ? "" : `translate(${x}px, ${y}px) scale(${scale})`;
    box.classList.toggle("zoomed", scale > 1);
    opts.onMove(scale, animate ? motionMs("--dur-zoom") : 0);
  };
  const scaleAt = (target: number, clientX: number, clientY: number) => {
    const rect = box.getBoundingClientRect();
    const px = clientX - rect.left - rect.width / 2;
    const py = clientY - rect.top - rect.height / 2;
    const next = clampZoom(target, scale);
    x = px - ((px - x) * next) / scale;
    y = py - ((py - y) * next) / scale;
    scale = next;
    if (scale === 1) x = y = 0;
    clamp();
  };
  const zoomAt = (target: number, clientX: number, clientY: number, animate: boolean) => {
    scaleAt(target, clientX, clientY);
    apply(animate);
  };
  const panBy = (dx: number, dy: number) => {
    x += dx;
    y += dy;
    apply();
  };

  const alongOf = (dx: number, dy: number) => (opts.axis === "x" ? dx : dy);
  const atEdge = (dx: number, dy: number) => {
    const along = alongOf(dx, dy);
    const across = opts.axis === "x" ? dy : dx;
    if (Math.abs(along) < Math.abs(across)) return false;
    const max = ((opts.axis === "x" ? box.clientWidth : box.clientHeight) * (scale - 1)) / 2;
    const position = opts.axis === "x" ? x : y;
    return along < 0 ? position <= -max + EDGE_EPSILON : position >= max - EDGE_EPSILON;
  };
  const canScroll = (dx: number, dy: number) =>
    Math.abs(dy) >= Math.abs(dx)
      ? dy < 0
        ? box.scrollTop > 0
        : box.scrollTop + box.clientHeight < box.scrollHeight - EDGE_EPSILON
      : dx < 0
        ? box.scrollLeft > 0
        : box.scrollLeft + box.clientWidth < box.scrollWidth - EDGE_EPSILON;
  const decide = (gesture: TouchGesture, dx: number, dy: number) => {
    if (gesture.multi) return "pan";
    if (scale > 1) return atEdge(dx, dy) ? "swipe" : "pan";
    return canScroll(-dx, -dy) ? "pan" : "swipe";
  };
  const velocity = (at: number) => {
    const recent = samples.filter((s) => at - s.at <= VELOCITY_WINDOW_MS);
    if (recent.length < 2) return 0;
    const first = recent[0];
    const last = recent[recent.length - 1];
    return last.at > first.at ? ((last.along - first.along) * 1000) / (last.at - first.at) : 0;
  };

  const onWheel = (ev: WheelEvent) => {
    if (scale === 1) return;
    const unit = wheelUnit(ev, box.clientHeight);
    const sideways = ev.shiftKey && ev.deltaX === 0;
    const dx = (sideways ? ev.deltaY : ev.deltaX) * unit;
    const dy = sideways ? 0 : ev.deltaY * unit;
    const [beforeX, beforeY] = [x, y];
    if (Math.abs(dy) >= Math.abs(dx)) y -= dy;
    else x -= dx;
    apply();
    if (x === beforeX && y === beforeY) return;
    ev.preventDefault();
    ev.stopPropagation();
  };

  const stopGestures = pointerGestures(box, {
    onTap: opts.onTap,
    onLongPress: opts.onLongPress,
    zoomed: () => scale > 1,
    onPress: () => (content.style.transition = ""),
    onDoubleTap: (clientX, clientY) => zoomAt(scale > 1 ? 1 : DOUBLE_TAP_ZOOM, clientX, clientY, true),
    onWheelZoom: (factor, clientX, clientY) => zoomAt(scale * factor, clientX, clientY, false),
    onWheel,
    onMouseDrag: panBy,
    onPinch: (pinch) => {
      scaleAt(scale * pinch.ratio, pinch.x, pinch.y);
      panBy(pinch.dx, pinch.dy);
    },
    onTouchDown: (gesture) => {
      if (gesture?.multi && intent === "swipe") opts.swipe.end(0, 0);
      if (!gesture || gesture.multi) intent = "pan";
      else if (!gesture.moved) {
        intent = "undecided";
        samples = [];
      }
    },
    onTouchDrag: (ev, step, gesture) => {
      const dx = ev.clientX - gesture.downX;
      const dy = ev.clientY - gesture.downY;
      if (intent === "undecided") intent = decide(gesture, dx, dy);
      if (intent === "swipe") {
        samples.push({ at: ev.timeStamp, along: alongOf(dx, dy) });
        if (samples.length > VELOCITY_SAMPLES) samples.shift();
        opts.swipe.move(alongOf(dx, dy));
      } else if (scale > 1) {
        panBy(step.dx, step.dy);
      } else {
        box.scrollBy({ left: -step.dx, top: -step.dy, behavior: "instant" } as ScrollToOptions);
      }
    },
    onTouchEnd: (ev, gesture) => {
      const swiped = intent === "swipe";
      intent = "undecided";
      if (!swiped) return false;
      if (ev.type === "pointerup") opts.swipe.end(alongOf(ev.clientX - gesture.downX, ev.clientY - gesture.downY), velocity(ev.timeStamp));
      else opts.swipe.end(0, 0);
      return true;
    },
  });

  return {
    zoomed: () => scale > 1,
    canScroll,
    dispose: () => {
      stopGestures();
      content.style.transition = "";
      content.style.transform = "";
      box.classList.remove("zoomed");
      if (scale !== 1) opts.onMove(1, 0);
    },
  };
}

interface StripZoomOptions extends ZoomOptions {
  layout: (zoom: number, clientX: number, clientY: number) => void;
}

interface StripZoom {
  zoom: () => number;
  dispose: () => void;
}

export function stripZoom(root: HTMLElement, opts: StripZoomOptions): StripZoom {
  let zoom = 1;
  let animation = 0;

  const set = (target: number, clientX: number, clientY: number) => {
    const next = clampZoom(target, zoom);
    if (next === zoom) return;
    zoom = next;
    opts.layout(zoom, clientX, clientY);
  };
  const stopAnimation = () => {
    if (animation) cancelAnimationFrame(animation);
    animation = 0;
  };
  const animateTo = (target: number, clientX: number, clientY: number) => {
    stopAnimation();
    const duration = motionMs("--dur-zoom");
    if (duration === 0) return set(target, clientX, clientY);
    const ease = easing("--ease-fast-out-slow-in");
    const from = zoom;
    const startedAt = performance.now();
    const step = (now: number) => {
      const t = Math.min((now - startedAt) / duration, 1);
      set(t === 1 ? target : from + (target - from) * ease(t), clientX, clientY);
      animation = t === 1 ? 0 : requestAnimationFrame(step);
    };
    animation = requestAnimationFrame(step);
  };
  const scroll = (left: number, top: number) => root.scrollBy({ left, top, behavior: "instant" } as ScrollToOptions);
  const onScrollbar = (ev: PointerEvent) => {
    const rect = root.getBoundingClientRect();
    return ev.clientX - rect.left >= root.clientWidth || ev.clientY - rect.top >= root.clientHeight;
  };
  const onWheel = (ev: WheelEvent) => {
    if (!ev.shiftKey || ev.deltaX !== 0 || ev.deltaY === 0) return;
    const before = root.scrollLeft;
    scroll(ev.deltaY * wheelUnit(ev, root.clientWidth), 0);
    if (root.scrollLeft !== before) ev.preventDefault();
  };

  const stopGestures = pointerGestures(root, {
    onTap: opts.onTap,
    onLongPress: opts.onLongPress,
    zoomed: () => zoom > 1,
    onPress: stopAnimation,
    onDoubleTap: (clientX, clientY) => animateTo(zoom > 1 ? 1 : DOUBLE_TAP_ZOOM, clientX, clientY),
    onWheelZoom: (factor, clientX, clientY) => {
      stopAnimation();
      set(zoom * factor, clientX, clientY);
    },
    onWheel,
    onMouseDrag: (dx, dy) => scroll(-dx, -dy),
    onPinch: (pinch) => {
      set(zoom * pinch.ratio, pinch.x, pinch.y);
      scroll(-pinch.dx, -pinch.dy);
    },
    mayDrag: (ev) => !onScrollbar(ev),
  });

  return {
    zoom: () => zoom,
    dispose: () => {
      stopAnimation();
      stopGestures();
    },
  };
}
