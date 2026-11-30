$ErrorActionPreference = 'Continue'
$out = New-Object System.Collections.Generic.List[string]
function Check([string]$name, [bool]$ok, [string]$detail) { $out.Add($(if ($ok) { 'PASS ' } else { 'FAIL ' }) + $name + $(if ($detail) { '  [' + $detail + ']' } else { '' })) }
try {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $root = 'c:\E Drive\Shifa-Software'
    $jar = Join-Path $root 'backend\target\shifa-oms-0.0.1-SNAPSHOT.jar'
    $orig = $jar + '.original'
    $item = Get-Item $jar -ErrorAction Stop
    Check 'fat JAR is about 108 MB (not the 3 MB thin jar)' ($item.Length -gt 100MB) ("bytes=" + $item.Length)
    Check 'jar.original exists (repackage ran)' (Test-Path $orig) $null
    $zip = [System.IO.Compression.ZipFile]::OpenRead($jar)
    try {
        $max = 0
        $count = 0
        foreach ($e in $zip.Entries) {
            if ($e.FullName -match '^BOOT-INF/classes/db/migration/V(\d+)__') { $count++; $v = [int]$Matches[1]; if ($v -gt $max) { $max = $v } }
        }
        Check 'highest migration is V122 with 122 files' ($max -eq 122 -and $count -eq 122) ("max=$max files=$count")
        function ReadEntry([string]$name) {
            $e = $zip.GetEntry($name)
            if ($null -eq $e) { return $null }
            $s = $e.Open(); $ms = New-Object System.IO.MemoryStream; $s.CopyTo($ms); $s.Dispose()
            return [System.Text.Encoding]::GetEncoding(28591).GetString($ms.ToArray())
        }
        $c1 = ReadEntry 'BOOT-INF/classes/com/shifa/oms/order/ShippingFailures.class'
        Check 'ShippingFailures rule class is in the JAR' ($null -ne $c1 -and $c1.Contains('quikShipXFailureReason')) $null
        $c2 = ReadEntry 'BOOT-INF/classes/com/shifa/oms/shippingfailure/ShippingFailureController.class'
        Check 'ShippingFailureController is in the JAR' ($null -ne $c2 -and $c2.Contains('move-to-in-house')) $null
        $c3 = ReadEntry 'BOOT-INF/classes/com/shifa/oms/platform/outbox/OutboxEvent.class'
        Check 'OutboxEvent carries SHIPMENT_FAILED' ($null -ne $c3 -and $c3.Contains('SHIPMENT_FAILED')) $null
        $c4 = ReadEntry 'BOOT-INF/classes/com/shifa/oms/dashboard/InHouseSummaryService.class'
        Check 'InHouseSummaryService is the period-aware version' ($null -ne $c4 -and $c4.Contains('stuckShipmentsOpen') -or ($null -ne $c4 -and $c4.Contains('openShippingFailuresBetween'))) $null
        $c5 = ReadEntry 'BOOT-INF/classes/com/shifa/oms/quikshipx/QuikShipXDrainer.class'
        Check 'QuikShipXDrainer no longer raises the old QUIKSHIPX_FAILED alert' ($null -ne $c5 -and -not $c5.Contains('QUIKSHIPX_FAILED')) $null
        $m = ReadEntry 'BOOT-INF/classes/manuals/admin.html'
        Check 'admin manual describes Shipping failures with no feature tag' ($null -ne $m -and $m.Contains('Clear the Shipping failures') -and -not $m.Contains('Next release</span> <strong>Shipping failures') -and -not $m.Contains('Next release</span> <strong>Clear')) $null
        $mc = 0
        foreach ($e in $zip.Entries) { if ($e.FullName -match '^BOOT-INF/classes/manuals/.*\.html$') { $mc++ } }
        Check 'nine role manuals are packaged' ($mc -eq 9) ("manuals=$mc")
    } finally { $zip.Dispose() }

    $browser = Join-Path $root 'frontend\dist\admin\browser'
    $index = Get-Item (Join-Path $browser 'index.html')
    $newest = Get-ChildItem -Path (Join-Path $root 'frontend\projects') -Recurse -File | Sort-Object LastWriteTime -Descending | Select-Object -First 1
    Check 'frontend bundle is newer than the newest frontend source' ($index.LastWriteTime -gt $newest.LastWriteTime) ("index=" + $index.LastWriteTime + " newestSource=" + $newest.FullName + " " + $newest.LastWriteTime)
    $html = Get-Content (Join-Path $browser 'index.html') -Raw
    $mainRef = [regex]::Match($html, 'main-[A-Z0-9]+\.js').Value
    Check 'index.html references the expected main bundle' ($mainRef -eq 'main-E3UWBQL2.js') $mainRef
    $hit1 = $false; $hit2 = $false; $hit3 = $false
    foreach ($f in Get-ChildItem -Path $browser -Filter '*.js') {
        $t = [System.IO.File]::ReadAllText($f.FullName)
        if ($t.Contains('api/admin/shipping-failures')) { $hit1 = $true }
        if ($t.Contains('SHIPMENT_FAILED')) { $hit2 = $true }
        if ($t.Contains('Fix now')) { $hit3 = $true }
    }
    Check 'bundle calls the shipping-failures API' $hit1 $null
    Check 'bundle listens for SHIPMENT_FAILED' $hit2 $null
    Check 'bundle has the Fix now toast action' $hit3 $null
} catch {
    $out.Add('EXCEPTION ' + $_)
}
$out.Add('PROOF_DONE')
$out | Out-File -Encoding utf8 'c:\E Drive\Shifa-Software\backend\rel5-proof.txt'
