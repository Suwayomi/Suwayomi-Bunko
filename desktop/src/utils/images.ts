import { IMAGE_BOX_PARAM, IMAGE_EXTERNAL_PATH, IMAGE_FIT_PARAM, IMAGE_SCHEME } from "../api/bindings";
import { store } from "../state/store";
import { el } from "./dom";
import { keepSharp } from "./thumbs";

export function imageUrl(path: string | null | undefined): string {
  if (!path) return "";
  let rel = path;
  if (/^https?:\/\//i.test(rel)) {
    try {
      const url = new URL(rel);
      rel = url.pathname + url.search;
    } catch {
      return "";
    }
  }
  if (!rel.startsWith("/")) rel = `/${rel}`;
  return schemeUrl(rel);
}

function schemeUrl(path: string): string {
  return store.state.platform === "windows" ? `http://${IMAGE_SCHEME}.localhost${path}` : `${IMAGE_SCHEME}://localhost${path}`;
}

export function mangaCoverUrl(m: { thumbnail_url: string | null; thumbnail_url_last_fetched: number }): string {
  if (!m.thumbnail_url) return "";
  const stamp = m.thumbnail_url_last_fetched;
  const versioned = stamp > 0 ? `${m.thumbnail_url}${m.thumbnail_url.includes("?") ? "&" : "?"}v=${stamp}` : m.thumbnail_url;
  return imageUrl(versioned);
}

export function externalImageUrl(url: string | null | undefined): string {
  if (!url || !/^https?:\/\//i.test(url)) return "";
  return schemeUrl(`${IMAGE_EXTERNAL_PATH}?u=${encodeURIComponent(url)}`);
}

export type ImageFit = "cover" | "fill";

export interface PixelSize {
  width: number;
  height: number;
}

export function paintedSize(rect: Pick<DOMRect, "left" | "top" | "right" | "bottom">, dpr = window.devicePixelRatio || 1): PixelSize | null {
  const width = Math.round(rect.right * dpr) - Math.round(rect.left * dpr);
  const height = Math.round(rect.bottom * dpr) - Math.round(rect.top * dpr);
  return width > 0 && height > 0 ? { width, height } : null;
}

export function scaledImageUrl(src: string, size: PixelSize, fit: ImageFit): string {
  return `${src}${src.includes("?") ? "&" : "?"}${IMAGE_BOX_PARAM}=${size.width}x${size.height}&${IMAGE_FIT_PARAM}=${fit}`;
}

interface CoverImageOptions {
  eager?: boolean;
  alt?: string;
  onError?: () => void;
}

export function coverImage(src: string, opts: CoverImageOptions = {}): HTMLImageElement {
  const img = el("img", { class: "cover-img", src: src ? null : "", alt: opts.alt ?? "", decoding: "async", draggable: false });
  img.addEventListener("load", () => img.classList.remove("broken"));
  img.addEventListener("error", opts.onError ?? (() => img.classList.add("broken")));
  if (src) keepSharp(img, { src, eager: opts.eager ?? false, measure: paintedSize, address: (size) => scaledImageUrl(src, size, "cover") });
  return img;
}
