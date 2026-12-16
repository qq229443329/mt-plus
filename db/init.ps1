<#
.SYNOPSIS
  mt-plus 数据库初始化：执行 db/init.sql（及可选 init-qa.sql）。
#>
[CmdletBinding()]
param(
    [string] $DbHost = "127.0.0.1",
    [int] $Port = 3306,
    [string] $User = "root",
    [string] $Password = $env:MT_INIT_DB_PASSWORD,
    [switch] $WithTestData = $false
)

$ErrorActionPreference = "Stop"
$Root = $PSScriptRoot

function Invoke-MysqlFile {
    param([string] $File)
    if (-not (Test-Path $File)) { throw "找不到: $File" }
    Write-Host ">> $(Split-Path $File -Leaf)" -ForegroundColor Cyan
    $args = @("-h$DbHost", "-P$Port", "-u$User", "--default-character-set=utf8mb4")
    if ($Password) { $args += "-p$Password" }
    Get-Content $File -Raw -Encoding UTF8 | & mysql @args 2>&1 | ForEach-Object { Write-Host $_ }
    if ($LASTEXITCODE -ne 0) { throw "mysql 失败 (exit $LASTEXITCODE)" }
}

if (-not (Get-Command mysql -ErrorAction SilentlyContinue)) {
    Write-Warning "未找到 mysql 客户端。请执行: mysql ... < db/init.sql（见 README.md）"
    exit 2
}

Write-Host "=== mt-plus DB init @ ${DbHost}:$Port ===" -ForegroundColor Green
Invoke-MysqlFile -File (Join-Path $Root "init.sql")

if ($WithTestData) {
    Write-Host ">> QA 测试数据（禁止生产）" -ForegroundColor Yellow
    Invoke-MysqlFile -File (Join-Path $Root "init-qa.sql")
}

Write-Host "=== 完成 platform / admin / admin123 ===" -ForegroundColor Green