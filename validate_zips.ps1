$paths = @(
    'C:\Temp\installers\node-v18.20.8-win-x64-2.zip',
    'C:\Temp\installers\commandlinetools-win-9477386_latest-2.zip'
)
foreach ($path in $paths) {
    Write-Output "FILE: $path"
    if (-Not (Test-Path $path)) {
        Write-Output '  MISSING'
        continue
    }
    $item = Get-Item $path
    Write-Output "  SIZE: $($item.Length)"
    try {
        Add-Type -AssemblyName System.IO.Compression.FileSystem | Out-Null
        $zip = [System.IO.Compression.ZipFile]::OpenRead($path)
        try {
            $names = $zip.Entries | Select-Object -First 5 | ForEach-Object { $_.FullName }
            Write-Output "  VALID_ZIP: yes"
            Write-Output "  ENTRIES: $($names -join ', ')"
        } finally {
            $zip.Dispose()
        }
    } catch {
        Write-Output "  VALID_ZIP: no - $($_.Exception.Message)"
    }
}
