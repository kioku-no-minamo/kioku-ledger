# 编译并运行复式记账的纯逻辑断言（不需要 Gradle，也不需要设备）。
#
#   .\tools\test_ledger.ps1
#
# 用工具链里的 kotlinc 把 Ledger.kt + tools/LedgerTest.kt 编成可执行 jar，再交给 java 跑。
# 外部命令的 stderr 会被 PowerShell 5.1 当成 NativeCommandError，所以统一用
# Start-Process + 文件重定向。

[CmdletBinding()]
param(
    [string]$Toolchain = $(if ($env:KIOKU_TOOLCHAIN) { $env:KIOKU_TOOLCHAIN } else { "C:\ProgramData\kioku-ledger-toolchain" })
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$kotlinc = Join-Path $Toolchain "kotlin\kotlinc\bin\kotlinc.bat"
$stdlib = Join-Path $Toolchain "kotlin\kotlinc\lib\kotlin-stdlib.jar"
$out = Join-Path $env:TEMP "kioku-ledger-test.jar"
$log = Join-Path $env:TEMP "ledger-test-kotlinc.log"
$err = Join-Path $env:TEMP "ledger-test-kotlinc.err.log"
$runOut = Join-Path $env:TEMP "ledger-test.out.log"
$runErr = Join-Path $env:TEMP "ledger-test.err.log"

if (-not (Test-Path $kotlinc)) { throw "kotlinc not found: $kotlinc" }
if (-not (Test-Path $stdlib)) { throw "kotlin-stdlib not found: $stdlib" }

$sources = @(
    (Join-Path $root "app\src\main\java\com\kiokunominamo\ledger\Ledger.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\ledger\SplitLedger.kt"),
(Join-Path $root "app\src\main\java\com\kiokunominamo\ledger\StatsCharts.kt"),
(Join-Path $root "app\src\main\java\com\kiokunominamo\ledger\StatsDrill.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\ledger\KiokuBundle.kt"),
(Join-Path $root "app\src\main\java\com\kiokunominamo\ledger\Vouchers.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\ledger\Calc.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\ledger\Money.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\ledger\Currency.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\ledger\Holidays.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\ledger\CategoryOrder.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\ledger\AccountGroups.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\ledger\BackPolicy.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\ledger\LocaleRules.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\ledger\AiImport.kt"),
    (Join-Path $root "app\src\main\java\com\kiokunominamo\ledger\WebDav.kt"),
    (Join-Path $root "shared\src\com\kiokunominamo\design\Type.kt"),
    (Join-Path $root "shared\src\com\kiokunominamo\design\Tokens.kt"),
    (Join-Path $root "shared\src\com\kiokunominamo\design\Appearance.kt"),
    (Join-Path $root "shared\src\com\kiokunominamo\design\Colors.kt"),
    (Join-Path $root "shared\src\com\kiokunominamo\design\Spring.kt"),
(Join-Path $root "app\src\main\java\com\kiokunominamo\ledger\SearchCore.kt"),
(Join-Path $root "app\src\main\java\com\kiokunominamo\ledger\NoteSearch.kt"),
(Join-Path $root "app\src\main\java\com\kiokunominamo\ledger\SearchFacts.kt"),
(Join-Path $root "tools\LedgerTest.kt")
)
foreach ($s in $sources) { if (-not (Test-Path $s)) { throw "missing source: $s" } }
if (Test-Path $out) { Remove-Item $out -Force }

Write-Host "==> kotlinc ($($sources.Count) files)" -ForegroundColor Cyan
$args = '/c ""' + $kotlinc + '" -nowarn -include-runtime -classpath "' + $stdlib + '" -d "' + $out + '" "' + ($sources -join '" "') + '""'
$compiler = Start-Process -FilePath $env:ComSpec -ArgumentList $args -Wait -PassThru -NoNewWindow -RedirectStandardOutput $log -RedirectStandardError $err
if ($compiler.ExitCode -ne 0) {
    Get-Content $log, $err -ErrorAction SilentlyContinue | Select-Object -Last 25 | Out-Host
    Write-Host "kotlinc failed" -ForegroundColor Red
    exit 1
}

Write-Host "==> run" -ForegroundColor Cyan
$run = Start-Process -FilePath "java" -ArgumentList @("-jar", $out) -Wait -PassThru -NoNewWindow -RedirectStandardOutput $runOut -RedirectStandardError $runErr
Get-Content $runOut -ErrorAction SilentlyContinue | Out-Host
Get-Content $runErr -ErrorAction SilentlyContinue | Select-Object -Last 8 | Out-Host
exit $run.ExitCode
