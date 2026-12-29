# ============================================================
# 一键打包脚本（工程与工具链都在 D 盘，C 盘不落任何构建产物）
# 用法：在 PowerShell 里执行  .\build.ps1
# ============================================================

$ErrorActionPreference = 'Stop'

$env:JAVA_HOME        = 'D:\devtools\jdk17'
$env:ANDROID_HOME     = 'D:\devtools\android-sdk'
$env:ANDROID_SDK_ROOT = 'D:\devtools\android-sdk'
$env:ANDROID_USER_HOME= 'D:\devtools\android-home'
$env:GRADLE_USER_HOME = 'D:\devtools\gradle-home'

$gradle = 'D:\devtools\gradle\bin\gradle.bat'
$proj   = Split-Path -Parent $MyInvocation.MyCommand.Path

Write-Host "==> 构建目录：$proj"
& $gradle -p $proj clean assembleRelease --no-daemon
if ($LASTEXITCODE -ne 0) { throw "构建失败，退出码 $LASTEXITCODE" }

$apk = Join-Path $proj 'app\build\outputs\apk\release\app-release.apk'
$ver = (Select-String -LiteralPath (Join-Path $proj 'app\build.gradle') -Pattern 'versionName "(.+?)"').Matches[0].Groups[1].Value
$out = Join-Path $proj "泸州电视直播-v$ver.apk"
Copy-Item -LiteralPath $apk -Destination $out -Force

Write-Host ""
Write-Host "==> 产物：$out"
Write-Host ("==> 大小：{0} MB" -f [math]::Round((Get-Item -LiteralPath $out).Length / 1MB, 2))
Write-Host ("==> SHA256：{0}" -f (Get-FileHash -LiteralPath $out -Algorithm SHA256).Hash)