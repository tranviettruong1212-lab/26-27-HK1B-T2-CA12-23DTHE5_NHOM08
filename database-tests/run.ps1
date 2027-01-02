param([Parameter(Mandatory)][string]$JdbcJar,
      [Parameter(Mandatory)][string]$NativeDir,
      [string]$PaginationRoot = (Split-Path $PSScriptRoot -Parent))
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$tag = [guid]::NewGuid().ToString('N').Substring(0,12)
$db = "GroupChatDB_Test_DB06_$tag"
$work = Join-Path $env:TEMP $db
$classes = Join-Path $work 'classes'
$jar = (Resolve-Path $JdbcJar).Path
$native = (Resolve-Path $NativeDir).Path
$page = (Resolve-Path "$PaginationRoot/ChatNhom08/integration/g08/dao/PaginationCheck.java").Path
$sql = @('-S','tcp:127.0.0.1,1433','-E','-I','-C','-b','-W','-h','-1')
$utf8 = New-Object Text.UTF8Encoding($false)
New-Item -ItemType Directory $work | Out-Null
Write-Output "DB06: $db"
function Invoke-TestSql {
    $result = & sqlcmd @sql @args
    if ($LASTEXITCODE) { throw ($result -join ' ') }
    $result
}
function Invoke-TestJava {
    $result = & java --enable-native-access=ALL-UNNAMED -cp "$classes;$jar" @args
    if ($LASTEXITCODE) { throw "Failed $($args[0]): $($result -join ' ')" }
    $result
}
# Retarget only the test catalog literals in disposable source copies.
function Copy-TestSource($source, $original) {
    $text = [IO.File]::ReadAllText($source)
    if (!$text.Contains($original)) { throw 'Unexpected test guard' }
    [IO.File]::WriteAllText((Join-Path $work (Split-Path $source -Leaf)), $text.Replace($original,$db), $utf8)
}
Copy-TestSource "$root/ChatNhom08/integration/g08/DaoCheck.java" 'GroupChatDB_Test_DB03_23'
Copy-TestSource "$root/migration/LegacyMigration.java" 'GroupChatDB_Test_DB04'
Copy-TestSource $page 'GroupChatDB_Test_DB05'
$files = (Get-ChildItem "$PaginationRoot/ChatNhom08/src" -Filter *.java -Recurse).FullName
$tests = (Get-ChildItem $work -Filter *.java).FullName
& javac -encoding UTF-8 -d $classes $files $tests "$root/test-data/IssueD.java" "$root/ChatNhom08/test/g08/JdbcCheck.java" "$PSScriptRoot/ConcurrentCheck.java"
if ($LASTEXITCODE) { throw 'Build failed' }

$vars = 'CHAT_DB_NAME','CHAT_DB_SERVER','CHAT_DB_PORT','CHAT_DB_AUTH','CHAT_DB_TRUST_CERT','PATH'
$saved = @{}
foreach ($key in $vars) { $saved[$key] = [Environment]::GetEnvironmentVariable($key) }
Push-Location $work
try {
    $env:CHAT_DB_NAME = $db
    $env:CHAT_DB_SERVER = '127.0.0.1'
    $env:CHAT_DB_PORT = '1433'
    $env:CHAT_DB_AUTH = 'windows'
    $env:CHAT_DB_TRUST_CERT = 'true'
    $env:Path = "$native;$env:Path"
    Invoke-TestJava g08.IssueD | Where-Object { $_ -match 'BUG' }
    Invoke-TestSql -d master -Q "CREATE DATABASE [$db] COLLATE Latin1_General_100_CI_AS_SC"
    $schema = [IO.File]::ReadAllText("$root/sql/GroupChatDB.sql").Replace('GroupChatDB',$db)
    [IO.File]::WriteAllText("$work/schema.sql",$schema,$utf8)
    Invoke-TestSql -d master -i "$work/schema.sql" | Out-Null
    Invoke-TestSql -d $db -Q "DBCC CHECKIDENT ('dbo.Messages', RESEED, 3000000000) WITH NO_INFOMSGS"
    $migration = 'g08.dao.LegacyMigration'
    $first = Invoke-TestJava $migration --apply data
    $second = Invoke-TestJava $migration --apply data
    $verified = Invoke-TestJava $migration --verify data
    if (!($first -match 'inserted=185 matched=0') -or !($second -match 'inserted=0 matched=185') -or
        !($verified -match 'inserted=0 matched=185')) { throw 'Migration mismatch' }
    Write-Output 'Migration 185 + 0, matched 185'
    Invoke-TestJava g08.JdbcCheck
    $dao = Invoke-TestJava g08.DaoCheck
    $pages = Invoke-TestJava g08.dao.PaginationCheck
    if (($dao -match ' PASS ').Count -ne 28 -or ($pages -match ' PASS ').Count -ne 15) { throw 'Test count' }
    $dao[-1]
    $pages | Select-Object -Last 3
    Invoke-TestJava g08.ConcurrentCheck

    $snapshot = "$PSScriptRoot/snapshot.sql"
    $before = Invoke-TestSql -d $db -i $snapshot
    Invoke-TestSql -d master -v "SourceDb=$db" -i "$PSScriptRoot/restore.sql" | Select-String 'bak|successfully'
    $env:CHAT_DB_NAME = $db + '_Restore'
    Invoke-TestJava g08.JdbcCheck
    $after = Invoke-TestSql -d $env:CHAT_DB_NAME -i $snapshot
    if ($before.Count -ne 11 -or (Compare-Object $before $after)) { throw 'Restore mismatch' }
    $after | ForEach-Object { $_ -replace ' [A-Fa-f0-9]{64}$','' }
    Write-Output 'PASS DB06 restore: 11/11'
} finally {
    Pop-Location
    foreach ($key in $vars) { [Environment]::SetEnvironmentVariable($key,$saved[$key]) }
}
