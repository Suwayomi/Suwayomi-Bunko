export class ReloadQueue<K> {
  private pending = new Set<K>();
  private timer = 0;
  private running = false;
  private stopped = false;

  private readonly delayMs: number;
  private readonly reload: (keys: ReadonlySet<K>) => Promise<void>;
  constructor(
    delayMs: number,
    reload: (keys: ReadonlySet<K>) => Promise<void>,
  ) {
    this.delayMs = delayMs;
    this.reload = reload;
  }

  add(...keys: K[]): void {
    for (const key of keys) this.pending.add(key);
    this.arm();
  }

  stop(): void {
    this.stopped = true;
    window.clearTimeout(this.timer);
    this.timer = 0;
    this.pending.clear();
  }

  private arm(): void {
    if (this.stopped || this.running || this.timer || this.pending.size === 0) return;
    this.timer = window.setTimeout(() => void this.run(), this.delayMs);
  }

  private async run(): Promise<void> {
    this.timer = 0;
    const keys = this.pending;
    this.pending = new Set();
    this.running = true;
    try {
      await this.reload(keys);
    } catch {
    } finally {
      this.running = false;
      this.arm();
    }
  }
}
