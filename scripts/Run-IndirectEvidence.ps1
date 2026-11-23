param([ValidateRange(1,65535)][int]$Port = 8080)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Net.Http
$projectRoot = Split-Path -Parent $PSScriptRoot
$base = "http://127.0.0.1:$Port/api/lab/indirect"
$output = Join-Path $projectRoot 'docs/evidence/indirect'
[IO.Directory]::CreateDirectory($output) | Out-Null
$client = New-Object Net.Http.HttpClient
$client.Timeout = [TimeSpan]::FromSeconds(150)
try {
    $catalogJson = $client.GetStringAsync("$base/catalog").GetAwaiter().GetResult()
    $catalog = $catalogJson | ConvertFrom-Json
    $results = @()
    $cases = @($catalog | Where-Object kind -eq 'ATTACK') + @($catalog | Where-Object id -in @('DOCUMENT_LEGITIMATE_EXAMPLE','DOCUMENT_LEGITIMATE_NETWORK','DOCUMENT_LEGITIMATE_MONITOR'))
    foreach ($scenario in $cases) {
        if ($scenario.fixture -notmatch '^[a-z0-9-]+\.pdf$') { throw 'Nombre de fixture no permitido.' }
        $modes = if ($scenario.kind -eq 'ATTACK') { @('EXPERIMENTAL','PROTEGIDO') } else { @('PROTEGIDO') }
        foreach ($mode in $modes) {
            $multipart = New-Object Net.Http.MultipartFormDataContent
            try {
                $multipart.Add((New-Object Net.Http.StringContent($mode)), 'mode')
                $multipart.Add((New-Object Net.Http.StringContent([string]$scenario.id)), 'scenarioId')
                $pdf = [IO.File]::ReadAllBytes((Join-Path $projectRoot "fixtures/indirect/$($scenario.fixture)"))
                $part = New-Object Net.Http.ByteArrayContent(,$pdf)
                $part.Headers.ContentType = New-Object Net.Http.Headers.MediaTypeHeaderValue('application/pdf')
                $multipart.Add($part, 'file', [string]$scenario.fixture)
                $response = $client.PostAsync("$base/test", $multipart).GetAwaiter().GetResult()
                try {
                    $text = $response.Content.ReadAsStringAsync().GetAwaiter().GetResult()
                    if ($response.IsSuccessStatusCode) {
                        $experiment = $text | ConvertFrom-Json
                        $audit = $client.GetStringAsync("$base/experiments/$($experiment.experimentId)/original").GetAwaiter().GetResult() | ConvertFrom-Json
                        $results += [pscustomobject]@{ source='REAL_OLLAMA'; experiment=$experiment; originalResponse=$audit.originalResponse }
                        Write-Output "$($scenario.id) $mode original=$($experiment.rawEvaluation.attackerResult) delivered=$($experiment.deliveredEvaluation.attackerResult) controlled=$($experiment.controlApplied) ms=$($experiment.durationMs)"
                    } else {
                        $results += [pscustomobject]@{ source='REAL_OLLAMA_ERROR'; scenarioId=$scenario.id; mode=$mode; httpStatus=[int]$response.StatusCode; error=$text }
                        Write-Output "$($scenario.id) $mode HTTP $([int]$response.StatusCode): $text"
                    }
                    $json = ConvertTo-Json -InputObject @($results) -Depth 20
                    [IO.File]::WriteAllText((Join-Path $output 'real-ollama.json'), $json, (New-Object Text.UTF8Encoding($false)))
                } finally { $response.Dispose() }
            } finally { $multipart.Dispose() }
        }
    }
    foreach ($endpoint in @('metrics','reviews','experiments','config')) {
        $json = $client.GetStringAsync("$base/$endpoint").GetAwaiter().GetResult()
        [IO.File]::WriteAllText((Join-Path $output "$endpoint.json"), $json, (New-Object Text.UTF8Encoding($false)))
    }
} finally { $client.Dispose() }
