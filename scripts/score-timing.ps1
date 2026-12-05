# 单份简历 AI 评分端到端耗时复测（完整体量：基本信息 + 2 段工作 + 2 段项目 + 技能）
$ErrorActionPreference = 'Stop'
$b = 'http://localhost:8080/api'
$token = (Invoke-RestMethod -Method Post -Uri "$b/auth/login" -ContentType 'application/json' -Body '{"username":"candidate","password":"123456"}').data.token
$h = @{ Authorization = "Bearer $token" }

$posts = @('Java后端开发','数据平台开发','前端开发','算法工程','运维开发','测试开发','产品经理','全栈开发','大数据开发','后端架构')
$skills = @(
  'Java,Spring Boot,MySQL,Redis,Kafka,微服务',
  'Python,Spark,Hive,Hadoop,Flink,ClickHouse',
  'Vue3,TypeScript,Vite,Webpack,Element Plus',
  'Python,PyTorch,TensorFlow,Transformer,推荐系统',
  'Linux,Kubernetes,Docker,Terraform,Prometheus',
  'Python,Selenium,Pytest,Jenkins,接口自动化',
  'Axure,SQL,数据看板,需求分析,用户调研',
  'Java,React,Node.js,MySQL,Redis,Nginx',
  'Hadoop,Hive,Flink,ClickHouse,Spark,数据治理',
  'Java,微服务,MySQL,Kafka,Kubernetes,架构设计,高并发')

$workHl = @(
  '负责订单中心重构，把单体里的订单主表按读写分离拆成主库与只读副本，慢查询从 800ms 降到 200ms；主导一次大促容量评估，按历史峰值 3 倍预留连接池与线程池，大促当天零故障；沉淀了一套接口幂等规范，落地到 6 个业务线。',
  '负责数据仓库分层建设，把原来一张宽表拆成 ODS/DWD/DWS 三层，离线任务从 4 小时压到 50 分钟；引入 Flink 做实时看板，延迟从 T+1 降到分钟级；带 3 人小组完成数据质量校验规则 40 余条。')
$projHl = @(
  '主导设计并实现一套库存扣减服务，用 Redis 预扣 + 数据库最终扣减保证不超卖，压测 3000 QPS 下零超卖；设计了对账补偿任务，每天凌晨比对 Redis 与库内差额并自动修复，上线半年未出现资损。',
  '独立完成一套内部工单系统的前后端，前端 Vue3 + TS，后端 Spring Boot，支持工单流转、SLA 提醒与统计报表；用 SSE 做工单状态实时推送，替代原来的 30 秒轮询，服务端 QPS 下降 70%。')

$ids = @()
$times = @()
$chars = @()
for ($i = 0; $i -lt 10; $i++) {
  $base = @{ name = '压测样本'; phone = '13900000000'; email = 'bench@zhida.local'; intendedPosition = $posts[$i] } | ConvertTo-Json -Compress
  $body = @{ title = "$($posts[$i])-简历"; baseInfo = $base; summary = "5 年以上$($posts[$i])经验，主导过中大型系统的设计与落地，熟悉高并发场景下的容量评估与故障排查，有跨团队协作与带人经验。" } | ConvertTo-Json -Compress
  $r = Invoke-RestMethod -Method Post -Uri "$b/candidate/resumes" -Headers $h -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($body))
  $rid = $r.data
  $ids += $rid

  $edu = @{ school = '华南理工大学'; major = '计算机科学与技术'; degree = '本科'; startDate = '2014-09'; endDate = '2018-06' } | ConvertTo-Json -Compress
  $null = Invoke-RestMethod -Method Post -Uri "$b/candidate/resumes/$rid/items" -Headers $h -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes((@{ type = 'EDU'; content = $edu } | ConvertTo-Json -Compress)))
  for ($k = 0; $k -lt 2; $k++) {
    $w = @{ company = "样本科技$($k+1)"; title = $posts[$i]; startDate = "201$($8 - $k)-07"; endDate = "202$($k+1)-06"; highlights = $workHl[$k] } | ConvertTo-Json -Compress
    $null = Invoke-RestMethod -Method Post -Uri "$b/candidate/resumes/$rid/items" -Headers $h -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes((@{ type = 'WORK'; content = $w } | ConvertTo-Json -Compress)))
    $p = @{ name = "项目$($k+1)-$($posts[$i])平台"; role = '核心开发'; startDate = "202$($k+1)-07"; endDate = "202$($k+2)-06"; highlights = $projHl[$k] } | ConvertTo-Json -Compress
    $null = Invoke-RestMethod -Method Post -Uri "$b/candidate/resumes/$rid/items" -Headers $h -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes((@{ type = 'PROJECT'; content = $p } | ConvertTo-Json -Compress)))
  }
  foreach ($s in ($skills[$i] -split ',')) {
    $skOne = @{ name = $s.Trim(); level = '精通' } | ConvertTo-Json -Compress
    $null = Invoke-RestMethod -Method Post -Uri "$b/candidate/resumes/$rid/skills" -Headers $h -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($skOne))
  }
  $chars += $workHl[0].Length + $workHl[1].Length + $projHl[0].Length + $projHl[1].Length + 400

  $sw = [Diagnostics.Stopwatch]::StartNew()
  $null = Invoke-RestMethod -Method Post -Uri "$b/candidate/resumes/$rid/score" -Headers $h -TimeoutSec 60
  $sw.Stop()
  $times += [math]::Round($sw.Elapsed.TotalSeconds, 2)
}

"单次耗时(秒): " + ($times -join ',')
$avg = [math]::Round(($times | Measure-Object -Average).Average, 2)
$min = ($times | Measure-Object -Minimum).Minimum
$max = ($times | Measure-Object -Maximum).Maximum
"均值=$avg 最小=$min 最大=$max  平均正文字符≈$([math]::Round(($chars | Measure-Object -Average).Average))"

Add-Content -Path "docs\bench\_score-times.txt" -Value (($times -join ',') + "   [$(Get-Date -Format s)] avg=$avg min=$min max=$max 完整体量") -Encoding UTF8
foreach ($id in $ids) { try { $null = Invoke-RestMethod -Method Delete -Uri "$b/candidate/resumes/$id" -Headers $h } catch { } }
"cleaned $($ids.Count)"