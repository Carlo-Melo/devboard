[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('setup', 'backend', 'forward')]
    [string] $Action,
    [ValidatePattern('^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$')]
    [string] $Repository,
    [string] $EnvFile,
    [string] $MavenCommand = 'mvn',
    [ValidateRange(1, 65535)]
    [int] $BackendPort = 8080
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$backendRoot = Join-Path $projectRoot 'devBoard-backend'
if (-not $EnvFile) { $EnvFile = Join-Path $backendRoot '.env' }
$EnvFile = [System.IO.Path]::GetFullPath($EnvFile)

# Read literal KEY=value pairs. Never execute the file as PowerShell code.
function Read-LocalEnvironment {
    $values = @{}
    foreach ($line in [System.IO.File]::ReadAllLines($EnvFile)) {
        $entry = $line.Trim()
        if (-not $entry -or $entry.StartsWith('#')) { continue }
        if ($entry -notmatch '^([A-Za-z_][A-Za-z0-9_]*)\s*=(.*)$') {
            throw 'Linha invalida no .env. Use KEY=value, sem comandos de shell.'
        }
        $key = $Matches[1]
        $value = $Matches[2].Trim()
        if ($value.Length -ge 2 -and (
            ($value.StartsWith('"') -and $value.EndsWith('"')) -or
            ($value.StartsWith("'") -and $value.EndsWith("'")))) {
            $value = $value.Substring(1, $value.Length - 2)
        }
        $values[$key] = $value
    }
    return $values
}

if ($Action -eq 'setup') {
    if (-not (Test-Path -LiteralPath $EnvFile)) {
        Copy-Item -LiteralPath (Join-Path $backendRoot '.env.example') -Destination $EnvFile
    }
    $values = Read-LocalEnvironment
    if ([string]::IsNullOrWhiteSpace($values['GITHUB_WEBHOOK_SECRET'])) {
        $bytes = New-Object byte[] 32
        $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
        try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
        $secret = [Convert]::ToBase64String($bytes)
        $content = [System.IO.File]::ReadAllText($EnvFile)
        $newEntry = 'GITHUB_WEBHOOK_SECRET=' + $secret
        if ($content -match '(?m)^\s*GITHUB_WEBHOOK_SECRET\s*=.*$') {
            $content = [regex]::Replace($content, '(?m)^\s*GITHUB_WEBHOOK_SECRET\s*=.*$', $newEntry)
        } else {
            $content = $content.TrimEnd() + [Environment]::NewLine + $newEntry + [Environment]::NewLine
        }
        [System.IO.File]::WriteAllText($EnvFile, $content, (New-Object System.Text.UTF8Encoding($false)))
    }
    Write-Host "Configuracao local preparada em $EnvFile. O segredo nao foi exibido."
    return
}

if (-not (Test-Path -LiteralPath $EnvFile)) {
    throw 'Arquivo .env nao encontrado. Execute primeiro: .\scripts\github-local.ps1 -Action setup'
}
$values = Read-LocalEnvironment
foreach ($key in $values.Keys) {
    # Explicit terminal/IDE variables take precedence over the local file.
    if ([string]::IsNullOrEmpty([Environment]::GetEnvironmentVariable($key, 'Process'))) {
        [Environment]::SetEnvironmentVariable($key, $values[$key], 'Process')
    }
}
if ([string]::IsNullOrWhiteSpace($env:GITHUB_WEBHOOK_SECRET)) {
    throw 'GITHUB_WEBHOOK_SECRET vazio. Execute primeiro: .\scripts\github-local.ps1 -Action setup'
}

if ($Action -eq 'backend') {
    $maven = Get-Command $MavenCommand -ErrorAction SilentlyContinue
    if (-not $maven -and $MavenCommand -eq 'mvn') {
        # Also support the common local Maven installation used by this workspace.
        $localMaven = Get-ChildItem -Path "$env:USERPROFILE/devtools/apache-maven-*/bin/mvn.cmd" -ErrorAction SilentlyContinue |
            Sort-Object FullName -Descending | Select-Object -First 1
        if ($localMaven) { $maven = Get-Command $localMaven.FullName }
    }
    if (-not $maven) { throw 'Maven nao encontrado. Adicione mvn ao PATH ou informe -MavenCommand caminho/para/mvn.cmd.' }
    $env:GITHUB_WEBHOOK_AUTO_REGISTER = 'false'
    $env:SERVER_PORT = [string] $BackendPort
    Write-Host 'Iniciando backend local; o GitHub CLI deve encaminhar os webhooks assinados.'
    Push-Location $backendRoot
    try {
        & $maven.Source '-Dspring-boot.run.profiles=dev' 'spring-boot:run'
        if ($LASTEXITCODE -ne 0) { throw 'Falha ao executar o backend. Confira a saida do Maven.' }
    } finally { Pop-Location }
    return
}

if (-not $Repository) { throw 'Informe -Repository DONO/REPOSITORIO para encaminhar os eventos.' }
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { throw 'Instale o GitHub CLI e execute gh auth login.' }
Write-Host "Encaminhando push, pull_request e issues de $Repository para localhost:${BackendPort}. Use Ctrl+C para encerrar."
& gh webhook forward "--repo=$Repository" '--events=push,pull_request,issues' "--url=http://localhost:$BackendPort/webhook/github" "--secret=$env:GITHUB_WEBHOOK_SECRET"
if ($LASTEXITCODE -ne 0) {
    throw 'Falha no encaminhamento. Confira gh auth status e instale a extensao: gh extension install cli/gh-webhook'
}
