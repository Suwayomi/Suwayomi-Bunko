const DOUBLE_TAP_TIMEOUT_MS = 250;
const DOUBLE_TAP_SLOP = 64;
const DRAG_SLOP = 6;
const TOUCH_SLOP = 8;
const LONG_PRESS_MS = 500;
const CONTEXT_MENU_AFTER_TOUCH_MS = 800;
const WHEEL_ZOOM_RATE = 0.002;

export interface ZoomOptions {
  onTap: (x: number, y: number, width: number, height: number) => void;
  onLongPress: () => void;
}

function tapGestures(box: HTMLElement, onTap: ZoomOptions["onTap"], onDoubleTap: (clientX: number, clientY: number) => void) {
  let pendingTap: { x: number; y: number; timer: number } | null = null;
  const flushPendingTap = () => {
    if (!pendingTap) return;
    window.clearTimeout(pendingTap.timer);
    const rect = box.getBoundingClientRect();
    const tap = pendingTap;
    pendingTap = null;
    onTap(tap.x - rect.left, tap.y - rect.top, rect.width, rect.height);
  };
  return {
    up: (ev: PointerEvent) => {
      if (pendingTap && Math.hypot(ev.clientX - pendingTap.x, ev.clientY - pendingTap.y) < DOUBLE_TAP_SLOP) {
        window.clearTimeout(pendingTap.timer);
        pendingTap = null;
        onDoubleTap(ev.clientX, ev.clientY);
        return;
      }
      flushPendingTap();
      pendingTap = { x: ev.clientX, y: ev.clientY, timer: window.setTimeout(flushPendingTap, DOUBLE_TAP_TIMEOUT_MS) };
    },
    dispose: () => {
      if (pendingTap) window.clearTimeout(pendingTap.timer);
    },
  };
}

const onControl = (ev: PointerEvent) => ev.target instanceof Element && ev.target.closest("button, a, input, select, textarea, label") !== null;

const isTouch = (ev: PointerEvent) => ev.pointerType === "touch" || ev.pointerType === "pen";

export interface TouchGesture {
  downX: number;
  downY: number;
  moved: boolean;
  multi: boolean;
  longPressed: boolean;
  timer: number;
}

interface Pinch {
  ratio: number;
  x: number;
  y: number;
  dx: number;
  dy: number;
}

interface TouchStep {
  dx: number;
  dy: number;
  pinch: Pinch | null;
}

function touchGestures(onLongPress: () => void) {
  const pointers = new Map<number, { x: number; y: number }>();
  let gesture: TouchGesture | null = null;
  let spread: { distance: number; x: number; y: number } | null = null;
  let quietUntil = 0;
  const measure = () => {
    const [a, b] = [...pointers.values()];
    return { distance: Math.hypot(a.x - b.x, a.y - b.y), x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 };
  };
  const stop = () => {
    if (gesture) window.clearTimeout(gesture.timer);
  };
  return {
    gesture: () => gesture,
    down: (ev: PointerEvent) => {
      pointers.set(ev.pointerId, { x: ev.clientX, y: ev.clientY });
      quietUntil = Number.POSITIVE_INFINITY;
      if (pointers.size === 1) {
        stop();
        const started: TouchGesture = { downX: ev.clientX, downY: ev.clientY, moved: false, multi: false, longPressed: false, timer: 0 };
        started.timer = window.setTimeout(() => {
          if (started.moved || started.multi) return;
          started.longPressed = true;
          onLongPress();
        }, LONG_PRESS_MS);
        gesture = started;
      } else if (gesture) {
        gesture.multi = true;
        stop();
        spread = measure();
      }
    },
    move: (ev: PointerEvent): TouchStep | null => {
      const before = pointers.get(ev.pointerId);
      if (!before || !gesture) return null;
      pointers.set(ev.pointerId, { x: ev.clientX, y: ev.clientY });
      const step: TouchStep = { dx: ev.clientX - before.x, dy: ev.clientY - before.y, pinch: null };
      if (pointers.size >= 2) {
        const now = measure();
        const was = spread ?? now;
        spread = now;
        step.pinch = { ratio: was.distance > 0 ? now.distance / was.distance : 1, x: now.x, y: now.y, dx: now.x - was.x, dy: now.y - was.y };
      } else if (!gesture.moved && Math.hypot(ev.clientX - gesture.downX, ev.clientY - gesture.downY) > TOUCH_SLOP) {
        gesture.moved = true;
        stop();
      }
      return step;
    },
    up: (ev: PointerEvent): TouchGesture | null => {
      if (!pointers.delete(ev.pointerId)) return null;
      spread = pointers.size >= 2 ? measure() : null;
      if (pointers.size > 0 || !gesture) return null;
      const ended = gesture;
      stop();
      gesture = null;
      quietUntil = performance.now() + CONTEXT_MENU_AFTER_TOUCH_MS;
      return ended;
    },
    quiet: () => performance.now() < quietUntil,
    dispose: stop,
  };
}

