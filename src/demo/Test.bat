@echo off
setlocal EnableExtensions DisableDelayedExpansion
powershell.exe -NoLogo -NoProfile -NonInteractive -File "%~dp0..\..\scripts\run-rpg-demo.ps1" %*
exit /b %errorlevel%
