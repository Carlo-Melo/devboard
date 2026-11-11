# Spec — Criar issue automaticamente ao criar tarefa no Backlog

**Estado:** especificação de funcionalidade a implementar; não representa comportamento já validado.

**Leitura obrigatória:** `AGENTS.md` da raiz, `spec-tasks.md`, `spec-board-kanban.md`, `spec-github-integration.md`, `spec-labels-search.md` e `teste-github-local.md`. A integração continua delimitada pelo **board**, não pelo projeto.

## 1. Objetivo e fluxo

Quando uma pessoa criar uma tarefa na coluna de papel `BACKLOG` de um board com repositório GitHub ativo e com esta automação habilitada, o devBoard salva a tarefa e cria, em segundo plano, uma issue no repositório daquele board. A issue criada fica vinculada à tarefa original. A criação da tarefa deve continuar funcionando mesmo quando o GitHub falhar.

Exemplo: uma pessoa cria a tarefa devBoard `#42`, “Corrigir login”, no Backlog do board `Backend`, vinculado a `equipe/backend`. O devBoard retorna a tarefa criada, solicita a criação da issue naquele repositório e, após sucesso, mostra na tarefa o número e o link da issue. O número da issue GitHub é independente do ID `#42` da tarefa.

## 2. Escopo e configuração

- Criar a configuração por board **“Criar issue ao criar tarefa no Backlog”**, independente de **“Importar novas issues”** e **“Fechar ou reabrir issue conforme a tarefa”**. O dono e `ADMIN` podem alterá-la nas configurações GitHub do board; os demais podem consultar, mas não alterar.
- Nos vínculos já existentes durante a migration, iniciar **desligada**, evitando criar issues inesperadamente. Para um novo vínculo, iniciar **ligada**, com o estado visível e alterável na tela de configurações do board. Reconectar um vínculo suspenso preserva a escolha anterior.
- A configuração deve ser persistida, exposta nos DTOs de `GET` e `PUT /api/boards/{boardId}/github-settings` e espelhada no frontend. Para clientes antigos, um `PUT` que omita o novo campo preserva seu valor; não deve desligá-lo implicitamente. Ao desvincular e criar um novo vínculo aplica-se o padrão de novo vínculo.
- A automação se aplica a **todos os tipos de tarefa**, inclusive `OTHER`, valor padrão da criação rápida. A condição é o papel semântico `BACKLOG`, não o nome ou a posição visual da coluna.
- Só tarefas criadas no devBoard depois que a configuração estiver ligada entram no fluxo. Não criar issues retroativamente, ao movimentar uma tarefa existente para Backlog, ao importar issue do GitHub, nem ao receber ou reprocessar webhook. Uma tarefa criada em outra coluna não ganha issue automaticamente, mesmo se depois for movida ao Backlog.
- Não criar outra issue quando a solicitação de criação já vincula uma issue existente. Um board sem repositório continua aceitando tarefas normalmente, sem agendamento da automação.
- Com o board arquivado, projeto arquivado, vínculo suspenso ou ausente, não efetuar chamadas de criação ao GitHub. Após reconexão ou restauração não se cria automaticamente uma issue para tarefas criadas enquanto a integração estava indisponível. Uma tarefa criada com integração suspensa continua sendo criada localmente e informa que a automação não pôde ser iniciada.
- A configuração e o comportamento não dependem de webhook ativo: o devBoard cria a issue pela API do GitHub. O encaminhamento do webhook é necessário para receber eventos posteriores do GitHub no teste local.

## 3. Conteúdo da issue e vínculo

- Usar o título e a descrição da tarefa como título e corpo da issue. Se não houver descrição, criar a issue sem descrição visível, preservando apenas os metadados técnicos necessários à conciliação descrita abaixo.
- Copiar as labels da tarefa conforme as regras e permissões de `spec-labels-search.md` e da integração existente. A criação e o vínculo da issue são considerados bem-sucedidos mesmo se uma etapa posterior de sincronização de labels falhar; registrar essa falha separadamente e **não criar outra issue** para tentar copiar as labels.
- Não atribuir automaticamente responsáveis da issue nesta funcionalidade. Sincronização posterior de responsáveis e estado segue a spec de integração.
- Persistir ID global, número e URL da issue retornados pelo GitHub, relacionados somente à tarefa e ao repositório do board. Registrar uma atividade identificável “Issue criada no GitHub” após o vínculo confirmado; a atividade não deve ser duplicada por repetição de eventos.
- A tarefa pode ser editada ou movimentada enquanto a operação estiver pendente. A issue usa um retrato do título e da descrição no momento do agendamento; o processamento não sobrescreve edições posteriores da tarefa. A sincronização de edições futuras segue as regras já existentes e não é ampliada por esta spec.

## 4. Operação assíncrona, estados e permissões

