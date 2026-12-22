import type { SourcePreference } from "../../../api/bindings";

export type SettingValue = boolean | string | string[] | null;

export function currentValue(p: SourcePreference): SettingValue {
  switch (p.type) {
    case "Switch":
    case "CheckBox":
      return p.current_value ?? p.default;
    case "EditText":
      return p.current_value ?? p.default ?? "";
    case "List":
      return p.current_value ?? p.default ?? "0";
    case "MultiSelectList":
      return p.current_value ?? p.default ?? null;
  }
}

export function withValue(p: SourcePreference, value: SettingValue): SourcePreference {
  switch (p.type) {
    case "Switch":
    case "CheckBox":
      return { ...p, current_value: value as boolean };
    case "EditText":
    case "List":
      return { ...p, current_value: value as string };
    case "MultiSelectList":
      return { ...p, current_value: value as string[] | null };
  }
}

export function title(p: SourcePreference): string {
  return p.title ?? p.summary ?? "No title";
}

export function subtitle(p: SourcePreference): string | null {
  if (p.title == null || p.summary == null) return null;
  const value = currentValue(p);
  let shown: string;
  if (p.type === "List") shown = p.entries[p.entry_values.indexOf(value as string)] ?? String(value);
  else if (Array.isArray(value)) shown = `[${value.join(", ")}]`;
  else shown = String(value);
  return stringFormat(p.summary, shown);
}

function stringFormat(text: string, value: string): string {
  return text.replace(/%(?:1\$)?s|%%/g, (m) => (m === "%%" ? "%" : value));
}

export function options(p: Extract<SourcePreference, { type: "List" | "MultiSelectList" }>): Array<[string, string]> {
  return p.entry_values.map((value, i) => [value, p.entries[i] ?? value]);
}
