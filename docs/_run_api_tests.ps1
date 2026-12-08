$ErrorActionPreference = 'Continue'
$base = 'http://localhost:8080/GestionSeries'
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$results = New-Object System.Collections.Generic.List[object]

function Add-Result($name, $ok, $detail) {
    $results.Add([pscustomobject]@{ Test = $name; OK = [bool]$ok; Detail = "$detail" }) | Out-Null
    $tag = if ($ok) { 'OK' } else { 'FAIL' }
    Write-Host "[$tag] $name :: $detail"
}

function Get-StatusCode($ex) {
    try { return [int]$ex.Exception.Response.StatusCode } catch { return $null }
}

function Get-ErrorBody($ex) {
    try {
        $stream = $ex.Exception.Response.GetResponseStream()
        $reader = New-Object System.IO.StreamReader($stream)
        return $reader.ReadToEnd()
    } catch {
        return ''
    }
}

# 1 GET all
try {
    $r = Invoke-WebRequest -Uri "$base/api/serie/all" -UseBasicParsing -TimeoutSec 30
    Add-Result 'GET /api/serie/all' ($r.StatusCode -eq 200) "status=$($r.StatusCode)"
} catch {
    Add-Result 'GET /api/serie/all' $false $_.Exception.Message
}

# 2 login admin
$tokenAdmin = $null
try {
    $r = Invoke-WebRequest -Uri "$base/api/auth/login" -Method POST -Body 'user=admin&pwd=admin' -ContentType 'application/x-www-form-urlencoded' -UseBasicParsing -TimeoutSec 30
    $tokenAdmin = ($r.Content).Trim().Trim('"')
    Add-Result 'POST login admin' (($r.StatusCode -eq 200) -and ($tokenAdmin.Length -gt 20)) "tokenLen=$($tokenAdmin.Length)"
} catch {
    Add-Result 'POST login admin' $false "status=$(Get-StatusCode $_) $($_.Exception.Message)"
}

# 3 add serie admin
$serieName = 'TestAPI_' + (Get-Date -Format 'HHmmss')
$serieId = $null
try {
    if (-not $tokenAdmin) { throw 'missing token' }
    $body = "nom=$serieName&token=$([uri]::EscapeDataString($tokenAdmin))"
    $r = Invoke-WebRequest -Uri "$base/api/serie/add" -Method POST -Body $body -ContentType 'application/x-www-form-urlencoded' -UseBasicParsing -TimeoutSec 30
    if ($r.Content -match '"id"\s*:\s*(\d+)') { $serieId = [int]$Matches[1] }
    Add-Result 'POST serie/add admin' ((($r.StatusCode -eq 201) -or ($r.StatusCode -eq 200)) -and ($serieId -gt 0)) "status=$($r.StatusCode) id=$serieId"
} catch {
    Add-Result 'POST serie/add admin' $false "status=$(Get-StatusCode $_) body=$(Get-ErrorBody $_) msg=$($_.Exception.Message)"
}

# 4 visible in list
try {
    $r = Invoke-WebRequest -Uri "$base/api/serie/all" -UseBasicParsing -TimeoutSec 30
    Add-Result 'Serie appears in GET all' ($r.Content.Contains($serieName)) "name=$serieName"
} catch {
    Add-Result 'Serie appears in GET all' $false $_.Exception.Message
}

# 5 PUT serie/update
try {
    if (-not $tokenAdmin -or -not $serieId) { throw 'missing token or serieId' }
    $newName = $serieName + '_upd'
    $body = "id=$serieId&nom=$newName&token=$([uri]::EscapeDataString($tokenAdmin))"
    $r = Invoke-WebRequest -Uri "$base/api/serie/update" -Method PUT -Body $body -ContentType 'application/x-www-form-urlencoded' -UseBasicParsing -TimeoutSec 30
    Add-Result 'PUT serie/update' (($r.StatusCode -eq 200) -and $r.Content.Contains($newName)) "status=$($r.StatusCode)"
    $serieName = $newName
} catch {
    Add-Result 'PUT serie/update' $false "status=$(Get-StatusCode $_) body=$(Get-ErrorBody $_)"
}

# 6 POST saison/add with real id
$saisonId = $null
try {
    if (-not $tokenAdmin -or -not $serieId) { throw 'missing token or serieId' }
    $body = "serieId=$serieId&nom=SaisonTest&numero=1&token=$([uri]::EscapeDataString($tokenAdmin))"
    $r = Invoke-WebRequest -Uri "$base/api/saison/add" -Method POST -Body $body -ContentType 'application/x-www-form-urlencoded' -UseBasicParsing -TimeoutSec 30
    if ($r.Content -match '"id"\s*:\s*(\d+)') { $saisonId = [int]$Matches[1] }
    Add-Result 'POST saison/add id>0' (($r.StatusCode -eq 201) -and ($saisonId -gt 0)) "status=$($r.StatusCode) id=$saisonId body=$($r.Content)"
} catch {
    Add-Result 'POST saison/add id>0' $false "status=$(Get-StatusCode $_) body=$(Get-ErrorBody $_)"
}