- Criar um registro durável da operação na **mesma transação** que cria a tarefa; não chamar a API GitHub antes do commit. Iniciar o processamento após o commit, em outro bean e no executor GitHub. Uma falha ou reinício após o commit não pode apagar a tarefa nem perder silenciosamente uma operação pendente. Usar nova migration e preservar dados e migrations existentes.
- A criação de tarefa continua exigindo permissão `DEVELOPER`, conforme a spec de tarefas. A criação automática usa a credencial do vínculo GitHub do board, não exige que cada criador tenha uma conta GitHub própria e deve respeitar os limites de permissão concedidos a essa credencial. Não expor tokens, conteúdo secreto ou respostas sensíveis nos logs, DTOs ou interface.
- Antes de enviar ao GitHub e antes de aplicar o resultado local, verificar tarefa, projeto e board, repositório e geração do vínculo. Se uma operação ainda não enviada estiver obsoleta porque a tarefa foi arquivada, o projeto ou board foi arquivado, o vínculo foi removido, suspenso ou substituído, cancelá-la sem criar issue. Desligar a automação impede novos agendamentos; não cancela operações já agendadas.
- Se uma mudança ocorrer enquanto uma chamada já estiver em andamento, não prometer cancelamento remoto: a issue pode ter sido criada. Preservar os dados para conciliação, não excluir nem criar outra issue automaticamente e não associar o resultado a um repositório diferente. Uma tarefa arquivada conserva seu histórico e vínculo se o resultado puder ser associado com segurança ao vínculo original; em caso contrário, sinalizar necessidade de conciliação.
- Expor no detalhamento da tarefa um estado legível: **não solicitada**, **pendente**, **em andamento**, **vinculada**, **falhou**, **cancelada** ou **conciliação necessária**. A resposta inicial de criação pode mostrar `PENDING`; não deve afirmar que a issue já foi criada. O usuário consegue atualizar a tela para consultar o estado, sem exigir atualização em tempo real.
- Em falha definitiva, mostrar mensagem compreensível sem segredo e permitir que usuário autorizado pela regra de edição da tarefa solicite nova tentativa depois de corrigir a causa. Somente permitir um novo envio quando for seguro concluir que não existe issue criada para aquela operação. Enquanto houver resultado incerto, mostrar **conciliação necessária**, orientar a verificação do repositório e não oferecer repetição cega.
- Falhas transitórias que comprovadamente ocorreram antes do envio podem ter até três tentativas com espera crescente. Timeout, desconexão após envio, resposta ambígua ou falha local após criação remota exigem conciliação antes de qualquer novo envio; não presumir que a issue não existe. Limite de taxa e falhas definitivas devem respeitar as regras gerais de `AGENTS.md`.

## 5. Idempotência e concorrência

O GitHub pode criar a issue mesmo quando a resposta não chega ao devBoard. O webhook `issues.opened` ou a sincronização manual também podem chegar antes da gravação do vínculo. Uma verificação apenas de `task.githubIssueId == null` não resolve essas situações.

- Cada operação deve ter identificador aleatório estável e único, persistido antes do envio e incluído na issue como marcador técnico discreto, por exemplo em comentário HTML no corpo. O marcador não pode conter token, dado pessoal ou informação sensível. Preservar a descrição visível da tarefa.
- Webhook e importação devem reconhecer uma issue cujo marcador corresponda exatamente a uma operação local conhecida do mesmo repositório e geração, e associá-la à tarefa original, em vez de criar outra tarefa. Tratar essa associação, o processamento do job e o vínculo manual com controles transacionais de concorrência e unicidade. Um marcador desconhecido, alterado ou pertencente a outro vínculo não autoriza associação; seguir as regras normais de importação sem confiar em texto arbitrário para atravessar boards.
- Se um resultado for desconhecido, procurar e conciliar a issue pelo marcador no repositório correto antes de repetir. Uma pesquisa incompleta, erro de acesso, atraso de indexação, marcador removido ou possibilidade de chamada ainda em andamento não comprovam ausência. Nesses casos manter **conciliação necessária**, sem segunda criação automática. A interface e os registros devem permitir a pessoa identificar a tarefa e o repositório para investigação.
- Reentrega do mesmo webhook, execução concorrente, sincronização manual e reinício não podem criar tarefa duplicada a partir de uma issue reconhecida nem disparar nova criação para a mesma operação. Se uma pessoa tentar vincular ou criar outra issue para a tarefa enquanto essa operação estiver pendente, em andamento ou incerta, rejeitar com `409` e explicar a situação; após falha definitiva segura, permitir recuperação pelas regras de permissão.
- Se a issue for criada mas a resposta ou a gravação do vínculo falhar, preservar a operação para conciliação. Se não for possível provar com segurança o resultado, priorizar evitar duplicação em vez de alegar entrega garantida ou repetir silenciosamente.

## 6. Interface e contrato

- Incluir a opção nas automações do board, com texto explicando que novas tarefas criadas no Backlog passam a gerar issues no repositório vinculado. Não alterar o formulário de criação rápida nem exigir um clique adicional para cada tarefa.
- Exibir o estado da operação e, quando disponível, número e link da issue nos detalhes da tarefa. Falha deve informar que a tarefa continua salva no devBoard. Não mostrar sucesso da criação remota antes da confirmação.
- `POST /api/tasks` mantém a resposta de criação local e seus erros existentes. Estender os DTOs necessários com o estado da criação automática, valores documentados e dados de issue já existentes; manter contratos de backend e frontend alinhados. A confirmação de criação da tarefa não é confirmação de criação da issue.
- Para repetição segura, disponibilizar uma ação autenticada e autorizada no detalhe da tarefa e um endpoint próprio ou adaptar o endpoint existente `POST /api/tasks/{id}/github-issue/create`, mantendo sua semântica assíncrona. Uma operação pendente, incerta ou com issue já vinculada retorna conflito, sem iniciar outra. Definir resposta clara para falha que não permite repetição e refletir o resultado na interface.

