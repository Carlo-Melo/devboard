# Background procedural

O efeito usa Angular standalone, SCSS e WebGL nativo, sem dependências novas.
Uma instância de `app-liquid-background` permanece em `AppComponent`, fora dos
outlets condicionais de autenticação/workspace. O conteúdo mantém a tipografia,
navegação e superfícies opacas existentes.

## Arquivos

- `devBoard-frontend/src/app/shared/components/liquid-background/`: componente,
  template, fallback CSS, shaders, gerenciamento dos recursos WebGL e 14 testes.
- `devBoard-frontend/src/app/app.component.{ts,html,scss}`: montagem única e contexto
  de empilhamento isolado; decoração fixa atrás do conteúdo.
- `devBoard-frontend/src/styles.scss`: sete tokens semânticos do efeito.
- `devBoard-frontend/src/app/shared/styles/_controls.scss` e
  `devBoard-frontend/src/app/features/auth/auth-shared.scss`: fundo das páginas
  transparente para revelar a decoração; cards, campos e sidebar continuam opacos.

## Paleta

| Token do efeito | Token/derivação existente |
| --- | --- |
| `--liquid-background` | `--color-bg-base` (`#0A0F0D`) |
| `--liquid-ambient` | `--color-primary-600` (`#12C98D`) |
| `--liquid-deep` | 85% fundo + 15% primário 600 |
| `--liquid-light` | `--color-primary-500` (`#1AEFA8`) |
| `--liquid-highlight` | 80% primário 500 + 20% texto primário |
| `--liquid-fog` | 70% fundo + 30% primário 600 |
| `--liquid-core` | `--color-bg-base` |

As misturas ficam centralizadas nos estilos globais. O navegador resolve as cores
CSS, inclusive `color-mix`, antes de enviá-las aos uniforms. Alterações de atributos
na raiz/body e de preferência de esquema de cores atualizam os uniforms. O produto
continua com seu tema escuro único; não foi acrescentado um seletor de tema.

## Renderização e ciclo de vida

- Um triângulo cobre o canvas; o fragment shader combina membrana assimétrica,
  dobras, contorno, filamentos, núcleo, ondas externas e névoa.
- Contexto sem alpha, antialias, depth ou stencil, sem preservar o buffer e com
  preferência de baixo consumo. Resolução máxima de 1,5 milhão de pixels, DPR
  efetivo máximo de 1 e desenhos limitados a aproximadamente 30 FPS.
- `ResizeObserver` mantém a proporção. O loop roda fora da zona do Angular.
- `prefers-reduced-motion` e `forced-colors` ocultam a decoração e param o loop;
  se ativos na montagem, WebGL sequer é inicializado.
- Aba oculta pausa WebGL e animações CSS. A retomada exclui o tempo oculto.
- Ausência de WebGL, falha de compilação/link ou perda de contexto exibem somente
  o fallback de quatro camadas. A restauração recria os recursos e retoma WebGL.
- Desmontagem cancela frames, remove listeners, desconecta observadores e libera
  buffer, shaders e programa. APIs de navegador só inicializam no cliente.

## Verificações em 5 de novembro de 2026

- Build de produção aprovado: `npm run build -- --configuration production`.
- Suíte completa aprovada: 130 testes, incluindo 14 do novo componente.
- Cobertura dos arquivos novos: 100% de linhas, 95,21% de statements, 77,14% de
  branches e 96,66% de funções. Cobertura global: 74,59% de linhas, 67,45% de
  statements, 53,03% de branches e 49,6% de funções.
- Chrome headless com WebGL/SwiftShader: inspeção visual de login/cadastro e
  workspace, em 1440×900 e 390×844; sem rolagem horizontal.
- Viewport 3840×2160: canvas interno 1632×918, abaixo do limite de pixels.
- Medidos 33 desenhos em 1,1 segundo; um único canvas preservado entre rotas.
- Conferidos atualização dos uniforms após mudar tokens, movimento reduzido,
  cores forçadas, pausa/retomada por visibilidade simulada e ausência de erros JS.
- Perda/restauração real do contexto exercitada com `WEBGL_lose_context`;
  fallback também verificado bloqueando a criação de WebGL.
- Testes unitários cobrem falhas de compilação/link, descarte de recursos,
  renderização fora da zona, limite de FPS, repintura imediata após resize e
  proteção para SSR.

Capturas, resultados do navegador e logs de build/testes foram salvos localmente
em `output/background-procedural/` (diretório ignorado pelo Git).

Não houve validação em aparelhos físicos, GPU física, Firefox ou Safari.
O workspace foi inspecionado com respostas HTTP simuladas, sem alterar dados
do backend. Não existe alternância de tema no produto; a atualização foi testada
alterando os tokens na raiz. A proteção SSR foi testada isoladamente, sem executar
uma aplicação SSR completa.
