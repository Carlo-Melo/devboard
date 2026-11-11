# Spec — Automação de tarefas por commits GitHub em localhost

**Estado:** especificação para implementar e validar; não certifica que o fluxo atual esteja pronto.

**Leitura obrigatória:** `AGENTS.md`, `spec-github-integration.md`, `spec-board-kanban.md`, `spec-tasks.md`, `spec-authentication.md` e `teste-github-local.md`. Esta spec detalha a validação local do fluxo de commit; as regras gerais da integração continuam aplicáveis.

## 1. Objetivo

Permitir que uma equipe rode frontend, backend e banco localmente e valide, com eventos reais do GitHub, a movimentação automática de uma **tarefa entre colunas de um board** depois de um commit e seu push. O resultado deve poder ser conferido no quadro e no histórico da tarefa.

O teste usa a API e um repositório reais do GitHub. Não se pressupõe uma API de homologação separada. Commits, branches e outras alterações remotas são reais; recomenda-se um repositório dedicado a testes. Um commit que permanece apenas no computador não produz webhook do GitHub.

## 2. Escopo

- Subir e configurar o devBoard localmente sem sobrescrever dados ou segredos existentes.
- Autenticar com GitHub, vincular um repositório de teste a um board e configurar a automação de commit.
- Encaminhar eventos reais assinados do GitHub ao backend local por GitHub CLI e processá-los de forma assíncrona.
- Identificar a tarefa, registrar o commit e movimentá-la conforme as regras da integração.
- Documentar diagnóstico e validar o fluxo real ponta a ponta, além dos testes automatizados.

A criação automática de issues é tratada em `spec-github-issue-automatica.md`. Associar colunas a branches de ambiente, como `development` e `main`, não faz parte desta entrega. O fluxo local não substitui a configuração de webhooks de produção.

## 3. Ambiente e configuração

1. Frontend, backend e PostgreSQL devem poder rodar localmente, com dados persistidos entre reinícios. O ambiente isolado com Docker e Mailpit é uma opção documentada; reiniciar não apaga containers, volumes nem banco existentes.
2. Usar por padrão frontend em `http://localhost:4200`, API em `http://localhost:8080` e endpoint `POST /webhook/github`. Se forem escolhidas outras portas, frontend, CORS, URL base dos emails, callback OAuth e URL de encaminhamento devem corresponder às portas realmente usadas. A indisponibilidade de uma porta deve ser comunicada; não encerrar processos de outros projetos sem autorização.
3. Configurar um OAuth App GitHub com client ID e secret válidos e callback local compatível com o registrado no GitHub; não presumir que credenciais preenchidas sejam válidas. Configurar JWT, chave de criptografia e segredo de webhook via ambiente ou arquivo local não versionado. Não mostrar segredos em mensagens, URLs de diagnóstico ou logs.
4. A pessoa usuária deve autenticar-se no devBoard, conectar o GitHub e ter acesso de escrita ao repositório. A identidade do GitHub CLI deve ter as permissões necessárias para configurar o encaminhamento. Informar claramente falhas de autenticação, autorização ou callback.
5. O modo local desativa o registro automático de webhook pelo devBoard com `GITHUB_WEBHOOK_AUTO_REGISTER=false`; não deve cadastrar `localhost` como URL pública no GitHub. O encaminhamento temporário do CLI é controlado separadamente e não é tratado como hook de propriedade do devBoard. Produção mantém seu próprio registro de webhook público e seguro.
6. O encaminhamento deve ouvir `push`, `pull_request` e `issues`, usar o mesmo segredo configurado no backend e a URL local efetiva. Deve permanecer ativo enquanto o teste ocorre. O repositório no encaminhamento deve ser o mesmo vinculado ao board e usado no push.
7. O guia operacional deve explicar pré-requisitos, instalação e autenticação do GitHub CLI, extensão `cli/gh-webhook`, configuração, inicialização, sinais de prontidão, portas alternativas, encerramento e solução de problemas. Não exigir que o usuário publique o backend nem revele credenciais.

## 4. Configuração do board e identificação

- Um board ativo é vinculado a um único repositório; o mesmo repositório não pode estar vinculado a outro board ativo, conforme a spec principal. Um projeto ou board arquivado ou integração suspensa não processa eventos.
- O dono ou `ADMIN` configura a integração. A opção **Mover ao receber commit** deve estar habilitada. A coluna de origem tem papel `BACKLOG` ou `TODO` e existe coluna de destino com papel `IN_PROGRESS`; o nome visual da coluna não altera seu papel.
- Se a lista de branches monitoradas estiver vazia, aceitar todas; caso preenchida, aceitar apenas nomes exatos presentes na lista. Não interpretar `*` como curinga.
- Identificar a tarefa ativa do board por branch registrada ou padrão `feature/task-{id}-...`; na ausência de correspondência, aceitar `#{id}` na mensagem do commit. O ID é o da tarefa devBoard, independente do número de issue GitHub. Respeitar a precedência e as regras de múltiplas referências da spec principal.
- Uma referência inexistente, a outro board ou a tarefa arquivada não movimenta nenhuma tarefa. Não revelar dados de outros projetos em mensagens ou logs.

## 5. Comportamento do push

Para cada commit recebido e identificado, registrar na tarefa hash, mensagem, autor e link para consulta. Se a automação estiver habilitada, um commit comum move uma tarefa de `BACKLOG` ou `TODO` para `IN_PROGRESS`. Commits seguintes não devem causar regressão de uma tarefa já em revisão ou concluída. Mensagens `closes #{id}`, `fixes #{id}` ou `resolves #{id}` seguem a regra de conclusão da spec principal; o usuário deve ser alertado no guia de que o próprio GitHub pode interpretar essas palavras em relação a issues reais.

