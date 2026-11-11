import { ThemeService } from './theme.service';

describe('ThemeService', () => {
  let root: HTMLElement;
  let storage: jasmine.SpyObj<Storage>;
  let service: ThemeService;

  function start(value: string | null = null, animation: string | null = null): void {
    storage.getItem.and.callFake(key => key === 'devboardBackgroundAnimation' ? animation : value);
    service = new ThemeService({ documentElement: root, defaultView: { localStorage: storage } } as unknown as Document);
  }

  beforeEach(() => {
    root = document.createElement('html');
    storage = jasmine.createSpyObj<Storage>('storage', ['getItem', 'setItem']);
  });

  it('usa escuro quando não há preferência válida', () => {
    start('invalid');
    expect(service.theme).toBe('dark');
    expect(root.getAttribute('data-theme')).toBe('dark');
  });

  it('restaura a preferência e persiste as alternâncias', () => {
    start('light');
    expect(root.getAttribute('data-theme')).toBe('light');
    service.setLightMode(false);
    expect(root.getAttribute('data-theme')).toBe('dark');
    expect(storage.setItem).toHaveBeenCalledWith('devboardTheme', 'dark');
    service.setLightMode(true);
    expect(storage.setItem).toHaveBeenCalledWith('devboardTheme', 'light');
    start('light');
    expect(service.theme).toBe('light');
  });

  it('continua utilizável quando o armazenamento falha', () => {
    storage.getItem.and.throwError('blocked');
    storage.setItem.and.throwError('blocked');
    service = new ThemeService({ documentElement: root, defaultView: { localStorage: storage } } as unknown as Document);
    expect(service.theme).toBe('dark');
    service.setLightMode(true);
    expect(root.getAttribute('data-theme')).toBe('light');
    service.setBackgroundAnimation(false);
    expect(root.hasAttribute('data-background-animation-disabled')).toBeTrue();
  });

  it('salva a opção de animação e a restaura independentemente do tema', () => {
    start('light');
    expect(service.backgroundAnimationEnabled).toBeTrue();
    service.setBackgroundAnimation(false);
    expect(storage.setItem).toHaveBeenCalledWith('devboardBackgroundAnimation', 'off');
    expect(root.getAttribute('data-theme')).toBe('light');

    start('dark', 'off');
    expect(service.backgroundAnimationEnabled).toBeFalse();
    expect(root.hasAttribute('data-background-animation-disabled')).toBeTrue();
    service.setBackgroundAnimation(true);
    expect(root.hasAttribute('data-background-animation-disabled')).toBeFalse();
    expect(storage.setItem).toHaveBeenCalledWith('devboardBackgroundAnimation', 'on');
  });
});
