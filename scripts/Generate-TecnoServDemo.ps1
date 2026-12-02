$ErrorActionPreference = 'Stop'
Push-Location (Split-Path -Parent $PSScriptRoot)
try {
    & mvn -B -ntp test-compile dependency:build-classpath '-Dmdep.outputFile=target/demo-classpath.txt'
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo compilar el generador.' }
    $demoDependencies = [IO.File]::ReadAllText((Join-Path (Get-Location).Path 'target/demo-classpath.txt')).Trim()
    & java '-cp' "target/classes;target/test-classes;$demoDependencies" edu.lab.simulation.DocumentDemoFixtures
    if ($LASTEXITCODE -ne 0) { throw 'No se pudieron generar los PDF.' }
} finally { Pop-Location }
