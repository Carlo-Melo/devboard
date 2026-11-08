# Auditoria devBoard — 04–05/11/2026 (1.2.0)

Base funcional consistente para desenvolvimento e demonstração controlada. Adiar publicação com usuários reais e a declaração de v1.0 completa até resolver os bloqueadores.

Baseline: `4035bd6`. Início: 04/11; conclusão: 05/11/2026. Código, specs, migrations, segurança, contratos, build e testes locais. Nenhuma correção funcional aplicada.

**24 achados:** 1 crítica · 11 alta · 11 média · 1 baixa. Severidade é julgamento técnico; não é CVSS nem probabilidade medida.

## Validação executada

- Backend: **177 testes passaram**, sem falhas/erros; Maven verify e empacotamento concluídos contra PostgreSQL 16 descartável (porta 55434). Clientes externos mockados.
- Frontend: **106 testes passaram**; linhas **69,17%**, statements 62,21%, branches 48,43%, funções 45,59%. Cobertura do código instrumentado, não certificação do repositório inteiro.
- Angular production: build passou, bundle inicial 328,50 kB; chunk contém `http://localhost:8080/api`.
- Cobertura backend: não medida nesta rodada. Não reutilizar os percentuais da auditoria de setembro.
- Logs atuais: `evidencias/2026-11-04/`. Essa pasta é local e ignorada pelo Git; os resultados resumidos estão versionados em `resultados-2026-11-04.json`.
- verify sem variáveis de teste: 177 testes, 21 erros de contexto por ausência de senha PostgreSQL. Reexecução em banco descartável: 177/177 passaram.
- Karma terminou verde com NG04002 para projects/1. Não comprova defeito da rota real; indica configuração incompleta do teste.

## Ordem de decisão

### Exposição pública

**Adiar acesso de usuários reais.** Resolver identidade, recuperação, proteção OAuth, configuração de produção e contrato de acesso.

Pauta: SEC-01, DEP-01, AUTH-01, SEC-02, AUTH-02, DOC-01.

### Piloto com equipe

**Executar apenas após corrigir integridade e validar regressões.** Segurança de exposição é pré-requisito. Depois estabilizar tarefas, concorrência, Kanban e efeitos GitHub.

Pauta: TASK-01, DATA-01, BOARD-01, FRONT-01, FRONT-02, MEM-01, QUAL-01, QUAL-02, GH-01, GH-02, OPS-01, FRONT-03, FRONT-04.

### Conclusão da v1.0

**Manter status em desenvolvimento.** Todos os itens anteriores e todos os critérios das specs devem passar. A busca avançada e as notificações ainda faltam.

Pauta: NOTIF-01, SEARCH-01, ACT-01.

### Eficiência e manutenção

**Otimizar depois dos bloqueadores.** Reduzir carga de listagens e respostas; medir com dados representativos antes de definir metas de desempenho.

Pauta: PERF-01, PERF-02.

Esforços P/M/G são relativos: localizado / vários componentes e contratos / módulo transversal. Não são estimativas de horas. Resolver os bloqueadores não declara o projeto pronto: é necessário reexecutar os critérios de aceite.

## Resultados das reproduções

| Caso | Esperado | Obtido |
|---|---|---|
| Editar tarefa arquivada | 404 ou 409 | 200 |
| Mover tarefa arquivada | 404 ou 409 | 200 |
| Comentar tarefa arquivada | 404 ou 409 | 201 |
| Excluir coluna com destino igual à origem | 400 ou 409 | 409 |
| Excluir coluna contendo apenas tarefa arquivada | 409 ou migração explícita | 409 |
| Excluir coluna movendo tarefa para DONE | 204 e completedAt preenchido | 204 e completedAt=null |
| Dono na lista de membros | 1 participante (dono) | 0 participantes |
| Persistir invalidação após excesso de tentativas | 429 e EXPIRED | 429 e PENDING |
| Persistir expiração de token vencido | 400 e EXPIRED | 400 e PENDING |

Os 409 de exclusão de coluna são controles observados, não falhas 500 atuais. A perda de completedAt ao transferir para DONE é o defeito reproduzido no lote. A exigência de bloquear mutações de tarefa arquivada é uma política operacional recomendada; a spec não detalha todos esses retornos e deve ser explicitada.

## Módulos

