# Infraestrutura do devBoard na Hostinger

> **Status** — Arquitetura proposta para homologação e portfólio
>
> **Pré-requisitos** — [Guia de desenvolvimento](../AGENTS.md), [Autenticação](spec-authentication.md), [Membros](spec-members.md) e [Integração com o GitHub](spec-github-integration.md)

---

## 1. OBJETIVO

Publicar o devBoard em um endereço HTTPS estável para testar versões, apresentar o TCC e demonstrar o Kanban integrado ao GitHub. O quadro deve continuar acessível e receber eventos com o computador do desenvolvedor desligado.

A arquitetura usa **um VPS Hostinger KVM 1** com 1 vCPU, 4 GB de RAM e 50 GB de disco NVMe. A capacidade para demonstrações com poucos acessos simultâneos é uma hipótese a validar pelo cenário da seção 8. [Recursos do plano](https://www.hostinger.com/br/servidor-vps)

## 2. ESCOPO E AMBIENTES

| Ambiente | Onde roda | Dados e integração |
|---|---|---|
| Desenvolvimento | Computador do desenvolvedor | Banco local, credenciais próprias e encaminhamento de webhooks pelo GitHub CLI quando necessário |
| Homologação e portfólio | Uma instalação no VPS | Banco persistente, projetos de teste e de demonstração separados, OAuth App próprio e webhooks diretos |

Os testes funcionais e a demonstração compartilham a mesma versão da aplicação. Cada projeto tem seus próprios membros. Atualizações podem interromper ambos por alguns minutos e devem ocorrer fora das apresentações. O VPS é um ponto único de falha. Alta disponibilidade, produção comercial e uma segunda instalação permanente ficam fora deste escopo.

## 3. ARQUITETURA

Um domínio ou subdomínio sob controle do projeto aponta para o IP público do VPS. O endereço `https://demo.example.com` representa a origem pública nos exemplos. O operador deve substituí-lo pelo endereço escolhido antes do primeiro deploy.

~~~mermaid
flowchart LR
    U["Navegador"] -->|HTTPS| N
    G["GitHub"] -->|POST /webhook/github| N
    subgraph VPS["Hostinger KVM 1 · Linux · Docker Compose"]
        N["Nginx e arquivos do Angular"] -->|HTTP 8080| A["API Spring Boot"]
        A -->|TCP 5432| P["PostgreSQL"]
        P --> V[("Volume de dados")]
    end
    A -->|OAuth e API via HTTPS| G
    A -->|SMTP com TLS| M["Provedor de e-mail"]
    P -.->|Cópia lógica cifrada| B["Backup fora do VPS"]
~~~

| Serviço | Responsabilidade | Persistência |
|---|---|---|
| Web | Nginx termina o HTTPS, serve o Angular compilado e encaminha as chamadas ao backend | Certificado e chave privada sobrevivem à recriação do serviço |
| API | Spring Boot com perfil `prod`, Liquibase, tarefas agendadas e processamento assíncrono | Estado de negócio no PostgreSQL. Cache e contadores locais reiniciam com a API |
| Banco | PostgreSQL em versão principal fixada e compatível com o projeto | Volume exclusivo preservado entre deploys e reinicializações |

O Compose mantém uma rede entre web e API e outra entre API e banco. Apenas a API participa das duas. A API precisa de saída para GitHub e SMTP. O operador gera os artefatos fora do VPS para reservar CPU e memória para a aplicação. O servidor mantém uma única instância da API, inclusive durante atualizações, para evitar execução concorrente dos agendamentos.

## 4. ACESSO E ROTEAMENTO

| Entrada | Destino e comportamento |
|---|---|
| TCP 80 | Redirecionar para HTTPS e atender à validação do certificado quando aplicável |
| TCP 443 | Nginx com certificado válido e renovação automática |
| SSH | Administração por chave, restrita às origens autorizadas |
| TCP 8080 e 5432 | Acesso interno pelo Compose, sem publicação no host |

O Nginx aplica as rotas abaixo antes de recorrer ao roteamento do Angular.

| Rota pública | Comportamento |
|---|---|
| `/api/` e subrotas | Preservar o prefixo, método, parâmetros, corpo, autorização e status da API |
| `GET /api/auth/github/callback` | Entregar ao Spring os parâmetros do OAuth e preservar o redirecionamento de volta ao navegador |
| `POST /webhook/github` | Encaminhar o corpo original e os cabeçalhos `X-Hub-Signature-256`, `X-GitHub-Delivery` e `X-GitHub-Event` |
| `/auth/github/callback`, `/boards/:id` e demais rotas da aplicação | Servir os arquivos estáticos ou `index.html` para navegação direta e recarga da página |

Erros de API e webhook mantêm a resposta HTTP do backend. O proxy substitui os cabeçalhos de encaminhamento recebidos da internet pelo IP observado e pelo protocolo de origem. A API só confia nesses dados vindos do proxy da instalação. Os limites por IP devem distinguir clientes diferentes.

## 5. CONFIGURAÇÃO DA INSTALAÇÃO

| Configuração | Valor ou regra |
|---|---|
| Angular | Build de produção com `apiUrl` igual a `/api`. O navegador usa a mesma origem do frontend |
| `SPRING_PROFILES_ACTIVE` | `prod`, inclusive na homologação publicada |
| `APP_BASE_URL` e `CORS_ALLOWED_ORIGINS` | `https://demo.example.com`, sem barra final |
| `DB_URL`, `DB_USER` e `DB_PASSWORD` | Endereço interno do serviço PostgreSQL e credenciais exclusivas da instalação |
| `JWT_SECRET` e `ENCRYPTION_KEY` | Segredos distintos, gerados para o VPS. JWT com pelo menos 64 caracteres. Preservar a chave que cifra os tokens GitHub |
| `GITHUB_CLIENT_ID` e `GITHUB_CLIENT_SECRET` | Credenciais do OAuth App de homologação |
| `GITHUB_OAUTH_CALLBACK_URL` | `https://demo.example.com/api/auth/github/callback`, também cadastrada no OAuth App |
| `GITHUB_WEBHOOK_URL` e `GITHUB_WEBHOOK_SECRET` | `https://demo.example.com/webhook/github` e segredo exclusivo para validar as entregas |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USER`, `MAIL_PASSWORD` e `MAIL_FROM` | SMTP externo autenticado com STARTTLS e remetente autorizado |

O operador fornece os segredos em tempo de execução, com leitura restrita aos serviços que os utilizam. Repositório, imagens, bundle Angular e logs ficam livres de credenciais, tokens, códigos OAuth e links de recuperação. O acesso do Nginx deve ser registrado sem parâmetros de consulta ou segmentos de URL que contenham tokens.

O [build de produção](../devBoard-frontend/angular.json) substitui o ambiente de desenvolvimento pelo [ambiente de produção](../devBoard-frontend/src/environments/environment.prod.ts). O endereço relativo `/api` usa a mesma origem que serve o Angular.

## 6. HOMOLOGAÇÃO COM GITHUB E PORTFÓLIO

O devBoard usa a API real do GitHub em `https://api.github.com`. O isolamento vem dos dados, das permissões e dos repositórios escolhidos. Criar uma issue pelo devBoard altera o repositório vinculado. O encaminhamento pelo GitHub CLI fica no ambiente local. [API REST do GitHub](https://docs.github.com/en/rest/using-the-rest-api/getting-started-with-the-rest-api) · [Encaminhamento para testes](https://docs.github.com/en/webhooks/testing-and-troubleshooting-webhooks/using-the-github-cli-to-forward-webhooks-for-testing)

1. O responsável pelo projeto conecta o GitHub pelo OAuth App de homologação. A conta usada para demonstrar a integração deve ter acesso limitado aos repositórios de demonstração. O escopo `repo` solicitado pelo devBoard pode incluir escrita em repositórios privados acessíveis à conta. [Permissões do OAuth](https://docs.github.com/en/apps/oauth-apps/building-oauth-apps/scopes-for-oauth-apps)
2. O dono ou `ADMIN` vincula um repositório de demonstração ao board e verifica o registro automático do webhook HTTPS. A conta precisa de permissão para administrar hooks. Reservar outro repositório para testes locais evita que uma entrega mova tarefas em dois ambientes.
3. O apresentador usa uma tarefa fictícia e uma branch associada a ela. Com as automações habilitadas, o push move a tarefa para Em andamento, a abertura do PR para Em revisão e o merge para Concluído. O visitante pode recarregar o quadro após cada evento.
4. O visitante entra com conta local individual e papel `VIEWER` somente no projeto de demonstração. O backend aplica as permissões da [spec de membros](spec-members.md). A demonstração dispensa autorização do GitHub pelo visitante. Acesso anônimo ao quadro exigiria uma mudança de produto.

## 7. DEPLOY E RECUPERAÇÃO

O [guia de deploy](deploy-hostinger.md) reúne os comandos para o ensaio local e a primeira publicação.

### 7.1 Publicação

1. Preparar DNS, firewall, acesso administrativo, Docker Compose, armazenamento persistente e renovação do certificado. Validar o acesso HTTPS e a saída para GitHub e SMTP.
2. Executar os testes e gerar as imagens de web e API a partir do mesmo commit, localmente ou na integração contínua. Identificar a versão pelo SHA e guardar a referência da versão anterior.
3. Em uma atualização, suspender escritas durante a troca, aguardar o término das operações em curso e gerar uma cópia recuperável do banco. Serializar os deploys.
4. Aguardar o PostgreSQL aceitar conexões. Iniciar a API e aguardar o Liquibase concluir as migrations. Em caso de falha, manter o ambiente em manutenção.
5. Publicar o frontend correspondente. Validar `GET /api/health`, login e leitura de um quadro pelo domínio antes de liberar o acesso. O [health check atual](../devBoard-backend/src/main/java/com/devboard/controller/HealthController.java) informa que a API responde. A leitura do quadro valida a conexão com o banco.
6. Conferir as entregas do GitHub durante a janela de manutenção e solicitar o reenvio das que falharam. Verificar o processamento antes de repetir ações externas.

### 7.2 Backup e retorno à versão anterior

- Gerar backup lógico diário do PostgreSQL e antes de cada atualização. Manter as sete últimas cópias diárias cifradas fora do VPS e a cópia pré-deploy até validar a versão. Guardar a `ENCRYPTION_KEY` separadamente em local recuperável.
- Se a versão anterior suportar o esquema atual, restaurar o par de imagens anterior. Se houver incompatibilidade, preservar o banco afetado, restaurar a cópia pré-deploy em banco separado e validar a versão anterior antes de redirecionar a API. Conferir as escritas posteriores à cópia antes da troca.
- Ensaiar a restauração em ambiente isolado, com saídas para GitHub e SMTP bloqueadas. Conferir projetos, tarefas, membros e leitura das credenciais cifradas sem expor seu conteúdo. A recuperação do banco não desfaz ações já executadas no GitHub.

## 8. OPERAÇÃO E CRITÉRIOS DE ACEITE

Registrar versão publicada, disponibilidade HTTPS, CPU, memória, ocupação do disco, reinícios dos serviços e resultado do último backup. Aplicar rotação dos logs. Investigar consumo sustentado de CPU, falta de memória ou crescimento do disco antes de rever o plano.

**Ensaio inicial proposto** — Durante 15 minutos, manter cinco sessões simultâneas em um quadro com 100 tarefas. Um desenvolvedor cria e move tarefas, os demais usuários consultam e recarregam o quadro. Executar também o fluxo de push, PR e merge. Registrar tempos de resposta e uso de recursos. A meta inicial é concluir 95% das consultas do quadro em até 2 segundos, medidos no cliente, sem erros 5xx nem reinícios por falta de memória.

- [ ] Acesso pelo domínio usa HTTPS válido. Uma recarga em uma rota interna abre a tela correta e o navegador chama `/api` na mesma origem.
- [ ] As portas 8080 e 5432 ficam inacessíveis pela internet. O proxy preserva os erros da API e os limites por IP distinguem duas origens.
- [ ] Cadastro, login, convite e recuperação de senha funcionam com os e-mails e links do ambiente publicado.
- [ ] Um visitante `VIEWER` consegue consultar o projeto de demonstração sem vincular o GitHub. A API rejeita sua tentativa de mover uma tarefa e oculta projetos sem vínculo.
- [ ] OAuth retorna ao domínio correto. Com o computador local desligado, push, PR e merge movem a tarefa esperada. Assinatura inválida retorna 401 e a repetição de uma entrega válida não duplica a atividade.
- [ ] A reinicialização do VPS recupera os serviços automaticamente e preserva os dados do quadro.
- [ ] O ensaio de capacidade atende à meta registrada. A equipe consegue identificar o commit publicado e retornar à versão anterior.
- [ ] Uma cópia externa foi restaurada com sucesso em ambiente isolado, com a chave de criptografia correspondente.
