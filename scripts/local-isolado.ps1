[CmdletBinding()]
param(
    [string] $MavenCommand = 'mvn'
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$runtime = Join-Path $env:TEMP 'devboard-local-validation'
$passwordFile = Join-Path $runtime 'db-password'
$databaseContainer = 'devboard-local-validation'
$mailContainer = 'devboard-local-mail'

if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
    throw 'Docker nao encontrado. Instale e inicie o Docker Desktop.'
}
docker info --format '{{.ServerVersion}}' *> $null
if ($LASTEXITCODE -ne 0) { throw 'O Docker nao esta disponivel. Inicie o Docker Desktop.' }

New-Item -ItemType Directory -Force -Path $runtime | Out-Null
$existingDatabase = docker ps -a --filter "name=^${databaseContainer}$" --format '{{.Names}}'
if ($existingDatabase -and -not (Test-Path -LiteralPath $passwordFile)) {
    throw 'Container de banco existente, mas senha local ausente. Seus dados foram preservados; recupere a senha antes de continuar.'
}
if (-not (Test-Path -LiteralPath $passwordFile)) {
    $bytes = New-Object byte[] 32
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    [IO.File]::WriteAllText($passwordFile, [BitConverter]::ToString($bytes).Replace('-', ''))
}
$password = [IO.File]::ReadAllText($passwordFile).Trim()
if (-not $password) { throw 'Senha do banco local vazia; os dados foram preservados.' }

if (-not $existingDatabase) {
    docker run -d --name $databaseContainer -e POSTGRES_USER=devboard_test `
        -e "POSTGRES_PASSWORD=$password" -e POSTGRES_DB=devboard_local `
        -p 127.0.0.1:55432:5432 postgres:16 | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Nao foi possivel criar o PostgreSQL isolado.' }
} else {
    docker start $databaseContainer | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Nao foi possivel iniciar o PostgreSQL isolado.' }
}

$existingMail = docker ps -a --filter "name=^${mailContainer}$" --format '{{.Names}}'
if (-not $existingMail) {
    docker run -d --name $mailContainer -p 127.0.0.1:1025:1025 `
        -p 127.0.0.1:8025:8025 axllent/mailpit:latest | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Nao foi possivel criar o servidor de email local.' }
} else {
    docker start $mailContainer | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Nao foi possivel iniciar o servidor de email local.' }
}

$ready = $false
for ($attempt = 0; $attempt -lt 30; $attempt++) {
    docker exec $databaseContainer pg_isready -U devboard_test -d devboard_local *> $null
    if ($LASTEXITCODE -eq 0) { $ready = $true; break }
    Start-Sleep -Seconds 1
}
if (-not $ready) { throw 'PostgreSQL isolado nao ficou pronto. Confira os logs do container.' }

$env:DB_URL = 'jdbc:postgresql://localhost:55432/devboard_local'
$env:DB_USER = 'devboard_test'
$env:DB_PASSWORD = $password
$env:MAIL_HOST = 'localhost'
$env:MAIL_PORT = '1025'
$env:MAIL_FROM = 'devboard@localhost'
$env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH = 'false'
$env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE = 'false'
$env:APP_GITHUB_CLEANUP_ENABLED = 'false'
Write-Host 'Banco isolado: localhost:55432. Emails locais: http://localhost:8025.'
Write-Host 'O backend usara o .env para as demais configuracoes. Ctrl+C encerra apenas o backend.'
& (Join-Path $root 'scripts/github-local.ps1') -Action backend -MavenCommand $MavenCommand
