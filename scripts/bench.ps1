# 轻量压测：并发打本机接口，出 QPS 与 P50/P95/P99，结果写入 docs/bench/latest.md
#
# 只压"真实读路径"（登录态 + MySQL 查询 + 鉴权过滤链），不压 LLM 接口：
# 后者耗时由供应商决定（实测 4~6 秒/次），并发打只会撞限流，测出来的是 DeepSeek 的吞吐而不是本服务的。
#
# 用法：
#   pwsh -File scripts\bench.ps1                     # 默认 20 并发 × 20 秒
#   pwsh -File scripts\bench.ps1 -Concurrency 50 -DurationSec 30

param(
    [string]$BaseUrl = 'http://127.0.0.1:8080',
    [int]$Concurrency = 20,
    [int]$DurationSec = 20,
    [string]$User = 'candidate',
    [string]$Password = '123456'
)

$ErrorActionPreference = 'Stop'

# ---------- 1. 登录拿 token ----------
$login = Invoke-RestMethod "$BaseUrl/api/auth/login" -Method Post -ContentType 'application/json' `
    -Body (@{ username = $User; password = $Password } | ConvertTo-Json -Compress)
if ($login.code -ne 0) { throw "登录失败: $($login.message)" }
$token = $login.data.token

# ---------- 2. 被测接口：两条件表查询，走完整鉴权链 ----------
$targets = @(
    @{ Name = '会话列表'; Url = "$BaseUrl/api/candidate/interviews/sessions?pageNum=1&pageSize=10" },
    @{ Name = '简历列表'; Url = "$BaseUrl/api/candidate/resumes?pageNum=1&pageSize=10" }
)

function Measure-Endpoint {
    param([string]$Name, [string]$Url, [string]$Token, [int]$Concurrency, [int]$DurationSec)

    # 预热：排除 JIT、连接池、首查冷缓存
    for ($i = 0; $i -lt 30; $i++) { Invoke-WebRequest $Url -Headers @{ Authorization = "Bearer $Token" } -UseBasicParsing | Out-Null }

    $sw = [Diagnostics.Stopwatch]::StartNew()
    $results = 1..$Concurrency | ForEach-Object -Parallel {
        $url = $using:Url
        $token = $using:Token
        $secs = $using:DurationSec
        $client = [System.Net.Http.HttpClient]::new()
        $client.Timeout = [TimeSpan]::FromSeconds(10)
        $client.DefaultRequestHeaders.Authorization =
            [System.Net.Http.Headers.AuthenticationHeaderValue]::new('Bearer', $token)
        $lat = [System.Collections.Generic.List[double]]::new()
        $err = 0
        $clock = [Diagnostics.Stopwatch]::StartNew()
        while ($clock.Elapsed.TotalSeconds -lt $secs) {
            $t = [Diagnostics.Stopwatch]::StartNew()
            try {
                $resp = $client.GetAsync($url).GetAwaiter().GetResult()
                if (-not $resp.IsSuccessStatusCode) { $err++ }
                $resp.Dispose()
            } catch { $err++ }
            $lat.Add($t.Elapsed.TotalMilliseconds)
        }
        $client.Dispose()
        $arr = [double[]]::new($lat.Count + 1)
        $lat.CopyTo($arr)
        $arr[$lat.Count] = -1.0 * $err
        , $arr
    } -ThrottleLimit $Concurrency
    $elapsed = $sw.Elapsed.TotalSeconds

    $latencies = [System.Collections.Generic.List[double]]::new()
    $errors = 0
    foreach ($block in $results) {
        foreach ($v in $block) {
            if ($v -lt 0) { $errors += [int](-$v) } else { $latencies.Add($v) }
        }
    }
    $sorted = $latencies | Sort-Object
    $n = $sorted.Count
    if ($n -eq 0) { throw "$Name 没有采集到样本" }
    function Pct($p) { $sorted[[Math]::Min($n - 1, [int][Math]::Floor($n * $p))] }

    [pscustomobject]@{
        接口       = $Name
        并发       = $Concurrency
        时长秒     = [Math]::Round($elapsed, 1)
        请求数     = $n
        QPS        = [Math]::Round($n / $elapsed, 1)
        P50毫秒    = [Math]::Round((Pct 0.50), 1)
        P95毫秒    = [Math]::Round((Pct 0.95), 1)
        P99毫秒    = [Math]::Round((Pct 0.99), 1)
        错误数     = $errors
    }
}

# ---------- 3. 跑 ----------
$rows = foreach ($t in $targets) { Measure-Endpoint -Name $t.Name -Url $t.Url -Token $token -Concurrency $Concurrency -DurationSec $DurationSec }

$rows | Format-Table -AutoSize | Out-String -Width 200 | Write-Host

# ---------- 4. 落档 ----------
$outDir = Join-Path $PSScriptRoot '..\docs\bench'
New-Item -ItemType Directory -Force -Path $outDir | Out-Null
$stamp = Get-Date -Format 'yyyy-MM-dd HH:mm:ss'
$envInfo = "Spring Boot 3.4.13 / Java $([Environment]::Version) / $([Environment]::OSVersion.VersionString)"
$lines = @(
    "# 压测记录（$stamp）",
    '',
    "- 环境：$envInfo，本机回环网络",
    "- 参数：并发 $Concurrency，单接口连续压 $DurationSec 秒，预热 30 次",
    "- 说明：只压读路径（鉴权 + MySQL），不含 LLM 调用；LLM 耗时由供应商决定，见 docs/06 Q8",
    '',
    '| 接口 | 并发 | 时长(s) | 请求数 | QPS | P50(ms) | P95(ms) | P99(ms) | 错误 |',
    '|---|---|---|---|---|---|---|---|---|'
)
foreach ($r in $rows) {
    $lines += "| $($r.接口) | $($r.并发) | $($r.时长秒) | $($r.请求数) | $($r.QPS) | $($r.P50毫秒) | $($r.P95毫秒) | $($r.P99毫秒) | $($r.错误数) |"
}
$lines | Set-Content (Join-Path $outDir 'latest.md') -Encoding UTF8
Write-Host "结果已写入 docs\bench\latest.md"
