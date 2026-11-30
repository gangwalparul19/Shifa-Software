@echo off
set OUT=c:\E Drive\Shifa-Software\backend
powershell -NoProfile -ExecutionPolicy Bypass -File "c:\E Drive\Shifa-Software\deploy\prod-release-check.ps1" -Stage Pre > "%OUT%\rel3-pre.txt" 2>&1
echo PRE_EXIT=%ERRORLEVEL% > "%OUT%\rel3-pre-exit.txt"
echo done > "%OUT%\rel3-pre-done.txt"
