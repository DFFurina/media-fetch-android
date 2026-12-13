# Static type check: local JDK + kotlin-compiler-embeddable. No gradle.
# Usage: & D:\media-fetch-android\tool\check.ps1
# Real sources are always read from app\src\main\java; .check\src copies are NOT compiled.
# NOTE: keep this file pure ASCII, PowerShell 5.1 reads .ps1 as ANSI and CJK bytes break parsing.

$ErrorActionPreference = 'Continue'
$root = 'D:\media-fetch-android'
$check = Join-Path $root '.check'
$stubDir = Join-Path $check 'stub'
$srcDir = Join-Path $root 'app\src\main\java'
$outDir = Join-Path $check 'out'
$logPath = Join-Path $check 'typecheck.log'

Remove-Item -Recurse -Force $outDir -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

# 1) compiler + symbol jars live in .check, joined with ';' on Windows
$jars = (Get-ChildItem $check -Filter *.jar -File | ForEach-Object { $_.FullName }) -join ';'

# 2) real sources
$sources = @(Get-ChildItem $srcDir -Recurse -Filter *.kt -File | ForEach-Object { $_.FullName })

# 3) stubs
$stubs = @(Get-ChildItem $stubDir -Recurse -Filter *.kt -File | ForEach-Object { $_.FullName })

# kotlinc 2.0.21 cannot parse JDK 25 version string; prefer 17/21
$javaCandidates = @(
    'C:\Java\jdk17\bin\java.exe',
    'C:\Java\jdk21\bin\java.exe',
    "$env:JAVA_HOME\bin\java.exe",
    'java'
)
$javaExe = $javaCandidates | Where-Object { $_ -eq 'java' -or (Test-Path $_) } | Select-Object -First 1

Write-Host ("[check] java={0} sources={1} stubs={2} jars={3}" -f $javaExe, $sources.Count, $stubs.Count, (Get-ChildItem $check -Filter *.jar -File).Count)

# -cp feeds the compiler process; -classpath is the compile-time symbol path (stdlib, coroutines, okhttp shim)
$compilerArgs = @(
    '-cp', $jars,
    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
    '-classpath', $jars,
    '-nowarn', '-no-stdlib', '-no-reflect',
    '-jvm-target', '17',
    '-d', $outDir
) + $sources + $stubs

& $javaExe @compilerArgs 2>&1 | ForEach-Object { $_.ToString() } | Set-Content -Path $logPath -Encoding utf8

$lines = Get-Content $logPath
$errs = @($lines | Where-Object { $_ -match ': error: ' })
$stubErrs = @($errs | Where-Object { $_ -match '\.check\\stub\\' })
$appErrs = @($errs | Where-Object { $_ -match 'app\\src\\main\\java' })

Write-Output '================ ERRORS (in stub files) ================'
$stubErrs | ForEach-Object { Write-Output $_ }
Write-Output '================ ERRORS (in real sources) ================'
$appErrs | ForEach-Object { Write-Output $_ }
Write-Output '================ NON-ERROR OUTPUT ================'
$lines | Where-Object { $_ -notmatch ': (error|warning): ' } | Select-Object -First 40 | ForEach-Object { Write-Output $_ }
Write-Output '================ SUMMARY ================'
Write-Output ("errors total = {0} | stub = {1} | real source = {2}" -f $errs.Count, $stubErrs.Count, $appErrs.Count)
Write-Output ("log = {0}" -f $logPath)
