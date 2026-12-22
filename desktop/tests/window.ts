const listen = () => undefined;

Object.assign(globalThis, {
  window: globalThis,
  document: { getElementById: () => null },
  addEventListener: listen,
  requestAnimationFrame: (draw: () => void) => setImmediate(draw),
  matchMedia: () => ({ matches: false, addEventListener: listen }),
});