O endpoint valida a assinatura antes de aceitar a entrega, identifica o repositório, registra a entrega e responde `202` sem esperar o processamento. Assinatura inválida responde `401`. A entrega é idempotente: repetir o mesmo `X-GitHub-Delivery` não duplica atividade nem movimento. O processamento revalida vínculo, estado e geração do board; não altera outros boards. Se faltar coluna de destino, houver filtro de branch ou a automação estiver desligada, nenhuma movimentação indevida deve ocorrer. Falhas de processamento devem ser registradas de modo seguro e não impedir o uso manual do quadro.

A tela deve permitir conferir o resultado ao recarregar o quadro e abrir o histórico; atualização em tempo real não é obrigatória. O recebimento `202` significa aceitação, não garante conclusão da automação.

## 6. Fluxo de validação real

1. Iniciar banco, backend e frontend; confirmar acesso à aplicação, saúde da API e conexão com o banco. Conectar a conta GitHub por OAuth e vincular um repositório de teste com pelo menos um commit inicial.
2. Ativar a automação de commit e configurar os papéis das colunas. Iniciar o encaminhamento do GitHub CLI para o endpoint local e confirmar que permanece ativo antes de fazer o push.
3. Criar uma tarefa no Backlog, anotar o ID devBoard e criar em um clone do mesmo repositório uma branch `feature/task-{id}-teste`. Fazer um commit e um push dessa branch. Em caso de commit vazio, usar clone sem alterações previamente preparadas para não incluí-las acidentalmente.
4. Aguardar o processamento, recarregar o quadro e verificar que a tarefa está em `IN_PROGRESS`. Abrir os detalhes e conferir hash, mensagem, autor e link do commit. Confirmar que nenhum outro board ou tarefa foi movido.
5. Fazer outro push e verificar que não há duplicação de movimentos indevidos. Testar uma entrega repetida com o mesmo ID e uma entrega com assinatura inválida em ambiente controlado. Conferir que um commit apenas local não movimenta a tarefa.
6. Registrar resultado, data, versão e evidências sem tokens ou segredos. Encerrar o encaminhamento quando terminar. Se o encaminhamento ficar indisponível, eventos não recebidos não devem ser declarados processados; orientar a conferir entregas e reenviar quando possível, ou gerar um novo evento de teste. O GitHub não garante reentrega automática de entregas falhas.

## 7. Diagnóstico e segurança

O guia deve distinguir pelo menos: OAuth/callback inválido; repositório ou permissão incorretos; extensão ou encaminhamento ausente; conflito `Hook already exists`; backend ou porta indisponível; assinatura inválida; `202` com processamento descartado; referência à tarefa ausente; branch filtrada; automação desligada; coluna necessária ausente; board suspenso ou arquivado; e necessidade de recarregar a tela. Explicar onde conferir logs e histórico sem expor segredos, payloads sensíveis ou tokens.

Teste local com eventos reais não deve remover hooks alheios, modificar repositórios não escolhidos ou desligar verificações de assinatura. Falhas no GitHub ou no encaminhamento não desfazem operações locais. Reprocessamento deve preservar idempotência; não prometer recuperação automática de eventos que nunca chegaram ao backend.

## 8. Critérios de aceite

- [ ] Guia permite configurar OAuth, portas e encaminhamento com segredo compartilhado sem inserir segredo no repositório ou no histórico de comandos.
- [ ] Com GitHub CLI ativo, um push real no repositório vinculado identifica a tarefa e a move de Backlog/A fazer para `IN_PROGRESS`; histórico mostra o commit correto.
- [ ] Um commit sem push não altera o quadro; um evento sem tarefa correspondente não movimenta outras tarefas.
- [ ] Branch registrada e referência `#{id}` são reconhecidas segundo a precedência definida; referência a outro board ou tarefa arquivada não causa movimento.
- [ ] Reentrega com mesmo ID não duplica atividade nem movimento; assinatura inválida é rejeitada sem alteração.
- [ ] Automação desligada, branch fora do filtro, ausência de coluna de destino e integração suspensa/arquivada não causam movimento indevido.
- [ ] Commit em tarefa já em revisão ou concluída não a move de volta para `IN_PROGRESS`.
- [ ] Backend responde `202` após aceitar entrega válida sem aguardar seu processamento; falha assíncrona é diagnosticável e não desfaz operações locais.
- [ ] O fluxo real funciona com as portas padrão e também com portas alternativas configuradas de forma consistente, inclusive callback OAuth registrado.
- [ ] Testes automatizados cobrem caminho feliz, segurança, isolamento entre boards, idempotência, filtros e regras de movimentação; a validação real é registrada separadamente.
- [ ] O guia diferencia recebimento aceito de processamento concluído e explica que eventos perdidos podem exigir reentrega ou novo push.

## 9. Referências

- [GitHub: encaminhar webhooks com GitHub CLI](https://docs.github.com/en/webhooks/testing-and-troubleshooting-webhooks/using-the-github-cli-to-forward-webhooks-for-testing)
- [GitHub: diagnóstico de webhooks e localhost](https://docs.github.com/en/webhooks/testing-and-troubleshooting-webhooks/troubleshooting-webhooks)
- [GitHub: tratamento e reentrega de webhooks](https://docs.github.com/en/webhooks/using-webhooks)
