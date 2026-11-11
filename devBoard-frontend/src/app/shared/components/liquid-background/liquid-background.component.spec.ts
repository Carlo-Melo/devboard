import { ComponentFixture, TestBed } from '@angular/core/testing';
import { NgZone, PLATFORM_ID } from '@angular/core';
import { LiquidBackgroundComponent } from './liquid-background.component';

describe('LiquidBackgroundComponent', () => {
  let fixture: ComponentFixture<LiquidBackgroundComponent>;
  let host: HTMLElement;
  let gl: WebGLRenderingContext;
  let contextSpy: jasmine.Spy;
  let reducedMotion: MediaQueryList;
  let forcedColors: MediaQueryList;
  let hidden: boolean;
  let frames: Map<number, FrameRequestCallback>;
  let nextFrame: number;

  function mediaQuery(query: string): MediaQueryList {
    return Object.assign(new EventTarget(), { matches: false, media: query }) as MediaQueryList;
  }

  function setPreference(query: MediaQueryList, matches: boolean): void {
    Object.assign(query, { matches });
    query.dispatchEvent(new Event('change'));
  }

  function tick(timestamp: number): void {
    const callbacks = [...frames.values()];
    frames.clear();
    callbacks.forEach(callback => callback(timestamp));
  }

  function mount(): void {
    fixture = TestBed.createComponent(LiquidBackgroundComponent);
    host = fixture.nativeElement;
    Object.defineProperty(gl, 'canvas', { value: host.querySelector('canvas') });
    fixture.detectChanges();
  }

  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [LiquidBackgroundComponent] }).compileComponents();
    reducedMotion = mediaQuery('(prefers-reduced-motion: reduce)');
    forcedColors = mediaQuery('(forced-colors: active)');
    spyOn(window, 'matchMedia').and.callFake(query => query.includes('reduced-motion')
      ? reducedMotion : query.includes('forced-colors') ? forcedColors : mediaQuery(query));
    hidden = false;
    Object.defineProperty(document, 'hidden', { configurable: true, get: () => hidden });
    frames = new Map();
    nextFrame = 0;
    spyOn(window, 'requestAnimationFrame').and.callFake(callback => {
      frames.set(++nextFrame, callback);
      return nextFrame;
    });
    spyOn(window, 'cancelAnimationFrame').and.callFake(id => frames.delete(id));
    gl = jasmine.createSpyObj<WebGLRenderingContext>('WebGL', [
      'createShader', 'shaderSource', 'compileShader', 'getShaderParameter', 'createProgram',
      'attachShader', 'linkProgram', 'getProgramParameter', 'useProgram', 'createBuffer',
      'bindBuffer', 'bufferData', 'getAttribLocation', 'enableVertexAttribArray', 'vertexAttribPointer',
      'getUniformLocation', 'viewport', 'uniform2f', 'uniform3fv', 'uniform1f', 'drawArrays',
      'deleteShader', 'deleteProgram', 'deleteBuffer', 'isContextLost'
    ]);
    (gl.createShader as jasmine.Spy).and.returnValue({});
    (gl.getShaderParameter as jasmine.Spy).and.returnValue(true);
    (gl.createProgram as jasmine.Spy).and.returnValue({});
    (gl.getProgramParameter as jasmine.Spy).and.returnValue(true);
    (gl.createBuffer as jasmine.Spy).and.returnValue({});
    (gl.getAttribLocation as jasmine.Spy).and.returnValue(0);
    (gl.getUniformLocation as jasmine.Spy).and.returnValue({});
    (gl.isContextLost as jasmine.Spy).and.returnValue(false);
    const originalGetContext = HTMLCanvasElement.prototype.getContext;
    contextSpy = spyOn(HTMLCanvasElement.prototype, 'getContext').and.callFake(function (
      this: HTMLCanvasElement, type: string, options?: unknown
    ): any {
      return type === 'webgl' ? gl : originalGetContext.call(this, type as '2d', options as CanvasRenderingContext2DSettings);
    });
  });

  afterEach(() => {
    fixture?.destroy();
    Reflect.deleteProperty(document, 'hidden');
  });

  it('renderiza fora da zona, sem controles focáveis e com contexto econômico', () => {
    const drawZones: boolean[] = [];
    (gl.drawArrays as jasmine.Spy).and.callFake(() => drawZones.push(NgZone.isInAngularZone()));
    mount();
    expect(host.getAttribute('aria-hidden')).toBe('true');
    expect(host.querySelector('a, button, input, [tabindex]')).toBeNull();
    expect(host.classList.contains('is-webgl')).toBeTrue();
    expect(drawZones).toEqual([false]);
    expect(contextSpy).toHaveBeenCalledWith('webgl', {
      alpha: false, antialias: false, depth: false, stencil: false,
      preserveDrawingBuffer: false, powerPreference: 'low-power'
    });
  });

  it('limita os desenhos a aproximadamente 30 FPS', () => {
    mount();
    tick(0);
    tick(16);
    tick(34);
    tick(50);
    tick(68);
    expect(gl.drawArrays).toHaveBeenCalledTimes(3); // initial + 34ms + 68ms
    expect(frames.size).toBe(1);
  });

  it('pausa a aba oculta e retoma sem acumular o tempo oculto ou duplicar loops', () => {
    mount();
    tick(0);
    tick(34);
    hidden = true;
    document.dispatchEvent(new Event('visibilitychange'));
    expect(frames.size).toBe(0);
    expect(host.classList.contains('is-paused')).toBeTrue();
    hidden = false;
    document.dispatchEvent(new Event('visibilitychange'));
    document.dispatchEvent(new Event('visibilitychange'));
    expect(frames.size).toBe(1);
    tick(60_000);
    tick(60_034);
    expect((gl.uniform1f as jasmine.Spy).calls.mostRecent().args[1]).toBeCloseTo(2 / 30, 3);
  });

  it('não inicializa WebGL com movimento reduzido e reage à preferência em execução', () => {
    setPreference(reducedMotion, true);
    mount();
    expect(contextSpy).not.toHaveBeenCalled();
    expect(host.classList.contains('is-disabled')).toBeTrue();
    setPreference(reducedMotion, false);
    expect(host.classList.contains('is-webgl')).toBeTrue();
    setPreference(reducedMotion, true);
    expect(frames.size).toBe(0);
  });

  it('oculta e interrompe a decoração em forced-colors', () => {
    mount();
    setPreference(forcedColors, true);
    expect(host.classList.contains('is-disabled')).toBeTrue();
    expect(frames.size).toBe(0);
  });

  it('interrompe e retoma a animação quando a preferência do perfil muda', async () => {
    const root = document.documentElement;
    const attribute = 'data-background-animation-disabled';
    const previous = root.hasAttribute(attribute);
    try {
      root.setAttribute(attribute, '');
      mount();
      expect(host.classList.contains('is-disabled')).toBeTrue();
      expect(contextSpy).not.toHaveBeenCalled();

      root.removeAttribute(attribute);
      await new Promise<void>(resolve => setTimeout(resolve, 0));
      expect(host.classList.contains('is-disabled')).toBeFalse();
      expect(frames.size).toBe(1);

      root.setAttribute(attribute, '');
      await new Promise<void>(resolve => setTimeout(resolve, 0));
      expect(host.classList.contains('is-disabled')).toBeTrue();
      expect(frames.size).toBe(0);
    } finally {
      root.toggleAttribute(attribute, previous);
    }
  });

  it('mantém somente o fallback quando WebGL não está disponível', () => {
    contextSpy.and.returnValue(null);
    mount();
    expect(host.classList.contains('is-webgl')).toBeFalse();
    expect(host.querySelector('.fallback')!.children.length).toBe(4);
    expect(frames.size).toBe(0);
  });

  it('libera recursos e usa fallback quando um shader falha', () => {
    (gl.getShaderParameter as jasmine.Spy).and.returnValue(false);
    mount();
    expect(gl.deleteShader).toHaveBeenCalledTimes(1);
    expect(host.classList.contains('is-webgl')).toBeFalse();
    expect(frames.size).toBe(0);
  });

  it('libera recursos e usa fallback quando o link do programa falha', () => {
    (gl.getProgramParameter as jasmine.Spy).and.returnValue(false);
    mount();
    expect(gl.deleteShader).toHaveBeenCalledTimes(2);
    expect(gl.deleteProgram).toHaveBeenCalledTimes(1);
    expect(host.classList.contains('is-webgl')).toBeFalse();
  });

  it('usa fallback na perda de contexto e recria o renderizador na restauração', () => {
    mount();
    const canvas = host.querySelector('canvas')!;
    const lost = new Event('webglcontextlost', { cancelable: true });
    canvas.dispatchEvent(lost);
    expect(lost.defaultPrevented).toBeTrue();
    expect(host.classList.contains('is-webgl')).toBeFalse();
    expect(frames.size).toBe(0);
    canvas.dispatchEvent(new Event('webglcontextrestored'));
    expect(host.classList.contains('is-webgl')).toBeTrue();
    expect(frames.size).toBe(1);
  });

  it('limita a resolução interna preservando a proporção', () => {
    spyOn(HTMLElement.prototype, 'getBoundingClientRect').and.returnValue({ width: 3840, height: 2160 } as DOMRect);
    mount();
    const canvas = host.querySelector('canvas')!;
    expect(canvas.width * canvas.height).toBeLessThanOrEqual(1_500_000);
    expect(canvas.width / canvas.height).toBeCloseTo(3840 / 2160, 2);
  });

  it('repinta imediatamente após redimensionar para não exibir o buffer vazio', async () => {
    mount();
    const canvas = host.querySelector('canvas')!;
    host.style.width = '320px';
    host.style.height = '240px';
    await new Promise<void>(resolve => setTimeout(resolve, 100));
    expect(canvas.width).toBe(320);
    expect(canvas.height).toBe(240);
    // No animation frame was advanced: ResizeObserver must repaint on its own.
    expect(gl.drawArrays).toHaveBeenCalledTimes(2);
  });

  it('atualiza os uniforms quando os tokens do tema mudam', async () => {
    mount();
    (gl.uniform3fv as jasmine.Spy).calls.reset();
    document.documentElement.style.setProperty('--liquid-background', '#123456');
    await new Promise<void>(resolve => setTimeout(resolve, 0));
    expect((gl.uniform3fv as jasmine.Spy).calls.first().args[1]).toEqual([18 / 255, 52 / 255, 86 / 255]);
    document.documentElement.style.removeProperty('--liquid-background');
  });

  it('cancela frames, remove listeners e libera todos os recursos ao desmontar', () => {
    mount();
    fixture.destroy();
    expect(frames.size).toBe(0);
    expect(gl.deleteBuffer).toHaveBeenCalledTimes(1);
    expect(gl.deleteProgram).toHaveBeenCalledTimes(1);
    expect(gl.deleteShader).toHaveBeenCalledTimes(2);
    document.dispatchEvent(new Event('visibilitychange'));
    expect(frames.size).toBe(0);
  });

  it('não acessa APIs de navegador durante renderização no servidor', () => {
    TestBed.overrideProvider(PLATFORM_ID, { useValue: 'server' });
    mount();
    expect(contextSpy).not.toHaveBeenCalled();
    expect(window.matchMedia).not.toHaveBeenCalled();
    expect(frames.size).toBe(0);
  });
});
