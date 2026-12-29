# ============================================================
# 一键打包脚本
# 工具链路径优先读环境变量，其次自动探测常见位置，不写死盘符，
# 换机器 / 换目录也能直接用。
# 用法：在 PowerShell 里执行  .\build.ps1
# ============================================================

$ErrorActionPreference = 'Stop'
$proj = Split-Path -Parent $MyInvocation.MyCommand.Path

function First-ExistingPath {
    param([string[]] $Candidates)
    foreach ($c in $Candidates) {
        if ($c -and (Test-Path -LiteralPath $c)) { return $c }
    }
    return $null
}

# ---------- JDK ----------
if (-not $env:JAVA_HOME -or -not (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin'))) {
    $jdk = First-ExistingPath @(
        'D:\devtools\jdk17',
        'C:\Program Files\Java\jdk-17',
        'C:\Program Files\Eclipse Adoptium\jdk-17',
        '/usr/lib/jvm/java-17-openjdk-amd64'
    )
    if (-not $jdk) { throw '未找到 JDK 17，请先设置 JAVA_HOME' }
    $env:JAVA_HOME = $jdk
}
Write-Host "JDK      : $env:JAVA_HOME"

# ---------- Android SDK ----------
$sdk = $env:ANDROID_HOME
if (-not $sdk) { $sdk = $env:ANDROID_SDK_ROOT }
if (-not $sdk -and (Test-Path -LiteralPath (Join-Path $proj 'local.properties'))) {
    $line = (Get-Content -LiteralPath (Join-Path $proj 'local.properties') |
             Where-Object { $_ -match '^\s*sdk\.dir\s*=' })
    if ($line) { $sdk = ($line -replace '^\s*sdk\.dir\s*=', '') -replace '\\(.)', '$1' }
}
if (-not $sdk) { $sdk = First-ExistingPath @('D:\devtools\android-sdk') }
if (-not $sdk) { throw '未找到 Android SDK，请设置 ANDROID_HOME 或填写 local.properties 的 sdk.dir' }
$env:ANDROID_HOME = $sdk
$env:ANDROID_SDK_ROOT = $sdk
Write-Host "SDK      : $sdk"
if (-not $env:ANDROID_USER_HOME) {
    $userHome = First-ExistingPath @('D:\devtools\android-home')
    if ($userHome) { $env:ANDROID_USER_HOME = $userHome }
}

# ---------- Gradle ----------
$gradlew = Join-Path $proj 'gradlew.bat'
if (-not (Test-Path -LiteralPath $gradlew)) { $gradlew = Join-Path $proj 'gradlew' }
if (-not (Test-Path -LiteralPath $gradlew)) {
    $sys = First-ExistingPath @('D:\devtools\gradle\bin\gradle.bat', (Get-Command gradle -ErrorAction SilentlyContinue).Source)
    if (-not $sys) { throw '既没有 gradlew，也没有可用的 gradle 命令' }
    $gradlew = $sys
}
Write-Host "Gradle   : $gradlew"

# ---------- 签名提醒 ----------
if (-not (Test-Path -LiteralPath (Join-Path $proj 'keystore.properties'))) {
    Write-Warning '未找到 keystore.properties，本次打出的 app-release.apk 将是未签名包（无法直接安装）'
}

# ---------- 构建 ----------
Write-Host "工程目录 : $proj"
if (-not $env:GRADLE_USER_HOME) {
    $gradleHome = First-ExistingPath @('D:\devtools\gradle-home')
    if ($gradleHome) { $env:GRADLE_USER_HOME = $gradleHome }
}
if ($env:GRADLE_USER_HOME) { Write-Host "Gradle缓存: $env:GRADLE_USER_HOME" }
& $gradlew -p $proj clean assembleRelease --no-daemon
if ($LASTEXITCODE -ne 0) { throw "构建失败，退出码 $LASTEXITCODE" }

$apk = Join-Path $proj 'app\build\outputs\apk\release\app-release.apk'
if (-not (Test-Path -LiteralPath $apk)) { throw '构建成功但没找到 app-release.apk' }

$ver = (Select-String -LiteralPath (Join-Path $proj 'app\build.gradle') -Pattern 'versionName\s+"(.+?)"').Matches[0].Groups[1].Value
$out = Join-Path $proj "泸州电视直播-v$ver.apk"
Copy-Item -LiteralPath $apk -Destination $out -Force

Write-Host ""
Write-Host "==> 产物：$out"
Write-Host ("==> 大小：{0} MB" -f [math]::Round((Get-Item -LiteralPath $out).Length / 1MB, 2))
Write-Host ("==> SHA256：{0}" -f (Get-FileHash -LiteralPath $out -Algorithm SHA256).Hash)