# 编译并运行表格读取层 ImportTable.kt 的纯 JVM 断言（不需要 Gradle，也不需要设备）。
#
#   .\tools\table_parser_test.ps1
#
# 只编译 ImportTable.kt + tools/ImportTableTest.kt。真实样本从
# %TEMP%\minamo-import-samples 读取；目录/文件不存在时测试自身会跳过（SKIP）。
# 不改 tools/test_ledger.ps1。
#
# 外部命令的 stderr 会被 PowerShell 5.1 当成 NativeCommandError，所以统一用
# Start-Process + 文件重定向（与 test_ledger.ps1 相同做法）。

[CmdletBinding()]
param(
    [string]$Toolchain = $(if ($env:MINAMO_TOOLCHAIN) { $env:MINAMO_TOOLCHAIN } else { "C:\ProgramData\minamo-ledger-toolchain" })
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$kotlinc = Join-Path $Toolchain "kotlin\kotlinc\bin\kotlinc.bat"
$stdlib = Join-Path $Toolchain "kotlin\kotlinc\lib\kotlin-stdlib.jar"
$out = Join-Path $env:TEMP "minamo-import-table-test.jar"
$log = Join-Path $env:TEMP "import-table-test-kotlinc.log"
$err = Join-Path $env:TEMP "import-table-test-kotlinc.err.log"
$runOut = Join-Path $env:TEMP "import-table-test.out.log"
$runErr = Join-Path $env:TEMP "import-table-test.err.log"

if (-not (Test-Path $kotlinc)) { throw "kotlinc not found: $kotlinc" }
if (-not (Test-Path $stdlib)) { throw "kotlin-stdlib not found: $stdlib" }

$sources = @(
    (Join-Path $root "app\src\main\java\com\kiokunominamo\ledger\ImportTable.kt"),
    (Join-Path $root "tools\ImportTableTest.kt")
)
foreach ($s in $sources) { if (-not (Test-Path $s)) { throw "missing source: $s" } }
if (Test-Path $out) { Remove-Item $out -Force }

Write-Host "==> kotlinc ($($sources.Count) files)" -ForegroundColor Cyan
$argLine = '/c ""' + $kotlinc + '" -nowarn -include-runtime -classpath "' + $stdlib + '" -d "' + $out + '" "' + ($sources -join '" "') + '""'
$compiler = Start-Process -FilePath $env:ComSpec -ArgumentList $argLine -Wait -PassThru -NoNewWindow -RedirectStandardOutput $log -RedirectStandardError $err
if ($compiler.ExitCode -ne 0) {
    Get-Content $log, $err -ErrorAction SilentlyContinue | Select-Object -Last 30 | Out-Host
    Write-Host "kotlinc failed" -ForegroundColor Red
    exit 1
}

Write-Host "==> run" -ForegroundColor Cyan
$run = Start-Process -FilePath "java" -ArgumentList @("-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-jar", $out) -Wait -PassThru -NoNewWindow -RedirectStandardOutput $runOut -RedirectStandardError $runErr
Get-Content -Encoding UTF8 $runOut -ErrorAction SilentlyContinue | Out-Host
Get-Content -Encoding UTF8 $runErr -ErrorAction SilentlyContinue | Select-Object -Last 8 | Out-Host
exit $run.ExitCode
