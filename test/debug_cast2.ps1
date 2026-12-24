$ErrorActionPreference = 'Continue'
Write-Host "=== variant 1: no assembly qualifier ==="
try {
    $t1 = [Windows.Foundation.IAsyncOperation[Windows.Devices.Bluetooth.GenericAttributeProfile.GattServiceProviderResult]]
    Write-Host "OK: $($t1.FullName)"
} catch { Write-Host "FAIL: $_" }

Write-Host "=== variant 2: AsTask generic method via reflection ==="
try {
    $op = [Windows.Devices.Bluetooth.GenericAttributeProfile.GattServiceProvider, Windows.Devices.Bluetooth, ContentType=WindowsRuntime]::CreateAsync([guid]'7905F431-B5CE-4E99-A40F-4B1E122D00D0')
    $extType = [type][System.WindowsRuntimeSystemExtensions]
    Write-Host "extensions type: $extType"
    $methods = $extType.GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.IsGenericMethodDefinition -and $_.GetParameters().Count -eq 1 }
    Write-Host "AsTask overloads found: $($methods.Count)"
    foreach ($m in $methods) {
        $gps = $m.GetGenericArguments()
        $params = $m.GetParameters()
        Write-Host "  sig: AsTask<$($gps[0].Name)>($($params[0].ParameterType.Name))"
    }
    # Try: figure out the interface type the op implements
    Write-Host "=== op interfaces ==="
    $op.GetType().GetInterfaces() | ForEach-Object { Write-Host "  $($_.FullName)" }
} catch { Write-Host "FAIL: $_" }

Write-Host "=== variant 3: query interfaces via Marshal ==="
try {
    $guid = [guid]'3F1596CB-A72F-4377-962F-931B39C8307F' # IAsyncOperation`1? no - list what PS can resolve
    foreach ($name in @(
        'Windows.Foundation.IAsyncOperation`1',
        'Windows.Foundation.IAsyncInfo'
    )) {
        try { $tt = [type]$name; Write-Host "resolved: $name -> $tt" } catch { Write-Host "cannot resolve: $name" }
    }
} catch { Write-Host "FAIL: $_" }