| Módulo | Avaliação | Evidência e pendência |
|---|---|---|
| Autenticação | Parcial | Registro/JWT/OAuth e recuperação presentes; SEC-01, SEC-02 e AUTH-01 impedem fechar segurança. |
| Projetos | Parcial | CRUD, paginação e board padrão presentes; falta resolver a política de acesso e validar integralmente o aceite. |
| Boards e colunas | Parcial | Múltiplos boards, GitHub e arquivamento implementados; movimento em lote e interação WIP requerem correção. |
| Tarefas | Parcial | CRUD, responsáveis, comentários, histórico e GitHub presentes; arquivadas e concorrência permanecem abertas. |
| Integração GitHub | Parcial | HMAC, idempotência de entrega, geração por board, jobs, loops e retry presentes; validar efeitos remotos e recuperação. |
| Membros | Parcial | Papéis, convites e importação presentes; dono ausente da lista e importação síncrona. |
| Labels e busca | Parcial | Labels e mapeamento por board presentes; busca paginada avançada ausente. |
| Notificações | Ausente | Sem módulo e sem as rotinas previstas. Atividade de tarefa não substitui notificações. |
| Design system | Revisão parcial | Tokens e estilos compartilhados presentes; não houve inspeção visual integral ou medição de contraste/acessibilidade. |

## Achados e critérios para fechar

### SEC-01 — Vínculo automático por email permite compartilhar a identidade com quem a pré-cadastrou

**Crítica · Defeito · Leitura · Identidade · Esforço M**

O cadastro não verifica a posse do email. O OAuth busca por githubId e depois por email, associa o GitHub e mantém a senha local. A importação de membros também confia no email público para adicionar uma conta local.

**Impacto:** Uma pessoa pode pré-cadastrar o email de outra e conservar acesso à conta quando a vítima entrar pelo GitHub. Na importação, pode receber o acesso reservado ao colaborador.

**Cenário:** Criar conta local com email alheio → titular entra via GitHub → ambos usam o mesmo usuário devBoard.

**Ação:** Exigir prova de posse e reautenticação para vincular uma conta existente; importar diretamente por githubId comprovado e usar convite quando só houver email. Revisar também a spec que hoje pede vínculo automático.

**Aceite da correção:** Conta local não verificada com email coincidente nunca é anexada silenciosamente. Testar o cenário completo com dois atores.

- [devBoard-backend/src/main/java/com/devboard/service/github/GithubOAuthService.java:80](../../devBoard-backend/src/main/java/com/devboard/service/github/GithubOAuthService.java) — Fallback por email antes de associar a credencial GitHub.
- [devBoard-backend/src/main/java/com/devboard/service/AuthService.java:38](../../devBoard-backend/src/main/java/com/devboard/service/AuthService.java) — Cadastro sem fluxo de verificação de email.
- [devBoard-backend/src/main/java/com/devboard/service/MemberService.java:225](../../devBoard-backend/src/main/java/com/devboard/service/MemberService.java) — Importação resolve conta por email.
- [docs/spec-authentication.md:258](../../docs/spec-authentication.md) — A spec também precisa mudar; não basta alinhar o código a ela.

### DEP-01 — O pacote de produção usa a API em localhost

**Alta · Defeito · Build · Publicação · Esforço P**

environment.prod.ts existe, mas production no angular.json não tem fileReplacements. O build executado contém http://localhost:8080/api.

**Impacto:** O navegador de cada usuário tentará acessar a própria máquina, impedindo o uso remoto.

**Cenário:** Publicar o bundle gerado e abrir de outro computador.

**Ação:** Configurar a substituição de environment ou configuração em runtime; validar a URL do pacote em CI.

**Aceite da correção:** Build production sem localhost:8080 nos chunks, seguido de smoke test usando a API do ambiente.

- [devBoard-frontend/angular.json:42](../../devBoard-frontend/angular.json) — Configuração sem substituição de environment.
- [devBoard-frontend/src/environments/environment.ts:3](../../devBoard-frontend/src/environments/environment.ts) — URL efetivamente empacotada.

### AUTH-01 — A invalidação de tokens é desfeita pelo rollback

**Alta · Defeito · API + banco · Recuperação de senha · Esforço P**

O serviço muda o status para EXPIRED e lança uma exceção runtime na mesma transação. Reproduções retornaram 429/PENDING no limite e 400/PENDING no token vencido.

**Impacto:** O banco não preserva a invalidação prevista. O bloqueio fica dependente do cache local enquanto o token permanece elegível pelo status.

**Cenário:** Consumir cinco tentativas para um valor, inserir o token de teste correspondente e tentar novamente; consultar o status após o 429.

**Ação:** Persistir a invalidação em transação independente por outro bean, ou definir uma política transacional estreita que preserve apenas essa transição. Aplicar o mesmo raciocínio à expiração de convites.

**Aceite da correção:** Depois de 429 ou da expiração, outra transação lê EXPIRED; não apenas verificar uma entidade mockada.

- [devBoard-backend/src/main/java/com/devboard/service/PasswordResetService.java:78](../../devBoard-backend/src/main/java/com/devboard/service/PasswordResetService.java) — Mudança de status e exceção dentro de @Transactional.
- [devBoard-backend/src/main/java/com/devboard/service/MemberService.java:288](../../devBoard-backend/src/main/java/com/devboard/service/MemberService.java) — Convite repete o padrão de mudar status e lançar exceção.

