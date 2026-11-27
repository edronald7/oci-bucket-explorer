# Crea accesos directos con el icono de la app (Escritorio y menú Inicio). No requiere permisos de administrador.
$root = Split-Path -Parent $PSScriptRoot
$shell = New-Object -ComObject WScript.Shell
$targets = @(
    [Environment]::GetFolderPath('Desktop'),
    (Join-Path ([Environment]::GetFolderPath('Programs')) '')
)
foreach ($dir in $targets) {
    $lnk = $shell.CreateShortcut((Join-Path $dir 'OCI Bucket Explorer.lnk'))
    $lnk.TargetPath = Join-Path $root 'runtime\bin\javaw.exe'
    $lnk.Arguments = '-Xmx2g -jar "' + (Join-Path $root 'app\oci-bucket-explorer.jar') + '"'
    $lnk.WorkingDirectory = $root
    $lnk.IconLocation = Join-Path $root 'app.ico'
    $lnk.Description = 'Explorador de OCI Object Storage para datalakes'
    $lnk.Save()
    Write-Host "Acceso directo creado en $dir"
}
