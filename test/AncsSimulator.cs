using System;
using System.Diagnostics;
using System.Text;
using System.Threading;
using Windows.Devices.Bluetooth.GenericAttributeProfile;
using Windows.Foundation;
using Windows.Storage.Streams;

class AncsSimulator
{
    static readonly Guid SvcGuid = Guid.Parse("7905F431-B5CE-4E99-A40F-4B1E122D00D0");
    static readonly Guid NsGuid  = Guid.Parse("9FBF120D-6301-42D9-8C58-25E699A21DBD");
    static readonly Guid CpGuid  = Guid.Parse("69D1D8F3-45E1-49A8-9821-9BBDFDAAD9D9");
    static readonly Guid DsGuid  = Guid.Parse("22EAC6E9-24D6-4BB5-BE44-B36ACE7C7BFB");

    static GattLocalCharacteristic nsChar, cpChar, dsChar;
    static bool testPushed = false;
    static int cpCount = 0;

    static T Await<T>(IAsyncOperation<T> op, string what)
    {
        var sw = Stopwatch.StartNew();
        while (op.Status == AsyncStatus.Started)
        {
            if (sw.ElapsedMilliseconds > 20000) throw new Exception("timeout: " + what);
            Thread.Sleep(30);
        }
        if (op.Status != AsyncStatus.Completed)
            throw new Exception("failed " + what + ": " + op.Status + " " + op.ErrorCode);
        return op.GetResults();
    }

    static void Await(IAsyncAction op, string what)
    {
        var sw = Stopwatch.StartNew();
        while (op.Status == AsyncStatus.Started)
        {
            if (sw.ElapsedMilliseconds > 20000) throw new Exception("timeout: " + what);
            Thread.Sleep(30);
        }
        if (op.Status != AsyncStatus.Completed)
            throw new Exception("failed " + what + ": " + op.Status + " " + op.ErrorCode);
        op.GetResults();
    }

    static void Main()
    {
        try { Run(); }
        catch (Exception ex) { Console.WriteLine("FATAL: " + ex.GetType().Name + ": " + ex.Message); Environment.Exit(1); }
    }

    static void Run()
    {
        Console.WriteLine("Creating ANCS GATT service provider...");
        var svcResult = Await(GattServiceProvider.CreateAsync(SvcGuid), "CreateAsync");
        var provider = svcResult.ServiceProvider;
        if (provider == null) throw new Exception("ServiceProvider is null");

        nsChar = Await(provider.Service.CreateCharacteristicAsync(NsGuid,
            new GattLocalCharacteristicParameters
            { CharacteristicProperties = GattCharacteristicProperties.Notify }), "Create NS").Characteristic;

        cpChar = Await(provider.Service.CreateCharacteristicAsync(CpGuid,
            new GattLocalCharacteristicParameters
            { CharacteristicProperties = GattCharacteristicProperties.Write | GattCharacteristicProperties.WriteWithoutResponse }), "Create CP").Characteristic;

        dsChar = Await(provider.Service.CreateCharacteristicAsync(DsGuid,
            new GattLocalCharacteristicParameters
            { CharacteristicProperties = GattCharacteristicProperties.Notify }), "Create DS").Characteristic;

        Console.WriteLine("Characteristics created. Registering handlers...");

        // Push a fake notification when the phone subscribes to Notification Source
        nsChar.SubscribedClientsChanged +=
            new TypedEventHandler<GattLocalCharacteristic, object>(
                (sender, args) =>
                {
                    try
                    {
                        int count = nsChar.SubscribedClients.Count;
                        Console.WriteLine("[NS] subscribed clients changed, count=" + count);
                        if (!testPushed && count > 0)
                        {
                            testPushed = true;
                            byte[] nsPacket = { 0x00, 0x00, 0x04, 0x01, 0x34, 0x12, 0x00, 0x00 };
                            var writer = new DataWriter();
                            writer.WriteBytes(nsPacket);
                            Await(nsChar.NotifyValueAsync(writer.DetachBuffer()), "Notify NS");
                            Console.WriteLine("[NS] pushed fake notification event (uid=0x1234)");
                        }
                    }
                    catch (Exception ex) { Console.WriteLine("[NS error] " + ex.Message); }
                });

        // Answer GetNotificationAttributes with title + message
        cpChar.WriteRequested +=
            new TypedEventHandler<GattLocalCharacteristic, GattWriteRequestedEventArgs>(
                (sender, args) =>
                {
                    var deferral = args.GetDeferral();
                    try
                    {
                        var req = Await(args.GetRequestAsync(), "GetRequestAsync");
                        var reader = DataReader.FromBuffer(req.Value);
                        byte[] bytes = new byte[reader.UnconsumedBufferLength];
                        reader.ReadBytes(bytes);
                        var hex = new StringBuilder();
                        foreach (var b in bytes) hex.Append(b.ToString("X2")).Append(' ');
                        cpCount++;
                        Console.WriteLine("[CP #" + cpCount + "] write: " + hex);

                        byte[] uid = { bytes[1], bytes[2], bytes[3], bytes[4] };
                        byte[] title = Encoding.UTF8.GetBytes("ANCS Simulator");
                        byte[] msg = Encoding.UTF8.GetBytes("Hello from PC Bluetooth! Car test OK");

                        var ds = new System.Collections.Generic.List<byte>();
                        ds.Add(0x00);                       // CommandID response
                        ds.AddRange(uid);
                        ds.Add(0x01);                       // AttrID Title
                        ds.Add((byte)(title.Length & 0xFF));
                        ds.Add((byte)((title.Length >> 8) & 0xFF));
                        ds.AddRange(title);
                        ds.Add(0x03);                       // AttrID Message
                        ds.Add((byte)(msg.Length & 0xFF));
                        ds.Add((byte)((msg.Length >> 8) & 0xFF));
                        ds.AddRange(msg);

                        var w = new DataWriter();
                        w.WriteBytes(ds.ToArray());
                        Await(dsChar.NotifyValueAsync(w.DetachBuffer()), "Notify DS");
                        Console.WriteLine("[DS] sent response (" + ds.Count + " bytes)");

                        req.Respond();
                        Console.WriteLine("[CP] responded Success");
                    }
                    catch (Exception ex) { Console.WriteLine("[CP error] " + ex.Message); }
                    finally { deferral.Complete(); }
                });

        var adv = new GattServiceProviderAdvertisingParameters
        {
            IsConnectable = true,
            IsDiscoverable = true
        };
        Console.WriteLine("Starting advertisement...");
        provider.StartAdvertising(adv);

        Console.WriteLine();
        Console.WriteLine("=== ANCS Simulator READY - waiting for NotiBridge to connect ===");
        Console.WriteLine("Press Ctrl+C to stop.");
        Console.WriteLine();

        while (true) Thread.Sleep(1000);
    }
}
