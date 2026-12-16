[CmdletBinding(DefaultParameterSetName='Launch')]
param(
    [Parameter(Mandatory)][ValidateSet('1.21.1','1.21.6','1.21.8','1.21.11')][string]$Version,
    [Parameter(Mandatory)][ValidateSet('1','ui','ui-timing','load-check','lighting','bench','recovery-check')][string]$Mode,
    [Parameter(ParameterSetName='Launch')][ValidatePattern('^[A-Za-z0-9_-]+$')][string]$World='ClubVerification',
    [Parameter(ParameterSetName='Launch')][switch]$Offline,
    [Parameter(Mandatory,ParameterSetName='Check')][string]$Report,
    [Parameter(Mandatory,ParameterSetName='Check')][datetime]$StartedUtc
)
# Use an isolated development copy. The harness changes the test world and its settings.
$ErrorActionPreference='Stop'
function Test-ClubReport([string]$Path, [datetime]$Since) {
    $file=Get-Item -LiteralPath $Path
    if ($file.LastWriteTimeUtc -lt $Since.ToUniversalTime()) {throw "Stale report $Path"}
    $body=[IO.File]::ReadAllText($file.FullName)
    if ($body -match '(?im)^\s*(FAIL\b|EXCEPTION\b|INVALID\b)|RUN INVALID|RECOVERY FAIL') {
        throw "Failed or invalid run in $Path"
    }
    if ($Mode -eq 'recovery-check') {
        if ($body -notmatch '\[Club\] RECOVERY PASS\b') {throw 'Missing recovery verdict'}
    } else {
        $summary=if ($Mode -eq 'bench') {'BENCH DONE'} else {'HARNESS DONE'}
        if ($body -notmatch "(?m)^$summary .+ [1-9]\d* passed, 0 failed(, \d+ screenshots)?\s*\z") {
            throw "Incomplete run or no checks in $Path"
        }
        if ($Mode -eq 'ui-timing' -and $body -notmatch 'TIMING p95/p99') {throw 'Missing timing samples'}
        if ($Mode -eq 'ui' -and $body -notmatch 'PASS  Ctrl\+Z restores') {throw 'Missing UI checks'}
        if ($Mode -eq 'load-check') {
            if ($body -notmatch 'PASS  Fullbright restored after load' -or
                ([regex]::Matches($body,'(?m)^HUD CPU pass=')).Count -ne 4) {throw 'Missing load checks'}
            foreach ($phase in 0..3) {
                if ($body -notmatch "(?m)^HUD CPU pass=$phase bright=(true|false) frames=[1-9]\d+ " -or
                    $body -notmatch "PASS  gamma preserved under load $phase" -or
                    $body -notmatch "PASS  HUD CPU samples under load $phase") {throw "Invalid CPU window $phase"}
            }
        }
        if ($Mode -eq 'lighting' -and $body -notmatch 'PASS  Fullbright preserves gamma repeat') {throw 'Missing lighting checks'}
        if ($Mode -eq '1' -and $body -notmatch 'PASS  .*GUI [Ss]cale') {throw 'Missing scale checks'}
    }
    Write-Output "PASS $Version $Mode $Path"
}
if ($PSCmdlet.ParameterSetName -eq 'Check') {
    Test-ClubReport $Report $StartedUtc
    return
}
$root=Split-Path -Parent $PSScriptRoot
$run=Join-Path $root "versions\$Version\run"
$flags=@('CLUB_HARNESS','CLUB_BENCH','CLUB_LIGHT_FIXTURE','CLUB_PROMO','CLUB_EXPECT_SODIUM','CLUB_EXPECT_IRIS','CLUB_EXPECT_SHADER')
$prior=@{}
foreach ($name in $flags) {$prior[$name]=[Environment]::GetEnvironmentVariable($name)}
Push-Location $root
try {
    foreach ($name in $flags) {[Environment]::SetEnvironmentVariable($name,$null)}
    $argsList=@(":$($Version):runClient",'--console=plain')
    if ($Offline) {$argsList+='--offline'}
    if ($Mode -eq 'bench') {
        $env:CLUB_BENCH='1'
        $output=Join-Path $run 'club-bench-report.txt'
    } else {
        $env:CLUB_HARNESS=$Mode
        if ($Mode -eq 'lighting') {$env:CLUB_LIGHT_FIXTURE='1'}
        $output=Join-Path $run 'club-harness-report.txt'
        if ($Mode -eq 'recovery-check') {
            if (!(Test-Path -LiteralPath "$run\config\club_recovery_state")) {throw 'Prepare an interrupted launch fixture first'}
            $output=Join-Path $run 'logs\latest.log'
        } else {
            if (!(Test-Path -LiteralPath "$run\saves\$World\level.dat")) {throw 'Missing disposable single-player world'}
            $argsList+="--args=--quickPlaySingleplayer $World"
        }
    }
    $start=[DateTime]::UtcNow
    # Windows PowerShell wraps javac notes on stderr in NativeCommandError when
    # callers capture a transcript. Check the actual process status and report.
    $ErrorActionPreference='Continue'
    & .\gradlew.bat @argsList
    $code=$LASTEXITCODE
    $ErrorActionPreference='Stop'
    if ($code -ne 0) {throw "Gradle failed with $code"}
    Test-ClubReport $output $start
} finally {
    Pop-Location
    foreach ($name in $flags) {[Environment]::SetEnvironmentVariable($name,$prior[$name])}
}
