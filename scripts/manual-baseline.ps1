# 人工初筛计时：逐份按 Enter 开始/结束，结果追加到 docs/bench/_manual-times.txt
# 需在普通交互式终端运行（-NonInteractive 环境下 Read-Host 会阻塞）
#
#   pwsh -File scripts\manual-baseline.ps1 -Count 5

param(
    [int]$Count = 5,
    [string]$Set = 'D:\Desktop\ZhiDa-AI\docs\bench\annotation-set.jsonl'
)

$samples = Get-Content $Set -Encoding UTF8 | Select-Object -First $Count | ForEach-Object { $_ | ConvertFrom-Json }
if ($samples.Count -eq 0) { throw "标注集为空：$Set" }

Write-Host "共 $($samples.Count) 份。看简历 → 核对 JD 四项（学历/年限/必备/加分）→ 写一句结论，全程计时。" -ForegroundColor Cyan
Write-Host "第一份当作热身，不计入均值。" -ForegroundColor DarkGray

$times = @()
$idx = 0
foreach ($s in $samples) {
    $idx++
    Write-Host "`n===== 第 $idx / $($samples.Count) 份（标注岗位：$($s.label)，仅供事后对照，先别看） =====" -ForegroundColor Yellow
    $text = $s.text
    Write-Host $text.Substring(0, [Math]::Min(700, $text.Length))
    if ($text.Length -gt 700) { Write-Host "…（全文 $($text.Length) 字，此处只展示前 700 字）" -ForegroundColor DarkGray }

    Read-Host "`n准备好后按 Enter 开始计时" | Out-Null
    $sw = [Diagnostics.Stopwatch]::StartNew()
    Read-Host "读+核+写结论完成，按 Enter 结束" | Out-Null
    $sw.Stop()
    $sec = [Math]::Round($sw.Elapsed.TotalSeconds, 1)
    Write-Host "本份耗时：${sec}s（标注岗位 $($s.label)）" -ForegroundColor Green
    if ($idx -gt 1) { $times += $sec }
}

if ($times.Count -eq 0) { Write-Host "样本太少，没有计入统计。" -ForegroundColor Red; exit }
$avg = [Math]::Round(($times | Measure-Object -Average).Average, 1)
Write-Host "`n均值（不含热身）：${avg}s / 份，n=$($times.Count)，明细 $($times -join ', ')" -ForegroundColor Cyan

$line = "$(Get-Date -Format 'yyyy-MM-dd HH:mm')  count=$($times.Count)  avg=${avg}s  detail=$($times -join ',')"
Add-Content 'D:\Desktop\ZhiDa-AI\docs\bench\_manual-times.txt' $line -Encoding UTF8
Write-Host "已追加到 docs\bench\_manual-times.txt"