O campo `githubIssueCreationStatus` da resposta detalhada da tarefa usa os valores `NOT_REQUESTED`, `PENDING`, `IN_PROGRESS`, `LINKED`, `FAILED`, `CANCELLED` e `RECONCILIATION_REQUIRED`. `githubIssueCreationRepository` identifica o repositório de origem da operação, inclusive quando ela precisa de investigação. Quando houver vínculo, `githubIssueId` é o identificador global, `githubIssueNumber` é o número no repositório, `githubIssueUrl` é o endereço e `githubIssueState` é `OPEN` ou `CLOSED`, quando conhecido. A resposta `202` da ação de criação informa apenas que o processamento foi agendado.

## 7. Pontos existentes que a implementação deve considerar

- `TaskService.create` hoje salva a tarefa e pode receber `githubIssueId`; não cria issue automaticamente. Existem mais de um fluxo visual de criação de tarefa: todos devem seguir a mesma regra no backend.
- `TaskGithubService.createIssue` e o job `CREATE_ISSUE` já existem, mas sua existência **não comprova** idempotência, persistência durável ou tratamento da corrida com `issues.opened`. Adaptar e reaproveitar o que for seguro, sem criar dois caminhos concorrentes de criação.
- O processamento atual de issue pode importar uma tarefa ao receber `opened` ou durante sincronização. Ajustar ambos para reconhecer a criação originada no devBoard antes de importar. O processamento assíncrono deve sobreviver às condições previstas nesta spec e às regras de suspensão/geração da integração.
- O ambiente pode conter alterações não commitadas. Preservar o trabalho existente e seguir `AGENTS.md`; não fazer deploy nem modificar repositório GitHub real sem ambiente e ações explicitamente autorizados.

## 8. Critérios de aceite e testes

- [ ] Com a opção ligada, criar tarefa por cada fluxo de interface em coluna `BACKLOG` salva a tarefa imediatamente e agenda uma única criação de issue no repositório do board.
- [ ] Issue criada usa título e descrição agendados, preserva a tarefa original e mostra número, URL, estado e atividade de vínculo; os IDs da tarefa e issue não são confundidos.
- [ ] Todos os tipos são elegíveis; tarefa criada em outra coluna ou movida depois para Backlog não cria issue automaticamente.
- [ ] Opção desligada, ausência de repositório, vínculo suspenso e tarefa já vinculada não geram nova issue. A migração de boards existentes não liga a opção; novos vínculos iniciam ligados; alteração e reconexão preservam a escolha definida acima.
- [ ] Importação, webhook `opened`, sincronização e reentrega não criam issue ou tarefa duplicada, inclusive quando chegam antes da resposta da criação.
- [ ] Uma issue não é associada a outro board/repositório; markers desconhecidos ou incompatíveis não causam vínculo indevido. Criar/vincular manualmente durante operação pendente ou incerta retorna `409`.
- [ ] GitHub indisponível, credencial inválida ou permissão insuficiente não desfazem a tarefa; o estado e o erro apropriados aparecem na interface sem expor segredos.
- [ ] Timeout após criação remota, falha de persistência local após sucesso, reinício, busca inconclusiva e remoção do marcador não causam segunda criação cega; conciliação segura recupera o vínculo quando possível.
- [ ] Arquivamento, desvínculo, suspensão e troca de geração antes do envio cancelam a operação; corrida com chamada em andamento preserva dados e segue a regra de conciliação.
- [ ] Falha ao sincronizar labels depois de criar a issue não cria outra issue. Edição ou movimentação da tarefa durante o job não é desfeita.
- [ ] Somente dono/`ADMIN` altera a configuração; os testes cobrem papéis, `PUT` sem o novo campo, paginação/concorrência pertinentes, erros e isolamento por board.
- [ ] Testes automatizados distinguem cliente GitHub simulado de testes reais. Para validação real, usar repositório de teste separado e explicitamente autorizado: criar tarefa no Backlog, confirmar exatamente uma issue e um vínculo, verificar webhook e sincronização sem duplicação, e registrar limitações e recursos criados. Sem autorização, não modificar GitHub e reportar a validação real como pendente.

## 9. Pedido pronto para outra IA

> Implemente `docs/spec-github-issue-automatica.md` neste repositório. Leia primeiro o `AGENTS.md` da raiz e as specs indicadas. Preserve todas as alterações não commitadas, crie migrations novas e não faça deploy nem modifique recursos GitHub reais sem autorização explícita do ambiente de teste. Implemente backend, frontend e testes; diferencie testes simulados de validação real e informe qualquer pendência.
