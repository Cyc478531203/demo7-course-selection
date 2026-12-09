param([switch]$Initialize)
$ErrorActionPreference = 'Stop'
$configRoot = 'D:\download\codex-data\demo7-postgresql-config'
$pgBin = 'D:\download\codex-data\.tools\postgresql\pgsql\bin'
$dataRoot = Join-Path $configRoot 'data'
function New-DemoPassword {
    $bytes = New-Object byte[] 24
    $random = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $random.GetBytes($bytes) } finally { $random.Dispose() }
    return (($bytes | ForEach-Object { $_.ToString('x2') }) -join '')
}
if (!(Test-Path -LiteralPath "$pgBin\pg_ctl.exe")) { throw 'PostgreSQL binaries not found; see docs/POSTGRESQL-DAO.md.' }
if (!(Test-Path -LiteralPath "$dataRoot\PG_VERSION")) {
    if (!$Initialize) { throw 'First use: run scripts/start-db.ps1 -Initialize.' }
    New-Item -ItemType Directory -Path $configRoot -Force | Out-Null
    if (!(Test-Path -LiteralPath "$configRoot\owner.pass")) {
        New-DemoPassword |
            Set-Content -LiteralPath "$configRoot\owner.pass" -Encoding ASCII
    }
    & "$pgBin\initdb.exe" -D $dataRoot -U demo7_owner --encoding=UTF8 --locale=C --auth=scram-sha-256 "--pwfile=$configRoot\owner.pass"
    if ($LASTEXITCODE -ne 0) { throw 'initdb failed' }
    @"

# demo7 isolated local instance; no Windows service, no public network listener.
listen_addresses = '127.0.0.1'
port = 55432
"@ | Add-Content -LiteralPath "$dataRoot\postgresql.conf" -Encoding ASCII
}
& "$pgBin\pg_ctl.exe" -D $dataRoot status *> $null
if ($LASTEXITCODE -ne 0) {
    # pg_ctl exits after startup; the server continues in the background without a visible console.
    $arguments = @('-D', "`"$dataRoot`"", '-l', "`"$configRoot\postgresql.log`"", '-w', '-t', '30', 'start')
    $launcher = Start-Process -FilePath "$pgBin\pg_ctl.exe" -ArgumentList $arguments -WindowStyle Hidden -PassThru
    if (!$launcher.WaitForExit(35000)) { throw 'PostgreSQL startup timed out.' }
    if ($launcher.ExitCode -ne 0) { throw 'PostgreSQL startup failed; see postgresql.log.' }
}
if ($Initialize) {
    if (!(Test-Path -LiteralPath "$configRoot\database.properties")) {
        $appPassword = New-DemoPassword
        @"
db.url=jdbc:postgresql://127.0.0.1:55432/demo7
db.user=demo7_app
db.password=$appPassword
"@ | Set-Content -LiteralPath "$configRoot\database.properties" -Encoding ASCII
    } else {
        $appPassword = (Get-Content -LiteralPath "$configRoot\database.properties" |
            Where-Object { $_ -like 'db.password=*' }).Substring(12)
    }
    $bootstrap = Join-Path $configRoot 'bootstrap.sql'
    @"
SELECT 'CREATE ROLE demo7_app LOGIN PASSWORD ''$appPassword'''
WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname='demo7_app')\gexec
SELECT 'CREATE DATABASE demo7 OWNER demo7_app'
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname='demo7')\gexec
SELECT 'CREATE DATABASE demo7_check OWNER demo7_app'
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname='demo7_check')\gexec
"@ | Set-Content -LiteralPath $bootstrap -Encoding ASCII
    $previousPassword = $env:PGPASSWORD
    try {
        $env:PGPASSWORD = (Get-Content -LiteralPath "$configRoot\owner.pass" -Raw).Trim()
        & "$pgBin\psql.exe" -X -w -h 127.0.0.1 -p 55432 -U demo7_owner -d postgres -v ON_ERROR_STOP=1 -f $bootstrap
        if ($LASTEXITCODE -ne 0) { throw 'Database bootstrap failed' }
    } finally {
        $env:PGPASSWORD = $previousPassword
        Remove-Item -LiteralPath $bootstrap -Force
    }
}
Write-Host 'PostgreSQL ready at 127.0.0.1:55432. Application database: demo7. Check database: demo7_check.'
