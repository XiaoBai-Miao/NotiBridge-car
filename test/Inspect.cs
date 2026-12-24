using System;
using System.Diagnostics;
using System.Linq;
using System.Runtime.InteropServices.WindowsRuntime;
using Windows.Devices.Bluetooth.GenericAttributeProfile;
using Windows.Foundation;

class Inspect
{
    static void Main()
    {
        try {
            Console.WriteLine("GattServiceProvider.CreateAsync OK");
            Console.WriteLine("GattLocalCharacteristicResult: " + typeof(GattLocalCharacteristicResult).FullName);
            Console.WriteLine("GattServiceProvider members:");
            foreach (var m in typeof(GattServiceProvider).GetMembers())
                Console.WriteLine("  " + m.MemberType + " " + m.Name);
            Console.WriteLine("GattLocalCharacteristic members:");
            foreach (var m in typeof(GattLocalCharacteristic).GetMembers())
                Console.WriteLine("  " + m.MemberType + " " + m.Name);
            Console.WriteLine("GattWriteRequest members:");
            foreach (var m in typeof(GattWriteRequest).GetMembers())
                Console.WriteLine("  " + m.MemberType + " " + m.Name);
        } catch (Exception ex) { Console.WriteLine("ERR: " + ex.GetType().FullName + " " + ex.Message); }
        Console.WriteLine("--- all Gatt* types in namespace ---");
        try {
            var names = typeof(GattServiceProvider).Assembly.GetTypes()
                .Where(t => t.Namespace == "Windows.Devices.Bluetooth.GenericAttributeProfile")
                .Select(t => t.Name).OrderBy(x => x);
            foreach (var n in names) Console.WriteLine("  " + n);
        } catch (Exception ex) { Console.WriteLine("ENUM ERR: " + ex.Message); }
    }
}
