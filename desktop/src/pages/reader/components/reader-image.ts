import { t } from "../../../i18n";
import { el } from "../../../utils/dom";
import { imageUrl } from "../../../utils/images";
import type { PageLoader } from "../loader/page-loader";
import type { ReaderPage } from "../model/reader-page";
import { failureDetail, failureMessage, type ReaderFailure } from "../reader-failure";
import { sharpPage, type PageView, type SharpPage } from "./sharp-page";

export interface Mounted {
  element: HTMLElement;
  zoomed?: (scale: number) => void;
  dispose: () => void;
}

export interface Held extends Mounted {
  hold: (near: boolean) => void;
}

type MountedImage = Held;

const hasPicture = (image: HTMLImageElement) => image.complete && image.src.startsWith("blob:");

export function readerImage(page: ReaderPage, retry: () => void, view: PageView, held = true): MountedImage {
  let holder: PageLoader | null = null;
  let scale = 1;
  let sharp: { original: HTMLImageElement; page: SharpPage } | null = null;
  const sharpen = () => {
    const image = page.image.value;
    const original = holder && image && page.status.value === "READY" && hasPicture(image) ? image : null;
    if (original === (sharp?.original ?? null)) return;
    sharp?.page.dispose();
    sharp = original && { original, page: sharpPage(box, original, imageUrl(page.url), view, scale) };
  };
  const hold = (near: boolean) => {
    if (near === (holder !== null)) return;
    if (near) {
      holder = page.chapter.pageLoader;
      holder?.holdImage(page);
    } else {
      holder?.releaseImage(page);
      holder = null;
    }
    sharpen();
  };
  const box = el("div", { class: "reader-image-box loading" });
  let spinner: HTMLElement | null = null;
  const draw = () => {
    const image = page.image.value;
    if (image) {
      image.style.setProperty("--natural-width", `${image.naturalWidth}px`);
      image.style.setProperty("--natural-height", `${image.naturalHeight}px`);
      if (image.parentElement !== box) box.replaceChildren(image);
      box.classList.remove("loading");
      return;
    }
    box.classList.add("loading");
    const status = page.status.value;
    if (status === "QUEUE" || status === "WORKING") {
      spinner ??= el("div", { class: "ring waiting", role: "progressbar", "aria-label": t("Loading") });
      if (spinner.parentElement !== box) box.replaceChildren(spinner);
      return;
    }
    const error = page.error.value;
    box.replaceChildren(
      el(
        "div",
        { class: "reader-error" },
        ...(error ? failureView(error) : [el("p", {}, t("This page couldn't be displayed"))]),
        el(
          "button",
          {
            class: "btn btn-tonal",
            onClick: (ev: Event) => {
              ev.stopPropagation();
              retry();
            },
          },
          t("Retry"),
        ),
      ),
    );
  };
  const update = () => {
    draw();
    sharpen();
  };
  const stops = [page.image.subscribe(update), page.status.subscribe(update), page.error.subscribe(update)];
  box.addEventListener("load", sharpen, true);
  update();
  if (held) hold(true);
  return {
    element: box,
    hold,
    zoomed: (next) => {
      scale = next;
      sharp?.page.zoomed(next);
    },
    dispose: () => {
      hold(false);
      for (const stop of stops) stop();
      const image = page.image.value;
      if (image?.parentElement === box) image.remove();
    },
  };
}

export function failureView(failure: ReaderFailure): HTMLElement[] {
  const detail = failureDetail(failure);
  return [el("p", {}, failureMessage(failure)), ...(detail ? [el("p", { class: "muted small reader-error-detail" }, detail)] : [])];
}
