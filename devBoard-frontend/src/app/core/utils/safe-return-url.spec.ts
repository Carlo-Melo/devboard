import { safeReturnUrl } from './safe-return-url';

describe('safeReturnUrl', () => {
  it('preserva rota interna de convite com consulta', () => {
    expect(safeReturnUrl('/invites/token?x=1')).toBe('/invites/token?x=1');
  });
  it('rejeita destinos externos e caracteres de controle', () => {
    for (const value of ['https://example.com', '//example.com', '/\\example.com', '/\nexample.com']) {
      expect(safeReturnUrl(value)).toBeNull();
    }
  });
});
