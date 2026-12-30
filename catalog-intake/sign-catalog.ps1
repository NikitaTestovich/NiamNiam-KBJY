#requires -Version 7.0
param([switch]$Initialize, [switch]$V2)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$folder = Join-Path $root '.android/catalog-signing'
$secret = Join-Path $folder 'private.dpapi'
$public = Join-Path $root 'android/app/src/main/assets/catalog-public-key.txt'
$catalog = Join-Path $root $(if ($V2) { 'catalog/public-catalog-v2.json' } else { 'catalog/public-catalog.json' })
$scope = [Security.Cryptography.DataProtectionScope]::CurrentUser
$rsa = [Security.Cryptography.RSA]::Create(3072)
try {
    if ($Initialize) {
        if ((Test-Path -LiteralPath $secret) -or (Test-Path -LiteralPath $public)) { throw 'Existing key. Initialization cancelled.' }
        [void][IO.Directory]::CreateDirectory($folder)
        $encrypted = [Security.Cryptography.ProtectedData]::Protect($rsa.ExportPkcs8PrivateKey(), $null, $scope)
        [IO.File]::WriteAllBytes($secret, $encrypted)
        [IO.File]::WriteAllText($public, [Convert]::ToBase64String($rsa.ExportSubjectPublicKeyInfo()))
    }
    $key = [Security.Cryptography.ProtectedData]::Unprotect([IO.File]::ReadAllBytes($secret), $null, $scope)
    $consumed = 0
    $rsa.ImportPkcs8PrivateKey($key, [ref]$consumed)
    if ([Convert]::ToBase64String($rsa.ExportSubjectPublicKeyInfo()) -cne [IO.File]::ReadAllText($public).Trim()) {
        throw 'Public key mismatch'
    }
    $bytes = [IO.File]::ReadAllBytes($catalog)
    if ($bytes.Length -gt 2000000) { throw 'Catalog too large' }
    $algorithm = [Security.Cryptography.HashAlgorithmName]::SHA256
    $padding = [Security.Cryptography.RSASignaturePadding]::Pkcs1
    $signature = $rsa.SignData($bytes, $algorithm, $padding)
    if (!$rsa.VerifyData($bytes, $signature, $algorithm, $padding)) { throw 'Verification failed' }
    [IO.File]::WriteAllText("$catalog.sig", [Convert]::ToBase64String($signature))
    Write-Output 'Catalog signed and verified locally.'
} finally { $rsa.Dispose() }
