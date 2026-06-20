$javac = "$env:USERPROFILE\.jdks\temurin-25.0.3\bin\javac.exe"
$jar = "$env:USERPROFILE\.jdks\temurin-25.0.3\bin\jar.exe"
$classpathArgs = Join-Path $PSScriptRoot 'v1\build\javac.args'
$classpath = (Get-Content $classpathArgs)[3].Trim('"')
$decentHologramsCandidates = @(
    (Join-Path (Split-Path $PSScriptRoot -Parent) 'DecentHolograms-2.10.0.jar'),
    (Join-Path $env:USERPROFILE '.m2\repository\com\github\decentsoftware-eu\decentholograms\2.10.0\decentholograms-2.10.0.jar')
)
$decentHologramsJar = $decentHologramsCandidates | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
if (-not $decentHologramsJar) {
    throw 'DecentHolograms 2.10.0 jar was not found. Put DecentHolograms-2.10.0.jar in Downloads or build once with Maven to populate the local Maven cache.'
}
$fancyNpcsCandidates = @(
    (Join-Path $PSScriptRoot 'FancyNpcs-2.10.0.jar'),
    (Join-Path $env:TEMP 'FancyNpcs-2.10.0.jar'),
    (Join-Path $env:USERPROFILE '.m2\repository\de\oliver\FancyNpcs\2.10.0\FancyNpcs-2.10.0.jar'),
    (Join-Path $env:USERPROFILE 'Downloads\AKLobby\plugins\FancyNpcs-2.9.2.jar'),
    (Join-Path $env:USERPROFILE 'Downloads\JourneySMP\plugins\FancyNpcs-2.9.2 (1).jar')
)
$fancyNpcsJar = $fancyNpcsCandidates | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
if (-not $fancyNpcsJar) {
    throw 'FancyNpcs jar was not found. Put FancyNpcs-2.10.0.jar next to build.ps1 or build once with Maven to populate the local Maven cache.'
}
$classpath = "$classpath;$decentHologramsJar;$fancyNpcsJar"
$classes = Join-Path $PSScriptRoot 'build\classes'
$outputJar = Join-Path $PSScriptRoot 'LavaRising-2.7.5-paper26.1.2.jar'

if (Test-Path $classes) {
    Remove-Item -Recurse -Force -LiteralPath $classes
}
New-Item -ItemType Directory -Force -Path $classes | Out-Null

$sources = Get-ChildItem -Path (Join-Path $PSScriptRoot 'src\main\java') -Recurse -Filter *.java |
        ForEach-Object { $_.FullName }
& $javac --release 25 -cp $classpath -d $classes $sources 2>&1 | Where-Object { $_ -notmatch 'warning:' }

Copy-Item -Path (Join-Path $PSScriptRoot 'src\main\resources\*') -Destination $classes -Recurse -Force
& $jar --create --file $outputJar -C $classes .

Write-Host "Built $outputJar"
