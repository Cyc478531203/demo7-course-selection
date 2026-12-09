$ErrorActionPreference = 'Stop'
$pgBin = 'D:\download\codex-data\.tools\postgresql\pgsql\bin'
$dataRoot = 'D:\download\codex-data\demo7-postgresql-config\data'
& "$pgBin\pg_ctl.exe" -D $dataRoot -m fast -w stop
if ($LASTEXITCODE -ne 0) { throw 'Database stop failed' }
