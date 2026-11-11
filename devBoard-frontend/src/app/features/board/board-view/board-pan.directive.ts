import { AfterViewInit, Directive, ElementRef, NgZone, OnDestroy } from '@angular/core';

/** Synchronizes the persistent scrollbar and supports mouse panning on empty board space. */
@Directive({ selector: '[appBoardPan]', standalone: true })
export class BoardPanDirective implements AfterViewInit, OnDestroy {
  private cleanup: Array<() => void> = [];

  constructor(private host: ElementRef<HTMLElement>, private zone: NgZone) {}

  ngAfterViewInit(): void {
    const board = this.host.nativeElement.querySelector<HTMLElement>('.board-columns')!;
    const scrollbar = this.host.nativeElement.querySelector<HTMLElement>('.board-scrollbar')!;
    const track = scrollbar.firstElementChild as HTMLElement;

    this.zone.runOutsideAngular(() => {
      const resize = () => {
        const hasOverflow = board.scrollWidth > board.clientWidth;
        scrollbar.hidden = !hasOverflow;
        if (hasOverflow) {
          // The fixed footer spans the workspace, which is wider than the padded board.
          // Give both scroll areas the same maximum scroll offset.
          track.style.width = `${scrollbar.clientWidth + board.scrollWidth - board.clientWidth}px`;
          scrollbar.scrollLeft = board.scrollLeft;
        }
      };
      const fromBoard = () => { scrollbar.scrollLeft = board.scrollLeft; };
      const fromScrollbar = () => { board.scrollLeft = scrollbar.scrollLeft; };
      const observer = new ResizeObserver(resize);
      observer.observe(board);
      observer.observe(scrollbar);
      const mutations = new MutationObserver(() => {
        observer.disconnect();
        observer.observe(board);
        observer.observe(scrollbar);
        Array.from(board.children).forEach(child => observer.observe(child));
        resize();
      });
      mutations.observe(board, { childList: true, subtree: true });
      Array.from(board.children).forEach(child => observer.observe(child));
      board.addEventListener('scroll', fromBoard, { passive: true });
      scrollbar.addEventListener('scroll', fromScrollbar, { passive: true });

      let pointerId: number | null = null;
      let startX = 0;
      let startScroll = 0;
      const down = (event: PointerEvent) => {
        if (event.pointerType !== 'mouse' || event.button !== 0 || event.target !== board) return;
        pointerId = event.pointerId;
        startX = event.clientX;
        startScroll = board.scrollLeft;
        board.setPointerCapture(pointerId);
        board.classList.add('is-panning');
        event.preventDefault();
      };
      const move = (event: PointerEvent) => {
        if (event.pointerId === pointerId) board.scrollLeft = startScroll - (event.clientX - startX);
      };
      const end = (event: PointerEvent) => {
        if (event.pointerId !== pointerId) return;
        pointerId = null;
        board.classList.remove('is-panning');
        if (board.hasPointerCapture(event.pointerId)) board.releasePointerCapture(event.pointerId);
      };
      board.addEventListener('pointerdown', down);
      board.addEventListener('pointermove', move);
      board.addEventListener('pointerup', end);
      board.addEventListener('pointercancel', end);
      board.addEventListener('lostpointercapture', end);
      resize();
      this.cleanup.push(() => {
        observer.disconnect(); mutations.disconnect();
        board.removeEventListener('scroll', fromBoard); scrollbar.removeEventListener('scroll', fromScrollbar);
        board.removeEventListener('pointerdown', down); board.removeEventListener('pointermove', move);
        board.removeEventListener('pointerup', end); board.removeEventListener('pointercancel', end);
        board.removeEventListener('lostpointercapture', end);
      });
    });
  }

  ngOnDestroy(): void { this.cleanup.forEach(dispose => dispose()); }
}
