$ErrorActionPreference = 'Stop'
Write-Host "=== Test IAsyncOperation cast + Status + GetResults ==="
try {
    $op = [Windows.Devices.Bluetooth.GenericAttributeProfile.GattServiceProvider, Windows.Devices.Bluetooth, ContentType=WindowsRuntime]::CreateAsync([guid]'7905F431-B5CE-4E99-A40F-4B1E122D00D0')
    $cast = $op -as [Windows.Foundation.IAsyncOperation[Windows.Devices.Bluetooth.GenericAttributeProfile.GattServiceProviderResult]]
    Write-Host "cast null: $($null -eq $cast)"
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    while ($cast.Status.ToString() -eq 'Started' -and $sw.ElapsedMilliseconds -lt 20000) {
        Start-Sleep -Milliseconds 50
    }
    Write-Host "status: $($cast.Status) after $($sw.ElapsedMilliseconds)ms"
    $res = $cast.GetResults()
    Write-Host "result type: $($res.GetType().FullName)"
    Write-Host "ServiceProvider null: $($null -eq $res.ServiceProvider)"
    Write-Host "=== CAST+STATUS+GETRESULTS WORKS ==="
} catch { Write-Host "FAIL: $_" }

Write-Host ""
Write-Host "=== Advertising params members ==="
try {
    $p = [Windows.Devices.Bluetooth.GenericAttributeProfile.GattServiceProviderAdvertisingParameters, Windows.Devices.Bluetooth, ContentType=WindowsRuntime]
    [System.Activator]::CreateInstance($p) | Get-Member -MemberType Property | Format-Table Name -AutoSize | Out-String | Write-Host
} catch { Write-Host "FAIL: $_" }

Write-Host "=== Local radio name ==="
try {
    $radio = [Windows.Devices.Bluetooth.BluetoothAdapter, Windows.Devices.Bluetooth, ContentType=WindowsRuntime]::GetDefaultAsync()
    $rcast = $radio -as [Windows.Foundation.IAsyncOperation[Windows.Devices.Bluetooth.BluetoothAdapter]]
    $sw2 = [System.Diagnostics.Stopwatch]::StartNew()
    while ($rcast.Status.ToString() -eq 'Started' -and $sw2.ElapsedMilliseconds -lt 10000) { Start-Sleep -Milliseconds 50 }
    $adapter = $rcast.GetResults()
    Write-Host "adapter: $($adapter.DeviceId)"
    $nameOp = $adapter.GetRadioAsync()
    $ncast = $nameOp -as [Windows.Foundation.IAsyncOperation[Windows.Devices.Radio.Radio]]
    $sw3 = [System.Diagnostics.Stopwatch]::StartNew()
    while ($ncast.Status.ToString() -eq 'Started' -and $sw3.ElapsedMilliseconds -lt 10000) { Start-Sleep -Milliseconds 50 }
    $radioObj = $ncast.GetResults()
    Write-Host "Bluetooth radio name: [$($radioObj.Name)]"
} catch { Write-Host "radio name FAIL: $_" }