### SEC-02 — O state OAuth não está associado ao navegador iniciador

**Alta · Risco · Inferência · OAuth · Esforço M**

O cache guarda state → redirectUri e consome o valor uma vez. O callback não confere um cookie ou outra vinculação com o navegador que iniciou o fluxo.

**Impacto:** Possível login CSRF: induzir alguém a concluir um fluxo iniciado por outra pessoa.

**Cenário:** Abrir um callback válido em navegador diferente do que iniciou o login. Exploração não executada.

**Ação:** Vincular state a um nonce em cookie seguro, validar no callback e estudar PKCE conforme o provedor.

**Aceite da correção:** Callback com state válido e navegador sem o vínculo original falha; fluxo legítimo continua funcionando.

- [devBoard-backend/src/main/java/com/devboard/service/github/GithubOAuthStateService.java:27](../../devBoard-backend/src/main/java/com/devboard/service/github/GithubOAuthStateService.java) — Valor associado apenas ao retorno.
- [devBoard-backend/src/main/java/com/devboard/controller/AuthController.java:59](../../devBoard-backend/src/main/java/com/devboard/controller/AuthController.java) — Callback não recebe vínculo do navegador.

### TASK-01 — Tarefas arquivadas continuam aceitando mutações

**Alta · Defeito · API · Tarefas · Esforço P**

A busca por id inclui archived=true; os serviços validam o board, mas não o estado da tarefa. Após arquivar, PUT retornou 200, move retornou 200 e comentário retornou 201.

**Impacto:** Uma tarefa invisível pode alterar a ordem das tarefas ativas e continuar recebendo conteúdo.

**Cenário:** Arquivar uma tarefa em board ativo e chamar a API diretamente.

**Ação:** Centralizar a exigência de tarefa ativa para mutações; manter leitura histórica conforme a política escolhida e criar restauração explícita se necessária.

**Aceite da correção:** Edição, movimento, comentário, labels e ações GitHub recusam tarefa arquivada sem modificar dados ou posições.

- [devBoard-backend/src/main/java/com/devboard/repository/TaskRepository.java:61](../../devBoard-backend/src/main/java/com/devboard/repository/TaskRepository.java) — Consulta de detalhes não filtra archived.
- [devBoard-backend/src/main/java/com/devboard/service/TaskService.java:178](../../devBoard-backend/src/main/java/com/devboard/service/TaskService.java) — Valida board, não o estado arquivado da tarefa.
- [devBoard-backend/src/main/java/com/devboard/service/TaskCommentService.java:49](../../devBoard-backend/src/main/java/com/devboard/service/TaskCommentService.java) — Comentário também aceita a tarefa arquivada.

### DATA-01 — Movimentos manuais não serializam WIP e posições

**Alta · Risco · Inferência · Concorrência · Esforço M**

TaskService.move lê as listas, verifica WIP e regrava posições sem lock da coluna nem versão. Os locks existentes nos jobs GitHub não protegem esse caminho.

**Impacto:** Dois membros podem ocupar a última vaga de WIP ou sobrescrever posições simultaneamente.

**Cenário:** Duas requisições passam pela contagem antes dos commits. Não reproduzido com barreira concorrente nesta rodada.

**Ação:** Definir protocolo único de locks ou versionamento para criação, movimento e automações; ordenar aquisição dos locks para evitar deadlock.

**Aceite da correção:** Teste concorrente determinístico: duas entradas na última vaga resultam em um sucesso e um conflito, com ordem íntegra.

- [devBoard-backend/src/main/java/com/devboard/service/TaskService.java:199](../../devBoard-backend/src/main/java/com/devboard/service/TaskService.java) — Leitura e reindexação sem trava no movimento manual.
- [devBoard-backend/src/main/java/com/devboard/repository/TaskRepository.java:41](../../devBoard-backend/src/main/java/com/devboard/repository/TaskRepository.java) — Lock existente é outro método e não é usado pelo move manual.

### BOARD-01 — Mover tarefas ao excluir coluna ignora a conclusão

**Alta · Defeito · API · Colunas · Esforço M**

deleteColumn troca column/position diretamente. Ao enviar a tarefa para DONE, a API retornou 204 e a tarefa continuou com completedAt=null. Não reutiliza histórico e sincronização do movimento.

**Impacto:** Quadro, data de conclusão, atividades e issue GitHub podem divergir.

**Cenário:** Excluir coluna com uma tarefa, usando a coluna DONE como destino.

**Ação:** Extrair rotina comum de movimento em lote com conclusão, WIP, eventos e sincronização. Definir também a política para tarefas arquivadas e destino igual à origem.

**Aceite da correção:** Mudança para DONE preenche completedAt; saída limpa o campo; eventos e efeitos externos correspondem ao movimento.

