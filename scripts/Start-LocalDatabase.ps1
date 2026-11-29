param(
    [string]$PostgresBin = 'C:\Program Files\PostgreSQL\18\bin',
    [int]$Port = 55432
)

$ErrorActionPreference = 'Stop'
if ($Port -lt 1024 -or $Port -gt 65535 -or $Port -eq 5432) {
    throw 'Choose a separate local port between 1024 and 65535, other than 5432.'
}

$repo = Split-Path -Parent $PSScriptRoot
$local = Join-Path $repo '.local-db'
$data = Join-Path $local 'data'
$passwordFile = Join-Path $local 'password.txt'
$pgCtl = Join-Path $PostgresBin 'pg_ctl.exe'
$psql = Join-Path $PostgresBin 'psql.exe'
New-Item -ItemType Directory -Path $local -Force | Out-Null

if (-not (Test-Path -LiteralPath (Join-Path $data 'PG_VERSION'))) {
    if (-not (Test-Path -LiteralPath $passwordFile)) {
        $bytes = New-Object byte[] 24
        $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
        try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
        [IO.File]::WriteAllText($passwordFile, [Convert]::ToBase64String($bytes))
    }
    $initdb = Join-Path $PostgresBin 'initdb.exe'
    & $initdb -D $data -U aoop_dev --auth=scram-sha-256 --pwfile=$passwordFile --encoding=UTF8 --locale=C
    if ($LASTEXITCODE) { throw 'Could not initialize the project PostgreSQL cluster.' }
}

& $pgCtl -D $data status
if ($LASTEXITCODE -ne 0) {
    $serverLog = Join-Path $local 'postgres.log'
    & $pgCtl -D $data -l $serverLog -o "-h 127.0.0.1 -p $Port" -w start
    if ($LASTEXITCODE) { throw "Could not start the project database. Check $serverLog." }
}

$oldPassword = $env:PGPASSWORD
$env:PGPASSWORD = [IO.File]::ReadAllText($passwordFile).Trim()
try {
    $connection = @('-h', '127.0.0.1', '-p', "$Port", '-U', 'aoop_dev', '-w', '-X', '-v', 'ON_ERROR_STOP=1')
    $databaseExists = & $psql @connection -d postgres -Atc "SELECT 1 FROM pg_database WHERE datname = 'aoop_ev'"
    if ($LASTEXITCODE) { throw 'Could not connect to the isolated database cluster.' }
    if ($databaseExists -ne '1') {
        & $psql @connection -d postgres -c 'CREATE DATABASE aoop_ev'
        if ($LASTEXITCODE) { throw 'Could not create the project database.' }
    }
    & $psql @connection -d aoop_ev -f (Join-Path $repo 'db\schema.sql') -f (Join-Path $repo 'db\seed.sql')
    if ($LASTEXITCODE) { throw 'Could not apply the schema and seed data.' }
} finally {
    $env:PGPASSWORD = $oldPassword
}
Write-Output "AOOP development database is ready at 127.0.0.1:$Port/aoop_ev."
