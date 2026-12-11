[CmdletBinding(DefaultParameterSetName = 'Catalog')]
param(
    [int]$Port = 55432,
    [Parameter(Mandatory = $true, ParameterSetName = 'Workflow')]
    [switch]$Workflow,
    [Parameter(Mandatory = $true, ParameterSetName = 'Recovery')]
    [switch]$Recovery,
    [string]$ChargerId = 'DC-01'
)

$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
$version = '42.7.15'
$expectedSha = '9776FCA62DFC84F312D5C1AFF9791F6F3CF56D518A8ECA4A3A8DCA7A95EF8881'
$deps = Join-Path $repo '.deps'
$jar = Join-Path $deps "postgresql-$version.jar"
New-Item -ItemType Directory -Path $deps -Force | Out-Null
if (-not (Test-Path -LiteralPath $jar)) {
    $url = "https://repo.maven.apache.org/maven2/org/postgresql/postgresql/$version/postgresql-$version.jar"
    Invoke-WebRequest -UseBasicParsing -Uri $url -OutFile $jar
}
if ((Get-FileHash -LiteralPath $jar).Hash -ne $expectedSha) {
    throw "Unexpected SHA-256 for $jar. Use the official pgJDBC $version jar."
}

$previous = @{}
foreach ($name in @('AOOP_DB_URL', 'AOOP_DB_USER', 'AOOP_DB_PASSWORD')) {
    $previous[$name] = [Environment]::GetEnvironmentVariable($name)
}
try {
    if (-not $env:AOOP_DB_URL) {
        $env:AOOP_DB_URL = "jdbc:postgresql://127.0.0.1:$Port/aoop_ev"
        $env:AOOP_DB_USER = 'aoop_dev'
        $env:AOOP_DB_PASSWORD = [IO.File]::ReadAllText((Join-Path $repo '.local-db\password.txt')).Trim()
    }
    $src = Join-Path $repo 'src'
    $out = Join-Path $repo 'out'
    $main = if ($Recovery) { 'RecoveryDemo' } elseif ($Workflow) { 'DatabaseWorkflowDemo' } else { 'DatabaseDemo' }
    javac -Xlint:all -d $out -sourcepath $src (Join-Path $src "$main.java")
    if ($LASTEXITCODE) { throw 'Java compilation failed.' }
    if ($Workflow) { java -cp "$out;$jar" $main $ChargerId }
    else { java -cp "$out;$jar" $main }
    if ($LASTEXITCODE) { throw 'The PostgreSQL demo failed.' }
} finally {
    foreach ($name in $previous.Keys) {
        [Environment]::SetEnvironmentVariable($name, $previous[$name], 'Process')
    }
}
