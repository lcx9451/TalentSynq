# 阶梯压测：多并发档位跑同一读接口，找拐点并统计累计请求量
#
#   pwsh -File scripts\bench-load.ps1                     # 5/10/20/50 并发 × 10 秒
#   pwsh -File scripts\bench-load.ps1 -Levels 20,50 -DurationSec 30
#
# 只压读路径（JWT 鉴权 + MySQL 分页查询），不压 LLM 接口：后者受供应商限流影响，
# 测出来的是 DeepSeek 的吞吐，不是本服务的容量。
#
# 延迟用 5ms 直方图统计而不是逐条保留：并发上来后单档十几万样本，
# 逐条数组跨 runspace 序列化会把机器拖死（实测 100 并发时直接超时）。

param(
    # 注意：pwsh -File 传 -Levels 5,10 会被绑成字符串 "5,10"（甚至被吃成 510），所以这里收 CSV 自己拆
    [string]$Levels = '5,10,20,50',
    [int]$DurationSec = 10,
    [string]$BaseUrl = 'http://127.0.0.1:8080',
    [string]$User = 'candidate',
    [string]$Password = '123456'
)

$ErrorActionPreference = 'Stop'
$levelsArr = $Levels.Split(',') | ForEach-Object { [int]$_.Trim() } | Where-Object { $_ -gt 0 }
if ($levelsArr.Count -eq 0) { throw "并发档为空：$Levels" }
$BUCKET_MS = 5
$BUCKETS = 401   # 0 ~ 2000ms，最后一桶收所有 >=2000ms

$login = Invoke-RestMethod "$BaseUrl/api/auth/login" -Method Post -ContentType 'application/json' `
    -Body (@{ username = $User; password = $Password } | ConvertTo-Json -Compress)
if ($login.code -ne 0) { throw "登录失败: $($login.message)" }
$token = $login.data.token

$targets = @(
    @{ Name = '会话列表'; Url = "$BaseUrl/api/candidate/interviews/sessions?pageNum=1&pageSize=10" },
    @{ Name = '简历列表'; Url = "$BaseUrl/api/candidate/resumes?pageNum=1&pageSize=10" }
)

function Run-Level {
    param([string]$Name, [string]$Url, [string]$Token, [int]$Concurrency, [int]$Secs)

    for ($i = 0; $i -lt 20; $i++) {
        Invoke-WebRequest $Url -Headers @{ Authorization = "Bearer $Token" } -UseBasicParsing | Out-Null
    }

    $sw = [Diagnostics.Stopwatch]::StartNew()
    $blocks = 1..$Concurrency | ForEach-Object -Parallel {
        $url = $using:Url; $token = $using:Token; $secs = $using:Secs
        $bucketMs = $using:BUCKET_MS; $bucketCount = $using:BUCKETS
        $client = [System.Net.Http.HttpClient]::new()
        $client.Timeout = [TimeSpan]::FromSeconds(10)
        $client.DefaultRequestHeaders.Authorization =
            [System.Net.Http.Headers.AuthenticationHeaderValue]::new('Bearer', $token)
        $hist = [int[]]::new($bucketCount)
        $cnt = 0; $err = 0
        $clock = [Diagnostics.Stopwatch]::StartNew()
        while ($clock.Elapsed.TotalSeconds -lt $secs) {
            $t = [Diagnostics.Stopwatch]::StartNew()
            try {
                $resp = $client.GetAsync($url).GetAwaiter().GetResult()
                if (-not $resp.IsSuccessStatusCode) { $err++ }
                $resp.Dispose()
            } catch { $err++ }
            $ms = $t.Elapsed.TotalMilliseconds
            $b = [int]($ms / $bucketMs); if ($b -ge $bucketCount) { $b = $bucketCount - 1 }
            $hist[$b]++
            $cnt++
        }
        $client.Dispose()
        [pscustomobject]@{ Hist = $hist; Count = $cnt; Err = $err }
    } -ThrottleLimit $Concurrency
    $elapsed = $sw.Elapsed.TotalSeconds

    $total = [int[]]::new($BUCKETS)
    $cnt = 0; $err = 0
    foreach ($b in $blocks) {
        if ($null -eq $b) { continue }
        for ($i = 0; $i -lt $BUCKETS; $i++) { $total[$i] += $b.Hist[$i] }
        $cnt += $b.Count; $err += $b.Err
    }

    $pct = {
        param($p)
        $target = [int][Math]::Floor($cnt * $p)
        $acc = 0
        for ($i = 0; $i -lt $BUCKETS; $i++) {
            $acc += $total[$i]
            if ($acc -ge $target -and $total[$i] -gt 0) { return $i * $BUCKET_MS }
        }
        return ($BUCKETS - 1) * $BUCKET_MS
    }

    [pscustomobject]@{
        接口 = $Name; 并发 = $Concurrency; 秒 = [Math]::Round($elapsed, 1)
        请求数 = $cnt; QPS = [Math]::Round($cnt / $elapsed, 1)
        P50 = & $pct 0.50; P95 = & $pct 0.95; P99 = & $pct 0.99
        错误 = $err
    }
}

$rows = @()
foreach ($lv in $levelsArr) {
    foreach ($t in $targets) {
        Write-Host "压 $($t.Name) @ $lv 并发 × $DurationSec 秒 ..." -ForegroundColor DarkCyan
        $rows += Run-Level -Name $t.Name -Url $t.Url -Token $token -Concurrency $lv -Secs $DurationSec
    }
}

$rows | Format-Table -AutoSize | Out-String -Width 200 | Write-Host

$totalReq = ($rows | Measure-Object 请求数 -Sum).Sum
$totalErr = ($rows | Measure-Object 错误 -Sum).Sum
$best = $rows | Sort-Object QPS -Descending | Select-Object -First 1
Write-Host ("累计请求 {0} 次，错误 {1} 次，峰值 {2} QPS（{3} 并发，{4} 接口）" -f $totalReq, $totalErr, $best.QPS, $best.并发, $best.接口) -ForegroundColor Cyan

$outDir = Join-Path $PSScriptRoot '..\docs\bench'
New-Item -ItemType Directory -Force -Path $outDir | Out-Null
$stamp = Get-Date -Format 'yyyy-MM-dd HH:mm:ss'
$lines = @(
    "# 阶梯压测记录（$stamp）",
    '',
    "- 环境：Spring Boot 3.4.13 / Java $([Environment]::Version) / $([Environment]::OSVersion.VersionString)，本机回环，单机 MySQL",
    "- 参数：并发档 $($levelsArr -join ' / ')，每档 $DurationSec 秒，每档前预热 20 次",
    "- 口径：只压读路径（JWT + MySQL 分页），不含 LLM；延迟按 ${BUCKET_MS}ms 直方图统计",
    '',
    '| 接口 | 并发 | 秒 | 请求数 | QPS | P50(ms) | P95(ms) | P99(ms) | 错误 |',
    '|---|---|---|---|---|---|---|---|---|'
)
foreach ($r in $rows) {
    $lines += "| $($r.接口) | $($r.并发) | $($r.秒) | $($r.请求数) | $($r.QPS) | $($r.P50) | $($r.P95) | $($r.P99) | $($r.错误) |"
}
$lines += ''
$lines += "累计请求 **$totalReq** 次，错误 **$totalErr** 次，峰值 **$($best.QPS) QPS**（$($best.并发) 并发，$($best.接口)）。"
$lines | Set-Content (Join-Path $outDir 'load-test.md') -Encoding UTF8
Write-Host "结果已写入 docs\bench\load-test.md"
