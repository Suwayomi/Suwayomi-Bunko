export class FrameBatch<P extends string> {
  private dirty = new Set<P>();
  private frame = 0;

  private readonly draw: (parts: ReadonlySet<P>) => void;
  constructor(draw: (parts: ReadonlySet<P>) => void) {
    this.draw = draw;
  }

  mark(...parts: P[]): void {
    for (const part of parts) this.dirty.add(part);
    if (!this.frame && this.dirty.size > 0) this.frame = requestAnimationFrame(() => this.flush());
  }

  flush(): void {
    cancelAnimationFrame(this.frame);
    this.frame = 0;
    if (this.dirty.size === 0) return;
    const parts = this.dirty;
    this.dirty = new Set();
    this.draw(parts);
  }

  cancel(): void {
    cancelAnimationFrame(this.frame);
    this.frame = 0;
    this.dirty.clear();
  }
}
