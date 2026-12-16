param([switch]$SkipBuild, [switch]$SkipDatabaseStart)
$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$jdk = if ($env:JAVA_HOME) { $env:JAVA_HOME } else { 'D:\JAVA' }
$tomcat = 'D:\download\Tomcat11\apache-tomcat-11.0.27'
$maven = 'D:\JAVA\IntelliJ IDEA 2025.2.2\plugins\maven\lib\maven3\bin\mvn.cmd'
$checkUrl = 'jdbc:postgresql://127.0.0.1:55432/demo7_check'
$runtime = Join-Path $project '.runtime\check-tomcat'
New-Item -ItemType Directory -Path "$project\.runtime" -Force | Out-Null
$report = Join-Path $project '.runtime\check-report.txt'
"Check started: $(Get-Date -Format s)" | Set-Content -LiteralPath $report

function Invoke-Checked([string]$Exe, [string[]]$Arguments) {
    & $Exe @Arguments | Tee-Object -FilePath $report -Append
    if ($LASTEXITCODE -ne 0) { throw "Check command failed: $Exe ($LASTEXITCODE)" }
}
function Start-CheckTomcat([string]$DbUrl, [string]$Deadline = '2099-01-01T16:00:00+08:00') {
    $probe = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback,18091)
    try { $probe.Start() } catch { throw 'Check port 18091 is occupied; no process was stopped.' }
    finally { $probe.Stop() }
    foreach ($folder in @('conf','logs','temp','webapps','work')) {
        New-Item -ItemType Directory -Path "$runtime\$folder" -Force | Out-Null
    }
    Copy-Item -Path "$tomcat\conf\*" -Destination "$runtime\conf" -Recurse -Force
    @'
<?xml version="1.0" encoding="UTF-8"?>
<Server port="-1"><Service name="Catalina">
<Connector address="127.0.0.1" port="18091" protocol="HTTP/1.1" URIEncoding="UTF-8" />
<Engine name="Catalina" defaultHost="localhost"><Host name="localhost" appBase="webapps" unpackWARs="true" autoDeploy="false" /></Engine>
</Service></Server>
'@ | Set-Content -LiteralPath "$runtime\conf\server.xml" -Encoding UTF8
    Copy-Item -LiteralPath "$project\target\demo7.war" -Destination "$runtime\webapps\demo7.war" -Force
    $arguments = @("`"-Dcatalina.home=$tomcat`"", "`"-Dcatalina.base=$runtime`"",
        "`"-Djava.io.tmpdir=$runtime\temp`"", "`"-Ddemo7.db.url=$DbUrl`"", "-Ddemo7.selection.deadline=$Deadline", '-Dfile.encoding=UTF-8',
        '-Djava.util.logging.manager=org.apache.juli.ClassLoaderLogManager',
        "`"-Djava.util.logging.config.file=$runtime\conf\logging.properties`"", '-cp',
        "`"$tomcat\bin\bootstrap.jar;$tomcat\bin\tomcat-juli.jar`"", 'org.apache.catalina.startup.Bootstrap','start')
    $script:server = Start-Process "$jdk\bin\java.exe" -ArgumentList $arguments -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput "$runtime\logs\stdout.log" -RedirectStandardError "$runtime\logs\stderr.log"
    for ($attempt=0; $attempt -lt 50; $attempt++) {
        if ($script:server.HasExited) { throw "Check Tomcat exited; see $runtime\logs" }
        try {
            $page=Invoke-WebRequest 'http://127.0.0.1:18091/demo7/' -UseBasicParsing -TimeoutSec 2
            if ($page.StatusCode -eq 200) { return }
        } catch { Start-Sleep -Milliseconds 250 }
    }
    throw 'Check Tomcat did not become ready'
}
function Stop-CheckTomcat {
    if ($script:server -and !$script:server.HasExited) {
        # Stop only the Process object created by this check, never a PID discovered by port.
        Stop-Process -InputObject $script:server
        $null=$script:server.WaitForExit(5000)
    }
    $script:server=$null
}

Push-Location $project
try {
    if (!$SkipDatabaseStart) { & "$PSScriptRoot\start-db.ps1" }
    if (!$SkipBuild) { Invoke-Checked $maven @('-B','-ntp','clean','package') }
    $libs = @(Get-ChildItem "$project\target\demo7\WEB-INF\lib" -Filter '*.jar')
    if ($libs.Count -ne 1 -or $libs[0].Name -ne 'postgresql-42.7.14.jar') {
        throw 'Expected only the PostgreSQL JDBC driver in WEB-INF/lib'
    }
    $classpath="$project\target\classes;$project\target\test-classes;$project\target\demo7\WEB-INF\lib\*;$tomcat\lib\servlet-api.jar"
    $javaArgs=@("-Ddemo7.db.url=$checkUrl",'-Ddemo7.selection.deadline=2099-01-01T16:00:00+08:00','-cp',$classpath,'cn.edu.demo7.DaoCheck')
    Invoke-Checked "$jdk\bin\java.exe" ($javaArgs + 'all')
    Invoke-Checked "$jdk\bin\java.exe" ($javaArgs + 'read')
    Invoke-Checked "$jdk\bin\java.exe" ($javaArgs + 'cleanup')
    Start-CheckTomcat $checkUrl
    Invoke-Checked 'node.exe' @('tests/http-check.mjs')
    Invoke-Checked "$jdk\bin\java.exe" ($javaArgs + 'cleanup')
    Invoke-Checked 'node.exe' @('tests/rest-check.mjs')
    Stop-CheckTomcat
    Start-CheckTomcat $checkUrl
    Invoke-Checked 'node.exe' @('tests/edge-check.mjs','persistence')
    Stop-CheckTomcat
    Invoke-Checked "$jdk\bin\java.exe" ($javaArgs + 'seed-deadline')
    $closedJavaArgs = $javaArgs -replace '2099-01-01','2000-01-01'
    Invoke-Checked "$jdk\bin\java.exe" ($closedJavaArgs + 'closed')
    Start-CheckTomcat $checkUrl '2000-01-01T16:00:00+08:00'
    Invoke-Checked 'node.exe' @('tests/deadline-check.mjs')
    Stop-CheckTomcat
    $audit = Get-Content -LiteralPath "$runtime\logs\stderr.log" | Where-Object { $_ -match 'operation time=' }
    if (!($audit -match 'student=20260001 method=POST path=/api/sessions resource=- status=201') -or
        !($audit -match 'student=20260001 method=DELETE path=/api/selections/[0-9]+ resource=- status=200') -or
        !($audit -match 'student=20260001 method=PUT path=/api/selections/CS101 resource=- status=409') -or
        !($audit -match 'student=- method=PUT path=/api/draft-selections/CS101 resource=- status=409') -or
        ($audit -match 'demo123|JSESSIONID|audit-query-marker')) { throw 'Operation log check failed' }
    'PASS: Filter logs login, delete, rejected formal/guest selections and omits credentials and query strings.'
    Start-CheckTomcat 'jdbc:postgresql://127.0.0.1:1/demo7_unavailable'
    Invoke-Checked 'node.exe' @('tests/edge-check.mjs','failure')
    'PASS: build, DAO, JDBC transactions, HTTP regression, application restart, database failure.' |
        Tee-Object -FilePath $report -Append
} finally {
    Stop-CheckTomcat
    if ($javaArgs) { & "$jdk\bin\java.exe" @javaArgs cleanup }
    Pop-Location
}
