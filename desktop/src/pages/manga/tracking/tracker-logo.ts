import { el } from "../../../utils/dom";
import { externalImageUrl, imageUrl, coverImage } from "../../../utils/images";

function trackerIconUrl(icon: string): string {
  return /^https?:\/\//i.test(icon) ? externalImageUrl(icon) : imageUrl(icon);
}

export function trackerLogo(icon: string, name: string, size = 48): HTMLElement {
  const box = el("span", { class: "tracker-logo", style: `width:${size}px;height:${size}px;border-radius:${size / 4}px` });
  const fallback = () => box.replaceChildren(el("span", { class: "tracker-logo-text" }, name.slice(0, 2)));
  const src = icon ? trackerIconUrl(icon) : "";
  if (!src) {
    fallback();
    return box;
  }
  box.append(coverImage(src, { eager: true, alt: name, onError: fallback }));
  return box;
}