- [devBoard-backend/src/main/java/com/devboard/service/BoardService.java:373](../../devBoard-backend/src/main/java/com/devboard/service/BoardService.java) — Movimento em lote altera somente coluna e posição.
- [devBoard-backend/src/main/java/com/devboard/service/TaskService.java:211](../../devBoard-backend/src/main/java/com/devboard/service/TaskService.java) — Movimento individual possui regras que o lote omite.

### FRONT-01 — Arrastar com filtros envia uma posição da lista parcial

**Alta · Defeito · Leitura · Kanban · Esforço P**

O board recebe apenas tarefas filtradas e drop envia event.currentIndex ao backend, que aplica a posição sobre todas as tarefas ativas da coluna.

**Impacto:** A ordem persistida pode não representar o que a pessoa fez na tela.

**Cenário:** Ocultar cards com filtro, reordenar um card visível e retirar o filtro.

**Ação:** Suspender a reordenação durante filtros ou traduzir posição por vizinhos estáveis na lista completa.

**Aceite da correção:** E2E com cards ocultos comprova ordem global preservada após remover filtro.

- [devBoard-frontend/src/app/features/board/board-view/board-view.component.ts:142](../../devBoard-frontend/src/app/features/board/board-view/board-view.component.ts) — Índice visual enviado como posição global.
- [devBoard-backend/src/main/java/com/devboard/service/TaskService.java:196](../../devBoard-backend/src/main/java/com/devboard/service/TaskService.java) — Backend lê a lista completa.

### FRONT-02 — O predicado de WIP libera o destino cheio e o erro é apagado

**Média · Defeito · Leitura · Kanban · Esforço P**

drop.data é o próprio array do destino, então a comparação com column.tasks libera a entrada. Na falha do move, load() limpa a mensagem recém-definida.

**Impacto:** O arrasto parece permitido, é rejeitado pelo backend e o motivo desaparece.

**Cenário:** Arrastar para coluna com WIP cheio.

**Ação:** Comparar o contêiner de origem do drag e preservar a mensagem durante o recarregamento.

**Aceite da correção:** Teste de componente bloqueia entrada em coluna cheia; um 409 permanece visível.

- [devBoard-frontend/src/app/features/board/board-view/board-view.component.ts:119](../../devBoard-frontend/src/app/features/board/board-view/board-view.component.ts) — Condição usa o array do destino.
- [devBoard-frontend/src/app/features/board/board-view/board-view.component.ts:144](../../devBoard-frontend/src/app/features/board/board-view/board-view.component.ts) — Atribui erro e em seguida chama load.

### MEM-01 — O dono falta na lista de participantes e responsáveis

**Média · Defeito · API + leitura · Membros · Esforço P**

O endpoint retorna só ProjectMember. Em projeto com apenas o dono, respondeu lista vazia. O detalhe de tarefa usa project.members, enquanto owner é separado.

**Impacto:** O dono não aparece para atribuir uma tarefa a si mesmo pela interface.

**Cenário:** Criar projeto sem outros membros e abrir a seleção de responsável.

**Ação:** Unificar participantes em DTO incluindo owner com papel efetivo ADMIN, sem criar um registro de membro para ele.

**Aceite da correção:** Dono aparece exatamente uma vez no endpoint e nos seletores; permanece proprietário pelo campo owner.

- [devBoard-backend/src/main/java/com/devboard/service/MemberService.java:134](../../devBoard-backend/src/main/java/com/devboard/service/MemberService.java) — Lista somente registros de membros.
- [devBoard-frontend/src/app/features/board/task-detail/task-detail.component.ts:81](../../devBoard-frontend/src/app/features/board/task-detail/task-detail.component.ts) — Seleção omite owner.
- [docs/spec-members.md:206](../../docs/spec-members.md) — Contrato exige dono e membros.

### NOTIF-01 — O módulo de notificações permanece ausente

**Alta · Lacuna · Inventário · Notificações · Esforço G**

Não há entidade, migration, NotificationService, endpoints, preferências ou scheduler de prazo/limpeza. As 14 condições de aceite da spec não podem ser declaradas concluídas.

**Impacto:** Atribuições, menções, prazos e eventos da equipe não geram os avisos previstos na v1.0.

**Cenário:** Atribuir tarefa ou mencionar um membro não cria notificação.

**Ação:** Entregar uma fatia completa: modelo, preferências, deduplicação/precedência, eventos após commit, API, interface e rotinas idempotentes.

**Aceite da correção:** Validar os 14 critérios da spec, incluindo autor, ex-membro, preferências e duplicidade de prazo.

- [docs/spec-notifications.md:229](../../docs/spec-notifications.md) — 14 critérios de aceite.
- [devBoard-backend/src/main/java/com/devboard/service/TaskCommentService.java:31](../../devBoard-backend/src/main/java/com/devboard/service/TaskCommentService.java) — O próprio comentário documenta a pendência.

