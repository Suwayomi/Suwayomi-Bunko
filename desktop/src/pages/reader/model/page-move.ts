import type { MoveTo } from "./move-to";
import type { ReaderItem } from "./reader-item";

export type PageMove = { kind: "direction"; moveTo: MoveTo } | { kind: "page"; page: ReaderItem };