const tapped = (ev: PointerEvent, gesture: TouchGesture | null) =>
  gesture !== null && ev.type === "pointerup" && !gesture.moved && !gesture.multi && !gesture.longPressed;

interface GestureHooks extends ZoomOptions {
  zoomed: () => boolean;
  onPress: () => void;
  onDoubleTap: (clientX: number, clientY: number) => void;
  onWheelZoom: (factor: number, clientX: number, clientY: number) => void;
  onWheel: (ev: WheelEvent) => void;
  onMouseDrag: (dx: number, dy: number) => void;
  onPinch: (pinch: Pinch) => void;
  mayDrag?: (ev: PointerEvent) => boolean;
  onTouchDown?: (gesture: TouchGesture | null) => void;
  onTouchDrag?: (ev: PointerEvent, step: TouchStep, gesture: TouchGesture) => void;
  onTouchEnd?: (ev: PointerEvent, gesture: TouchGesture) => boolean;
}

export function pointerGestures(target: HTMLElement, hooks: GestureHooks): () => void {
  const taps = tapGestures(target, hooks.onTap, hooks.onDoubleTap);
  const touches = touchGestures(hooks.onLongPress);
  let drag: { startX: number; startY: number; x: number; y: number; moved: boolean; captured: boolean } | null = null;
  const listeners = new AbortController();
  const on = <K extends keyof HTMLElementEventMap>(type: K, listener: (ev: HTMLElementEventMap[K]) => void, options: AddEventListenerOptions = {}) =>
    target.addEventListener(type, listener, { ...options, signal: listeners.signal });

  const endTouch = (ev: PointerEvent) => {
    const gesture = touches.up(ev);
    if (!gesture || hooks.onTouchEnd?.(ev, gesture)) return;
    if (tapped(ev, gesture)) taps.up(ev);
  };

  on("pointerdown", (ev) => {
    if (onControl(ev)) {
      drag = null;
      return;
    }
    if (isTouch(ev)) {
      hooks.onPress();
      touches.down(ev);
      hooks.onTouchDown?.(touches.gesture());
      return;
    }
    const mayDrag = ev.button === 0 && (hooks.mayDrag?.(ev) ?? true);
    drag = mayDrag ? { startX: ev.clientX, startY: ev.clientY, x: ev.clientX, y: ev.clientY, moved: false, captured: false } : null;
    if (drag) hooks.onPress();
  });
  on("pointermove", (ev) => {
    if (isTouch(ev)) {
      const step = touches.move(ev);
      const gesture = touches.gesture();
      if (!step || !gesture) return;
      if (step.pinch) hooks.onPinch(step.pinch);
      else if (gesture.moved) hooks.onTouchDrag?.(ev, step, gesture);
      return;
    }
    if (!drag) return;
    if (!drag.moved && Math.hypot(ev.clientX - drag.startX, ev.clientY - drag.startY) < DRAG_SLOP) return;
    drag.moved = true;
    if (hooks.zoomed()) {
      if (!drag.captured) target.setPointerCapture(ev.pointerId);
      drag.captured = true;
      hooks.onMouseDrag(ev.clientX - drag.x, ev.clientY - drag.y);
    }
    drag.x = ev.clientX;
    drag.y = ev.clientY;
  });
  on("pointerup", (ev) => {
    if (isTouch(ev)) return endTouch(ev);
    const clicked = drag !== null && !drag.moved;
    drag = null;
    if (ev.button === 0 && clicked) taps.up(ev);
  });
  on("pointercancel", (ev) => {
    if (isTouch(ev)) endTouch(ev);
    else drag = null;
  });
  on(
    "wheel",
    (ev) => {
      if (!ev.ctrlKey) return hooks.onWheel(ev);
      ev.preventDefault();
      ev.stopPropagation();
      hooks.onWheelZoom(Math.exp(-ev.deltaY * WHEEL_ZOOM_RATE), ev.clientX, ev.clientY);
    },
    { passive: false },
  );
  on("contextmenu", (ev) => {
    ev.preventDefault();
    if (!touches.quiet()) hooks.onLongPress();
  });
  return () => {
    listeners.abort();
    taps.dispose();
    touches.dispose();
  };
}

