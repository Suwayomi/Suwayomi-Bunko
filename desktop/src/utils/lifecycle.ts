type Dispose = () => void;

const owned = new Map<Node, Dispose[]>();

export function whileConnected(node: Node, ...disposers: Array<Dispose | Promise<Dispose>>): void {
  const list = owned.get(node) ?? [];
  for (const d of disposers) list.push(typeof d === "function" ? d : later(d));
  owned.set(node, list);
}

export function onWindow<K extends keyof WindowEventMap>(type: K, handler: (ev: WindowEventMap[K]) => void, capture = false): Dispose {
  window.addEventListener(type, handler, capture);
  return () => window.removeEventListener(type, handler, capture);
}

function later(pending: Promise<Dispose>): Dispose {
  let dispose: Dispose | null = null;
  let disposed = false;
  void pending.then((fn) => (disposed ? fn() : (dispose = fn)));
  return () => {
    disposed = true;
    dispose?.();
  };
}

export function sweep(): void {
  for (const [node, list] of owned) {
    if (node.isConnected) continue;
    owned.delete(node);
    for (const dispose of list) dispose();
  }
}

