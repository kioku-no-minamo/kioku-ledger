# MinamoLedger - 真机冒烟验证（Windows 侧，经 SSH 驱动 adb）。
#
#   .\tools\verify_smoke.ps1              # 跑全部检查
#   .\tools\verify_smoke.ps1 -SkipBooks   # 跳过会切账本的那一项
#
# 覆盖：自检 / 账本新建与删除 / 按科目预算设置与清零 / 周期规则新建与删除 / 凭证流水页。
# 每项都自带清理，跑完账本回到原来的状态（数字与检查前一致）。
#
# 前提：已用 .\deploy.ps1 -SkipBuild 装好当前 APK；App 语言为中文；设备已解锁。
#
# 与 verify_transfer.ps1 相同的两个坑：
#   * 本文件必须存成 **UTF-8 with BOM**（PowerShell 5.1 对无 BOM 的 .ps1 按 ANSI 解码）。
#   * 远程命令里不要出现双引号，`|` 会被远端 zsh 当管道——筛选一律在本地做。

[CmdletBinding()]
param(
    [switch]$SkipBooks,
    [string]$SshHost = "u0_a484@192.168.1.1",
    [int]$SshPort = 8022,
    [string]$SshKey = "$env:USERPROFILE\.ssh\id_ed25519_agent",
    [string]$RemoteDir = "/data/data/com.termux/files/home",
    [string]$Package = "com.kiokunominamo.ledger",
    [string]$Activity = "com.kiokunominamo.ledger/.MainActivity"
)

$ErrorActionPreference = "Stop"
$script:RemoteUi = "$RemoteDir/ui.xml"
$script:LocalUi = Join-Path $env:TEMP "minamo-ledger-smoke-ui.xml"
$script:Results = New-Object System.Collections.ArrayList

# ------------------------------------------------------------------ 外部命令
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

# ------------------------------------------------------------------ UI
# uiautomator 在这台机器上会偶发崩（`UiAutomationService ... already registered`），
# 崩的时候 dump 不更新，pull 回来的是上一轮的旧文件——照着旧坐标点就会点错地方。
# 所以这里重试，并且认「节点数太少」为失败（正常页面几十个节点）。
function Dump {
    for ($try = 1; $try -le 4; $try++) {
        Adb "shell uiautomator dump /data/local/tmp/ui.xml < /dev/null; adb pull /data/local/tmp/ui.xml $script:RemoteUi < /dev/null" | Out-Null
        Invoke-Scp "${SshHost}:$script:RemoteUi" $script:LocalUi
        $x = $null
        try { $x = [xml](Get-Content $script:LocalUi -Encoding UTF8) } catch { $x = $null }
        if ($x -and $x.SelectNodes('//node').Count -gt 5) { return $x }
        # 卡住的 uiautomator 会一直 "already registered"，清掉再来
        Adb "shell su -c 'pkill -f com.android.commands.uiautomator' < /dev/null" | Out-Null
        Start-Sleep -Milliseconds 800
    }
    throw "uiautomator dump 连续失败（设备上 uiautomator 卡死）"
}