### SEARCH-01 — Labels existem; a busca avançada ainda não foi entregue

**Alta · Lacuna · Inventário + leitura · Busca e labels · Esforço M**

Há LabelService e mapeamento GitHub, mas falta GET /api/projects/{projectId}/tasks/search. A busca do quadro só consulta título; faltam descrição, unassigned, labelMatch=all, overdue e ordenação paginada conforme a spec.

**Impacto:** A v1.0 permanece incompleta e a busca perde utilidade à medida que o quadro cresce.

**Cenário:** Buscar texto que só aparece na descrição ou pedir tarefas sem responsável.

**Ação:** Implementar busca paginada com filtros AND e ordenação semântica; compartilhar a lógica com os filtros do quadro.

**Aceite da correção:** Testes de descrição, combinação de filtros, todas as labels, overdue sem DONE e limite 100.

- [docs/spec-labels-search.md:124](../../docs/spec-labels-search.md) — Contrato de busca não implementado.
- [devBoard-backend/src/main/java/com/devboard/service/BoardService.java:174](../../devBoard-backend/src/main/java/com/devboard/service/BoardService.java) — Busca atual restrita ao título.
- [devBoard-backend/src/main/java/com/devboard/service/LabelService.java:29](../../devBoard-backend/src/main/java/com/devboard/service/LabelService.java) — Labels já existem; não repetir o achado antigo de ausência total.

### ACT-01 — O histórico continua centrado em tarefas

**Média · Lacuna · Inventário · Atividades · Esforço M**

ActivityService grava TaskActivity e lista por tarefa. Falta o endpoint de atividades do projeto e eventos de projetos, boards, papéis e convites. Editar e apagar comentário também não publicam eventos.

**Impacto:** A trilha de auditoria da equipe não cobre as operações descritas na spec.

**Cenário:** Mudar papel de membro ou excluir comentário não aparece no histórico consolidado esperado.

**Ação:** Modelar atividade do projeto com referência opcional à tarefa e emitir eventos de domínio para as categorias previstas.

**Aceite da correção:** Acesso Viewer ao histórico paginado de projeto e registros das categorias da spec; API sem edição/exclusão de atividades.

- [devBoard-backend/src/main/java/com/devboard/service/ActivityService.java:65](../../devBoard-backend/src/main/java/com/devboard/service/ActivityService.java) — Somente visão por tarefa.
- [docs/spec-notifications.md:168](../../docs/spec-notifications.md) — Endpoint de histórico do projeto exigido.

### QUAL-01 — A suíte verde ainda não constitui um gate de entrega

**Alta · Lacuna · Execução + configuração · Qualidade · Esforço M**

Frontend mediu 69,17% de linhas, abaixo de 70%; funções 45,59% e branches 48,43%. O backend não tem JaCoCo configurado. Não há workflow CI, script de lint ou suíte Cypress/E2E versionada.

**Impacto:** Regressões de contrato e autorização podem ser incorporadas sem validação automática suficiente.

**Cenário:** Os 283 testes passam mesmo com os defeitos de API reproduzidos nesta rodada.

**Ação:** Criar regressões para os achados; configurar cobertura ≥70% com denominador explícito, CI e os E2E de login/criar/mover. Adicionar lint e formatação previstos no guia.

**Aceite da correção:** Pipeline executa builds, testes e cobertura, falhando abaixo do limite; E2E validam os fluxos centrais.

- [devBoard-backend/pom.xml:106](../../devBoard-backend/pom.xml) — Sem JaCoCo/check no build.
- [devBoard-frontend/karma.conf.cjs:10](../../devBoard-frontend/karma.conf.cjs) — Sem limiar mínimo.
- [devBoard-frontend/package.json:4](../../devBoard-frontend/package.json) — Sem lint/E2E.

### QUAL-02 — Os testes dependem de configuração manual e toleram erro de navegação

**Média · Risco · Execução · Testes · Esforço P**

Sem variáveis locais, 21 testes de integração falharam ao abrir o contexto PostgreSQL. Em banco isolado, todos passaram. Karma reportou NG04002 para projects/1 apesar de 106 sucessos.

**Impacto:** Onboarding e CI pouco reproduzíveis; console verde não significa cenário corretamente simulado.

**Cenário:** Executar mvn verify em checkout novo ou observar o console do teste de componente.

**Ação:** Definir perfil de teste isolado e documentar o banco descartável; configurar roteamento de testes e falhar em erros inesperados.

**Aceite da correção:** Uma instrução reproduz a suíte sem dados pessoais; console livre de erros inesperados. Não classificar NG04002 do teste como falha da rota real.

