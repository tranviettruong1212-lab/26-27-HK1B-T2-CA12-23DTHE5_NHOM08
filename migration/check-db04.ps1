# Run only after importing the synthetic Issue D fixture into DB04.
param([Parameter(Mandatory)][string]$Sample)
$ErrorActionPreference = 'Stop'
if ($env:CHAT_DB_NAME -cne 'GroupChatDB_Test_DB04') { throw 'Wrong database' }
$copy = Join-Path $env:TEMP ([guid]::NewGuid().ToString())
New-Item -ItemType Directory -Path $copy | Out-Null
$utf8 = New-Object Text.UTF8Encoding($false)
$files = 'users.txt','rooms.txt','room_41.log','room_42.log'

function Test-ImportMode($mode, $expected, $pattern) {
    $output = & "$PSScriptRoot\run-db04.bat" $mode $copy
    if ($LASTEXITCODE -ne $expected -or !($output -match $pattern)) {
        throw "Unexpected result: $mode $pattern"
    }
    Write-Output "PASS $mode $pattern"
}

foreach ($ending in "`n","`r`n") {
    foreach ($name in $files) {
        $lines = [IO.File]::ReadAllLines((Join-Path $Sample $name), $utf8)
        [IO.File]::WriteAllText((Join-Path $copy $name), ($lines -join $ending) + $ending, $utf8)
    }
    Test-ImportMode '--verify' 0 'inserted=0 matched=185'
}

$users = Join-Path $copy 'users.txt'
$original = [IO.File]::ReadAllText($users, $utf8)
[IO.File]::AppendAllText($users, "missing`ninvalid`tbad`n", $utf8)
Test-ImportMode '--dry-run' 1 'errors=2'
$probe = 'probe-' + [guid]::NewGuid().ToString('N')
$hash = $original.Split("`n")[0].TrimEnd().Split("`t")[1]
[IO.File]::WriteAllText($users, $original + "$probe`t$hash`n", $utf8)
$log = Join-Path $copy 'room_41.log'
$rows = [IO.File]::ReadAllLines($log, $utf8)
$rows[0] += ' conflict'
[IO.File]::WriteAllLines($log, $rows, $utf8)
Test-ImportMode '--apply' 1 'aborted=IllegalStateException attempted=1'
# A successful insertion of the probe must have been rolled back on message conflict.
$server = "tcp:$($env:CHAT_DB_SERVER),$($env:CHAT_DB_PORT)"
sqlcmd -S $server -E -I -C -b -d GroupChatDB_Test_DB04 -Q "IF EXISTS(SELECT 1 FROM dbo.Users WHERE UserName=N'$probe') THROW 51000,'Probe persisted',1;"
if ($LASTEXITCODE) { throw 'Rollback not verified' }
Write-Output 'PASS rollback'
[IO.File]::AppendAllText($log, "bad`n", $utf8)
Test-ImportMode '--dry-run' 1 'errors=1'
