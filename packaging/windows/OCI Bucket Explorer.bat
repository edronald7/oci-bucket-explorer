@echo off
rem OCI Bucket Explorer - lanzador portable (incluye su propio Java, no requiere instalarlo)
cd /d "%~dp0"
start "" "%~dp0runtime\bin\javaw.exe" -Xmx2g -jar "%~dp0app\oci-bucket-explorer.jar" %*
