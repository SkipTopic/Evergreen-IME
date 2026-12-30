$ErrorActionPreference = 'Stop'
$Root = $PSScriptRoot
$Out = Join-Path $Root 'build_low'
$Gen = Join-Path $Out 'gen'
$Classes = Join-Path $Out 'classes'
$Dex = Join-Path $Out 'dexout'
$Aapt = 'D:\Android\thirdparty_2x\old-build-tools\aapt.exe'
$JarRes = 'D:\Android\sdk\platforms\android-19\android.jar'
$JarSrc = 'D:\Android\thirdparty_2x\sdk\platforms\android-6\android.jar'
$Javac = 'D:\Android\jdk17\bin\javac.exe'
$Java = 'D:\Android\jdk17\bin\java.exe'
$JarTool = 'D:\Android\jdk17\bin\jar.exe'
$D8Jar = 'D:\Android\sdk\build-tools\35.0.0\lib\d8.jar'
$ProvJar = Join-Path $Root 'libs\prov-1.58.0.0.jar'
$CoreJar = Join-Path $Root 'libs\core-1.58.0.0.jar'
$R8Rules = Join-Path $Root 'r8-rules.pro'
$ZipAlign = 'D:\Android\sdk\build-tools\35.0.0\zipalign.exe'
$ApkSigner = 'D:\Android\sdk\build-tools\35.0.0\apksigner.bat'
$Ks = Join-Path $Root 'trime-debug.keystore'
$Base = Join-Path $Out 'base-unsigned.apk'
$Aligned = Join-Path $Out 'aligned.apk'
$Final = Join-Path $Out 'Evergreen-IME-0.1.0-test.apk'

if (-not (Test-Path $Ks)) { throw "keystore not found: $Ks" }
foreach ($d in @($Gen, $Classes, $Dex)) {
    if (Test-Path $d) { Remove-Item -Recurse -Force $d }
    New-Item -ItemType Directory -Force -Path $d | Out-Null
}
if (Test-Path $Base) { Remove-Item -Force $Base }
if (Test-Path $Aligned) { Remove-Item -Force $Aligned }
if (Test-Path $Final) { Remove-Item -Force $Final }

$argEnc = [Text.Encoding]::Default

Write-Host '[1/7] aapt package resources'
& $Aapt package -f -m -J $Gen -M (Join-Path $Root 'AndroidManifest.xml') -S (Join-Path $Root 'res') -A (Join-Path $Root 'assets') -I $JarRes --min-sdk-version 6 --target-sdk-version 21 --utf16 --auto-add-overlay -0 db -0 idx -F $Base
if ($LASTEXITCODE -ne 0) { throw "aapt failed: $LASTEXITCODE" }

Write-Host '[2/7] collect sources'
$sourcesFile = Join-Path $Out 'sources.txt'
$srcFiles = @(Get-ChildItem -Path (Join-Path $Root 'src') -Recurse -Filter *.java | ForEach-Object { $_.FullName })
$genFiles = @(Get-ChildItem -Path $Gen -Recurse -Filter *.java | ForEach-Object { $_.FullName })
[IO.File]::WriteAllLines($sourcesFile, ($srcFiles + $genFiles), $argEnc)

Write-Host '[3/7] javac'
& $Javac -encoding UTF-8 -source 1.7 -target 1.7 -cp "$JarSrc;$ProvJar;$CoreJar" -d $Classes "@$sourcesFile"
if ($LASTEXITCODE -ne 0) { throw "javac failed: $LASTEXITCODE" }

Write-Host '[4/7] jar + R8'
$ClassesJar = Join-Path $Out 'classes.jar'
if (Test-Path $ClassesJar) { Remove-Item -Force $ClassesJar }
& $JarTool cf $ClassesJar -C $Classes .
if ($LASTEXITCODE -ne 0) { throw "jar failed: $LASTEXITCODE" }
# R8 裁剪 SpongyCastle（语音网络层 TLS 用），未用到的类会被去掉
& $Java -cp $D8Jar com.android.tools.r8.R8 --release --min-api 6 --lib $JarSrc --pg-conf $R8Rules --output $Dex $ClassesJar $ProvJar $CoreJar
if ($LASTEXITCODE -ne 0) { throw "r8 failed: $LASTEXITCODE" }

Write-Host '[5/7] add classes.dex to apk'
& $JarTool uf $Base -C $Dex classes.dex
if ($LASTEXITCODE -ne 0) { throw "jar uf failed: $LASTEXITCODE" }

Write-Host '[6/7] zipalign'
& $ZipAlign -f 4 $Base $Aligned
if ($LASTEXITCODE -ne 0) { throw "zipalign failed: $LASTEXITCODE" }

Write-Host '[7/7] apksigner'
& $ApkSigner sign --ks $Ks --ks-pass pass:android --key-pass pass:android --v1-signing-enabled true --v2-signing-enabled false --min-sdk-version 6 --out $Final $Aligned
if ($LASTEXITCODE -ne 0) { throw "apksigner failed: $LASTEXITCODE" }

$fi = Get-Item $Final
$sha = (Get-FileHash $Final -Algorithm SHA256).Hash
Write-Host ("OK: " + $fi.FullName)
Write-Host ("SIZE: " + $fi.Length + " bytes")
Write-Host ("SHA256: " + $sha)