function Get-Nodes($xml) {
    $out = @()
    # 图标按钮只有 content-desc、text 是空的，所以两类节点都要收
    foreach ($n in $xml.SelectNodes('//node[@text!="" or @content-desc!=""]')) {
        if ($n.bounds -match '\[(\d+),(\d+)\]\[(\d+),(\d+)\]') {
            $x1 = [int]$Matches[1]; $y1 = [int]$Matches[2]
            $x2 = [int]$Matches[3]; $y2 = [int]$Matches[4]
            $out += [pscustomobject]@{
                Text   = $n.text
                Desc   = $n.GetAttribute('content-desc')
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

function Find-Text([string]$pattern, [int]$index = 0) {
    $hits = @((Get-Nodes (Dump)) | Where-Object { $_.Text -like $pattern })
    if ($hits.Count -le $index) { return $null }
    return $hits[$index]
}

function Wait-Text([string]$pattern, [int]$timeoutSec = 12) {
    $deadline = (Get-Date).AddSeconds($timeoutSec)
    do {
        $hit = (Get-Nodes (Dump)) | Where-Object { $_.Text -like $pattern } | Select-Object -First 1
        if ($hit) { return $hit }
        Start-Sleep -Milliseconds 500
    } while ((Get-Date) -lt $deadline)
    return $null
}

# 空的输入框 text 为空串，Get-Nodes 只收 text!="" 的节点，所以这里单独按 class 收
function Get-EditTexts {
    $x = Dump
    $out = @()
    foreach ($n in $x.SelectNodes('//node[@class="android.widget.EditText"]')) {
        if ($n.bounds -match '\[(\d+),(\d+)\]\[(\d+),(\d+)\]') {
            $x1 = [int]$Matches[1]; $y1 = [int]$Matches[2]
            $x2 = [int]$Matches[3]; $y2 = [int]$Matches[4]
            $out += [pscustomobject]@{
                Text  = [string]$n.text
                X     = [int](($x1 + $x2) / 2)
                Y     = [int](($y1 + $y2) / 2)
            }
        }
    }
    return $out
}

function Wait-EditText([int]$skip = 0, [int]$timeoutSec = 8) {
    $deadline = (Get-Date).AddSeconds($timeoutSec)
    do {
        $f = (Get-EditTexts) | Select-Object -Skip $skip -First 1
        if ($f) { return $f }
        Start-Sleep -Milliseconds 400
    } while ((Get-Date) -lt $deadline)
    return $null
}

function Tap-Node($n) {
    if (-not $n) { throw "要点击的节点不存在" }
    Adb "shell input tap $($n.X) $($n.Y)" | Out-Null
    Start-Sleep -Milliseconds 900
}

function Tap-Text([string]$pattern, [int]$index = 0) {
    # 对话框/页面切换有动画，点上一次 dump 常常还没到位：等一会儿再点
    $n = $null
    for ($try = 0; $try -lt 10 -and -not $n; $try++) {
        $n = Find-Text $pattern $index
        if (-not $n) { Start-Sleep -Milliseconds 400 }
    }
    if (-not $n) { throw "找不到文本：$pattern" }
    Tap-Node $n
}

# 首页的预算入口是图标按钮：uiautomator 里只有 content-desc，没有 text。
# 3.15 把「设置月度预算」从一行文字改成 hero 卡右侧图标之后，按 text 找就永远找不到。
function Tap-Desc([string]$pattern) {
    $n = $null
    for ($try = 0; $try -lt 10 -and -not $n; $try++) {
        $n = @(Get-Nodes (Dump)) | Where-Object { $_.Desc -like $pattern } | Select-Object -First 1
        if (-not $n) { Start-Sleep -Milliseconds 400 }
    }
    if (-not $n) { throw "找不到 content-desc：$pattern" }
    Tap-Node $n
}

function Tap-Nav([string]$label) {
    $nodes = Get-Nodes (Dump)
    $nav = $nodes | Where-Object { $_.Text -ceq $label } | Sort-Object Y -Descending |
        Select-Object -First 1
    if (-not $nav) {
        # 失败时把当前屏幕的文本打出来：不然只看到「找不到」，没法判断停在哪一页
        $seen = ($nodes | ForEach-Object { $_.Text } | Select-Object -First 12) -join ' | '
        throw "底部导航找不到「$label」；当前可见：$seen"
    }
    Tap-Node $nav
    Start-Sleep -Milliseconds 600
}

# 金额面板（AmountPad）里的键用一个锚点定位：键盘左上角那个「C」。
# 面板上的数字都在 C 下方；面板的「保存」在 C 上方最近处——页面/对话框自己的
# 「保存」离得远得多，靠这个距离就能分清（同一个窗口里两边可能有重名节点）。
function Pad-Anchor {
    $c = (Get-Nodes (Dump)) | Where-Object { $_.Text -eq "C" } | Select-Object -First 1
    if (-not $c) { throw "金额面板没打开" }
    return $c
}

function Pad-Key([string]$label) {
    $c = Pad-Anchor
    if ($label -eq "C") { Tap-Node $c; return }   # C 自己就是锚点，没有「更下方」的同名键
    $hit = (Get-Nodes (Dump)) | Where-Object { $_.Text -eq $label -and $_.Y -gt $c.Y } |
        Sort-Object Y | Select-Object -First 1
    if (-not $hit) { throw "面板上找不到按键：$label" }
    Tap-Node $hit
}

function Pad-Input([long]$minor) {
    Pad-Key "C"
    foreach ($ch in ([string]$minor).ToCharArray()) { Pad-Key ([string]$ch) }
    $c = Pad-Anchor
    $ok = (Get-Nodes (Dump)) | Where-Object { $_.Text -eq "保存" -and $_.Y -lt $c.Y } |
        Sort-Object Y -Descending | Select-Object -First 1
    if (-not $ok) { throw "面板上找不到保存" }
    Tap-Node $ok
    Start-Sleep -Milliseconds 600
}

function Wake-Screen {
    Adb "shell input keyevent 224" | Out-Null
    Start-Sleep -Milliseconds 400
    Adb "shell wm dismiss-keyguard" | Out-Null
    Start-Sleep -Milliseconds 400
}

function Scroll-Down([int]$times = 1) {
    for ($i = 0; $i -lt $times; $i++) {
        Adb "shell input swipe 600 1900 600 900 300" | Out-Null
        Start-Sleep -Milliseconds 500
    }
}

# 一次 300ms 的滑动带惯性，会直接滚到底；设置页那一屏看不到的项要先把页顶拉回来。
function Scroll-Up([int]$times = 1) {
    for ($i = 0; $i -lt $times; $i++) {
        Adb "shell input swipe 600 900 600 1900 300" | Out-Null
        Start-Sleep -Milliseconds 500
    }
}

# 设置页越来越长，300ms 的 fling 会直接滚到底、跳过中间的「账本」；这里先回页顶，
# 再用 600ms 的小步滑动找目标行。
function Scroll-To-Text([string]$pattern, [int]$max = 8) {
    Scroll-Up 3
    for ($i = 0; $i -lt $max; $i++) {
        $hit = Find-Text $pattern
        if ($hit) { return $hit }
        Adb "shell input swipe 600 1900 600 1250 600" | Out-Null
        Start-Sleep -Milliseconds 500
    }
    return $null
}

function Restart-App {
    Wake-Screen
    Adb "shell am force-stop $Package" | Out-Null
    Adb "shell am start -n $Activity" | Out-Null
    Start-Sleep -Seconds 3
}

function Home-Summary {
    # 不靠「相邻节点」：页面加一块内容（日历）后，dump 的文档顺序就不再等于视觉顺序。
    # 改成按「同一行 / 紧下方 + 文本形态」取值。
    $nodes = Get-Nodes (Dump)
    $exp = $null
    $cnt = $null
    $label = $nodes | Where-Object { $_.Text -eq "本月支出" } | Select-Object -First 1
    if ($label) {
        $hit = $nodes | Where-Object {
            $_.Y -gt $label.Y -and $_.Y -lt $label.Y + 320 -and $_.Text -match '^[¥$€£₩]?-?[\d,]+(\.\d+)?$'
        } | Sort-Object Y | Select-Object -First 1
        if ($hit) { $exp = $hit.Text }
    }
    $head = $nodes | Where-Object { $_.Text -eq "最近记录" } | Select-Object -First 1
    if ($head) {
        $hit = $nodes | Where-Object {
            $_.Text -match '^\d+$' -and [math]::Abs($_.Y - $head.Y) -lt 80
        } | Select-Object -First 1
        if ($hit) { $cnt = $hit.Text }
    }
    return [pscustomobject]@{ Expense = $exp; Count = $cnt }
}

function Check([string]$name, [bool]$ok, [string]$detail = "") {
    [void]$script:Results.Add([pscustomobject]@{ Name = $name; Ok = $ok; Detail = $detail })
    if ($ok) {
        Write-Host ("  PASS  " + $name) -ForegroundColor Green
    } else {
        Write-Host ("  FAIL  " + $name + "  " + $detail) -ForegroundColor Red
    }
}

function Self-Test {
    Adb "logcat -c" | Out-Null
    Restart-App
    Tap-Nav "设置"
    Scroll-Down 2
    $ver = Wait-Text "版本 *"
    if (-not $ver) { throw "设置页找不到版本号" }
    # 两颗 fling 可能还在惯性滚动；等它落定后重新取一次节点中心再长按，否则坐标会落在旧位置。
    Start-Sleep -Milliseconds 700
    $ver = Wait-Text "版本 *"
    if (-not $ver) { throw "设置页找不到版本号（滚动后）" }
    Adb "shell input motionevent DOWN $($ver.X) $($ver.Y)" | Out-Null
    Start-Sleep -Milliseconds 1000
    Adb "shell input motionevent UP $($ver.X) $($ver.Y)" | Out-Null
    Start-Sleep -Seconds 2
    $log = (Adb "logcat -d -s MinamoLedgerSelfTest") -join "`n"
    $fails = ([regex]::Matches($log, "FAIL ")).Count
    $pass = ([regex]::Matches($log, "PASS ")).Count
    $summary = ($log -split "`n" | Where-Object { $_ -match "schema=" }) | Select-Object -Last 1
    $visible = ($log -split "`n" | Where-Object { $_ -match "visible=" }) | Select-Object -Last 1
    Check "自检无 FAIL" ($fails -eq 0 -and $pass -ge 10) "pass=$pass fail=$fails"
    Check "自检打印账本摘要" ([bool]($summary -match "schema=\d+")) "$summary"
    Check "自检报告可见凭证" ([bool]($visible -match "failures=0")) "$visible"
    # 自检在设置页底部；回首页，让下一项可以从页顶重新找「账本」。
    Tap-Nav "首页"
}

function Check-Books {
    Tap-Nav "设置"
    $row = Scroll-To-Text "账本"
    if (-not $row) { throw "设置页找不到账本" }
    $before = $row.Text
    Tap-Node $row
    Tap-Text "新建账本*"
    $field = Wait-EditText
    if (-not $field) { throw "新建账本对话框没有输入框" }
    Tap-Node $field
    Adb "shell input text smoke" | Out-Null
    Adb "shell input keyevent 66" | Out-Null
    Start-Sleep -Milliseconds 600
    # 键盘弹起时对话框会被顶动，第一次点「保存」经常点空。点到对话框真的消失为止，
    # 而不是固定点一次（点空 → 后面找不到底部导航；点完正好关掉 → 再点会抛「找不到保存」）。
    for ($i = 0; $i -lt 3 -and (Find-Text "新建账本*"); $i++) {
        try { Tap-Text "保存" } catch { }
        Start-Sleep -Milliseconds 800
    }
    if (Find-Text "新建账本*") { throw "新建账本对话框关不掉" }
    Start-Sleep -Seconds 2
    Tap-Nav "首页"
    $sum = Home-Summary
    Check "新账本是空账" ($sum.Expense -eq "¥0.00" -and $sum.Count -eq "0") "exp=$($sum.Expense) count=$($sum.Count)"

    Tap-Nav "设置"
    $row = Scroll-To-Text "smoke*"
    if (-not $row) { throw "账本行没显示 smoke" }
    Tap-Node $row
    Tap-Text "删除当前账本*"
    Tap-Text "删除"
    Start-Sleep -Seconds 3
    Tap-Nav "首页"
    $back = Home-Summary
    Check "删账本后回到默认账本" ($back.Expense -ne "¥0.00") "exp=$($back.Expense) count=$($back.Count)"
}

function Check-Budget {
    Tap-Nav "首页"
    Tap-Desc "设置月度预算"
    Tap-Text "餐饮*"
    if (-not (Wait-Text "C")) { throw "预算金额面板没打开" }
    Pad-Input 300
    Start-Sleep -Seconds 2
    $hit = Wait-Text "月度预算 ¥300.00"
    if (-not $hit) {
        # 失败时把屏幕上的文本打出来：是没设上，还是设上了但文案/滚动位置不对
        $seen = ((Get-Nodes (Dump)) | ForEach-Object { $_.Text } | Select-Object -First 14) -join ' | '
        Check "按科目预算显示在首页" $false "want 月度预算 ¥300.00; 当前可见: $seen"
    } else {
        Check "按科目预算显示在首页" $true
    }

    Tap-Desc "设置月度预算"
    Tap-Text "餐饮*"
    if (-not (Wait-Text "C")) { throw "预算金额面板没打开（清零）" }
    Pad-Input 0
    Start-Sleep -Seconds 2
    $gone = -not (Find-Text "月度预算 *")
    Check "填 0 清掉预算" $gone
}

function Check-Recurring {
    Tap-Nav "设置"
    # 「周期记账」本来就在设置页首屏；再往下滑一次会带惯性滚到底，把它顶出屏幕。
    # 先拉回页顶，避免上一步（多账本）留下的滚动位置。
    Scroll-Up 2
    Tap-Text "周期记账"
    # 3.57 起新增动作用 m3Button(TONAL, ic_add) + label「新增」，不再有文字前缀「+ 」。
    Tap-Text "新增"
    # 金额字段是只读的，点一下才弹内置键盘
    $field = Wait-EditText -skip 1
    if (-not $field) { throw "周期规则对话框没有金额输入框" }
    Tap-Node $field
    if (-not (Wait-Text "C")) { throw "周期金额面板没打开" }
    Pad-Input 7
    Tap-Text "保存"
    Start-Sleep -Seconds 2
    $row = Wait-Text "¥7.00"
    Check "周期规则建好并显示金额" ([bool]$row)
    if ($row) {
        Tap-Node $row
        Tap-Text "删除"
        Tap-Text "删除"
        Start-Sleep -Seconds 2
        $empty = Wait-Text "暂无周期规则"
        Check "删除后回到空列表" ([bool]$empty)
    }
}

function Check-Vouchers {
    Tap-Nav "报表"
    for ($i = 0; $i -lt 3; $i++) { Adb "shell input swipe 600 1900 600 900 300" | Out-Null }
    Start-Sleep -Milliseconds 600
    # 3.56 起 Reports 把「凭证流水」/「回收站」收成两张 tonal 工具卡；入口文案是工具卡标题「凭证流水」。
    Tap-Text "凭证流水"
    Start-Sleep -Seconds 2
    $title = Wait-Text "凭证流水"
    $anyVoucher = Find-Text "*凭证 #*"
    Check "凭证流水页可进入" ([bool]$title)
    Check "流水里能看到凭证编号" ([bool]$anyVoucher)
    Adb "shell input keyevent 4" | Out-Null
    Start-Sleep -Milliseconds 600
}

# ------------------------------------------------------------------ main
Write-Host "==> 真机冒烟验证" -ForegroundColor Cyan
Restart-App

try {
    Write-Host "  -- 自检" -ForegroundColor DarkGray
    Self-Test
    if (-not $SkipBooks) {
        Write-Host "  -- 多账本" -ForegroundColor DarkGray
        Check-Books
    }
    Write-Host "  -- 预算" -ForegroundColor DarkGray
    Check-Budget
    Write-Host "  -- 周期" -ForegroundColor DarkGray
    Check-Recurring
    Write-Host "  -- 凭证流水" -ForegroundColor DarkGray
    Check-Vouchers
} catch {
    Check "脚本异常" $false $_.Exception.Message
} finally {
    Restart-App
}

$failed = @($script:Results | Where-Object { -not $_.Ok })
Write-Host ""
Write-Host ("共 " + $script:Results.Count + " 项，" + ($script:Results.Count - $failed.Count) + " 通过，" + $failed.Count + " 失败") `
    -ForegroundColor $(if ($failed.Count -eq 0) { "Green" } else { "Red" })
if ($failed.Count -gt 0) {
    $failed | ForEach-Object { Write-Host ("  - " + $_.Name + " " + $_.Detail) -ForegroundColor Red }
    exit 1
}
exit 0
