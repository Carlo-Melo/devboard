# Testar a movimentação do Kanban com GitHub CLI

Este fluxo recebe eventos reais de um repositório GitHub sem uma URL pública para o backend. O GitHub CLI mantém uma conexão de saída e encaminha os eventos para `http://localhost:8080/webhook/github`. Exige acesso à internet e serve para desenvolvimento.

```text
commit + push → GitHub → GitHub CLI → backend local → tarefa atualizada
```

## Testar o Kanban localmente antes de usar GitHub

Com Docker Desktop, Java, Maven e Node/npm disponíveis, é possível testar cadastro, verificação de email e o quadro em um ambiente separado. O script abaixo usa PostgreSQL em `localhost:55432` e captura os emails no Mailpit; não altera o `.env` nem o banco configurado nele. Os containers mantêm seus dados entre reinícios: não os remova se quiser preservá-los. A senha gerada para esse banco fica em `%TEMP%\devboard-local-validation\db-password`; não a compartilhe nem apague enquanto precisar dos dados.

Primeiro execute `powershell -ExecutionPolicy Bypass -File .\scripts\github-local.ps1 -Action setup` para preparar o `.env` caso necessário. Configure nele JWT e chave de criptografia válidos. Depois, em um terminal na raiz:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\local-isolado.ps1
```

Em outro terminal, execute `npm start` em `devBoard-frontend`. Acesse `http://localhost:4200` e cadastre uma conta. O código de verificação chega em `http://localhost:8025`, sem envio externo; use-o para confirmar o cadastro e entrar. Crie um projeto e experimente tarefas, comentários e movimentações. O banco e os emails são exclusivos desse ambiente, separados dos dados anteriores.

Esse teste não valida OAuth nem eventos reais do GitHub. Para isso, configure credenciais OAuth válidas e, quando houver um repositório de teste autorizado, siga as etapas abaixo. O script isolado desativa o registro automático e a limpeza de hooks enquanto o backend estiver rodando; não use esse modo para operar hooks de um ambiente real.

## 1. Preparar o ambiente uma vez

