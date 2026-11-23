param()
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Push-Location $projectRoot
try {
    & mvn -B -ntp test-compile dependency:build-classpath '-Dmdep.outputFile=target/fixture-classpath.txt'
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo preparar el evaluador offline.' }
    $dependencies = [IO.File]::ReadAllText((Join-Path $projectRoot 'target/fixture-classpath.txt')).Trim()
    & java '-cp' "target/classes;target/test-classes;$dependencies" edu.lab.indirect.ReevaluateIndirectEvidence
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo reevaluar la evidencia.' }
} finally { Pop-Location }
