import { DOCUMENT, isPlatformBrowser } from '@angular/common';
import { AfterViewInit, ChangeDetectionStrategy, Component, ElementRef, Inject, NgZone, OnDestroy, PLATFORM_ID, ViewChild } from '@angular/core';
import { LIQUID_COLORS, LiquidBackgroundRenderer, LiquidPalette } from './liquid-background.renderer';

@Component({
  selector: 'app-liquid-background',
  standalone: true,
  templateUrl: './liquid-background.component.html',
  styleUrl: './liquid-background.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { 'aria-hidden': 'true', 'class': 'is-paused' }
})
export class LiquidBackgroundComponent implements AfterViewInit, OnDestroy {
  @ViewChild('canvas', { static: true }) private canvas!: ElementRef<HTMLCanvasElement>;
  @ViewChild('paletteProbe', { static: true }) private paletteProbe!: ElementRef<HTMLElement>;
  private renderer?: LiquidBackgroundRenderer;
  private window: Window | null = null;
  private resizeObserver?: ResizeObserver;
  private themeObserver?: MutationObserver;
  private preferences: MediaQueryList[] = [];
  private cleanups: (() => void)[] = [];
  private frame: number | null = null;
  private lastFrame: number | null = null;
  private elapsed = 0;
  private attempted = false;
  private contextLost = false;

  constructor(
    @Inject(DOCUMENT) private readonly document: Document,
    @Inject(PLATFORM_ID) private readonly platformId: object,
    private readonly host: ElementRef<HTMLElement>,
    private readonly zone: NgZone
  ) {}

  ngAfterViewInit(): void {
    if (!isPlatformBrowser(this.platformId)) return;
    this.window = this.document.defaultView;
    if (!this.window) return;
    this.zone.runOutsideAngular(() => this.initialize());
  }

  ngOnDestroy(): void {
    this.pause();
    this.cleanups.forEach(cleanup => cleanup());
    this.resizeObserver?.disconnect();
    this.themeObserver?.disconnect();
    this.renderer?.destroy();
    this.renderer = undefined;
  }

  private initialize(): void {
    this.preferences = [
      this.window!.matchMedia('(prefers-reduced-motion: reduce)'),
      this.window!.matchMedia('(forced-colors: active)')
    ];
    for (const preference of this.preferences) this.listen(preference, 'change', () => this.synchronize());
    this.listen(this.window!.matchMedia('(prefers-color-scheme: dark)'), 'change', () => this.updatePalette());
    this.listen(this.document, 'visibilitychange', () => this.synchronize());
    this.listen(this.canvas.nativeElement, 'webglcontextlost', event => {
      event.preventDefault();
      this.contextLost = true;
      this.pause();
      this.renderer?.destroy();
      this.renderer = undefined;
      this.host.nativeElement.classList.remove('is-webgl');
      this.synchronize();
    });
    this.listen(this.canvas.nativeElement, 'webglcontextrestored', () => {
      this.contextLost = false;
      this.attempted = false;
      this.synchronize();
    });
    this.resizeObserver = new ResizeObserver(() => this.resize());
    this.resizeObserver.observe(this.host.nativeElement);
    this.themeObserver = new MutationObserver(records => {
      if (records.some(record => record.target === this.document.documentElement
        && record.attributeName === 'data-background-animation-disabled')) {
        this.synchronize();
      }
      this.updatePalette();
    });
    for (const element of [this.document.documentElement, this.document.body]) {
      this.themeObserver.observe(element, { attributes: true });
    }
    this.synchronize();
  }

  private synchronize(): void {
    const disabled = this.document.documentElement.hasAttribute('data-background-animation-disabled')
      || this.preferences.some(preference => preference.matches);
    this.host.nativeElement.classList.toggle('is-disabled', disabled);
    const paused = disabled || this.document.hidden;
    this.host.nativeElement.classList.toggle('is-paused', paused);
    if (paused) {
      this.pause();
      return;
    }
    if (!this.attempted && !this.contextLost) this.createRenderer();
    if (this.renderer && this.frame === null) this.frame = this.window!.requestAnimationFrame(this.animate);
  }

  private createRenderer(): void {
    this.attempted = true;
    try {
      const gl = this.canvas.nativeElement.getContext('webgl', {
        alpha: false, antialias: false, depth: false, stencil: false,
        preserveDrawingBuffer: false, powerPreference: 'low-power'
      });
      if (!gl || gl.isContextLost()) return;
      this.renderer = new LiquidBackgroundRenderer(gl);
      this.resize();
      this.updatePalette();
      this.renderer.draw(this.elapsed);
      this.host.nativeElement.classList.add('is-webgl');
    } catch {
      this.renderer?.destroy();
      this.renderer = undefined;
      this.host.nativeElement.classList.remove('is-webgl');
    }
  }

  private resize(): void {
    const { width, height } = this.host.nativeElement.getBoundingClientRect();
    const changed = this.renderer?.resize(width, height);
    // Resizing clears the GPU buffer: repaint before the browser can show black.
    if (changed && this.host.nativeElement.classList.contains('is-webgl')
      && !this.host.nativeElement.classList.contains('is-paused')) {
      this.renderer?.draw(this.elapsed);
    }
  }

  private updatePalette(): void {
    if (!this.renderer) return;
    // Let the browser resolve aliases/color-mix; no duplicated RGB palette in TypeScript/GLSL.
    const sample = this.document.createElement('canvas');
    sample.width = sample.height = 1;
    const context = sample.getContext('2d', { willReadFrequently: true });
    if (!context) throw new Error('Unable to resolve background palette');
    const palette = {} as LiquidPalette;
    for (const name of LIQUID_COLORS) {
      this.paletteProbe.nativeElement.style.color = `var(--liquid-${name})`;
      context.fillStyle = this.window!.getComputedStyle(this.paletteProbe.nativeElement).color;
      context.fillRect(0, 0, 1, 1);
      palette[name] = Array.from(context.getImageData(0, 0, 1, 1).data).slice(0, 3).map(channel => channel / 255);
    }
    const emphasis = Number(this.window!.getComputedStyle(this.host.nativeElement)
      .getPropertyValue('--liquid-emphasis')) || 1;
    this.renderer.setPalette(palette, emphasis);
  }

  private readonly animate = (timestamp: number): void => {
    this.frame = null;
    if (!this.renderer) return;
    if (this.lastFrame === null) this.lastFrame = timestamp;
    const delta = timestamp - this.lastFrame;
    if (delta >= 1000 / 30) {
      // Exclude hidden time and cap stalls, keeping the membrane continuous on resume.
      const remainder = delta % (1000 / 30);
      this.elapsed += Math.min(delta - remainder, 100) / 1000;
      this.lastFrame = timestamp - remainder;
      this.renderer.draw(this.elapsed);
    }
    this.frame = this.window!.requestAnimationFrame(this.animate);
  };

  private pause(): void {
    if (this.frame !== null) this.window?.cancelAnimationFrame(this.frame);
    this.frame = null;
    this.lastFrame = null;
  }

  private listen(target: EventTarget, type: string, listener: EventListener): void {
    target.addEventListener(type, listener);
    this.cleanups.push(() => target.removeEventListener(type, listener));
  }
}
