# MinamoLedger - 真机验证转账（Windows 侧，经 SSH 驱动 adb）。
#
#   .\tools\verify_transfer.ps1                                  # 银行卡 → 支付宝 500，验完反向转回
#   .\tools\verify_transfer.ps1 -From 现金 -To 微信 -Amount 100 -NoRevert
#   .\tools\verify_transfer.ps1 -From 银行卡 -To 信用卡 -ToType liability   # 资产 → 负债（还款）
#
# 每一轮断言：
#   1. 出现「转出：X · 选择转入账户」提示条
#      —— 覆盖「点完『转账到…』页面重建把 pendingFrom 丢掉」的回归
#   2. 金额对话框方向正确（X → Y）
#   3. 转出账户 −amount，转入账户 +amount×sign（负债账户 sign = −1：转入 = 负债减少）
#   4. 首页「本月支出」不变（转账不是支出）
#   5. 自检：净资产不变、凭证 +1、无 FAIL 行
#
# 前提：已用 .\deploy.ps1 -SkipBuild 装好当前 APK；App 语言为中文。
#
# 两个坑：
#   * 本文件必须存成 **UTF-8 with BOM**。PowerShell 5.1 对无 BOM 的 .ps1 按 ANSI 解码，
#     中文账户名会变成乱码，匹配全失效。
#   * 远程命令里不要出现双引号：PowerShell 传参时会把它们剥掉，远端 zsh 于是把 `|` 当管道。
#     所有筛选都在本地做（uiautomator 的 XML 拉回 Windows 再解析）。

[CmdletBinding()]
param(
    [string]$From = "银行卡",
    [string]$To = "支付宝",
    [int]$Amount = 500,
    [ValidateSet("asset", "liability")][string]$FromType = "asset",
    [ValidateSet("asset", "liability")][string]$ToType = "asset",
    [switch]$NoRevert,
    [string]$SshHost = "u0_a484@192.168.1.1",
    [int]$SshPort = 8022,
    [string]$SshKey = "$env:USERPROFILE\.ssh\id_ed25519_agent",
    [string]$RemoteDir = "/data/data/com.termux/files/home",
    [string]$Package = "com.kiokunominamo.ledger",
    [string]$Activity = "com.kiokunominamo.ledger/.MainActivity"
)

$ErrorActionPreference = "Stop"
$script:RemoteUi = "$RemoteDir/ui.xml"
$script:LocalUi = Join-Path $env:TEMP "minamo-ledger-ui.xml"
$script:Checks = New-Object System.Collections.ArrayList

