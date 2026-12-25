# Installs Microsoft's AD LDS (the LDAP part of Active Directory, without a domain) on a Windows
# runner and creates an empty instance for SmartLdapAdLdsTest. The account of the tests gets a
# random password. Its address and its account go to the next steps in the ADLDS_* variables.
$ErrorActionPreference = 'Stop'
$port = 50389
$tlsPort = 50636
$base = 'DC=example,DC=edu'

Install-WindowsFeature ADLDS | Format-Table Success, RestartNeeded

New-Item -ItemType Directory -Force C:\adlds | Out-Null
@"
[ADAMInstall]
InstallType=Unique
InstanceName=uportal
LocalLDAPPortToListenOn=$port
LocalSSLPortToListenOn=$tlsPort
NewApplicationPartitionToCreate="$base"
DataFilesPath=C:\adlds\data
LogFilesPath=C:\adlds\data
ImportLDIFFiles="MS-User.LDF" "MS-InetOrgPerson.LDF"
"@ | Set-Content -Encoding Ascii C:\adlds\answer.txt
$install = Start-Process "$env:windir\ADAM\adaminstall.exe" -ArgumentList '/answer:C:\adlds\answer.txt' -PassThru
if (-not $install.WaitForExit(300000)) { throw 'adaminstall.exe did not end in 5 minutes' }
if ($install.ExitCode -ne 0) {
    Get-Content "$env:windir\debug\adamsetup.log" -Tail 60
    throw "adaminstall.exe ended with $($install.ExitCode)"
}

# Windows Server 2025 refuses a name and a password without TLS. So the instance gets a certificate,
# and Java trusts it. The service runs as NETWORK SERVICE, which has to read the key.
$certificate = New-SelfSignedCertificate -DnsName localhost -CertStoreLocation Cert:\LocalMachine\My
$key = [System.Security.Cryptography.X509Certificates.RSACertificateExtensions]::GetRSAPrivateKey($certificate)
icacls "$env:ProgramData\Microsoft\Crypto\Keys\$($key.Key.UniqueName)" /grant '*S-1-5-20:R'
if ($LASTEXITCODE -ne 0) { throw 'NETWORK SERVICE has no access to the key of the certificate' }
Export-Certificate -Cert $certificate -FilePath C:\adlds\localhost.cer | Out-Null
& "$env:JAVA_HOME\bin\keytool.exe" -importcert -cacerts -storepass changeit -noprompt -alias adlds -file C:\adlds\localhost.cer
if ($LASTEXITCODE -ne 0) { throw 'Java did not take the certificate' }
Restart-Service ADAM_uportal -Force

# Fails here, and not in the tests, if the instance didn't take the certificate
$client = New-Object System.Net.Sockets.TcpClient('localhost', $tlsPort)
$isOurs = { param($sender, $received) $received.GetCertHashString() -eq $certificate.Thumbprint }
$stream = New-Object System.Net.Security.SslStream($client.GetStream(), $false, $isOurs)
$stream.AuthenticateAsClient('localhost', $null, 'Tls12', $false)
"TLS on port ${tlsPort}: $($stream.SslProtocol), $($stream.RemoteCertificate.Subject)"
$client.Close()

Add-Type -AssemblyName System.DirectoryServices.Protocols
$server = New-Object System.DirectoryServices.Protocols.LdapDirectoryIdentifier('localhost', $port)
$directory = New-Object System.DirectoryServices.Protocols.LdapConnection($server)
$directory.AuthType = 'Negotiate' # as the user of the runner, who made the instance
$directory.SessionOptions.ProtocolVersion = 3
# A password can only be set over an encrypted connection
$directory.SessionOptions.Signing = $true
$directory.SessionOptions.Sealing = $true
$directory.Bind()

function Set-Attribute($dn, $name, $value, $operation = 'Replace') {
    # The comma keeps the bytes of a password together as one value
    $change = [System.DirectoryServices.Protocols.ModifyRequest]::new(
        $dn, [System.DirectoryServices.Protocols.DirectoryAttributeOperation]$operation, $name, [object[]](, $value))
    $directory.SendRequest($change) | Out-Null
}

$bytes = New-Object byte[] 24
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$password = 'aA1!' + [Convert]::ToBase64String($bytes)
Write-Output "::add-mask::$password"
$user = "CN=portal,$base"
$directory.SendRequest((New-Object System.DirectoryServices.Protocols.AddRequest($user, 'user'))) | Out-Null
Set-Attribute $user 'unicodePwd' ([System.Text.Encoding]::Unicode.GetBytes("`"$password`""))
Set-Attribute $user 'msDS-UserAccountDisabled' 'FALSE'
# The tests create their own entries
Set-Attribute "CN=Administrators,CN=Roles,$base" 'member' $user 'Add'

@("ADLDS_URL=ldaps://localhost:$tlsPort", "ADLDS_USER=$user", "ADLDS_PASSWORD=$password") |
    Out-File -Append -Encoding utf8 $env:GITHUB_ENV
