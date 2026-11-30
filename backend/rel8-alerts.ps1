$key = 'C:\Users\Parul\Downloads\shifa-oms-prod.pem'
$opts = @('-o', 'StrictHostKeyChecking=accept-new', '-o', 'ConnectTimeout=30', '-i', $key)
& scp @opts 'c:\E Drive\Shifa-Software\backend\rel8-alerts.sh' 'ubuntu@15.252.230.73:/home/ubuntu/rel8-alerts.sh' 2>&1 | Out-Null
$o = & ssh @opts ubuntu@15.252.230.73 "tr -d '\r' < ~/rel8-alerts.sh | bash; rm -f ~/rel8-alerts.sh" 2>&1
$o | Out-File -Encoding utf8 'c:\E Drive\Shifa-Software\backend\rel8-alerts.txt'
'done' | Out-File -Encoding ascii 'c:\E Drive\Shifa-Software\backend\rel8-alerts-done.txt'