- [devBoard-backend/src/test/java/com/devboard/security/JwtAuthenticationIntegrationTest.java:23](../../devBoard-backend/src/test/java/com/devboard/security/JwtAuthenticationIntegrationTest.java) — Usa datasource normal sem perfil de teste próprio.
- [devBoard-frontend/karma.conf.cjs:9](../../devBoard-frontend/karma.conf.cjs) — Runner não torna erro inesperado do console uma falha de teste.

### GH-01 — A importação de colaboradores continua síncrona e sem paginação

**Média · Defeito · Leitura · GitHub · Esforço M**

MemberService abre transação e faz chamadas HTTP no loop. GithubClient busca uma resposta de colaboradores sem seguir páginas e consulta email público por pessoa.

**Impacto:** Equipes de repositórios maiores podem ser importadas parcialmente; rede lenta prende uma transação e a requisição.

**Cenário:** Importar um repositório com colaboradores distribuídos em mais de uma página.

**Ação:** Paginar, limitar a coleta às pessoas selecionadas quando possível e processar coleta/importação em job com transações curtas.

**Aceite da correção:** Cliente simulado com duas páginas retorna todos os selecionados; a resposta HTTP não espera a importação externa.

- [devBoard-backend/src/main/java/com/devboard/service/MemberService.java:194](../../devBoard-backend/src/main/java/com/devboard/service/MemberService.java) — Importação dentro de método transacional síncrono.
- [devBoard-backend/src/main/java/com/devboard/service/github/GithubClient.java:119](../../devBoard-backend/src/main/java/com/devboard/service/github/GithubClient.java) — Uma resposta sem paginação.

### GH-02 — Retry de escrita externa pode duplicar efeitos remotos

**Alta · Risco · Inferência · GitHub · Esforço M**

GithubJobService.execute envolve chamadas externas e persistência numa transação. Se a chamada remota concluir e uma etapa posterior falhar, o rollback perde a referência local e o listener pode executar a chamada novamente.

**Impacto:** Possível issue ou webhook duplicado; divergência entre estado local e remoto.

**Cenário:** createIssue conclui, syncLabels lança falha transitória e o listener repete CREATE_ISSUE. Não foi simulado com falha injetada nesta rodada.

**Ação:** Persistir identidade/estado da operação e reconciliar o resultado remoto antes de repetir; separar etapas recuperáveis e tornar cada operação idempotente.

**Aceite da correção:** Teste injeta falha após sucesso remoto e verifica uma única issue e um único webhook após retry.

- [devBoard-backend/src/main/java/com/devboard/service/github/GithubJobService.java:73](../../devBoard-backend/src/main/java/com/devboard/service/github/GithubJobService.java) — Escrita externa antecede outras etapas que podem lançar exceção.
- [devBoard-backend/src/main/java/com/devboard/service/github/GithubJobService.java:76](../../devBoard-backend/src/main/java/com/devboard/service/github/GithubJobService.java) — Falha posterior pode reverter a associação local.
- [devBoard-backend/src/main/java/com/devboard/async/GithubEventListener.java:16](../../devBoard-backend/src/main/java/com/devboard/async/GithubEventListener.java) — Retry repete a operação completa.

### OPS-01 — Entregas PENDING podem ficar sem retomada após reinício ou falha

**Média · Risco · Inferência · Resiliência · Esforço M**

O webhook grava payload e dispara um evento em memória após commit. Após três falhas, o listener retorna; não há varredura para retomar PENDING. Reentrega com o mesmo id é descartada pelo INSERT ON CONFLICT.

**Impacto:** Um evento aceito pode nunca atualizar o quadro, embora o payload permaneça salvo até a limpeza.

**Cenário:** Reiniciar após persistir a entrega e antes do listener, ou esgotar as tentativas.

**Ação:** Usar a própria tabela de entregas como trabalho recuperável: status, tentativas, erro, nextAttemptAt e rotina de retomada idempotente. Não é necessário introduzir uma fila externa para a v1.

**Aceite da correção:** Reinício com PENDING e esgotamento transitório têm recuperação observável sem duplicar efeito.

- [devBoard-backend/src/main/java/com/devboard/service/github/GithubWebhookService.java:41](../../devBoard-backend/src/main/java/com/devboard/service/github/GithubWebhookService.java) — Reentrega não agenda novamente uma entrega já persistida.
- [devBoard-backend/src/main/java/com/devboard/async/GithubEventListener.java:31](../../devBoard-backend/src/main/java/com/devboard/async/GithubEventListener.java) — Tentativas terminam sem retomar no futuro.
- [devBoard-backend/src/main/java/com/devboard/scheduler/GithubCleanupScheduler.java:11](../../devBoard-backend/src/main/java/com/devboard/scheduler/GithubCleanupScheduler.java) — Scheduler existente só limpa registros.

### FRONT-03 — O quadro exibe controles sem considerar o papel efetivo

**Média · Lacuna · Inventário + template · Permissões na interface · Esforço M**

Há authGuard, mas não RoleGuard/hasRole. No quadro, editar/excluir colunas, criar/arquivar tarefas e drag não dependem do papel.

