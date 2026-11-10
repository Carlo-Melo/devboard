# spec-authentication.md — Módulo de Autenticação

> **Pré-requisito**: Leia `claude.md` (padrões de código, estrutura, stack).
> Esta spec define **o quê** deve ser construído. O **como** está no `claude.md`.

**Escopo de entrega**: Produto v1.0.0 — Prioridade 1
**Dependências**: Nenhuma (módulo base)

---

## 1. OBJETIVO

Permitir que um usuário crie conta, acesse o sistema e recupere o acesso caso perca a senha. Suporta dois provedores de identidade: credenciais próprias (email/senha) e GitHub OAuth.

O GitHub OAuth é estratégico: o token obtido é reutilizado pelos módulos de Projetos e Integração GitHub para listar repositórios, criar branches e registrar webhooks.

---

## 2. ESCOPO

### Dentro do escopo
- Registro com email/senha
- Confirmação de email por código e reenvio
- Conexão e desconexão opcionais de identidade GitHub
- Login com email **ou** username + senha
- Login via GitHub OAuth (cria usuário automaticamente)
- Emissão e validação de JWT
- Alteração de senha (usuário autenticado)
- Recuperação de senha por email
- Consulta e edição do próprio perfil

### Fora do escopo da versão 1.0.0
- Refresh token
- Autenticação de dois fatores
- Blacklist de tokens no logout
- Login social além do GitHub

---

## 3. MODELO DE DADOS

### 3.1 Usuário

| Campo | Tipo | Regra |
|---|---|---|
| id | identificador | gerado pelo sistema |
| username | texto | único, 1–39 caracteres, letras, números e hífen; sem hífen no início, fim ou duplicado |
| email | texto | formato válido; único por origem de conta, ignorando caixa e espaços nas pontas |
| senha | texto | hash BCrypt; inicialmente nula em conta criada com GitHub |
| nome completo | texto | opcional |
| avatar | URL | opcional |
| origem da conta | enum | `TRADITIONAL` \| `GITHUB` |
| github id | numérico | único quando presente |
| github username | texto | opcional |
| github token | texto | criptografado em repouso; nunca retornado em API |
| criado em / atualizado em | timestamp | automático |

**Regras**
- Um mesmo email pode identificar uma conta `TRADITIONAL` e uma conta `GITHUB` independentes. Cada uma tem seu próprio id, projetos, membros e permissões; não há vínculo nem compartilhamento automático de dados pelo endereço.
- O login com email e senha identifica a conta `TRADITIONAL`. Uma conta `GITHUB` que tenha definido senha pode usá-la com seu **username** para preservar o acesso após desconectar o GitHub.
- Coincidência de email nunca vincula contas automaticamente. Se a pessoa escolher conectar o GitHub a uma conta local, a conexão exige conta autenticada, OAuth iniciado no mesmo navegador e confirmação explícita na mesma sessão; não transfere um GitHub já vinculado a outra conta nem une contas.
- Uma conta sem senha pode definir uma pela recuperação de senha enviada ao email, selecionando a origem da conta. A recuperação padrão é para a conta de email e senha.
- Projetos, quadros e tarefas funcionam sem conectar GitHub. Repositórios, branches, webhooks e sincronização dependem da integração.
- As migrations SEC-01 preservam dados e colocam vínculos GitHub históricos em quarentena. Ao autenticar o mesmo ID GitHub de uma conta cuja origem é `GITHUB`, a conta original é restaurada e seu email primário verificado atualizado. Identidades históricas de contas `TRADITIONAL` não são restauradas automaticamente. JWTs anteriores à mudança são recusados.

### 3.2 Token de Recuperação de Senha

| Campo | Tipo | Regra |
|---|---|---|
| id | identificador | gerado pelo sistema |
| usuário | referência | obrigatório |
| token | texto | único; valor aleatório criptograficamente seguro |
| hash do token | texto | o que fica persistido; o valor puro só vai no email |
| status | enum | `PENDING` \| `USED` \| `EXPIRED` |
| criado em | timestamp | automático |
| expira em | timestamp | criação + 24 horas |
| usado em | timestamp | preenchido no consumo |

**Regras**
- Ao solicitar nova recuperação, tokens `PENDING` anteriores do mesmo usuário são invalidados (`EXPIRED`).
- O token é de uso único.

---

## 4. ENDPOINTS

