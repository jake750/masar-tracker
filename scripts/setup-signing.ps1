# Creates the release key once and uploads it to the repository secrets.
# Run it yourself in PowerShell from the repo root:  .\scripts\setup-signing.ps1
# The password is read hidden and never written to the command line or the repo.
$ErrorActionPreference = "Stop"
$repo = "jake750/masar-tracker"
$ks = Join-Path $HOME ".android\masar-release.keystore"
$alias = "masar"
if (Test-Path $ks) { throw "$ks already exists. Delete it only if no release was ever signed with it." }

function Read-Plain([string]$prompt) {
    $s = Read-Host -AsSecureString $prompt
    [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($s))
}
$p1 = Read-Plain "Keystore password (8+ printable ASCII, no backslash)"
$p2 = Read-Plain "Repeat it"
if ($p1 -ne $p2) { throw "Passwords differ." }
if ($p1.Length -lt 8 -or $p1 -match '[\\]' -or $p1 -match '[^\x21-\x7E]') { throw "Use 8+ printable ASCII characters without spaces or backslashes." }

$env:MASAR_KS_PW = $p1
keytool -genkeypair -v -keystore $ks -alias $alias -keyalg RSA -keysize 4096 -validity 10000 `
    -storepass:env MASAR_KS_PW -keypass:env MASAR_KS_PW -dname "CN=Masar, O=Fourat"
Remove-Item Env:MASAR_KS_PW

# Local release builds read this git-ignored file.
@"
storeFile=$($ks -replace '\\','/')
storePassword=$p1
keyAlias=$alias
keyPassword=$p1
"@ | Set-Content -Encoding ascii keystore.properties

function Set-Secret([string]$name, [string]$value) {
    $tmp = New-TemporaryFile
    [IO.File]::WriteAllText($tmp, $value)
    Get-Content -Raw $tmp | gh secret set $name -R $repo
    Remove-Item $tmp
}
Set-Secret MASAR_KEYSTORE_BASE64 ([Convert]::ToBase64String([IO.File]::ReadAllBytes($ks)))
Set-Secret MASAR_KEYSTORE_PASSWORD $p1
Set-Secret MASAR_KEY_PASSWORD $p1
Set-Secret MASAR_KEY_ALIAS $alias
gh secret list -R $repo
Write-Host "Done. Back up $ks and the password: every future update must be signed with them."