**Impacto:** Viewers encontram ações que o backend recusará; a interface contradiz a matriz de permissões.

**Cenário:** Abrir o Kanban como Viewer e tentar criar coluna ou mover tarefa.

**Ação:** Disponibilizar papel efetivo no contexto e condicionar ações; manter a autorização central do backend.

**Aceite da correção:** Matriz de componentes Owner/Admin/Developer/Viewer exibe somente ações válidas, incluindo regra de tarefa própria.

- [devBoard-frontend/src/app/features/board/board-view/board-view.component.html:73](../../devBoard-frontend/src/app/features/board/board-view/board-view.component.html) — Controle não condicionado por papel.
- [devBoard-frontend/src/app/app.routes.ts:2](../../devBoard-frontend/src/app/app.routes.ts) — Guard de autenticação sem verificação de papel.

### AUTH-02 — Recuperação não usa a chave composta email + IP

**Média · Divergência · Leitura · Rate limit · Esforço P**

forgot-password usa somente #request.email. No reset, o contador roda dentro do serviço, depois da validação do body, deixando payloads inválidos fora do contador.

**Impacto:** Um terceiro pode esgotar a cota de um email; a proteção não segue a chave descrita no guia.

**Cenário:** Solicitações ao mesmo email a partir de origens distintas compartilham a cota; senha inválida falha antes do consumo.

**Ação:** Normalizar email e obter IP de origem conforme a implantação; definir quais tentativas contam e aplicar a proteção na etapa correspondente.

**Aceite da correção:** Testar chaves compostas, normalização, limite e Retry-After sem vazar existência de conta.

- [devBoard-backend/src/main/java/com/devboard/controller/PasswordResetController.java:25](../../devBoard-backend/src/main/java/com/devboard/controller/PasswordResetController.java) — Chave composta ausente.
- [devBoard-backend/src/main/java/com/devboard/controller/PasswordResetController.java:38](../../devBoard-backend/src/main/java/com/devboard/controller/PasswordResetController.java) — Validação precede o contador do serviço.

### PERF-01 — Listar boards carrega tarefas para depois descartá-las

**Média · Dívida · Leitura · Desempenho · Esforço P**

listBoards consulta colunas por board, carrega tarefas e contagens, monta DTOs de cards e então substitui tasks por lista vazia.

**Impacto:** Custo proporcional ao número de tarefas para uma tela que só precisa de metadados e contagens.

**Cenário:** Projeto com vários boards e centenas de tarefas.

**Ação:** Usar DTO resumido e contagens agrupadas; consultar colunas de todos os boards em lote.

**Aceite da correção:** Listagem sem carregar entidades Task; quantidade de consultas estável ao aumentar boards e tarefas.

- [devBoard-backend/src/main/java/com/devboard/service/BoardService.java:124](../../devBoard-backend/src/main/java/com/devboard/service/BoardService.java) — Cards são mapeados e depois descartados.

### PERF-02 — O detalhe de tarefa contorna a paginação de histórico e comentários

**Média · Divergência · Leitura · Paginação · Esforço P**

getById, update e move carregam todos os comentários e atividades para TaskResponse, apesar dos endpoints paginados separados.

**Impacto:** Uma tarefa antiga cresce sem limite na resposta; mover um card passa a carregar todo o histórico.

**Cenário:** Tarefa com muitos comentários e atividades.

**Ação:** Usar contagens/resumo no detalhe e consultar abas paginadas; retornar payload mínimo para movimento.

**Aceite da correção:** Mover tarefa não consulta todas as atividades/comentários; paginação é o único caminho para listas crescentes.

- [devBoard-backend/src/main/java/com/devboard/service/TaskService.java:283](../../devBoard-backend/src/main/java/com/devboard/service/TaskService.java) — Consulta não paginada no DTO detalhado.
- [devBoard-backend/src/main/java/com/devboard/service/TaskService.java:287](../../devBoard-backend/src/main/java/com/devboard/service/TaskService.java) — Histórico integral em várias respostas.

### FRONT-04 — 401 remove o token, mas não redireciona ao login

**Média · Divergência · Leitura · Sessão e erros · Esforço P**

O interceptor remove devboardToken e deixa a pessoa na tela atual. Para 5xx, usa a mensagem recebida em vez de forçar mensagem genérica.

**Impacto:** Depois de expirar a sessão, a tela permanece aberta e a pessoa encontra novas falhas até navegar ou recarregar.

**Cenário:** Receber 401 enquanto a pessoa está no board.

**Ação:** Centralizar remoção do token no AuthService e redirecionar ao login preservando retorno seguro; normalizar 403/5xx conforme o guia. Não chamar um endpoint protegido para encerrar uma sessão já inválida.

**Aceite da correção:** Teste de interceptor verifica remoção do token e navegação para 401, além das mensagens para 403/5xx.

