@echo off
set OUT=c:\E Drive\Shifa-Software\backend
call mvn -B -f "c:\E Drive\Shifa-Software\backend\pom.xml" clean package "-Dtest=!WhatsappTemplateEncodingIT" > "%OUT%\rel5-mvn.txt" 2>&1
echo MVN_EXIT=%ERRORLEVEL% > "%OUT%\rel5-mvn-exit.txt"
findstr /b /c:"[INFO] Tests run:" /c:"[ERROR] Tests run:" /c:"[INFO] BUILD" /c:"[ERROR] BUILD" "%OUT%\rel5-mvn.txt" > "%OUT%\rel5-summary.txt"
echo done > "%OUT%\rel5-backend-done.txt"
powershell -NoProfile -ExecutionPolicy Bypass -File "c:\E Drive\Shifa-Software\backend\rel2-proof.ps1"
echo done > "%OUT%\rel5-all-done.txt"
