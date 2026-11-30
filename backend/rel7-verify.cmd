@echo off
set OUT=c:\E Drive\Shifa-Software\backend
powershell -NoProfile -ExecutionPolicy Bypass -File "c:\E Drive\Shifa-Software\deploy\prod-release-check.ps1" -Stage Verify > "%OUT%\rel7-verify.txt" 2>&1
echo done > "%OUT%\rel7-verify-done.txt"
powershell -NoProfile -ExecutionPolicy Bypass -File "c:\E Drive\Shifa-Software\backend\rel6-post.ps1"
echo done > "%OUT%\rel7-all-done.txt"
