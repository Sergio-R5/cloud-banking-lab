param([string]$BaseUrl = 'http://localhost:8080', [int]$Solicitudes = 20)
$ErrorActionPreference = 'Stop'
if ($Solicitudes -lt 11) { throw 'Solicitudes debe ser al menos 11.' }
function Crear-Cuenta($nombre, $saldo) {
    $json = @{ titular = $nombre; saldoInicial = $saldo } | ConvertTo-Json -Compress
    Invoke-RestMethod -Method Post -Uri "$BaseUrl/cuentas" -ContentType 'application/json' -Body $json
}
# Crea cuentas ficticias nuevas: no modifica cuentas existentes. No ejecutar en producción.
$origen = Crear-Cuenta 'Concurrencia origen' 1000
$destino = Crear-Cuenta 'Concurrencia destino' 0
$inicio = [DateTime]::UtcNow.AddSeconds(10)
Write-Host "Cuentas de prueba: origen=$($origen.id), destino=$($destino.id). Inicio UTC: $inicio"
$jobs = for ($i = 0; $i -lt $Solicitudes; $i++) {
    Start-Job -ArgumentList $BaseUrl, $origen.id, $destino.id, $inicio -ScriptBlock {
        param($url, $a, $b, $start)
        while ([DateTime]::UtcNow -lt $start) { Start-Sleep -Milliseconds 20 }
        $body = @{ cuentaOrigen = $a; cuentaDestino = $b; monto = 100 } | ConvertTo-Json -Compress
        try {
            $respuesta = Invoke-RestMethod -Method Post -Uri "$url/transferencias" -ContentType 'application/json' -Headers @{ 'Idempotency-Key' = [guid]::NewGuid().ToString() } -Body $body -TimeoutSec 60
            [pscustomobject]@{ Estado = $respuesta.estado; Error = '' }
        } catch {
            $status = 0
            if ($_.Exception.Response) { $status = [int]$_.Exception.Response.StatusCode }
            [pscustomobject]@{ Estado = if ($status -eq 422) { 'RECHAZADA_HTTP_422' } else { 'ERROR' }; Error = $_.Exception.Message }
        }
    }
}
try {
    $jobs | Wait-Job | Out-Null
    $resultados = @($jobs | Receive-Job)
} finally { $jobs | Remove-Job -Force }
$resultados | Group-Object Estado | Select-Object Name, Count | Format-Table | Out-Host
$a = Invoke-RestMethod "$BaseUrl/cuentas/$($origen.id)/saldo"
$b = Invoke-RestMethod "$BaseUrl/cuentas/$($destino.id)/saldo"
$movimientos = Invoke-RestMethod "$BaseUrl/cuentas/$($origen.id)/movimientos"
$debitos = @($movimientos | Where-Object { $_.tipo -eq 'DEBITO' })
$total = [decimal]$a.saldo + [decimal]$b.saldo
Write-Host "Saldos: origen=$($a.saldo), destino=$($b.saldo), suma=$total; débitos=$($debitos.Count)"
if ($resultados.Count -ne $Solicitudes -or @($resultados | Where-Object { $_.Estado -notin @('COMPLETADA','RECHAZADA_HTTP_422') }).Count -gt 0 -or @($resultados | Where-Object Estado -eq 'COMPLETADA').Count -ne 10 -or $debitos.Count -ne 10 -or [decimal]$a.saldo -ne 0 -or [decimal]$b.saldo -ne 1000 -or $total -ne 1000) {
    $resultados | Where-Object Error | Format-List | Out-Host
    throw 'FALLO: hubo errores, estados no finales o la cuadratura no coincide. Revisar sagas antes de repetir.'
}
Write-Host 'OK: 10 transferencias completadas, saldo no negativo y dinero conservado.'