Todos sob `/api/auth`. Nenhum exige autenticação, exceto onde indicado.

### 4.1 Registro — `POST /register`

**Entrada**: username, email, senha, confirmação de senha, nome completo (opcional)

**Validações**
- username: obrigatório, 1–39 caracteres, único, com letras, números e hífen; sem hífen no início, fim ou duplicado
- email: obrigatório, formato válido, único entre contas `TRADITIONAL`
- senha: obrigatória, mínimo 8 caracteres, ao menos uma maiúscula, uma minúscula e um número
- confirmação deve ser idêntica à senha

**Saída (201)**: `{ "success": true, "message": "..." }`, sem JWT. Conta pendente não acessa endpoints protegidos.

**Erros**
| Situação | Status |
|---|---|
| Campo inválido ou senhas divergentes | 400 |
| Username ou email já existe | 201 com mensagem genérica |

### Verificação de email

`POST /verification/resend` recebe `{email}` e responde 200 com mensagem genérica; intervalo mínimo de um minuto por conta e limite de 10 por hora por IP. `POST /verification/confirm` recebe `{email, code, password}`. A senha impede ativar uma conta pré-cadastrada por terceiro com uma senha desconhecida; quem não a conhece deve redefini-la primeiro. O código tem 8 dígitos aleatórios, hash BCrypt, validade de 10 minutos, uso único e até cinco tentativas; um reenvio substitui o anterior. Código incorreto, expirado ou esgotado retorna 400 genérico. O envio ocorre após commit em executor de email; falha de envio não ativa a conta e deve ser tratada solicitando outro código. A verificação não emite JWT: entre com email e senha depois.

---

### 4.2 Login — `POST /login`

**Entrada**: email ou username, senha

**Comportamento**
- O campo aceita email da conta `TRADITIONAL` ou username de uma conta com senha; o sistema decide pela presença de `@`.
- Contas sem senha ou com email pendente recebem a mesma mensagem genérica de credenciais inválidas.

**Saída (200)**: token JWT, dados públicos do usuário, expiração

**Erros**
| Situação | Status |
|---|---|
| Campo obrigatório ausente | 400 |
| Credenciais inválidas (usuário inexistente **ou** senha errada) | 401 |

> A mensagem de erro deve ser idêntica nos dois casos, para não revelar quais emails existem.

---

### 4.3 Iniciar OAuth GitHub — `GET /github/login`

**Entrada**: `redirectUri` (opcional, query)

**Comportamento**: redireciona (302) para a tela de autorização do GitHub, solicitando os escopos `repo` e `user:email`.

---

### 4.4 Callback OAuth GitHub — `GET /github/callback`

**Entrada**: `code` (query, obrigatório)

**Comportamento**
1. Troca o code por um access token junto ao GitHub.
2. Busca perfil e email primário verificado do usuário.
3. Localiza usuário por github id verificado; recupera por ID histórico somente contas originalmente criadas com GitHub.
4. Email coincidente com conta local não vincula nem impede o login.
5. Se não encontrou a identidade GitHub, cria usuário novo com origem `GITHUB`, mesmo com email igual ao de conta local, gerando username a partir do login do GitHub (com sufixo numérico em caso de colisão).
6. Emite JWT próprio do devBoard.

**Saída (200)**: token JWT, dados públicos do usuário, expiração

Para conectar, `POST /github/link/start` exige JWT e retorna `{authorizationUrl}`; o navegador autoriza no GitHub e recebe a página de confirmação. `POST /github/link/confirm` exige o mesmo JWT e cookie do navegador iniciador; só então associa a identidade, sem substituir outra identidade vinculada. O state e a operação pendente expiram em dez minutos e são de uso único. `DELETE /github/link` desconecta sem excluir dados locais; exige senha definida para não deixar a conta sem método de entrada.

O state e as confirmações pendentes ficam em memória, por instância: reiniciar o servidor interrompe a operação e exige iniciá-la novamente. O cookie OAuth usa `HttpOnly` e `SameSite=Lax`; frontend e API precisam ser same-site para o fluxo autenticado com cookies, e a implantação HTTPS deve encaminhar corretamente a informação de conexão segura ao backend. O email usa as variáveis `MAIL_HOST`, `MAIL_PORT`, `MAIL_USER`, `MAIL_PASSWORD` e `MAIL_FROM` já existentes; não há novo segredo para verificação.