Pré-requisitos: Java 17+, Maven, PostgreSQL, Node/npm, Git e [GitHub CLI](https://cli.github.com/). Escolha um repositório de teste com pelo menos um commit na branch principal e permissão para administrar webhooks. Use o mesmo repositório no CLI, no Git local e no vínculo do quadro.

Abra o PowerShell na raiz do devBoard:

```powershell
gh auth login
gh extension install cli/gh-webhook
powershell -ExecutionPolicy Bypass -File .\scripts\github-local.ps1 -Action setup
```

Se `gh auth status` já mostrar a conta correta, não precisa repetir o login. A instalação da extensão também é feita apenas uma vez.

O comando `setup` preserva o `.env` existente, acrescentando um segredo aleatório para webhooks se estiver ausente/vazio. Se não houver `.env`, copia `.env.example`; nesse caso, preencha banco, JWT, chave de criptografia e credenciais OAuth em `devBoard-backend/.env` antes de iniciar. Nenhum segredo é exibido. Não versione esse arquivo.

Os comandos `backend` e `forward` carregam o mesmo `.env`. Variáveis já preenchidas no terminal têm precedência: caso tenha definido `GITHUB_WEBHOOK_SECRET` manualmente, use o mesmo valor nos dois terminais ou remova essa variável dos dois para usar o arquivo.

## 2. Iniciar backend e frontend

Encerre a instância antiga do backend, se ela estiver usando a porta 8080. No primeiro terminal, a partir da raiz do projeto:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\github-local.ps1 -Action backend
```

O script carrega o `.env`, usa o perfil `dev` e define `GITHUB_WEBHOOK_AUTO_REGISTER=false` apenas para a execução local. Aguarde a mensagem `Started DevBoardApplication`.

Se o Maven estiver fora do PATH, o script também procura em `%USERPROFILE%/devtools/apache-maven-*/bin/mvn.cmd`. Para outra instalação, acrescente `-MavenCommand 'C:\caminho\apache-maven\bin\mvn.cmd'`.

No segundo terminal:

```powershell
cd devBoard-frontend
npm start
```

Se o frontend já estiver funcionando em `http://localhost:4200`, pode mantê-lo aberto.

## 3. Conectar o repositório ao quadro

1. Entre no devBoard e conecte sua conta GitHub. Para contas locais, verifique o email e conclua o vínculo com GitHub quando solicitado.
2. Abra um projeto e as configurações do quadro. Use uma conta dona do projeto ou com papel `ADMIN`.
3. Vincule o repositório de teste. Ele só pode estar associado a um quadro ativo em todo o devBoard.
4. Deixe **Branches monitoradas** vazio para aceitar todas as branches. O filtro aceita nomes exatos; `feature/*` não funciona como curinga.
5. Mantenha **Mover ao receber commit**, **Mover ao abrir PR** e **Mover ao integrar PR** habilitados e salve.
6. Confira os papéis das colunas: `BACKLOG`, `TODO`, `IN_PROGRESS`, `IN_REVIEW` e `DONE`. A automação usa esses papéis, mesmo se as colunas tiverem outros nomes.
7. Crie uma tarefa no Backlog. Abra seus detalhes e anote o número em **TAREFA #...**. Nos comandos abaixo, `42` é apenas um exemplo: substitua pelo ID real do devBoard, não pelo número de uma issue do GitHub.

Se o repositório já estiver vinculado, mantenha o vínculo. Se aparecer **Integração suspensa**, use **Reativar com meu GitHub** depois de reconectar sua conta. **Sincronizar agora** importa issues e consulta branches; não reproduz pushes antigos nem substitui o encaminhamento.

## 4. Iniciar o encaminhamento antes do push

No terceiro terminal, a partir da raiz do devBoard, troque `DONO/REPOSITORIO` pelo repositório escolhido:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\github-local.ps1 -Action forward -Repository DONO/REPOSITORIO
```

Deixe o terminal aberto. Aguarde `Forwarding Webhook events from GitHub...` e confira se não apareceu erro de ativação. Os eventos encaminhados são `push`, `pull_request` e `issues`. A assinatura continua obrigatória; o script passa ao CLI o segredo carregado do `.env`.

## 5. Fazer commit e verificar a movimentação

Em outro terminal, dentro do clone do **repositório de teste**, confira o remoto e crie a branch. Substitua `42` pelo ID anotado:

```powershell
git remote -v
git switch -c feature/task-42-teste-kanban
git commit --allow-empty -m "Teste da integracao Kanban #42"
git push -u origin feature/task-42-teste-kanban
```

O commit vazio testa o fluxo sem incluir arquivos locais. Não é necessário fazer `git add` para esse teste. Faça isso num clone sem alterações já preparadas no índice, pois arquivos anteriormente adicionados também entrariam no commit.

Espere alguns segundos e recarregue o quadro com **F5**. A tarefa deve sair de Backlog/A fazer e entrar na coluna de papel `IN_PROGRESS`. Abra seus detalhes e confira o commit no histórico.

O push é necessário: um commit que só existe no seu computador não gera evento no GitHub. A tela do quadro ainda não recebe atualizações ao vivo, então recarregue após cada etapa.

## 6. Testar revisão e conclusão

Para testar PR e merge, crie uma alteração real em um arquivo de teste nessa mesma branch, faça commit desse arquivo e push. Commits vazios podem não oferecer uma comparação com alterações para abrir um PR.

Abra um PR da branch `feature/task-42-teste-kanban` para a branch principal, pelo site do GitHub, e recarregue o quadro: a tarefa deve entrar em `IN_REVIEW`. Faça o merge e recarregue novamente: deve entrar em `DONE`.

Para testar apenas a conclusão por commit, pode usar a mesma branch antes de abrir o PR:

```powershell
git commit --allow-empty -m "closes #42"
git push
```

A tarefa deve ir para `DONE`. Use o ID do devBoard. Se houver uma issue GitHub com o mesmo número, palavras como `closes` também podem acionar o comportamento próprio do GitHub quando o commit alcançar a branch principal; prefira um repositório de teste.

| Ação | Resultado esperado |
|---|---|
| Primeiro push na branch da tarefa | Backlog/A fazer → Em andamento |
| Novo push enquanto está em revisão | Registra o commit, mantém Em revisão |
| Abrir PR | → Em revisão |
| Merge do PR | → Concluído |
| Push com `closes #ID` | → Concluído |

## Diagnóstico

- **401 no webhook:** o segredo do CLI difere do backend. Use o mesmo `.env` e reinicie ambos após alterar o segredo.
- **Connection refused:** o backend não está ouvindo na porta 8080. Confira a inicialização e a conexão com PostgreSQL.
- **Backend não conecta ao PostgreSQL:** confira o host e a porta de `DB_URL` no `.env` e teste a porta configurada com `Test-NetConnection localhost -Port PORTA`. Um serviço PostgreSQL ativo em outra porta não atende essa conexão. Se houver falha de autenticação, confira usuário e senha sem publicá-los. Não altere nem reinicialize um banco existente para fazer o teste; use um banco isolado quando necessário.
- **Hook already exists:** há outro encaminhamento do CLI ativo para esse repositório. Encerre a sessão anterior antes de iniciar outra. Só um encaminhamento por repositório pode ficar ativo.
- **403/sem acesso ao criar o encaminhamento:** confira a conta do `gh auth status` e a permissão para administrar webhooks no repositório. Uma conta conseguir fazer push não garante que possa criar hooks.
- **202, mas não move:** confira repositório vinculado, ID da tarefa, filtro de branches, automações e papéis das colunas; recarregue o quadro. A tarefa precisa estar ativa e pertencer ao quadro daquele repositório.
- **Commit em tarefa já em revisão/concluída:** a automação registra o commit sem retroceder a tarefa.
- **Nada acontece ao apertar “Sincronizar agora”:** esse comando não busca o histórico de commits. Inicie o CLI e faça um novo push.

No backend, procure `Webhook GitHub recebido`, `Automação aplicada` ou `Commit sem tarefa correspondente`. O recebimento responde `202`; o processamento e o histórico são assíncronos.

## Encerrar e voltar ao modo normal

Encerre o encaminhamento com **Ctrl+C**. Ao desvincular ou suspender o quadro, o devBoard ignora novos eventos daquele vínculo; o CLI continua sob seu controle e deve ser encerrado separadamente. Hooks anteriores criados pela aplicação e que ainda tenham ID registrado continuam sendo limpos normalmente.

Fora do script local, `GITHUB_WEBHOOK_AUTO_REGISTER` é `true` por padrão: a aplicação volta a cadastrar o webhook no vínculo/reativação. Configure uma URL pública e o segredo para esse modo. O CLI é destinado a teste e desenvolvimento.

Referências: [encaminhamento oficial com GitHub CLI](https://docs.github.com/en/webhooks/testing-and-troubleshooting-webhooks/using-the-github-cli-to-forward-webhooks-for-testing) e [opção `--secret` da extensão](https://github.com/cli/gh-webhook/blob/main/webhook/forward.go).
