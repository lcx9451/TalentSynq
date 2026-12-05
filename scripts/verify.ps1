# 本地一键校验：单元测试 + 前端构建（+ 可选端到端），与 CI（.github/workflows/ci.yml）保持一致。
# 用法：
#   pwsh -File scripts/verify.ps1          # 单测 + 前端构建
#   pwsh -File scripts/verify.ps1 -E2E     # 额外跑端到端主线（需要本机 MySQL 与 Redis 已启动）
param([switch]$E2E)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$failed = @()
$steps = if ($E2E) { 3 } else { 2 }

Write-Host "==> [1/$steps] mvn test" -ForegroundColor Cyan
Push-Location $root
try {
    & mvn -B -ntp test
    if ($LASTEXITCODE -ne 0) { $failed += 'mvn test' }
} finally {
    Pop-Location
}

Write-Host "==> [2/$steps] npm run build（含 vue-tsc 类型检查）" -ForegroundColor Cyan
Push-Location (Join-Path $root 'web')
try {
    & npm run build
    if ($LASTEXITCODE -ne 0) { $failed += 'npm run build' }
} finally {
    Pop-Location
}

if ($E2E) {
    Write-Host "==> [3/$steps] 端到端主线（独立测试库 zhida_ai_e2e，Redis 15 号库）" -ForegroundColor Cyan
    Push-Location $root
    try {
        # 注意：PowerShell 会把未加引号的 -Dsurefire.failIfNoSpecifiedTests=false 按点号拆开，必须加引号
        & mvn -B -ntp test -De2e=true -Dtest=CandidateJourneyE2ETest "-Dsurefire.failIfNoSpecifiedTests=false"
        if ($LASTEXITCODE -ne 0) { $failed += 'e2e test' }
    } finally {
        Pop-Location
    }
}

if ($failed.Count -gt 0) {
    Write-Host ("校验失败：" + ($failed -join '、')) -ForegroundColor Red
    exit 1
}
$what = if ($E2E) { '后端单元测试 + 前端构建 + 端到端主线' } else { '后端单元测试 + 前端构建' }
Write-Host ("校验通过：" + $what) -ForegroundColor Green
