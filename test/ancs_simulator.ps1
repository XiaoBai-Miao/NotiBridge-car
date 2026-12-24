# ANCS Peripheral Simulator for NotiBridge testing (UTF-8 with BOM)
$ErrorActionPreference = 'Stop'

$ANCS_SVC = [guid]'7905F431-B5CE-4E99-A40F-4B1E122D00D0'
$CHAR_NS  = [guid]'9FBF120D-6301-42D9-8C58-25E699A21DBD'
$CHAR_CP  = [guid]'69D1D8F3-45E1-49A8-9821-9BBDFDAAD9D9'
$CHAR_DS  = [guid]'22EAC6E9-24D6-4BB5-BE44-B36ACE7C7BFB'

function Await($op, $what) {
    if ($null -eq $op) { throw "null async operation: $what" }
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    while ($op.Status.ToString() -eq 'Started') {
        if ($sw.ElapsedMilliseconds -gt 20000) { throw "timeout: $what" }
        Start-Sleep -Milliseconds 50
    }
    if ($op.Status.ToString() -ne 'Completed') { throw "async failed ($($op.Status)): $what" }
    return $op.GetResults()
}

Write-Host "Creating ANCS GATT service provider..."
$svcOp = [Windows.Devices.Bluetooth.GenericAttributeProfile.GattServiceProvider, Windows.Devices.Bluetooth, ContentType=WindowsRuntime]::CreateAsync($ANCS_SVC)
$provider = (Await $svcOp 'CreateAsync').ServiceProvider
if (-not $provider) { throw "Failed to create GattServiceProvider" }

$nsParamsType = [Windows.Devices.Bluetooth.GenericAttributeProfile.GattLocalCharacteristicParameters, Windows.Devices.Bluetooth, ContentType=WindowsRuntime]
$propsType    = [Windows.Devices.Bluetooth.GenericAttributeProfile.GattCharacteristicProperties, Windows.Devices.Bluetooth, ContentType=WindowsRuntime]
$readerType   = [Windows.Storage.Streams.DataReader, Windows.Storage.Streams, ContentType=WindowsRuntime]
$writerType   = [Windows.Storage.Streams.DataWriter, Windows.Storage.Streams, ContentType=WindowsRuntime]

# Notification Source (notify)
$nsParams = [System.Activator]::CreateInstance($nsParamsType)
$nsParams.CharacteristicProperties = [enum]::Parse($propsType, 'Notify')
$nsChar = Await ($provider.Service.CreateCharacteristicAsync($CHAR_NS, $nsParams)) 'CreateCharacteristic NS'

# Control Point (write)
$cpParams = [System.Activator]::CreateInstance($nsParamsType)
$cpParams.CharacteristicProperties = [enum]::Parse($propsType, 'Write, WriteWithoutResponse')
$cpChar = Await ($provider.Service.CreateCharacteristicAsync($CHAR_CP, $cpParams)) 'CreateCharacteristic CP'

# Data Source (notify)
$dsParams = [System.Activator]::CreateInstance($nsParamsType)
$dsParams.CharacteristicProperties = [enum]::Parse($propsType, 'Notify')
$dsChar = Await ($provider.Service.CreateCharacteristicAsync($CHAR_DS, $dsParams)) 'CreateCharacteristic DS'

Write-Host "Characteristics created. Registering event handlers..."

$state = [hashtable]::Synchronized(@{ testPushed = $false; cpCount = 0 })

# Notification Source: push a fake notification when the phone subscribes
$nsChar.NotifyValueChanged += {
    param($sender, $args)
    try {
        Write-Host "[NS CCCD] subscribed=$($args.IsSubscribed)"
        if ($args.IsSubscribed -and -not $state.testPushed) {
            $state.testPushed = $true
            $nsPacket = [byte[]](0x00, 0x00, 0x04, 0x01, 0x34, 0x12, 0x00, 0x00)
            $w = [System.Activator]::CreateInstance($writerType)
            $w.WriteBytes($nsPacket)
            Await ($sender.NotifyValueAsync($w.DetachBuffer())) 'Notify NS' | Out-Null
            Write-Host "[NS] pushed fake notification event (uid=0x1234)"
        }
    } catch { Write-Host "[NS event error] $_" }
}

# Control Point: answer GetNotificationAttributes with title + message
$cpChar.WriteRequested += {
    param($sender, $args)
    try {
        $req = Await ($args.GetRequestAsync()) 'GetRequestAsync'
        $dr = [Windows.Storage.Streams.DataReader, Windows.Storage.Streams, ContentType=WindowsRuntime]::FromBuffer($req.Value)
        $bytes = New-Object byte[] $dr.UnconsumedBufferLength
        $dr.ReadBytes($bytes)
        $hex = ($bytes | ForEach-Object { $_.ToString('X2') }) -join ' '
        $state.cpCount++
        Write-Host "[CP #$($state.cpCount)] write: $hex"

        $uid = [byte[]]($bytes[1..4])
        $title = [System.Text.Encoding]::UTF8.GetBytes("ANCS Simulator")
        $msg   = [System.Text.Encoding]::UTF8.GetBytes("Hello from PC Bluetooth! Car test OK")

        $ds = New-Object System.Collections.Generic.List[byte]
        [void]$ds.Add(0x00)
        foreach ($b in $uid) { [void]$ds.Add($b) }
        [void]$ds.Add(0x01)
        [void]$ds.Add([byte]($title.Length -band 0xFF))
        [void]$ds.Add([byte](($title.Length -shr 8) -band 0xFF))
        foreach ($b in $title) { [void]$ds.Add($b) }
        [void]$ds.Add(0x03)
        [void]$ds.Add([byte]($msg.Length -band 0xFF))
        [void]$ds.Add([byte](($msg.Length -shr 8) -band 0xFF))
        foreach ($b in $msg) { [void]$ds.Add($b) }

        $w = [System.Activator]::CreateInstance($writerType)
        $w.WriteBytes($ds.ToArray())
        Await ($dsChar.NotifyValueAsync($w.DetachBuffer())) 'Notify DS' | Out-Null
        Write-Host "[DS] sent response ($($ds.Count) bytes)"

        $statusType = [Windows.Devices.Bluetooth.GenericAttributeProfile.GattCommunicationStatus, Windows.Devices.Bluetooth, ContentType=WindowsRuntime]
        $req.RespondWithStatus([enum]::Parse($statusType, 'Success'))
        Write-Host "[CP] responded Success"
    } catch { Write-Host "[CP event error] $_" }
}

# Advertising (discoverable + connectable)
$advType = [Windows.Devices.Bluetooth.GenericAttributeProfile.GattServiceProviderAdvertisingParameters, Windows.Devices.Bluetooth, ContentType=WindowsRuntime]
$adv = [System.Activator]::CreateInstance($advType)
$adv.IsDiscoverable = $true
$adv.IsConnectable = $true
Write-Host "Starting advertisement..."
Await ($provider.StartAdvertisingAsync($adv)) 'StartAdvertising' | Out-Null

Write-Host ""
Write-Host "=== ANCS Simulator READY - waiting for NotiBridge to connect ==="
Write-Host "Press Ctrl+C to stop."
Write-Host ""

while ($true) { Start-Sleep -Seconds 5 }
