# Optional helper: downloads a portable JDK 21 and Maven into .tools/ (git-ignored) for machines without them.
$ErrorActionPreference = 'Stop'
$tools = Join-Path $PSScriptRoot '..\.tools'
New-Item -ItemType Directory -Force $tools | Out-Null
Set-Location $tools
if (-not (Get-ChildItem -Directory -Filter 'jdk-21*' -ErrorAction SilentlyContinue)) {
    Invoke-WebRequest -UseBasicParsing 'https://api.adoptium.net/v3/binary/latest/21/ga/windows/x64/jdk/hotspot/normal/eclipse' -OutFile jdk.zip
    Expand-Archive jdk.zip . -Force; Remove-Item jdk.zip
}
if (-not (Test-Path 'apache-maven-3.9.9')) {
    Invoke-WebRequest -UseBasicParsing 'https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.9.9/apache-maven-3.9.9-bin.zip' -OutFile mvn.zip
    Expand-Archive mvn.zip . -Force; Remove-Item mvn.zip
}
Get-ChildItem -Directory | Select-Object -ExpandProperty Name
