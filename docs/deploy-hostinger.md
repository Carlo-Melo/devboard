# Preparar o deploy do devBoard

A [spec de infraestrutura](spec-infra-hostinger.md) define o ambiente de homologação e portfólio. O ensaio abaixo rodará no Docker Desktop com um banco dedicado e o perfil `prod`. Use o PowerShell na raiz do repositório.

## 1. Ensaiar no computador

1. Abra o Docker Desktop e aguarde o mecanismo Linux iniciar.
2. Execute o bloco abaixo uma vez. Ele gera segredos para o ensaio e cria `deploy/.env.local`, ignorado pelo Git. Se o arquivo já existir, use os valores que ele contém.

~~~powershell
if (-not (Test-Path deploy/.env.local)) {
    function New-DevBoardSecret([int] $Length) {
        $bytes = New-Object byte[] $Length
        $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
        try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
        [Convert]::ToBase64String($bytes)
    }

    @(
        'APP_BASE_URL=http://localhost:8088'
        "DB_PASSWORD=$(New-DevBoardSecret 32)"
        "JWT_SECRET=$(New-DevBoardSecret 64)"
        "ENCRYPTION_KEY=$(New-DevBoardSecret 32)"
        "GITHUB_WEBHOOK_SECRET=$(New-DevBoardSecret 32)"
    ) | Set-Content -Encoding ascii deploy/.env.local
}
~~~

3. Suba o ambiente. O primeiro build baixa as dependências do frontend e do backend.

~~~powershell
docker compose --env-file deploy/.env.local -f compose.yaml -f compose.local.yaml up -d --build --wait
~~~

