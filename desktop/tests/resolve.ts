import { registerHooks } from "node:module";

const TOASTS = new URL("./toasts.ts", import.meta.url).href;

registerHooks({
  resolve(specifier, context, next) {
    if (/\/toast$/.test(specifier)) return next(TOASTS, context);
    if (!specifier.startsWith(".") || /\.[a-z]+$/.test(specifier)) return next(specifier, context);
    try {
      return next(`${specifier}.ts`, context);
    } catch {
      return next(`${specifier}/index.ts`, context);
    }
  },
});
