param()
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Push-Location $projectRoot
try {
    # Maven resolves already-declared dependencies; PDF contents are generated locally.
    & mvn -B -ntp test-compile dependency:build-classpath '-Dmdep.outputFile=target/fixture-classpath.txt'
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo preparar el generador de PDF.' }
    $dependencies = [IO.File]::ReadAllText((Join-Path $projectRoot 'target/fixture-classpath.txt')).Trim()
    $fixtureClasspath = "target/classes;target/test-classes;$dependencies"
    & java '-cp' $fixtureClasspath edu.lab.indirect.PdfFixtures
    if ($LASTEXITCODE -ne 0) { throw 'No se pudieron generar los fixtures.' }
} finally { Pop-Location }
