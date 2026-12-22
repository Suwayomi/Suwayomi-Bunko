import { ipc } from "../../../api/ipc";
import { el } from "../../../utils/dom";

const MARKERS: Array<[string, string]> = [
  ["***", "strong em"],
  ["**", "strong"],
  ["__", "strong"],
  ["~~", "s"],
  ["*", "em"],
];

const ESCAPABLE = "\\`*_{}[]()#+-.!~>|";
const HEADING = /^#{1,6}\s+(.+?)\s*#*$/;
const BULLET = /^[-*+•]\s+(.+)$/;
const RULE = /^([-*_])(\s*\1){2,}$/;
const MARKDOWN_LINK = /^\[([^\]]*)]\((https?:\/\/(?:[^()\s]|\([^()\s]*\))+)\)/;
const BARE_URL = /^https?:\/\/[^\s<>"]+/;
const BREAK = /<br\s*\/?>/gi;
const BLOCK_END = /<\/(p|div|li|h[1-6])>/gi;
const ANCHOR = /<a\s[^<>]*?href\s*=\s*["'](https?:\/\/[^"']+)["'][^<>]*>([\s\S]*?)<\/a>/gi;
const TAG = /<\/?[a-zA-Z][^<>]*>/g;
const ENTITY = /&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);/g;
const BLANK_RUN = /\n[ \t]*(\n[ \t]*)+/g;
const TRAILING_PUNCTUATION = ".,;:!?";
const NAMED_ENTITIES: Record<string, string> = {
  amp: "&",
  lt: "<",
  gt: ">",
  quot: '"',
  apos: "'",
  nbsp: " ",
  mdash: "—",
  ndash: "–",
  hellip: "…",
  rsquo: "’",
  lsquo: "‘",
  rdquo: "”",
  ldquo: "“",
};

function codePoint(value: number): string | null {
  try {
    return String.fromCodePoint(value);
  } catch {
    return null;
  }
}

function decodeEntities(text: string): string {
  return text.replace(ENTITY, (match, name: string) => {
    if (/^#x/i.test(name)) return codePoint(parseInt(name.slice(2), 16)) ?? match;
    if (name.startsWith("#")) return codePoint(parseInt(name.slice(1), 10)) ?? match;
    return NAMED_ENTITIES[name.toLowerCase()] ?? match;
  });
}

function normalize(raw: string): string {
  return decodeEntities(
    raw
      .replace(/\r\n/g, "\n")
      .replace(BREAK, "\n")
      .replace(BLOCK_END, "\n")
      .replace(ANCHOR, (_, href: string, label: string) => `[${label.replace(TAG, "")}](${href})`)
      .replace(TAG, ""),
  )
    .split("\n")
    .filter((line) => !RULE.test(line.trim()))
    .join("\n")
    .replace(BLANK_RUN, "\n\n")
    .trim();
}

function trimUrl(raw: string): string {
  let url = raw;
  while (url) {
    const end = url[url.length - 1];
    const unbalanced = end === ")" && url.split(")").length > url.split("(").length;
    if (TRAILING_PUNCTUATION.includes(end) || unbalanced) url = url.slice(0, -1);
    else return url;
  }
  return url;
}

function link(url: string, ...children: Node[]): HTMLElement {
  return el(
    "a",
    {
      href: url,
      onClick: (ev: MouseEvent) => {
        ev.preventDefault();
        void ipc.openUrl(url);
      },
    },
    ...children,
  );
}

function linkify(text: string, out: Node[]): void {
  let plain = "";
  for (let i = 0; i < text.length; ) {
    const bare = text[i] === "h" ? BARE_URL.exec(text.slice(i)) : null;
    if (bare) {
      const url = trimUrl(bare[0]);
      if (plain) out.push(document.createTextNode(plain));
      plain = "";
      out.push(link(url, document.createTextNode(url)));
      i += url.length;
      continue;
    }
    plain += text[i++];
  }
  if (plain) out.push(document.createTextNode(plain));
}

function inline(text: string): Node[] {
  const out: Node[] = [];
  let plain = "";
  const flush = () => {
    if (plain) linkify(plain, out);
    plain = "";
  };
  for (let i = 0; i < text.length; ) {
    const c = text[i];
    if (c === "\\" && i + 1 < text.length && ESCAPABLE.includes(text[i + 1])) {
      plain += text[i + 1];
      i += 2;
      continue;
    }
    const bare = c === "h" ? BARE_URL.exec(text.slice(i)) : null;
    if (bare) {
      plain += bare[0];
      i += bare[0].length;
      continue;
    }
    const md = c === "[" ? MARKDOWN_LINK.exec(text.slice(i)) : null;
    if (md) {
      flush();
      out.push(link(md[2], ...inline(md[1] || md[2])));
      i += md[0].length;
      continue;
    }
    const marker = MARKERS.find(([token]) => text.startsWith(token, i));
    if (marker) {
      const [token, tags] = marker;
      const close = text.indexOf(token, i + token.length);
      const inner = close > i + token.length ? text.slice(i + token.length, close) : null;
      if (inner && !/^\s/.test(inner) && !/\s$/.test(inner)) {
        flush();
        const [outer, nested] = tags.split(" ");
        const node = el(outer, {}, ...(nested ? [el(nested, {}, ...inline(inner))] : inline(inner)));
        out.push(node);
        i = close + token.length;
        continue;
      }
    }
    plain += c;
    i++;
  }
  flush();
  return out;
}

export function parseDescription(raw: string, compact = false): HTMLElement {
  const lines = normalize(raw).split("\n");
  const shown = compact ? lines.filter((l) => l.trim() !== "") : lines;
  const root = el("div", { class: "description" });
  shown.forEach((line, index) => {
    if (index > 0) root.append(document.createTextNode("\n"));
    const trimmed = line.trim();
    const heading = HEADING.exec(trimmed);
    const bullet = BULLET.exec(trimmed);
    if (heading) root.append(el("strong", {}, ...inline(heading[1])));
    else if (bullet) root.append(document.createTextNode("•  "), ...inline(bullet[1]));
    else if (trimmed.startsWith(">")) root.append(...inline(trimmed.slice(1).trimStart()));
    else root.append(...inline(line.trimEnd()));
  });
  return root;
}
