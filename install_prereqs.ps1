$ErrorActionPreference = 'Stop'

$installDir = 'C:\Temp\installers'
$nodeZip = Join-Path $installDir 'node-v18.20.8-win-x64.zip'
$androidZip = Join-Path $installDir 'commandlinetools-win-9477386_latest.zip'
$nodeUrl = 'https://nodejs.org/dist/v18.20.8/node-v18.20.8-win-x64.zip'
$androidUrl = 'https://dl.google.com/android/repository/commandlinetools-win-9477386_latest.zip'

New-Item -ItemType Directory -Force -Path $installDir | Out-Null

function Test-ZipFile {
    param([string]$Path)
    try {
        Add-Type -AssemblyName System.IO.Compression.FileSystem | Out-Null
        [System.IO.Compression.ZipFile]::OpenRead($Path).Dispose()
        return $true
    } catch {
        return $false
    }
}

function Download-File {
    param([string]$Url, [string]$Dest)
    Write-Output "Downloading $Url to $Dest"
    $wc = New-Object System.Net.WebClient
    $wc.DownloadFile($Url, $Dest)
    Write-Output "Downloaded $Dest"
}

function Ensure-Zip {
    param([string]$Url, [string]$Dest)
    if (Test-Path $Dest) {
        if (Test-ZipFile -Path $Dest) {
            Write-Output "Valid archive already present: $Dest"
            return
        }
        Write-Output "Removing invalid archive: $Dest"
        Remove-Item -Force -Path $Dest
    }
    Download-File -Url $Url -Dest $Dest
    if (-not (Test-ZipFile -Path $Dest)) {
        throw "Downloaded file is not a valid zip archive: $Dest"
    }
}

Ensure-Zip -Url $nodeUrl -Dest $nodeZip
Ensure-Zip -Url $androidUrl -Dest $androidZip

$nodeDest = 'C:\Temp\node'
$androidRoot = 'C:\Temp\android-sdk'

New-Item -ItemType Directory -Force -Path $nodeDest | Out-Null
New-Item -ItemType Directory -Force -Path $androidRoot | Out-Null

Write-Output "Extracting Node archive to $nodeDest"
Expand-Archive -Path $nodeZip -DestinationPath $nodeDest -Force

Write-Output "Extracting Android SDK tools to $androidRoot"
Expand-Archive -Path $androidZip -DestinationPath $androidRoot -Force

if (-not (Test-Path (Join-Path $androidRoot 'cmdline-tools'))) {
    throw "Android SDK tools were not extracted to the expected directory."
}

Write-Output 'Prerequisites downloaded and extracted successfully.'
