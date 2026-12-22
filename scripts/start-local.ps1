<#
.SYNOPSIS
  本地启动 Throughline 单体后端（Windows）。首次启动会自动执行 Flyway 建表。

.DESCRIPTION
  默认使用 application.yml 的数据源配置；可通过参数或环境变量覆盖数据库连接。
  不保存任何密钥：密码仅通过进程环境变量传入，不写入脚本或日志。
  成员配置默认注入两个演示身份（项目 project-1 的产品决策人 owner-1 与项目成员 member-1）。

.EXAMPLE
  .\scripts\start-local.ps1

.EXAMPLE
  .\scripts\start-local.ps1 -SkipBuild -DbUrl "jdbc:postgresql://localhost:5432/throughline" -DbUser throughline -DbPassword "your-password" -Port 8080
#>
param(
    [string]$DbUrl = $env:THROUGHLINE_DB_URL,
    [string]$DbUser = $env:THROUGHLINE_DB_USER,
    [string]$DbPassword = $env:THROUGHLINE_DB_PASSWORD,
    [int]$Port = 0,
    [string]$ProjectId = 'project-1',
    [string]$OwnerId = 'owner-1',
    [string]$MemberId = 'member-1',
    [string]$JdkHome = $(if ($env:JAVA_HOME) { $env:JAVA_HOME } else { 'D:\Dev\SDK\jdk\jdk-17.0.2' }),
    [switch]$SkipBuild
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

if (-not (Test-Path (Join-Path $JdkHome 'bin\java.exe'))) {
    throw "找不到 JDK 17：$JdkHome。请通过 -JdkHome 或 JAVA_HOME 指定。"
}
$env:JAVA_HOME = $JdkHome
$env:Path = "$JdkHome\bin;$env:Path"

$jar = Join-Path $root 'throughline-app\target\throughline-app-0.1.0-SNAPSHOT-exec.jar'
if (-not $SkipBuild -or -not (Test-Path $jar)) {
    Write-Host '==> 构建后端（跳过测试，本地启动用；完整验收请执行 mvn -B verify）' -ForegroundColor Cyan
    & mvn -B -DskipTests package
    if ($LASTEXITCODE -ne 0) { throw "Maven 构建失败，退出码 $LASTEXITCODE" }
}

if ($DbUrl) { $env:THROUGHLINE_DB_URL = $DbUrl }
if ($DbUser) { $env:THROUGHLINE_DB_USER = $DbUser }
if ($DbPassword) { $env:THROUGHLINE_DB_PASSWORD = $DbPassword }
if ($Port -gt 0) { $env:THROUGHLINE_PORT = "$Port" } elseif (-not $env:THROUGHLINE_PORT) { $env:THROUGHLINE_PORT = '8080' }

$argsList = @(
    '-Dfile.encoding=UTF-8',
    '-jar', $jar,
    "--throughline.security.members[0].project=$ProjectId",
    "--throughline.security.members[0].actor=$OwnerId",
    '--throughline.security.members[0].role=PRODUCT_DECISION_MAKER',
    "--throughline.security.members[1].project=$ProjectId",
    "--throughline.security.members[1].actor=$MemberId",
    '--throughline.security.members[1].role=PROJECT_MEMBER'
)

Write-Host "==> 启动 Throughline：http://localhost:$($env:THROUGHLINE_PORT)" -ForegroundColor Green
Write-Host "    健康检查：http://localhost:$($env:THROUGHLINE_PORT)/actuator/health"
Write-Host "    指标：    http://localhost:$($env:THROUGHLINE_PORT)/actuator/prometheus"
Write-Host "    演示身份：产品决策人 $OwnerId / 项目成员 $MemberId（项目 $ProjectId）；按 Ctrl+C 停止"
Write-Host '    首次启动会自动执行 Flyway 迁移与表初始化，请留意启动日志中的 Migrating schema 输出。'

$java = Join-Path $JdkHome 'bin\java.exe'
& $java @argsList