- [devBoard-frontend/src/app/core/interceptors/error.interceptor.ts:17](../../devBoard-frontend/src/app/core/interceptors/error.interceptor.ts) — Só remove storage; não há navegação.

### DOC-01 — As fontes de verdade discordam sobre acesso sem vínculo

**Baixa · Decisão · Documentação · Governança · Esforço P**

AGENTS exige 404 para ocultar a existência; spec-projects exige 403. PermissionService.requireRole devolve 404, enquanto requireOwner devolve 403 para não proprietários sem resolver vínculo.

**Impacto:** Não há um critério único para testes e revisão da autorização. Pela precedência do projeto, a spec governa o comportamento, mas precisa de uma decisão explícita de produto/segurança.

**Cenário:** GET de projeto por pessoa sem vínculo e DELETE do mesmo projeto têm políticas diferentes.

**Ação:** Escolher e registrar uma política em todas as specs e no guia; aplicar a mesma resolução central a operações de dono.

**Aceite da correção:** Uma matriz de contrato define os status de inexistente, sem vínculo e vínculo insuficiente em todos os endpoints.

- [docs/spec-projects.md:161](../../docs/spec-projects.md) — Spec contradiz a política do guia.
- [devBoard-backend/src/main/java/com/devboard/security/PermissionService.java:74](../../devBoard-backend/src/main/java/com/devboard/security/PermissionService.java) — Caminho de dono não resolve o vínculo primeiro.

## Evolução desde a auditoria anterior

- **GH-01 antigo — Superado em grande parte:** A integração GitHub de negócio agora tem implementação e testes; não deve mais ser descrita como inexistente.
- **LABEL-01 antigo — Parcialmente resolvido:** Labels existem; a busca avançada continua pendente.
- **TASK-01 antigo — Corrigido no código atual:** Comentário próprio agora exige vínculo via PermissionService em update/delete.
- **BOARD-01 antigo — Corrigido no código atual:** deleteBoard verifica qualquer tarefa com existsByColumnBoardId e retorna conflito.
- **BOARD-02 antigo — Reclassificado:** Casos de FK agora retornam 409 pelo handler; não repetir o 500 histórico. O movimento em lote ainda perde completedAt.
- **FRONT-04 antigo — Corrigido no template:** Erro de aceite do convite agora aparece também com invite carregado.
- **Gestão de boards — Evoluiu:** Existem configuração, arquivamento, restauração e testes de ciclo de vida.
- **Estrutura de segurança — Base preservada:** AES-GCM via converter, hash SHA-256, BCrypt 10, DTOs, relações LAZY e autorização central estão presentes.

## Método e limites

- Clientes GitHub foram mockados nos testes; não houve operação contra contas ou repositórios externos.
- Não foi feito pentest externo, teste de carga, verificação visual de todas as telas, avaliação integral de acessibilidade ou varredura de CVEs.
- Cobertura do backend não foi medida nesta rodada; o pom não configura JaCoCo. A cobertura Angular refere-se ao código instrumentado pelo runner, sem provar cobertura de todos os arquivos.
- Riscos de concorrência, login CSRF e duplicação remota são inferências do código, não explorações reproduzidas.
- A matriz de módulos indica presença e lacunas; não é certificação de cada critério de aceite. As specs são a referência para fechar a v1.0.

Revisão estática dirigida pelos riscos e critérios das specs, builds, suíte atual e reproduções locais selecionadas. As evidências indicam arquivos e linhas da baseline. Não foi atribuído percentual artificial de conclusão. Os itens de presença/ausência foram verificados por inventário; isso não substitui testes de aceite.

Referências primárias: o [Spring documenta o rollback por exceções runtime](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/rolling-back.html); o [Angular documenta a seleção de ambientes por configuração](https://angular.dev/tools/cli/environments); a [RFC 9700 descreve a proteção CSRF no OAuth](https://www.rfc-editor.org/rfc/rfc9700.html#section-4.7). A aplicação dessas regras aos fluxos locais é uma análise desta auditoria.

## Manutenção desta rodada

- Abrir `relatorio-2026-11-04.html`: relatório interativo autocontido; as escolhas da pauta ficam apenas no navegador.
- `node docs/auditoria/gerar-2026-11-04.mjs` recompõe HTML/Markdown/JSON usando a fotografia. **Não executa testes nem cria uma auditoria nova.** Os dados precisam ser revalidados antes de mudar data/versão.
- `reproduzir-2026-11-04.mjs` usa exclusivamente API 127.0.0.1:18084 e PostgreSQL descartável 127.0.0.1:55434, banco devboard_audit. Não deve apontar para ambiente real.
- Nenhuma credencial real foi lida ou publicada; as instâncias isoladas usaram chaves exclusivamente de teste. Não foram aplicadas correções de produto.
