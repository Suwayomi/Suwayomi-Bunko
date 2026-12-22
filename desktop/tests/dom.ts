type Handler = (event: object) => void;

class Listeners {
  private readonly all = new Map<string, Array<{ handler: Handler; once: boolean }>>();

  add(type: string, handler: Handler, options?: { once?: boolean }): void {
    this.all.set(type, [...(this.all.get(type) ?? []), { handler, once: options?.once === true }]);
  }

  fire(type: string, event: object = {}): void {
    const due = this.all.get(type) ?? [];
    this.all.set(type, due.filter((listener) => !listener.once));
    for (const { handler } of due) handler(event);
  }
}

let focused: FakeElement | null = null;
let shown = true;
let listeners = new Listeners();

export class FakeElement {
  readonly tag: string;
  children: FakeElement[] = [];
  className = "";
  value = "";
  checked = false;
  disabled = false;
  hidden = false;
  private text: string;
  private edited = false;
  private readonly attributes = new Map<string, string>();
  private readonly listeners = new Listeners();

  constructor(tag: string, text = "") {
    this.tag = tag;
    this.text = text;
  }

  get textContent(): string {
    return this.text + this.children.map((child) => child.textContent).join("");
  }

  set textContent(text: string) {
    this.children = [];
    this.text = text;
  }

  readonly classList = {
    toggle: (name: string, on: boolean) => {
      const others = this.className.split(" ").filter((other) => other !== name);
      this.className = (on ? [...others, name] : others).join(" ");
    },
  };

  setAttribute(name: string, value: string): void {
    this.attributes.set(name, value);
  }

  toggleAttribute(name: string, on: boolean): void {
    if (on) this.attributes.set(name, "");
    else this.attributes.delete(name);
  }

  appendChild(child: FakeElement): void {
    this.children.push(child);
  }

  append(...children: FakeElement[]): void {
    this.children.push(...children);
  }

  replaceChildren(...children: FakeElement[]): void {
    this.children = children;
  }

  querySelectorAll(tags: string): FakeElement[] {
    const wanted = tags.split(", ");
    return this.children.flatMap((child) => [...(wanted.includes(child.tag) ? [child] : []), ...child.querySelectorAll(tags)]);
  }

  addEventListener(type: string, handler: Handler): void {
    this.listeners.add(type, handler);
  }

  control(label: string): FakeElement {
    const found = this.querySelectorAll("input, select, button").find((node) => (node.attributes.get("aria-label") ?? node.textContent) === label);
    if (!found) throw new Error(`"${label}" isn't on the page`);
    return found;
  }

  isFocused(): boolean {
    return focused === this;
  }

  type(text: string): void {
    focused = this;
    this.value = text;
    this.edited = true;
    this.listeners.fire("input");
  }

  toggle(): void {
    this.checked = !this.checked;
    this.listeners.fire("change", { target: this });
  }

  blur(): void {
    if (focused !== this) return;
    focused = null;
    if (this.edited) this.listeners.fire("change", { target: this });
    this.edited = false;
    this.listeners.fire("blur");
  }
}

export function useFakeDom(): void {
  focused = null;
  shown = true;
  listeners = new Listeners();
  Object.defineProperties(document, {
    activeElement: { configurable: true, get: () => focused },
    visibilityState: { configurable: true, get: () => (shown ? "visible" : "hidden") },
  });
  Object.assign(document, {
    addEventListener: (type: string, handler: Handler, options?: { once?: boolean }) => listeners.add(type, handler, options),
    createElement: (tag: string) => new FakeElement(tag),
    createElementNS: (_: string, tag: string) => new FakeElement(tag),
    createTextNode: (text: string) => new FakeElement("#text", text),
  });
}

export function showWindow(on: boolean): void {
  shown = on;
  listeners.fire("visibilitychange");
}
