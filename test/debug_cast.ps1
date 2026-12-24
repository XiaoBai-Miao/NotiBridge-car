$ErrorActionPreference = 'Stop'
Write-Host "=== Test: cast to IAsyncOperation + AsTask ==="
try {
    $op = [Windows.Devices.Bluetooth.GenericAttributeProfile.GattServiceProvider, Windows.Devices.Bluetooth, ContentType=WindowsRuntime]::CreateAsync([guid]'7905F431-B5CE-4E99-A40F-4B1E122D00D0')
    $iface = [Windows.Foundation.IAsyncOperation[Windows.Devices.Bluetooth.GenericAttributeProfile.GattServiceProviderResult], Windows.Foundation, ContentType=WindowsRuntime]
    $cast = $op -as $iface
    Write-Host "cast result null: $($null -eq $cast)"
    if ($cast) {
        $task = [System.WindowsRuntimeSystemExtensions]::AsTask($cast)
        Write-Host "task: $($task.GetType().FullName)"
        $null = $task.Wait(15000)
        Write-Host "task completed: $($task.IsCompleted), faulted: $($task.IsFaulted)"
        $res = $task.Result
        Write-Host "result type: $($res.GetType().FullName)"
        Write-Host "ServiceProvider null: $($null -eq $res.ServiceProvider)"
        Write-Host "=== CAST SOLUTION WORKS ==="
    }
} catch { Write-Host "FAIL: $_" }