# 7 episode/add without numero => 400 (PDF p.20)
try {
    if (-not $tokenAdmin -or -not $saisonId) { throw 'missing token or saisonId' }
    $body = "saisonId=$saisonId&titre=EpSansNumero&token=$([uri]::EscapeDataString($tokenAdmin))"
    $r = Invoke-WebRequest -Uri "$base/api/episode/add" -Method POST -Body $body -ContentType 'application/x-www-form-urlencoded' -UseBasicParsing -TimeoutSec 30
    Add-Result 'POST episode/add sans numero => 400' $false "got $($r.StatusCode)"
} catch {
    $code = Get-StatusCode $_
    Add-Result 'POST episode/add sans numero => 400' ($code -eq 400) "status=$code"
}

# 8 episode/add with numero => 201 + id
$episodeId = $null
try {
    if (-not $tokenAdmin -or -not $saisonId) { throw 'missing token or saisonId' }
    $body = "saisonId=$saisonId&titre=EpTest&numero=1&token=$([uri]::EscapeDataString($tokenAdmin))"
    $r = Invoke-WebRequest -Uri "$base/api/episode/add" -Method POST -Body $body -ContentType 'application/x-www-form-urlencoded' -UseBasicParsing -TimeoutSec 30
    if ($r.Content -match '"id"\s*:\s*(\d+)') { $episodeId = [int]$Matches[1] }
    Add-Result 'POST episode/add avec numero' (($r.StatusCode -eq 201) -and ($episodeId -gt 0)) "status=$($r.StatusCode) id=$episodeId"
} catch {
    Add-Result 'POST episode/add avec numero' $false "status=$(Get-StatusCode $_) body=$(Get-ErrorBody $_)"
}

# 9 GET episode/{id}
try {
    if (-not $episodeId) { throw 'missing episodeId' }
    $r = Invoke-WebRequest -Uri "$base/api/episode/$episodeId" -UseBasicParsing -TimeoutSec 30
    Add-Result 'GET episode/{id}' (($r.StatusCode -eq 200) -and $r.Content.Contains('EpTest')) "status=$($r.StatusCode)"
} catch {
    Add-Result 'GET episode/{id}' $false "status=$(Get-StatusCode $_)"
}

# 10 login user
$tokenUser = $null
try {
    $r = Invoke-WebRequest -Uri "$base/api/auth/login" -Method POST -Body 'user=user&pwd=user' -ContentType 'application/x-www-form-urlencoded' -UseBasicParsing -TimeoutSec 30
    $tokenUser = ($r.Content).Trim().Trim('"')
    Add-Result 'POST login user' (($r.StatusCode -eq 200) -and ($tokenUser.Length -gt 20)) "tokenLen=$($tokenUser.Length)"
} catch {
    Add-Result 'POST login user' $false "status=$(Get-StatusCode $_)"
}

# 11 user forbidden
try {
    if (-not $tokenUser) { throw 'missing user token' }
    $body = "nom=HackUser&token=$([uri]::EscapeDataString($tokenUser))"
    $r = Invoke-WebRequest -Uri "$base/api/serie/add" -Method POST -Body $body -ContentType 'application/x-www-form-urlencoded' -UseBasicParsing -TimeoutSec 30
    Add-Result 'POST add as user expect 403' $false "got $($r.StatusCode)"
} catch {
    $code = Get-StatusCode $_
    Add-Result 'POST add as user expect 403' ($code -eq 403) "status=$code"
}

# 12 UI
try {
    $r = Invoke-WebRequest -Uri "$base/liste" -UseBasicParsing -TimeoutSec 30
    Add-Result 'GET /liste UI' ($r.StatusCode -eq 200) "status=$($r.StatusCode) len=$($r.RawContentLength)"
} catch {
    Add-Result 'GET /liste UI' $false $_.Exception.Message
}

# 13 bad password
try {
    $r = Invoke-WebRequest -Uri "$base/api/auth/login" -Method POST -Body 'user=admin&pwd=wrong' -ContentType 'application/x-www-form-urlencoded' -UseBasicParsing -TimeoutSec 30
    Add-Result 'login bad password expect 400' $false "got $($r.StatusCode)"
} catch {
    $code = Get-StatusCode $_
    Add-Result 'login bad password expect 400' ($code -eq 400) "status=$code"
}

# 14 cleanup DELETE serie (cascade)
try {
    if (-not $tokenAdmin -or -not $serieId) { throw 'missing token or serieId' }
    $r = Invoke-WebRequest -Uri "$base/api/serie/delete/$serieId`?token=$([uri]::EscapeDataString($tokenAdmin))" -Method DELETE -UseBasicParsing -TimeoutSec 30
    Add-Result 'DELETE serie/delete/{id}' ($r.StatusCode -eq 200) "status=$($r.StatusCode)"
} catch {
    Add-Result 'DELETE serie/delete/{id}' $false "status=$(Get-StatusCode $_) body=$(Get-ErrorBody $_)"
}

$pass = @($results | Where-Object OK).Count
$total = $results.Count
Write-Host "SUMMARY $pass/$total"
$results | Format-Table -AutoSize
$out = Join-Path $scriptDir 'test_results.json'
$results | ConvertTo-Json | Set-Content -Encoding utf8 $out
Write-Host "Wrote $out"
