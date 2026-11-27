@echo off
rem Crea un acceso directo con icono en el Escritorio y en el menu Inicio
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\crear-acceso-directo.ps1"
pause
