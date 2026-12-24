$ErrorActionPreference = 'Continue'
Write-Host "=== Test 1: type resolution ==="
try {
    $t = [Windows.Devices.Bluetooth.GenericAttributeProfile.GattServiceProvider, Windows.Devices.Bluetooth, ContentType=WindowsRuntime]
    Write-Host "Type OK: $($t.FullName)"
} catch { Write-Host "Type FAIL: $_" }

Write-Host "=== Test 2: CreateAsync ==="
try {
    $op = $t::CreateAsync([guid]'7905F431-B5CE-4E99-A40F-4B1E122D00D0')
    Write-Host "op null: $($null -eq $op)"
    if ($op) {
        Write-Host "op type: $($op.GetType().FullName)"
        Write-Host "op members:"
        $op | Get-Member | Select-Object -First 20 Name, MemberType | Format-Table -AutoSize | Out-String | Write-Host
        try { Write-Host "Status value: [$($op.Status)]" } catch { Write-Host "Status access FAIL: $_" }
    }
} catch { Write-Host "CreateAsync FAIL: $_" }

Write-Host "=== Test 3: wait and poll ==="
try {
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    while ($sw.ElapsedMilliseconds -lt 10000) {
        $s = $op.Status
        Write-Host "t=$($sw.ElapsedMilliseconds)ms status=[$s]"
        if ($s -and $s.ToString() -ne 'Started') { break }
        Start-Sleep -Milliseconds 500
    }
    $res = $op.GetResults()
    Write-Host "Results type: $($res.GetType().FullName)"
    Write-Host "ServiceProvider: $($res.ServiceProvider)"
} catch { Write-Host "Poll FAIL: $_" }
