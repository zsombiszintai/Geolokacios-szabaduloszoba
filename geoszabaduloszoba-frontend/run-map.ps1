$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
$previousLive = $env:CITYSCAPE_LIVE
try {
    $env:CITYSCAPE_LIVE = '1'
    $secret = Read-Host 'CityScape jelszo' -AsSecureString
    $env:CITYSCAPE_PASSWORD = [System.Net.NetworkCredential]::new('', $secret).Password
    if (!$env:CITYSCAPE_PASSWORD) { throw 'A jelszo nem lehet ures.' }
    & .\node_modules\.bin\playwright.cmd test tests/map.spec.ts --headed --reporter=list
    exit $LASTEXITCODE
} finally {
    $env:CITYSCAPE_PASSWORD = $null
    $env:CITYSCAPE_LIVE = $previousLive
    Pop-Location
}
