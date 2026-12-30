 [CmdletBinding()]
param(
    [string]$Version = '1.6.0',
    [string]$JdkHome = $env:JAVA_HOME,
    [switch]$SkipTests
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$ProjectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$DistRoot = Join-Path $ProjectRoot 'dist'
$AppName = 'FlomPump'
$MainClass = 'lab.flom.control.DesktopApp'
$AppVersion = $Version

function Require-File([string]$Path, [string]$Description) {
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) { throw "Missing $Description`: $Path" }
}
function Quote-Arg([string]$Value) { return '"' + $Value.Replace('"','\"') + '"' }

if ([string]::IsNullOrWhiteSpace($JdkHome)) { throw 'Set JAVA_HOME to a JDK 17+ x64 installation or pass -JdkHome.' }
$JdkHome = (Resolve-Path -LiteralPath $JdkHome).Path
$Javac = Join-Path $JdkHome 'bin/javac.exe'
$Jpackage = Join-Path $JdkHome 'bin/jpackage.exe'
$Jlink = Join-Path $JdkHome 'bin/jlink.exe'
foreach ($tool in @($Javac,$Jpackage,$Jlink)) { Require-File $tool 'JDK tool' }
$verText = (& (Join-Path $JdkHome 'bin/java.exe') -version 2>&1 | Out-String)
if ($verText -notmatch 'version "(?<v>\d+)') { throw "Cannot determine JDK version: $verText" }
if ([int]$Matches.v -lt 17) { throw "JDK 17 or newer required; found $($Matches.v)." }
if ([Environment]::Is64BitOperatingSystem -eq $false) { throw 'Windows x64 is required.' }

