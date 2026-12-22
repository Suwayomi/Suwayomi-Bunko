import type { DownloadChapter } from "../../api/bindings";
import { ipc } from "../../api/ipc";
import { downloadService } from "../../state/download-service";
import { errorToast } from "../../components/connection-error";


export class DownloadsScreenViewModel {
  readonly state = downloadService;

  start(): void {
    ipc.startDownloading().catch(errorToast);
  }

  pause(): void {
    ipc.stopDownloading().catch(errorToast);
  }

  clear(): void {
    ipc.clearDownloadQueue().catch(errorToast);
  }

  stopDownload(chapter: DownloadChapter): void {
    ipc.stopChapterDownload(chapter.id).catch(errorToast);
  }

  private indexOf(chapter: DownloadChapter): number {
    return this.state.value.download_queue.findIndex((d) => d.chapter.id === chapter.id);
  }

  moveUp(chapter: DownloadChapter): void {
    const index = this.indexOf(chapter);
    if (index <= 0) return;
    this.moveTo(chapter, index - 1);
  }

  moveDown(chapter: DownloadChapter): void {
    const index = this.indexOf(chapter);
    if (index === -1 || index >= this.state.value.download_queue.length - 1) return;
    this.moveTo(chapter, index + 1);
  }

  moveToTop(chapter: DownloadChapter): void {
    this.moveTo(chapter, 0);
  }

  moveToBottom(chapter: DownloadChapter): void {
    this.moveTo(chapter, this.state.value.download_queue.length - 1);
  }

  moveTo(chapter: DownloadChapter, to: number): void {
    if (this.indexOf(chapter) === to) return;
    ipc.reorderChapterDownload(chapter.id, to).catch(errorToast);
  }

  restartDownloader(): void {
    ipc.restartDownloader().catch(errorToast);
  }
}
