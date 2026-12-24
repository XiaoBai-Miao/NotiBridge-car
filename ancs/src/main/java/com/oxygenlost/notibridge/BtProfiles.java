package com.oxygenlost.notibridge;

/**
 * BluetoothProfile IDs. Some values (MAP/A2DP_SINK/PBAP) are hidden from the
 * public SDK on compileSdk 33+, so we define the AOSP values explicitly here.
 * Values verified against android-28 and android-36 android.jar for public
 * constants: HEADSET=1, A2DP=2, HEALTH=3, GATT=7, GATT_SERVER=8, SAP=10,
 * HID_DEVICE=19, HEARING_AID=21.
 */
public final class BtProfiles {
    public static final int HEADSET = 1;
    public static final int A2DP = 2;
    public static final int HEALTH = 3;
    public static final int GATT = 7;
    public static final int GATT_SERVER = 8;
    public static final int MAP = 9;      // @SystemApi
    public static final int SAP = 10;
    public static final int A2DP_SINK = 11; // @SystemApi
    public static final int HID_DEVICE = 19;
    public static final int PBAP = 20;    // @SystemApi
    public static final int HEARING_AID = 21;

    public static final int[] ALL = {
            HEADSET, A2DP, HEALTH, GATT, GATT_SERVER,
            MAP, SAP, A2DP_SINK, HID_DEVICE, PBAP, HEARING_AID
    };

    private BtProfiles() {
    }

    public static String name(int profile) {
        switch (profile) {
            case HEADSET: return "HFP/HSP";
            case A2DP: return "A2DP";
            case HEALTH: return "HEALTH";
            case GATT: return "GATT";
            case GATT_SERVER: return "GATT_SERVER";
            case MAP: return "MAP";
            case SAP: return "SAP";
            case A2DP_SINK: return "A2DP_SINK";
            case HID_DEVICE: return "HID";
            case PBAP: return "PBAP";
            case HEARING_AID: return "HEARING_AID";
            default: return "PROFILE_" + profile;
        }
    }
}
