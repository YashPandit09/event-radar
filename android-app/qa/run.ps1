# Run only on a disposable emulator. No production configuration or signing inputs are copied.
param(
    [Parameter(Mandatory)][ValidatePattern('^emulator-\d+$')][string]$Serial,
    [string]$Gradle = "gradle",
    [string[]]$Suites = @("ui","offline","restore","badrows","logout","gestures","forms","intents","widget","notify")
)
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$project = Join-Path $root "build\scout-checks"
$app = Join-Path $project "app"
$source = Join-Path $app "src\main"
$java = Join-Path $source "java\com\yashpandit\eventradar"
$adb = Join-Path $env:ANDROID_HOME "platform-tools\adb.exe"
$pkg = "com.yashpandit.eventradar.qa"
$utf8 = [Text.UTF8Encoding]::new($false)

function Invoke-ScoutEmulator {
    & $adb -s $Serial @args
    if ($LASTEXITCODE) { throw "ADB command failed" }
}
if ((Invoke-ScoutEmulator shell getprop ro.kernel.qemu).Trim() -ne "1") { throw "Expected an Android emulator" }
if ((Invoke-ScoutEmulator shell getprop sys.boot_completed).Trim() -ne "1") { throw "Wait for Android to boot" }

$null = New-Item -ItemType Directory -Force -Path "$app\src"
Copy-Item -LiteralPath "$root\build.gradle.kts","$root\settings.gradle.kts" -Destination $project -Force
Copy-Item -LiteralPath "$PSScriptRoot\app.gradle.kts" -Destination "$app\build.gradle.kts" -Force
[IO.File]::WriteAllText("$project\gradle.properties","android.useAndroidX=true" + [Environment]::NewLine + "org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8",$utf8)
Copy-Item -LiteralPath "$root\app\src\main" -Destination "$app\src" -Recurse -Force
$null = New-Item -ItemType Directory -Force -Path "$java\qa"
Copy-Item -LiteralPath "$PSScriptRoot\ScoutChecks.kt" -Destination "$java\qa" -Force

# Replace only the transport in the disposable copy. Exercise real caches, UI and Android services.
$repo = "$java\data\RadarRepository.kt"
$code = [IO.File]::ReadAllText($repo)
$start = $code.IndexOf("    private suspend fun executeWithRetry")
$end = $code.IndexOf("    class PermanentHttpException")
if ($start -lt 0 -or $end -lt $start) { throw "Check the repository fixture boundary" }
$code = $code.Substring(0,$start) + "    " + [IO.File]::ReadAllText("$PSScriptRoot\feed.kt.fixture") + [Environment]::NewLine + $code.Substring($end)
$code = $code -replace 'BuildConfig.SUPABASE_URL.*','"https://example.invalid",' -replace 'BuildConfig.SUPABASE_ANON_KEY','""'
$code = $code -replace 'get\(\) = tokenStore.rememberDevice','get() = true' -replace '(fun (?:isConfigured|hasSession)\(\): Boolean = ).*','$1true'
if ($code.Contains("BuildConfig.SUPABASE") -or !$code.Contains("Offline test")) { throw "Unexpected QA configuration" }
[IO.File]::WriteAllText($repo,$code,$utf8)
$manifest = "$source\AndroidManifest.xml"
$xml = [IO.File]::ReadAllText($manifest) -replace '    <uses-permission android:name="android.permission.INTERNET" />',''
$xml = $xml.Replace('</manifest>', '    <instrumentation android:name="com.yashpandit.eventradar.qa.ScoutChecks" android:targetPackage="com.yashpandit.eventradar.qa" /></manifest>')
if ($xml.Contains("android.permission.INTERNET")) { throw "Unexpected network access" }
[IO.File]::WriteAllText($manifest,$xml,$utf8)

& $Gradle --offline --console=plain --max-workers=2 -p $project :app:assembleDebug
if ($LASTEXITCODE) { throw "QA build failed" }
$apk = "$app\build\outputs\apk\debug\app-debug.apk"
$aapt = Get-ChildItem "$env:ANDROID_HOME\build-tools\*\aapt.exe" | Sort-Object FullName -Descending | Select-Object -First 1
$meta = & $aapt.FullName dump badging $apk
if ($LASTEXITCODE -or !($meta -match "^package: name='com\.yashpandit\.eventradar\.qa'") -or ($meta -match "android.permission.INTERNET")) {
    throw "Refusing to install an unexpected build"
}
Invoke-ScoutEmulator install -r -g $apk
if ($Suites -contains "ui") {
    Invoke-ScoutEmulator shell pm clear $pkg
    Invoke-ScoutEmulator shell pm grant $pkg android.permission.POST_NOTIFICATIONS
}
$failed = @()
foreach ($suite in $Suites) {
    if ($suite -notin "ui","offline","restore","badrows","logout","gestures","forms","intents","widget","notify") { throw "Unknown test suite" }
    try {
        if ($suite -eq "widget") { Invoke-ScoutEmulator shell appwidget grantbind --package $pkg }
        $result = Invoke-ScoutEmulator shell am instrument -w -e mode $suite "$pkg/$pkg.ScoutChecks"
    } finally {
        if ($suite -eq "widget") { Invoke-ScoutEmulator shell appwidget revokebind --package $pkg }
    }
    $result
    if (!($result -match "^PASS suite $suite")) { $failed += $suite }
}
if ($failed) { throw ("QA checks failed in " + ($failed -join ", ")) }