4. Abra [localhost:8088](http://localhost:8088) e [a rota de saúde](http://localhost:8088/api/health). O navegador deve abrir o devBoard e a API deve retornar `{"status":"UP"}`. As integrações de e-mail e GitHub usam os campos opcionais de `deploy/.env.example` quando você quiser testá-las.
5. Para parar o ensaio, use o comando abaixo. O volume do banco continua disponível na próxima execução.

~~~powershell
docker compose --env-file deploy/.env.local -f compose.yaml -f compose.local.yaml down
~~~

## 2. Preparar as imagens de uma versão

Para publicar, use uma revisão com as mudanças de deploy incluídas e com o diretório de trabalho limpo. Rode os testes do projeto e execute os builds a partir do mesmo commit. Para o VPS Linux x86-64, execute no PowerShell:

~~~powershell
$versao = git rev-parse --short=12 HEAD
New-Item -ItemType Directory -Force output | Out-Null
docker build --platform linux/amd64 -t "devboard-web:${versao}" ./devBoard-frontend
if ($LASTEXITCODE -ne 0) { throw 'O build do frontend falhou' }
docker build --platform linux/amd64 -t "devboard-api:${versao}" ./devBoard-backend
if ($LASTEXITCODE -ne 0) { throw 'O build do backend falhou' }
docker save -o "output/devboard-${versao}.tar" "devboard-web:${versao}" "devboard-api:${versao}"
~~~

Guarde o arquivo da versão anterior para o rollback. Transfira o arquivo de imagens, `compose.yaml`, `compose.vps.yaml` e a pasta `deploy` ao VPS via SSH, preservando essa estrutura. Copie somente os arquivos versionados de `deploy`.

## 3. Preparar a primeira publicação no VPS

1. No hPanel, configure o VPS com **Ubuntu 24.04 com Docker**. Confirme `docker compose version` no terminal. Configure o acesso administrativo por chave SSH e libere 80/TCP e 443/TCP no firewall da Hostinger. Restrinja o SSH à origem administrativa. [Modelo Docker da Hostinger](https://www.hostinger.com/support/8306612-how-to-use-the-docker-vps-template-at-hostinger/)
2. Aponte um registro DNS do tipo **A** do domínio ou subdomínio para o IPv4 do VPS. Configure um registro AAAA apenas se for usar IPv6 e se o servidor estiver preparado para recebê-lo. [DNS para o VPS](https://www.hostinger.com/br/support/1583227-como-apontar-um-dominio-para-vps-hostinger/)
3. Emita o certificado antes de iniciar o Nginx do devBoard. Com o Certbot instalado no Ubuntu e o DNS propagado, defina `DOMINIO` com o seu hostname. O Nginx temporário entrega o desafio de validação na porta 80.

~~~bash
DOMINIO=demo.example.com
sudo install -d -m 755 /var/www/letsencrypt
docker run -d --rm --name devboard-acme -p 80:80 \
  -v /var/www/letsencrypt:/usr/share/nginx/html:ro nginx:stable-alpine
sudo certbot certonly --webroot -w /var/www/letsencrypt -d "$DOMINIO"
docker stop devboard-acme
~~~

4. No diretório de deploy, copie `deploy/.env.example` para `deploy/.env.vps` com permissões restritas (`umask 077` antes da cópia). Defina `DEVBOARD_HOSTNAME` sem protocolo, `APP_BASE_URL` com `https://` e sem barra final e `DEVBOARD_VERSION` com a etiqueta do arquivo transferido. Gere valores próprios para o banco, JWT e webhook com `openssl rand -hex 32`, uma vez para cada segredo, e a chave AES com `openssl rand -base64 32`. Guarde a chave AES com segurança para recuperar os tokens GitHub após restaurar um backup.
5. No primeiro acesso, configure as credenciais do OAuth App de homologação e do SMTP diretamente no `.env.vps`. No GitHub, use como callback o domínio seguido de `/api/auth/github/callback`. O backend usará o mesmo domínio com `/webhook/github` para receber eventos. Use um repositório de teste no primeiro vínculo. [Registro de OAuth App](https://docs.github.com/en/apps/oauth-apps/building-oauth-apps/creating-an-oauth-app)

6. Importe o arquivo de imagens e inicie os serviços.

~~~bash
docker load -i devboard-SHA_DA_VERSAO.tar
docker compose --env-file deploy/.env.vps -f compose.yaml -f compose.vps.yaml up -d --wait
~~~

Troque `devboard-SHA_DA_VERSAO.tar` pelo nome real do arquivo. Confira o cadeado HTTPS, a rota `/api/health`, o login e a consulta ao quadro. Teste um convite por e-mail e um evento GitHub no repositório de demonstração.

7. Configure o timer de renovação do Certbot e um hook de deploy para recarregar o Nginx após cada renovação. O hook deve executar, a partir do diretório de deploy, `docker compose --env-file deploy/.env.vps -f compose.yaml -f compose.vps.yaml exec -T web nginx -s reload`. Valide o webroot com `sudo certbot renew --dry-run`. [Renovação do Certbot](https://eff-certbot.readthedocs.io/en/stable/using.html#renewing-certificates)

## 4. Atualizar e recuperar

Para atualizar, envie e carregue as novas imagens, pare o serviço `web` para suspender o acesso externo, aguarde as operações em andamento e gere o backup. Atualize `DEVBOARD_VERSION` e inicie o Compose usando o mesmo volume de banco. Depois, revise as entregas GitHub da janela de manutenção e reenvie as que falharam conforme necessário.

Use um destinatário público do [age](https://github.com/FiloSottile/age) para cifrar o backup ainda no servidor. Defina `AGE_RECIPIENT` com a chave pública correspondente. Execute em Bash com `age` instalado:

~~~bash
set -o pipefail
umask 077
backup="devboard-$(date -u +%Y%m%dT%H%M%SZ).dump.age"
if docker compose --env-file deploy/.env.vps -f compose.yaml -f compose.vps.yaml \
    exec -T db pg_dump -U devboard -d devboard -Fc \
    | age -r "${AGE_RECIPIENT:?Defina o destinatário do backup}" -o "$backup.part"; then
    mv "$backup.part" "$backup"
else
    rm -f -- "$backup.part"
    exit 1
fi
~~~

Transfira o arquivo concluído para armazenamento fora do VPS. Guarde a chave privada do age separadamente. A [spec](spec-infra-hostinger.md#72-backup-e-retorno-à-versão-anterior) define a retenção, a frequência e a validação da restauração. Na VPS, ainda será preciso agendar a rotina no destino escolhido.

Em caso de falha, volte a etiqueta anterior em `DEVBOARD_VERSION` apenas se a API anterior for compatível com o esquema atual. Se houver incompatibilidade, pare a aplicação e restaure a cópia pré-deploy em um banco separado antes da troca. O formato do backup permite verificar a cópia com `age -d` e `pg_restore --list`.

## 5. Deploy automático a partir da main

O workflow executa os testes em pull requests e em pushes para `main`. Depois de um push em `main`, o GitHub Actions usa o runner padrão `ubuntu-24.04`, monta as duas imagens com o SHA do commit e as envia direto à VPS pelo SSH. O GitHub não precisa guardar o pacote como artefato. A opção **Run workflow** permite repetir a publicação de `main`.

O ambiente `homologacao` no GitHub recebe a variável `VPS_HOST` e os segredos `VPS_SSH_KEY` e `VPS_SSH_KNOWN_HOSTS`. Restrinja o ambiente à branch `main`. A chave privada pertence à automação. A chave pública deve ser instalada para `devboard-deploy` com o comando forçado que chama `sudo -n -- /usr/local/sbin/devboard-deploy "$SSH_ORIGINAL_COMMAND"` e a opção `restrict`. O operador instala `deploy/publish-vps.sh` como `/usr/local/sbin/devboard-deploy`, pertencente a `root`, e autoriza apenas esse executável no sudoers. Fixe no GitHub a chave de host conferida pelo administrador.

A VPS espera a configuração em `/opt/devboard`. O comando forçado aceita `status` ou `publish <sha> <checksum>`. Ele confere o pacote, serializa as atualizações, suspende a entrada de requisições, guarda um dump pré-deploy protegido, sobe a API e verifica o HTTPS antes de registrar a versão. Em falhas após o início das migrações, deixa o Nginx parado e conserva o backup para recuperação. Os arquivos Compose, a configuração do Nginx e a rotina de publicação são administrados na VPS. Ajuste-os na VPS quando uma revisão alterar a infraestrutura.

O dump pré-deploy é local à VPS. Configure a cópia externa cifrada e a retenção conforme a spec.
