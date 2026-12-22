export class StateFlow<T> {
  private readonly listeners = new Set<(value: T) => void>();

  private current: T;
  constructor(current: T) {
    this.current = current;
  }

  get value(): T {
    return this.current;
  }

  set value(next: T) {
    if (Object.is(next, this.current)) return;
    this.current = next;
    for (const listener of [...this.listeners]) listener(next);
  }

  update(change: (value: T) => T): void {
    this.value = change(this.current);
  }

  subscribe(listener: (value: T) => void): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  collect(listener: (value: T) => void): () => void {
    listener(this.current);
    return this.subscribe(listener);
  }
}

export class Mutex {
  private tail: Promise<unknown> = Promise.resolve();

  withLock<T>(block: () => Promise<T>): Promise<T> {
    const run = this.tail.then(block, block);
    this.tail = run.catch(() => undefined);
    return run;
  }
}
