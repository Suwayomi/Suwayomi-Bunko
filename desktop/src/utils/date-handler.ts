import { uiLocale } from "../i18n";

const two = (n: number) => String(n).padStart(2, "0");

const TOKENS: Record<string, (d: Date) => string> = {
  yyyy: (d) => String(d.getFullYear()),
  yy: (d) => two(d.getFullYear() % 100),
  MM: (d) => two(d.getMonth() + 1),
  dd: (d) => two(d.getDate()),
};

let cached: { key: string; format: (epochMillis: number) => string } | null = null;

export function getDateFormat(pattern: string): (epochMillis: number) => string {
  const key = `${uiLocale()}|${pattern}`;
  if (cached?.key === key) return cached.format;
  let format: (epochMillis: number) => string;
  if (pattern === "") {
    const intl = new Intl.DateTimeFormat(uiLocale(), { dateStyle: "short" });
    format = (ms) => intl.format(new Date(ms));
  } else {
    const parts = pattern.split(/(yyyy|yy|MM|dd)/).filter(Boolean);
    format = (ms) => {
      const date = new Date(ms);
      return parts.map((part) => TOKENS[part]?.(date) ?? part).join("");
    };
  }
  cached = { key, format };
  return format;
}
