# ============================================================
# 生成正式签名 Keystore + keystore.properties
# 用法：在 PowerShell 中运行 .\gen-keystore.ps1
# 或：直接运行，按提示输入密码
# ============================================================

$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$keystorePath = Join-Path $root "release.keystore"
$propsPath = Join-Path $root "keystore.properties"

Write-Host "=== 生成静连 App 正式签名 ===" -ForegroundColor Cyan

# 交互式读取密码（禁止在脚本中硬编码默认密码）
$storePass = Read-Host "请输入 Keystore 密码（至少 6 位）"
if ([string]::IsNullOrWhiteSpace($storePass) -or $storePass.Length -lt 6) {
    Write-Host "Keystore 密码至少需要 6 位字符" -ForegroundColor Red
    exit 1
}

$keyPass = Read-Host "请输入 Key 密码（留空则与 Keystore 密码相同）"
if ([string]::IsNullOrWhiteSpace($keyPass)) { $keyPass = $storePass }

$alias = "campusauth"
$dname = "CN=CampusAuth, OU=Dev, O=CampusAuth, L=Nanjing, ST=Jiangsu, C=CN"

Write-Host "`n生成 keystore：$keystorePath" -ForegroundColor Yellow

# 查找 keytool（JDK 自带）
$keytool = "keytool"
if (Get-Command keytool -ErrorAction SilentlyContinue) {
    $keytool = "keytool"
} elseif (Test-Path "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe") {
    $keytool = "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe"
} elseif (Test-Path "$env:JAVA_HOME\bin\keytool.exe") {
    $keytool = "$env:JAVA_HOME\bin\keytool.exe"
}

# 若已存在则删除重建（避免冲突）
if (Test-Path $keystorePath) {
    Write-Host "已存在 keystore，删除重建..." -ForegroundColor Yellow
    Remove-Item $keystorePath -Force
}

& $keytool -genkeypair -v `
    -keystore $keystorePath `
    -alias $alias `
    -keyalg RSA `
    -keysize 2048 `
    -validity 10000 `
    -storepass $storePass `
    -keypass $keyPass `
    -dname $dname

if ($LASTEXITCODE -ne 0) {
    Write-Host "keytool 生成失败，请检查 keytool 是否在 PATH 中" -ForegroundColor Red
    exit 1
}

# 写 keystore.properties
$propsContent = @"
storeFile=release.keystore
storePassword=$storePass
keyAlias=$alias
keyPassword=$keyPass
"@
Set-Content -Path $propsPath -Value $propsContent -Encoding ASCII

Write-Host "`n=== 完成 ===" -ForegroundColor Green
Write-Host "Keystore：$keystorePath"
Write-Host "配置：   $propsPath"
Write-Host "别名：   $alias"
Write-Host "`n接下来运行构建即可生成正式签名 Release APK。"
Write-Host "⚠️ 请妥善保管 keystore 和密码，丢失后无法更新已发布的 App！" -ForegroundColor Yellow
