interface Entry {
  version: string;
  node: Element;
}

const rendered = new WeakMap<Element, Map<string, Entry>>();

export function patchKeyed<T>(
  parent: Element,
  items: readonly T[],
  key: (item: T) => string,
  version: (item: T) => string,
  render: (item: T) => Element,
  sync?: (item: T, node: Element) => void,
): void {
  const before = rendered.get(parent);
  const after = new Map<string, Entry>();
  for (const item of items) {
    const k = key(item);
    const v = version(item);
    const kept = before?.get(k);
    if (kept && kept.version === v) {
      sync?.(item, kept.node);
      after.set(k, kept);
    } else {
      after.set(k, { version: v, node: render(item) });
    }
  }
  for (const [k, entry] of before ?? []) if (after.get(k)?.node !== entry.node) entry.node.remove();
  let i = 0;
  for (const { node } of after.values()) {
    const here = parent.children[i++] ?? null;
    if (here !== node) parent.insertBefore(node, here);
  }
  while (parent.children.length > after.size) parent.lastElementChild?.remove();
  rendered.set(parent, after);
}

export function keyedNode(parent: Element, key: string): Element | undefined {
  return rendered.get(parent)?.get(key)?.node;
}

export function resetKeyed(parent: Element): void {
  rendered.delete(parent);
}
