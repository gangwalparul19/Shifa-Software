@echo off
set OUT=c:\E Drive\Shifa-Software\backend
powershell -NoProfile -ExecutionPolicy Bypass -File "c:\E Drive\Shifa-Software\deploy\deploy-both.ps1" -SkipBuild -ProdOnly > "%OUT%\rel4-deploy.txt" 2>&1
echo DEPLOY_EXIT=%ERRORLEVEL% > "%OUT%\rel4-deploy-exit.txt"
echo done > "%OUT%\rel4-deploy-done.txt"
powershell -NoProfile -ExecutionPolicy Bypass -File "c:\E Drive\Shifa-Software\deploy\prod-release-check.ps1" -Stage Verify > "%OUT%\rel4-verify.txt" 2>&1
echo VERIFY_EXIT=%ERRORLEVEL% > "%OUT%\rel4-verify-exit.txt"
echo done > "%OUT%\rel4-all-done.txt"