O teste `EmailVerificationPostgresIntegrationTest` é habilitado apenas com `SEC01_TEST_DB_URL` e `SEC01_TEST_DB_USER` apontando para um PostgreSQL isolado e descartável; o envio de email e o cliente GitHub são simulados.

A V17 recoloca em quarentena associações não verificadas gravadas por versões antigas depois da V12, suspende as integrações afetadas e impede novas associações ativas sem verificação. Preserva as contas e seus dados; contas locais não são promovidas nem unidas à conta GitHub. `GithubLinkRepairPostgresTest` valida a correção em um schema temporário PostgreSQL, com `SEC01_TEST_DB_PASSWORD` opcional.

### Comparação e colisões históricas de email

O banco compara emails por `lower(btrim(email))`, com unicidade por origem da conta. A apresentação conserva a grafia informada. A migration V13 anterior pode bloquear instalações antigas que já tenham colisões normalizadas antes de V16 ser aplicada; nesse caso, uma pessoa autorizada deve identificar e resolver as colisões sem unir ou apagar contas. A V16 substitui a unicidade global pela unicidade por origem, sem alterar registros existentes.

Ao desconectar, os boards que dependem da credencial são bloqueados e sua geração é incrementada na mesma transação, antes da confirmação. Webhooks e trabalhos anteriores deixam de alterar esses boards; tarefas, referências e histórico permanecem. A remoção dos hooks é assíncrona, com registro durável e até três tentativas; se falhar, a integração permanece suspensa e o registro `FAILED` exige tratamento operacional. Um administrador que tenha outra credencial com escrita pode reativar cada board explicitamente.

**Erros**
| Situação | Status |
|---|---|
| Code ausente, inválido ou expirado | 400 |
| Escopo insuficiente / autorização negada | 403 |
| GitHub indisponível | 503 |

---

### 4.5 Alterar senha — `POST /change-password` 🔒

**Entrada**: senha atual, nova senha, confirmação

**Validações**
- Senha atual deve conferir
- Nova senha segue as mesmas regras de força do registro
- Nova senha deve ser diferente da atual
- Confirmação deve conferir

**Saída (200)**: mensagem de sucesso

**Erros**
| Situação | Status |
|---|---|
| Nova senha inválida ou confirmação divergente | 400 |
| Não autenticado | 401 |
| Senha atual incorreta | 403 |

---

### 4.6 Solicitar recuperação — `POST /forgot-password`

**Entrada**: email, `accountType` opcional (`TRADITIONAL` por padrão ou `GITHUB`) e `returnUrl` opcional.

**Comportamento**
- Sempre responde 200 com a mesma mensagem, exista ou não o email.
- A conta é selecionada pela origem indicada, sem modificar a outra conta que use o mesmo endereço. Invalida tokens pendentes dessa conta, gera novo token e dispara email.
- Contas GitHub sem senha também podem usar a recuperação para definir uma senha; após a definição, o login por senha usa seu username.

**Limite de uso**: máximo 3 solicitações por hora por email e por IP. Excedido → 429.

**Saída (200)**: mensagem genérica de confirmação

---

### 4.7 Validar token de recuperação — `GET /reset-password/validate-token`

**Entrada**: `token` (query)

**Comportamento**: verifica existência, status `PENDING` e prazo. Se expirado, marca como `EXPIRED`.

**Saída (200)**: indicador de validade e data de expiração
**Saída (400)**: indicador de invalidade com motivo genérico

---

### 4.8 Redefinir senha — `POST /reset-password`

**Entrada**: token, nova senha, confirmação

**Validações**: token válido e pendente; senha atende às regras de força; confirmação confere.

**Comportamento**: atualiza a senha, marca o token como `USED` e registra o momento de uso.

**Limite de uso**: máximo 5 tentativas por token. Excedido → token invalidado e 429.

**Erros**
| Situação | Status |
|---|---|
| Senha inválida ou confirmação divergente | 400 |
| Token inexistente ou expirado | 400 |
| Token já utilizado | 409 |

---

### 4.9 Logout — `POST /logout` 🔒

**Comportamento**: na versão 1.0.0, apenas confirma a operação. A remoção do token é responsabilidade do cliente.

**Saída (200)**: mensagem de sucesso

---

### 4.10 Perfil do usuário — `GET /me` 🔒 · `PUT /me` 🔒

**GET**: retorna dados públicos do usuário autenticado (inclui origem da conta e se o GitHub está conectado; nunca retorna senha nem token GitHub).