# ------------------------------------------------------------------ 外部命令
# 原生命令往 stderr 写东西时 PowerShell 5.1 会抛 NativeCommandError 并污染退出码，
# 所以统一走 Start-Process + 文件重定向（与 deploy.ps1 一致）。
function Invoke-Native([string]$exe, [string[]]$arguments) {
    $o = [IO.Path]::GetTempFileName()
    $e = [IO.Path]::GetTempFileName()
    try {
        $p = Start-Process -FilePath $exe -ArgumentList $arguments -NoNewWindow -Wait -PassThru `
            -RedirectStandardOutput $o -RedirectStandardError $e
        $stdout = @(if (Test-Path $o) { Get-Content $o -ErrorAction SilentlyContinue })
        $stderr = @(if (Test-Path $e) { Get-Content $e -ErrorAction SilentlyContinue })
        $code = if ($null -eq $p.ExitCode) { 0 } else { $p.ExitCode }
        return [pscustomobject]@{ Code = $code; Out = $stdout; Err = $stderr }
    } finally {
        Remove-Item $o, $e -Force -ErrorAction SilentlyContinue
    }
}

function Quote-Arg([string]$s) {
    if ($s -match '[\s"]') { return '"' + ($s -replace '"', '\"') + '"' }
    return $s
}

function Invoke-Ssh([string]$command) {
    # 手机走 Wi-Fi，偶发一次 connect timeout（退出码 255）：重试两次再认输
    for ($try = 1; $try -le 3; $try++) {
        $r = Invoke-Native "ssh" @(
            "-i", $SshKey, "-p", "$SshPort",
            "-o", "IdentitiesOnly=yes", "-o", "BatchMode=yes", "-o", "StrictHostKeyChecking=accept-new",
            "-o", "ConnectTimeout=8", "-o", "ServerAliveInterval=5",
            $SshHost, (Quote-Arg $command)
        )
        if ($r.Code -eq 0) { return $r.Out }
        if ($r.Code -ne 255 -or $try -eq 3) {
            $r.Out + $r.Err | ForEach-Object { Write-Host $_ }
            throw "远程命令失败（exit $($r.Code)）：$command"
        }
        Start-Sleep -Seconds 2
    }
}

function Invoke-Scp([string]$from, [string]$to) {
    for ($try = 1; $try -le 3; $try++) {
        $r = Invoke-Native "scp" @(
            "-i", $SshKey, "-P", "$SshPort",
            "-o", "IdentitiesOnly=yes", "-o", "BatchMode=yes", "-o", "StrictHostKeyChecking=accept-new",
            "-o", "ConnectTimeout=8",
            (Quote-Arg $from), (Quote-Arg $to)
        )
        if ($r.Code -eq 0) { return }
        if ($r.Code -ne 1 -or $try -eq 3) {
            $r.Out + $r.Err | ForEach-Object { Write-Host $_ }
            throw "scp 失败：$from -> $to"
        }
        Start-Sleep -Seconds 2
    }
}

function Adb([string]$c) {
    return Invoke-Ssh "adb $c < /dev/null"
}

# ------------------------------------------------------------------ UI 读取
function Dump {
    # dump + pull 合成一次 ssh（每次 adb 都自带 < /dev/null：adb shell 会吞掉后续 stdin）
    Adb "shell uiautomator dump /data/local/tmp/ui.xml < /dev/null; adb pull /data/local/tmp/ui.xml $script:RemoteUi < /dev/null" | Out-Null
    Invoke-Scp "${SshHost}:$script:RemoteUi" $script:LocalUi
    [xml]$x = Get-Content $script:LocalUi -Encoding UTF8
    return $x
}

function Get-Nodes($xml) {
    $out = @()
    foreach ($n in $xml.SelectNodes('//node[@text!=""]')) {
        if ($n.bounds -match '\[(\d+),(\d+)\]\[(\d+),(\d+)\]') {
            $x1 = [int]$Matches[1]; $y1 = [int]$Matches[2]
            $x2 = [int]$Matches[3]; $y2 = [int]$Matches[4]
            $out += [pscustomobject]@{
                Text   = $n.text
                Class  = $n.class
                X      = [int](($x1 + $x2) / 2)
                Y      = [int](($y1 + $y2) / 2)
                Top    = $y1
                Bottom = $y2
            }
        }
    }
    return $out
}

function Parse-Money([string]$s) {
    if ([string]::IsNullOrWhiteSpace($s)) { return $null }
    # 必须是「[负号]货币符号数字数字」：避免把「版本 3.0」这类文本当成金额
    if ($s -notmatch '^(-?)([^\d\s\-]+)([\d,]+\.\d{2})$') { return $null }
    $neg = ($Matches[1] -eq '-')
    $v = [double]($Matches[3] -replace ',', '')
    $minor = [long][math]::Round($v * 100)
    if ($neg) { $minor = -$minor }
    return $minor
}

function Money($minor) {
    if ($null -eq $minor) { return "n/a" }
    return ("{0:N2}" -f ([double]$minor / 100.0))
}

function Wait-Text([string]$pattern, [int]$timeoutSec = 10, [switch]$Exact) {
    $deadline = (Get-Date).AddSeconds($timeoutSec)
    do {
        foreach ($n in (Get-Nodes (Dump))) {
            if ($Exact -and $n.Text -ceq $pattern) { return $n }
            if (-not $Exact -and $n.Text -like $pattern) { return $n }
        }
        Start-Sleep -Milliseconds 400
    } while ((Get-Date) -lt $deadline)
    return $null
}

function Wait-TextGone([string]$pattern, [int]$timeoutSec = 8) {
    $deadline = (Get-Date).AddSeconds($timeoutSec)
    do {
        $hit = (Get-Nodes (Dump)) | Where-Object { $_.Text -like $pattern } | Select-Object -First 1
        if (-not $hit) { return $true }
        Start-Sleep -Milliseconds 500
    } while ((Get-Date) -lt $deadline)
    return $false
}

function Tap-Node($n) {
    Adb "shell input tap $($n.X) $($n.Y)" | Out-Null
    Start-Sleep -Milliseconds 800
}

function Tap-Nav([string]$label) {
    $nodes = Get-Nodes (Dump)
    $nav = $nodes | Where-Object { $_.Text -ceq $label } | Sort-Object Y -Descending | Select-Object -First 1
    if (-not $nav) { throw "底部导航找不到「$label」" }
    Tap-Node $nav
    Start-Sleep -Milliseconds 500
}

function Wake-Screen {
    # 屏幕一锁，uiautomator 抓到的是锁屏，所有断言都会莫名失败
    Adb "shell input keyevent 224" | Out-Null        # KEYCODE_WAKEUP
    Start-Sleep -Milliseconds 500
    Adb "shell wm dismiss-keyguard" | Out-Null
    Start-Sleep -Milliseconds 500
}

function Restart-App {
    Wake-Screen
    Adb "shell am force-stop $Package" | Out-Null
    Adb "shell am start -n $Activity" | Out-Null
    Start-Sleep -Seconds 3
}

function Get-MonthExpense([int]$timeoutSec = 10) {
    $deadline = (Get-Date).AddSeconds($timeoutSec)
    do {
        $nodes = Get-Nodes (Dump)
        $label = $nodes | Where-Object { $_.Text -ceq "本月支出" } | Select-Object -First 1
        if ($label) {
            $money = $nodes | Where-Object {
                ($null -ne (Parse-Money $_.Text)) -and
                ($_.Y - $label.Y -gt 10) -and ($_.Y - $label.Y -lt 300)
            } | Sort-Object Y | Select-Object -First 1
            if ($money) { return (Parse-Money $money.Text) }
        }
        Start-Sleep -Milliseconds 600
    } while ((Get-Date) -lt $deadline)
    return $null
}

function Check([string]$name, [bool]$ok, [string]$detail = "") {
    if ($ok) {
        Write-Host ("  PASS  " + $name + $(if ($detail) { "  " + $detail } else { "" })) -ForegroundColor Green
    } else {
        Write-Host ("  FAIL  " + $name + "  " + $detail) -ForegroundColor Red
    }
    [void]$script:Checks.Add($ok)
}

# ------------------------------------------------------------------ 页面动作
function Find-Row([string]$name, [int]$maxSwipes = 10) {
    for ($i = 0; $i -le $maxSwipes; $i++) {
        $nodes = Get-Nodes (Dump)
        $row = $nodes | Where-Object {
            $_.Text -ceq $name -and $_.Top -gt 430 -and $_.Bottom -lt 2380
        } | Select-Object -First 1
        if ($row) { return $row }
        Adb "shell input swipe 600 2300 600 700 350" | Out-Null
        Start-Sleep -Milliseconds 700
    }
    return $null
}

function Read-Balances([string[]]$names, [int]$maxSwipes = 12) {
    $found = @{}
    for ($i = 0; $i -le $maxSwipes; $i++) {
        $nodes = Get-Nodes (Dump)
        foreach ($name in $names) {
            if ($found.ContainsKey($name)) { continue }
            $row = $nodes | Where-Object {
                $_.Text -ceq $name -and $_.Top -gt 430 -and $_.Bottom -lt 2380
            } | Select-Object -First 1
            if (-not $row) { continue }
            $money = $nodes | Where-Object {
                ($null -ne (Parse-Money $_.Text)) -and ([math]::Abs($_.Y - $row.Y) -le 10)
            } | Select-Object -First 1
            if ($money) { $found[$name] = Parse-Money $money.Text }
        }
        $missing = @($names | Where-Object { -not $found.ContainsKey($_) })
        if ($missing.Count -eq 0) { break }
        Adb "shell input swipe 600 2300 600 700 350" | Out-Null
        Start-Sleep -Milliseconds 700
    }
    return $found
}

function Open-Accounts {
    Tap-Nav "首页"
    Tap-Nav "设置"
    $entry = Wait-Text "账户与科目" -Exact 6
    if (-not $entry) { throw "设置页找不到「账户与科目」入口" }
    Tap-Node $entry
    Start-Sleep -Milliseconds 900
}

function Invoke-Transfer([string]$from, [string]$to, [int]$amount) {
    # 从页面顶部开始找：读余额时可能已经滚到下面了
    Open-Accounts
    $row = Find-Row $from
    if (-not $row) { throw "账户页找不到「$from」" }
    Tap-Node $row

    $menu = Wait-Text "转账到…" -Exact 5
    if (-not $menu) { throw "「$from」的菜单没有「转账到…」（已归档或是分组节点？）" }
    Tap-Node $menu

    # 关键回归点：这一步会重建页面，转出账户不能丢
    $banner = Wait-Text "转出：$from*" 10
    Check ("出现转出提示条 " + $from) ($null -ne $banner)
    if (-not $banner) { throw "缺少转出提示条：pendingFrom 没跨过页面重建" }

    $target = Find-Row $to
    if (-not $target) { throw "账户页找不到「$to」" }
    Tap-Node $target

    $dialog = Wait-Text "转账" -Exact 5
    Check "金额对话框出现" ($null -ne $dialog)
    if (-not $dialog) { throw "金额对话框未出现" }
    $dir = Wait-Text "$from → $to" -Exact 3
    Check ("对话框方向 " + $from + " → " + $to) ($null -ne $dir)

    $edit = (Get-Nodes (Dump)) | Where-Object { $_.Class -eq "android.widget.EditText" } | Select-Object -First 1
    if (-not $edit) { throw "找不到金额输入框" }
    Tap-Node $edit
    Adb "shell input text $amount" | Out-Null
    Start-Sleep -Milliseconds 400

    $save = Wait-Text "保存" -Exact 5
    if (-not $save) { throw "找不到「保存」按钮" }
    Tap-Node $save
    Check "对话框已关闭" (Wait-TextGone "保存" 8)
}

function Get-SelfTest {
    Tap-Nav "设置"

    $v = $null
    for ($i = 0; $i -le 8; $i++) {
        $candidate = Wait-Text "版本*" 2
        if ($candidate -and $candidate.Top -gt 430 -and $candidate.Bottom -lt 2380) {
            $v = $candidate
            break
        }
        Adb "shell input swipe 600 2300 600 700 350" | Out-Null
        Start-Sleep -Milliseconds 700
    }
    if (-not $v) { throw "设置页找不到版本号（自检入口）" }

    Adb "logcat -c" | Out-Null
    Adb "shell input motionevent DOWN $($v.X) $($v.Y)" | Out-Null
    Start-Sleep -Milliseconds 1000
    Adb "shell input motionevent UP $($v.X) $($v.Y)" | Out-Null
    Start-Sleep -Seconds 2
    $lines = Adb "logcat -d -s MinamoLedgerSelfTest"

    $r = [pscustomobject]@{
        Accounts = $null; Net = $null; Entries = $null; Visible = $null
        Failures = $null; Ok = $false; FailLines = @()
    }
    foreach ($l in $lines) {
        if ($l -match 'PASS accounts > 0\s+count=(\d+)') { $r.Accounts = [int]$Matches[1] }
        if ($l -match 'PASS entries (?:>= 0|readable)\s+count=(\d+)') { $r.Entries = [int]$Matches[1] }
        if ($l -match 'net=(-?[0-9.]+) assets=') { $r.Net = [double]$Matches[1] }
        if ($l -match 'visible=(\d+)/(\d+) failures=(\d+)') {
            $r.Visible = [int]$Matches[1]
            $r.Failures = [int]$Matches[3]
        }
        if ($l -match 'MinamoLedgerSelfTest: OK') { $r.Ok = $true }
        if ($l -match 'MinamoLedgerSelfTest: FAIL ') { $r.FailLines += $l }
    }
    return $r
}

# ------------------------------------------------------------------ 一轮
function Invoke-Round([string]$from, [string]$to, [string]$fromType, [string]$toType, [string]$label) {
    Write-Host ""
    Write-Host ("== " + $label + "：" + $from + " → " + $to + "  " + $Amount) -ForegroundColor Cyan

    Restart-App
    $expBefore = Get-MonthExpense
    if ($null -eq $expBefore) { throw "首页读不到「本月支出」" }

    $stBefore = Get-SelfTest
    if ($null -eq $stBefore.Net) { throw "自检没有输出净资产（查看 adb logcat -s MinamoLedgerSelfTest）" }
    Write-Host ("   基线：净资产 " + $stBefore.Net + "，凭证 " + $stBefore.Entries + "，本月支出 " + (Money $expBefore))

    Open-Accounts
    $before = Read-Balances @($from, $to)
    if ($null -eq $before[$from]) { throw "账户页读不到「$from」的余额" }
    if ($null -eq $before[$to]) { throw "账户页读不到「$to」的余额" }

    try {
        Invoke-Transfer $from $to $Amount
    } catch {
        Check ("转账流程 " + $from + " → " + $to) $false $_.Exception.Message
        return
    }

    $after = Read-Balances @($from, $to)

    $fromSign = 1
    if ($fromType -eq "liability") { $fromSign = -1 }
    $toSign = 1
    if ($toType -eq "liability") { $toSign = -1 }
    $fromExpect = -1L * $Amount * $fromSign * 100L
    $toExpect = 1L * $Amount * $toSign * 100L

    $fromDelta = $null
    $toDelta = $null
    if ($null -ne $after[$from]) { $fromDelta = $after[$from] - $before[$from] }
    if ($null -ne $after[$to]) { $toDelta = $after[$to] - $before[$to] }

    Check ("转出 " + $from + " 变动 " + (Money $fromDelta)) `
        ($null -ne $fromDelta -and $fromDelta -eq $fromExpect) ("期望 " + (Money $fromExpect))
    Check ("转入 " + $to + " 变动 " + (Money $toDelta)) `
        ($null -ne $toDelta -and $toDelta -eq $toExpect) ("期望 " + (Money $toExpect))
    Check "转出提示条已清除" (Wait-TextGone "转出：*" 5)

    Tap-Nav "首页"
    $expAfter = Get-MonthExpense
    Check "本月支出不变" ($null -ne $expAfter -and $expAfter -eq $expBefore) `
        ("前 " + (Money $expBefore) + " / 后 " + (Money $expAfter))

    $stAfter = Get-SelfTest
    Write-Host ("   结束：净资产 " + $stAfter.Net + "，凭证 " + $stAfter.Entries + "，visible " + $stAfter.Visible)
    Check ("净资产不变 " + $stBefore.Net) `
        ($null -ne $stAfter.Net -and $stAfter.Net -eq $stBefore.Net) ("后 " + $stAfter.Net)
    Check ("凭证 +1：" + $stBefore.Entries + " → " + $stAfter.Entries) `
        ($stAfter.Entries -eq ($stBefore.Entries + 1))
    Check "自检无 FAIL" (@($stAfter.FailLines).Count -eq 0) ("failures=" + $stAfter.Failures)
    Check "自检 OK" ([bool]$stAfter.Ok)
}

# ------------------------------------------------------------------ main
$rounds = @()
$rounds += ,([pscustomobject]@{ From = $From; To = $To; FromType = $FromType; ToType = $ToType; Label = "正向" })
if (-not $NoRevert) {
    $rounds += ,([pscustomobject]@{ From = $To; To = $From; FromType = $ToType; ToType = $FromType; Label = "反向（还原）" })
}

Write-Host ("转账验证：" + $From + " → " + $To + "  " + $Amount + "  设备 " + $SshHost) -ForegroundColor Cyan
# 整轮要跑几十秒，屏幕别睡（结束时恢复）
$stayedOn = $true
try { Adb "shell svc power stayon true" | Out-Null } catch { $stayedOn = $false }

foreach ($r in $rounds) {
    try {
        Invoke-Round -from $r.From -to $r.To -fromType $r.FromType -toType $r.ToType -label $r.Label
    } catch {
        Check ("第「" + $r.Label + "」轮中断") $false $_.Exception.Message
    }
}
if ($stayedOn) { try { Adb "shell svc power stayon false" | Out-Null } catch { } }

$total = $script:Checks.Count
$failed = @($script:Checks | Where-Object { -not $_ }).Count
Write-Host ""
if ($failed -eq 0) {
    Write-Host ("$total checks, 0 failed") -ForegroundColor Green
} else {
    Write-Host ("$total checks, $failed failed") -ForegroundColor Red
    exit 1
}
