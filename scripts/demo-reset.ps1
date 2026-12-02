<#
.SYNOPSIS
    Restores the Credi demo database (seed data or a saved step) through the demo API.

.DESCRIPTION
    Plan B for the presenter console: run it from any terminal when the browser is not at hand.
    Without -Paso it restores the original seed data ("Reiniciar demo").
    With -Paso N it restores the restore point saved when the console entered step N.
    The demo key is read from $env:CREDI_DEMO_KEY or asked interactively; it is never stored.

.EXAMPLE
    .\demo-reset.ps1
.EXAMPLE
    .\demo-reset.ps1 -Paso 7
.EXAMPLE
    .\demo-reset.ps1 -BaseUrl http://localhost:8080 -Estado
#>
[CmdletBinding()]
param(
    [string]$BaseUrl = 'https://credi-backend-5fir.onrender.com',
    [int]$Paso = -1,
    [switch]$Estado
)

$ErrorActionPreference = 'Stop'

$key = $env:CREDI_DEMO_KEY
if ([string]::IsNullOrWhiteSpace($key)) {
    $secure = Read-Host -Prompt 'Clave demo' -AsSecureString
    $key = [System.Net.NetworkCredential]::new('', $secure).Password
}
$headers = @{ 'X-Demo-Key' = $key }
$api = $BaseUrl.TrimEnd('/') + '/api/demo'

function Show-Status($status) {
    $counts = $status.counts
    Write-Host ("Fecha del sistema: {0} | clientes {1} | compras {2} | pagos {3}" -f `
        $status.systemDate, $counts.clients, $counts.purchases, $counts.payments)
    $points = ($status.checkpoints | ForEach-Object { $_.name }) -join ', '
    Write-Host ("Puntos guardados: {0}" -f $(if ($points) { $points } else { '(ninguno)' }))
}

try {
    Write-Host "Conectando con $BaseUrl (Render puede tardar hasta 1 minuto en despertar)..."
    Invoke-RestMethod -Uri ($BaseUrl.TrimEnd('/') + '/api/health') -TimeoutSec 120 | Out-Null

    if ($Estado) {
        Show-Status (Invoke-RestMethod -Uri "$api/status" -Headers $headers -TimeoutSec 60)
        return
    }

    if ($Paso -ge 0) {
        $result = Invoke-RestMethod -Method Post -Uri "$api/checkpoints/paso-$Paso/restore" -Headers $headers -TimeoutSec 120
    } else {
        $result = Invoke-RestMethod -Method Post -Uri "$api/reset" -Headers $headers -TimeoutSec 120
    }
    Write-Host ("Base restaurada a '{0}'." -f $result.restored) -ForegroundColor Green
    if ($result.removedCheckpoints.Count -gt 0) {
        Write-Host ("Puntos posteriores eliminados: {0}" -f ($result.removedCheckpoints -join ', '))
    }
    Show-Status $result.status
    Write-Host 'Recarga la app (F5) en el navegador.'
} catch {
    $response = $_.Exception.Response
    if ($null -ne $response) {
        Write-Host ("Error HTTP {0}: {1}" -f [int]$response.StatusCode, $_.ErrorDetails.Message) -ForegroundColor Red
    } else {
        Write-Host ("Error: {0}" -f $_.Exception.Message) -ForegroundColor Red
    }
    exit 1
} finally {
    $key = $null
}
