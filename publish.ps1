<#
  XTZ 插件发布脚本 —— 构建并发布到 GitHub Releases（自动更新器的“发布点”）
  =========================================================================
  前置准备（只需做一次）：
    1) 安装 GitHub CLI：  winget install --id GitHub.cli
    2) 登录账号：        gh auth login
    3) 在 GitHub 新建一个【公开】仓库，例如 github.com/<你>/XTZ-Plugin
    4) 把下面的 $Owner / $Repo 改成你自己的

  国内加速（可选）：
    默认走镜像 ghproxy.net 前缀，国内下载更快。若某镜像挂了，改 $Mirror 即可，备选：
      https://ghproxy.com/
      https://mirror.ghproxy.com/
      https://gh.api.99988866.xyz/   （前缀式，拼在 github.com 前）

  用法：
    .\publish.ps1 -Changelog "修复计分板在线变量；新增云端更新器"
    .\publish.ps1 -Changelog "发布 v1.1.0" -Prerelease

  做了什么：
    1. 从 plugin.yml 读取版本号
    2. maven 构建出 target/XTZ-<版本>.jar
    3. 生成 target/version.json（downloadUrl 走镜像前缀，指向本次 Release 资产）
    4. 用 gh 创建 Release 并上传 jar + version.json 两个资产
    5. 把同一份 JSON 以 latest.json 名义写入仓库默认分支（稳定“最新版指针”）
       —— 各服务器的 check-url 永远指向这个 latest.json，无需随版本号改地址
  之后所有在用服务器重启时就会自动拉取并应用这次更新。
#>
param(
  [string]$Changelog = "",
  [switch]$Prerelease,
  # 镜像前缀：拼在 https://github.com/... 之前；设为 "" 即直连 GitHub
  [string]$Mirror = "https://ghproxy.net/",
  # 构建用的 JDK 路径；若你的机器路径不同请改这里（或设为 "" 用系统默认 JAVA_HOME）
  [string]$JdkHome = "C:\Program Files\Java\jdk-17"
)

# ===== 改成你自己的 =====
$Owner = "hruitao8-ops"
$Repo  = "XTZ-Plugin"
# ========================

$BuildRoot = Split-Path -Parent $MyInvocation.MyCommand.Definition
Set-Location $BuildRoot

# 读取版本号
$m = Select-String -Path "src\main\resources\plugin.yml" -Pattern "version:\s*'(.*)'"
if (-not $m) { Write-Error "无法从 plugin.yml 读取版本号"; exit 1 }
$ver = $m.Matches[0].Groups[1].Value
Write-Host "读取到版本: $ver"

# 构建
if ($JdkHome) { $env:JAVA_HOME = $JdkHome }
Write-Host "开始 maven 构建..."
& "C:\Users\27784\mvn339\bin\mvn.cmd" -o clean package
if ($LASTEXITCODE -ne 0) { Write-Error "maven 构建失败"; exit 1 }

$jar = "target\XTZ-$ver.jar"
if (-not (Test-Path $jar)) { Write-Error "未找到构建产物 $jar"; exit 1 }

# 拼镜像前缀（确保结尾有 /）
if ($Mirror -and -not $Mirror.EndsWith('/')) { $Mirror = $Mirror + '/' }

# 生成 version.json（含镜像 downloadUrl，插件靠它判断是否有新版本）
$dl = "${Mirror}https://github.com/$Owner/$Repo/releases/download/v$ver/XTZ-$ver.jar"
$obj = [ordered]@{
  version      = $ver
  downloadUrl  = $dl
  changelog    = $Changelog
  minMcVersion = "1.12.2"
  publishedAt  = (Get-Date -Format "yyyy-MM-dd")
}
$obj | ConvertTo-Json -Compress | Set-Content -Path "target\version.json" -Encoding UTF8
Write-Host "已生成 version.json -> $dl"

# 上传到 GitHub Releases
$tag = "v$ver"
$ghArgs = @("release","create",$tag,
  "--repo","$Owner/$Repo",
  "--title","XTZ $ver",
  "-F","jar=target\XTZ-$ver.jar",
  "-F","version.json=target\version.json")
if ($Changelog) { $ghArgs += @("--notes", $Changelog) }
if ($Prerelease) { $ghArgs += "--prerelease" }

Write-Host "正在创建 Release $tag 并上传资产..."
& gh @ghArgs
if ($LASTEXITCODE -ne 0) { Write-Error "gh release 创建失败（请确认已 gh auth login 且仓库存在）"; exit 1 }

# 把 latest.json 写入仓库默认分支（稳定指针，避免 check-url 随版本号变动）
Write-Host "正在更新仓库默认分支的 latest.json（最新版指针）..."
$branch = (gh repo view "$Owner/$Repo" --json defaultBranch -q .defaultBranch 2>$null)
if (-not $branch) { $branch = "main" }
Write-Host "默认分支: $branch"

$jsonText = $obj | ConvertTo-Json -Compress
$b64 = [Convert]::ToBase64String([System.Text.Encoding]::UTF8.GetBytes($jsonText))
$sha = $null
try { $sha = (gh api "repos/$Owner/$Repo/contents/latest.json" --jq '.sha' 2>$null) } catch { }
$apiArgs = @("-X","PUT","repos/$Owner/$Repo/contents/latest.json",
  "-F","message=chore: bump latest.json to $ver",
  "-F","content=$b64",
  "-F","branch=$branch")
if ($sha) { $apiArgs += @("-F","sha=$sha") }
& gh api @apiArgs
if ($LASTEXITCODE -ne 0) { Write-Error "latest.json 写入失败（Release 已成功，仅最新版指针未更新，可重跑脚本）"; exit 1 }

# 打印各服务器要填的 check-url
$checkUrl = "${Mirror}https://raw.githubusercontent.com/$Owner/$Repo/$branch/latest.json"

Write-Host ""
Write-Host "✅ 已发布 XTZ v$ver 到 GitHub Releases，并写入 latest.json 指针。"
Write-Host "各服务器重启后将自动检测到新版本并下载，下次重启即生效。"
Write-Host ""
Write-Host "===== 把下面这行填到各服务器的 config.yml: updater.check-url ====="
Write-Host $checkUrl
Write-Host "===================================================================="
