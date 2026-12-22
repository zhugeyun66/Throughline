<#
.SYNOPSIS
  本地启动 Throughline 单体后端（Windows）。首次启动会自动执行 Flyway 建表。

.DESCRIPTION
  启动前自动读取仓库根目录的 .env（模板见 .env.example；.env 已被 Git 忽略，用于保存本机配置与密码）。
  优先级：命令行参数 > 当前终端环境变量 > .env > application.yml 默认值。
  不保存任何密钥到脚本或仓库：密码仅通过 .env / 进程环境变量传入。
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
    [string]$ProjectId = '',
    [string]$OwnerId = '',
    [string]$MemberId = '',
    [string]$JdkHome = '',
    [string]$EnvFile = '',
    [switch]$SkipBuild
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

function Import-DotEnv {
    param([string]$Path)
    if (-not (Test-Path -LiteralPath $Path)) {
        return 0
    }
    $loaded = 0
    foreach ($rawLine in Get-Content -LiteralPath $Path -Encoding UTF8) {
        $line = $rawLine.Trim()
        if (-not $line -or $line.StartsWith('#')) { continue }
        if ($line.StartsWith('export ')) { $line = $line.Substring(7).Trim() }
        $separator = $line.IndexOf('=')
        if ($separator -lt 1) { continue }
        $key = $line.Substring(0, $separator).Trim()
        $value = $line.Substring($separator + 1).Trim()
        if ($key -notmatch '^[A-Za-z_][A-Za-z0-9_]*$') { continue }
        if ($value.Length -ge 2 -and (
                ($value.StartsWith('"') -and $value.EndsWith('"')) -or
                ($value.StartsWith("'") -and $value.EndsWith("'")))) {
            $value = $value.Substring(1, $value.Length - 2)
        }
        # .env 只填充尚未显式设置的环境变量，终端环境变量优先
        if (-not [Environment]::GetEnvironmentVariable($key, 'Process')) {
            [Environment]::SetEnvironmentVariable($key, $value, 'Process')
            $loaded++
        }
    }
    return $loaded
}

if (-not $EnvFile) { $EnvFile = Join-Path $root '.env' }
$loadedCount = Import-DotEnv -Path $EnvFile
if ($loadedCount -gt 0) {
    Write-Host "==> 已加载配置：$EnvFile（$loadedCount 项）" -ForegroundColor Cyan
}

if (-not $ProjectId) {
    $ProjectId = if ($env:THROUGHLINE_SECURITY_MEMBERS_0_PROJECT) { $env:THROUGHLINE_SECURITY_MEMBERS_0_PROJECT } else { 'project-1' }
}
if (-not $OwnerId) {
    $OwnerId = if ($env:THROUGHLINE_SECURITY_MEMBERS_0_ACTOR) { $env:THROUGHLINE_SECURITY_MEMBERS_0_ACTOR } else { 'owner-1' }
}
if (-not $MemberId) {
    $MemberId = if ($env:THROUGHLINE_SECURITY_MEMBERS_1_ACTOR) { $env:THROUGHLINE_SECURITY_MEMBERS_1_ACTOR } else { 'member-1' }
}
$ownerRole = if ($env:THROUGHLINE_SECURITY_MEMBERS_0_ROLE) { $env:THROUGHLINE_SECURITY_MEMBERS_0_ROLE } else { 'PRODUCT_DECISION_MAKER' }
$memberRole = if ($env:THROUGHLINE_SECURITY_MEMBERS_1_ROLE) { $env:THROUGHLINE_SECURITY_MEMBERS_1_ROLE } else { 'PROJECT_MEMBER' }

if (-not $JdkHome) {
    $JdkHome = if ($env:JAVA_HOME) { $env:JAVA_HOME } else { 'D:\Dev\SDK\jdk\jdk-17.0.2' }
}
if (-not (Test-Path (Join-Path $JdkHome 'bin\java.exe'))) {
    throw "找不到 JDK 17：$JdkHome。请通过 -JdkHome、.env 中的 JAVA_HOME 或环境变量 JAVA_HOME 指定。"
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
    "--throughline.security.members[0].role=$ownerRole",
    "--throughline.security.members[1].project=$ProjectId",
    "--throughline.security.members[1].actor=$MemberId",
    "--throughline.security.members[1].role=$memberRole"
)

Write-Host "==> 启动 Throughline：http://localhost:$($env:THROUGHLINE_PORT)" -ForegroundColor Green
Write-Host "    健康检查：http://localhost:$($env:THROUGHLINE_PORT)/actuator/health"
Write-Host "    指标：    http://localhost:$($env:THROUGHLINE_PORT)/actuator/prometheus"
Write-Host "    演示身份：产品决策人 $OwnerId / 项目成员 $MemberId（项目 $ProjectId）；按 Ctrl+C 停止"
Write-Host '    首次启动会自动执行 Flyway 迁移与表初始化，请留意启动日志中的 Migrating schema 输出。'

$java = Join-Path $JdkHome 'bin\java.exe'
& $java @argsList