# jpackage and javac on Windows mishandle some non-ASCII workspace paths. Build in a short ASCII temp path.
$work = Join-Path ([IO.Path]::GetTempPath()) ('flom-build-' + [guid]::NewGuid().ToString('N'))
$classes = Join-Path $work 'classes'; $testClasses = Join-Path $work 'test-classes'
$inputDir = Join-Path $work 'input'; $runtime = Join-Path $work 'runtime'; $imageOut = Join-Path $work 'image'
New-Item -ItemType Directory -Force -Path $classes,$testClasses,$inputDir | Out-Null
try {
    foreach ($folder in @('src','test','lib','assets')) {
        Copy-Item -LiteralPath (Join-Path $ProjectRoot $folder) -Destination $work -Recurse
    }
    $srcRoot = Join-Path $work 'src'
    if (-not (Test-Path $srcRoot)) { throw "Source directory not found: $srcRoot" }
    $sources = @(Get-ChildItem -LiteralPath $srcRoot -Filter '*.java' -File -Recurse | ForEach-Object FullName)
    if (-not $sources.Count) { throw 'No Java source files found under src/.' }
    $jars = @(Get-ChildItem (Join-Path $work 'lib') -Filter '*.jar' -File -ErrorAction SilentlyContinue | ForEach-Object FullName)
    $cp = if ($jars.Count) { $jars -join ';' } else { '.' }
    $args = @('-encoding','UTF-8','-source','17','-target','17','-classpath',$cp,'-d',$classes) + $sources
    & $Javac @args
    if ($LASTEXITCODE -ne 0) { throw "Application compilation failed ($LASTEXITCODE)." }
    foreach ($jar in $jars) { Copy-Item -LiteralPath $jar -Destination $inputDir }

    if (-not $SkipTests) {
        $testRoot = Join-Path $work 'test'
        if (Test-Path $testRoot) {
            $testSources = @(Get-ChildItem -LiteralPath $testRoot -Filter '*.java' -File -Recurse | ForEach-Object FullName)
            if ($testSources.Count) {
                & $Javac -encoding UTF-8 -source 17 -target 17 -classpath ($classes + ';' + $cp) -d $testClasses @testSources
                if ($LASTEXITCODE -ne 0) { throw "Test compilation failed ($LASTEXITCODE)." }
                foreach ($name in @('ProtocolCheck','ProgramCheck','RecipeCheck','FlowHistoryCheck','DesktopCheck')) {
                    $candidate = Get-ChildItem $testClasses -Filter ($name + '.class') -File -Recurse | Select-Object -First 1
                    if (-not $candidate) { continue }
                    $fqcn = ($candidate.FullName.Substring($testClasses.Length + 1) -replace '\.class$','' -replace '[\\/]', '.')
                    if ($name -eq 'DesktopCheck' -and -not (Select-String -Path $testSources -Pattern 'static\s+void\s+main\s*\(' -Quiet)) { continue }
                    $javaArgs = @('-Djava.awt.headless=true','-classpath',($testClasses + ';' + $classes + ';' + $cp),$fqcn)
                    & (Join-Path $JdkHome 'bin/java.exe') @javaArgs
                    if ($LASTEXITCODE -ne 0) { throw "$name failed ($LASTEXITCODE)." }
                }
            }
        }
    }

    $moduleList = 'java.base,java.desktop,java.logging,jdk.unsupported,jdk.charsets,jdk.crypto.ec'
    & $Jlink --add-modules $moduleList --strip-debug --no-header-files --no-man-pages --compress=2 --output $runtime
    if ($LASTEXITCODE -ne 0) { throw "jlink failed ($LASTEXITCODE)." }
    $manifest = Join-Path $work 'manifest.txt'
    @("Manifest-Version: 1.0", "Main-Class: $MainClass", '') | Set-Content -Encoding ASCII $manifest
    $jar = Join-Path $inputDir 'FlomPump.jar'
    & (Join-Path $JdkHome 'bin/jar.exe') --create --file $jar --manifest $manifest -C $classes .
    if ($LASTEXITCODE -ne 0) { throw 'Could not create application jar.' }
    Require-File (Join-Path $ProjectRoot 'README.md') 'README.md'
    Require-File (Join-Path $ProjectRoot 'LICENSE') 'LICENSE'
    $icon = Join-Path $work 'assets/flom.ico'; Require-File $icon 'application icon'
    & $Jpackage --type app-image --name $AppName --app-version $AppVersion --input $inputDir --main-jar 'FlomPump.jar' --main-class $MainClass --runtime-image $runtime --icon $icon --dest $imageOut --vendor 'FLOM Pump'
    if ($LASTEXITCODE -ne 0) { throw "jpackage failed ($LASTEXITCODE)." }
    $image = Join-Path $imageOut $AppName
    Copy-Item (Join-Path $ProjectRoot 'README.md') $image
    Copy-Item (Join-Path $ProjectRoot 'LICENSE') $image
    $licenses = Join-Path $ProjectRoot 'licenses'
    if (Test-Path $licenses) { Copy-Item $licenses (Join-Path $image 'licenses') -Recurse }
    $extra = Join-Path $ProjectRoot 'lib'
    if (Test-Path $extra) { Get-ChildItem $extra -File | Where-Object { $_.Extension -ne '.jar' } | Copy-Item -Destination $image }
    # Preserve the JDK's bundled legal notices alongside the jlink runtime.
    if (-not (Test-Path (Join-Path $image 'runtime/legal/java.base/LICENSE'))) { throw 'Runtime license missing' }
    New-Item -ItemType Directory -Force -Path $DistRoot | Out-Null
    $final = Join-Path $DistRoot $AppName
    if (Test-Path $final) {
        if ((Resolve-Path -LiteralPath $final).Path -ne [IO.Path]::GetFullPath((Join-Path $ProjectRoot 'dist/FlomPump'))) { throw 'Invalid image path' }
        if (-not (Test-Path (Join-Path $final 'app/FlomPump.jar'))) { throw 'Not a prior FlomPump image' }
        Remove-Item -LiteralPath $final -Recurse -Force
    }
    Move-Item -LiteralPath $image -Destination $final
    $zip = Join-Path $DistRoot "FLOM-Pump-Windows-x64-$AppVersion.zip"
    if (Test-Path $zip) { Remove-Item -LiteralPath $zip -Force }
    Compress-Archive -Path (Join-Path $DistRoot $AppName) -DestinationPath $zip -CompressionLevel Optimal
    Write-Host "App image: $(Join-Path $final 'FlomPump.exe')"
    Write-Host "Portable ZIP: $zip"
}
finally {
    if ((Test-Path $work) -and (Split-Path $work -Leaf) -match '^flom-build-[a-f0-9]{32}$' -and
        (Resolve-Path -LiteralPath $work).Path -eq [IO.Path]::GetFullPath($work)) {
        Remove-Item -LiteralPath $work -Recurse -Force
    }
}