**PUT**: permite alterar nome completo e avatar. Email e username não são editáveis na versão 1.0.0.

---

## 5. FLUXOS

### 5.1 Registro e primeiro acesso
1. Usuário preenche o formulário de registro.
2. Sistema valida unicidade e força da senha.
3. Conta é criada com senha em hash.
4. A conta fica pendente; após verificar código e senha, a pessoa entra para receber JWT.
5. Cliente armazena o token e passa a enviá-lo em todas as requisições.

### 5.2 Login via GitHub (usuário novo)
1. Usuário aciona "Entrar com GitHub".
2. Sistema redireciona ao GitHub com os escopos necessários.
3. Usuário autoriza.
4. GitHub devolve o code ao callback.
5. Sistema obtém access token e perfil.
6. Nenhum usuário corresponde ao github id → conta GitHub é criada, mesmo se houver conta local com o mesmo email.
7. Access token do GitHub é armazenado criptografado, para uso posterior pelos módulos de Projetos e Integração.
8. JWT é emitido e o usuário entra no sistema.

### 5.3 Login via GitHub (conta já existente por email)
O login cria ou abre uma conta GitHub independente. Para optar por conectar uma identidade GitHub ainda não associada a outra conta, a pessoa entra na conta local, escolhe conectar, autoriza e confirma na mesma sessão e navegador.

### 5.4 Recuperação de senha
1. Usuário informa o email na tela "Esqueci minha senha".
2. Sistema responde com mensagem genérica, independentemente do resultado.
3. Se aplicável, um email é enviado com link contendo o token.
4. Ao abrir o link, o cliente valida o token antes de exibir o formulário.
5. Token inválido ou expirado → tela orienta nova solicitação.
6. Token válido → usuário define nova senha.
7. Senha é atualizada, token é consumido e o usuário é direcionado ao login.

---

## 6. SEGURANÇA

| Item | Regra |
|---|---|
| Armazenamento de senha | BCrypt, nunca texto puro |
| Força da senha | mínimo 8 caracteres, com maiúscula, minúscula e número |
| JWT | expiração de 24h; claims: identificador, email e username |
| Enumeração de usuários | mensagens de erro genéricas em login e recuperação |
| Token de recuperação | aleatório seguro, persistido como hash, uso único, validade de 24h |
| Token GitHub | criptografado em repouso; nunca exposto em resposta de API |
| Rate limit | recuperação: 3/hora; redefinição: 5 tentativas por token; login: 10/hora por IP |
| Auditoria | registrar em log: login bem-sucedido, login falho, alteração e redefinição de senha |

---

## 7. NOTIFICAÇÕES POR EMAIL

### Recuperação de senha
- **Assunto**: recuperação de senha no devBoard
- **Conteúdo**: saudação com o nome do usuário, link com o token, aviso de validade de 24 horas e orientação para ignorar caso não tenha solicitado
- **Link**: aponta para a rota de redefinição do frontend, carregando o token

---

## 8. CRITÉRIOS DE ACEITE

- [ ] Registro cria conta pendente sem devolver JWT; código e senha confirmam o email
- [ ] Email duplicado na mesma origem e username duplicado recebem resposta genérica, sem revelar existência de conta
- [ ] Senha fraca é rejeitada com mensagem clara sobre a regra violada
- [ ] Login funciona tanto com email quanto com username
- [ ] Credenciais inválidas retornam a mesma mensagem para usuário inexistente e senha errada
- [ ] Login via GitHub cria conta quando o usuário é novo
- [ ] Conta local e conta GitHub com mesmo email existem separadamente; login e projetos não se misturam
- [ ] Email coincidente não vincula contas; conexão opcional exige confirmação autenticada no navegador iniciador
- [ ] Recuperação seleciona a origem da conta e não altera a outra conta com mesmo email
- [ ] Token GitHub fica disponível para os demais módulos e nunca aparece em resposta de API
- [ ] Requisição sem JWT a endpoint protegido retorna 401
- [ ] JWT expirado retorna 401
- [ ] Solicitação de recuperação responde igual para email existente e inexistente
- [ ] Token de recuperação expira em 24h e só funciona uma vez
- [ ] Redefinir senha permite login imediato com a nova senha
- [ ] Rate limits disparam 429 nos limites definidos

---

**Próxima spec**: `spec-projects.md`
