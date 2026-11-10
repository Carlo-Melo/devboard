/** Falhas de rota registradas pelo Angular devem falhar o teste que as causou. */
let navigationErrors: jasmine.Spy;
beforeEach(() => { navigationErrors = spyOn(console, 'error').and.callThrough(); });
afterEach(async () => {
  await new Promise(resolve => setTimeout(resolve, 0));
  const errors = navigationErrors.calls.allArgs().flat().map(String).filter(message => message.includes('NG04002'));
  expect(errors).withContext('Navegação inesperada para rota inexistente').toEqual([]);
});
