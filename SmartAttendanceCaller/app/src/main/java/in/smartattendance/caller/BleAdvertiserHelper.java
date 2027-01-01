package in.smartattendance.caller;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.content.Context;
import android.os.ParcelUuid;
import java.nio.charset.StandardCharsets;

public class BleAdvertiserHelper {
    public static final ParcelUuid SERVICE_UUID =
        ParcelUuid.fromString("0000FD01-0000-1000-8000-00805F9B34FB");

    private final BluetoothAdapter adapter;
    private BluetoothLeAdvertiser activeAdvertiser;
    private AdvertiseCallback activeCallback;
    private int generation = 0;

    public interface StatusListener {
        void onStarted(String token);
        void onError(String message);
    }

    public BleAdvertiserHelper(Context context) {
        BluetoothManager bm = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        this.adapter = (bm != null) ? bm.getAdapter() : null;
    }

    public boolean isBluetoothSupported() { return adapter != null; }
    public boolean isBluetoothEnabled() { return adapter != null && adapter.isEnabled(); }
    public boolean isAdvertisingSupported() {
        return adapter != null && adapter.isEnabled() && adapter.getBluetoothLeAdvertiser() != null;
    }

    @SuppressLint("MissingPermission")
    public void startAdvertising(String token, StatusListener listener) {
        stopAdvertising();
        if (adapter == null) {
            if (listener != null) listener.onError("Bluetooth is not supported on this device.");
            return;
        }
        if (!adapter.isEnabled()) {
            if (listener != null) listener.onError("Please turn on Bluetooth first.");
            return;
        }

        BluetoothLeAdvertiser advertiser = adapter.getBluetoothLeAdvertiser();
        if (advertiser == null) {
            if (listener != null) listener.onError("This phone does not support BLE advertising.");
            return;
        }

        String safeToken = token == null ? "" : token.trim();
        if (safeToken.length() > 4) safeToken = safeToken.substring(0, 4);
        byte[] tokenBytes = safeToken.getBytes(StandardCharsets.UTF_8);

        final int currentGen = ++generation;
        activeAdvertiser = advertiser;
        startAdvertisingInternal(advertiser, safeToken, tokenBytes, false, currentGen, listener);
    }

    @SuppressLint("MissingPermission")
    private void startAdvertisingInternal(
        BluetoothLeAdvertiser advertiser,
        String safeToken,
        byte[] tokenBytes,
        boolean splitScanResponse,
        int currentGen,
        StatusListener listener
    ) {
        AdvertiseSettings settings = new AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .setConnectable(true)
            .setTimeout(0)
            .build();

        AdvertiseData advertiseData;
        AdvertiseData scanResponse = null;

        if (!splitScanResponse) {
            advertiseData = new AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(false)
                .addServiceUuid(SERVICE_UUID)
                .addServiceData(SERVICE_UUID, tokenBytes)
                .build();
        } else {
            advertiseData = new AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(false)
                .addServiceUuid(SERVICE_UUID)
                .build();
            scanResponse = new AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(false)
                .addServiceData(SERVICE_UUID, tokenBytes)
                .build();
        }

        AdvertiseCallback callback = new AdvertiseCallback() {
            @Override
            public void onStartSuccess(AdvertiseSettings settingsInEffect) {
                if (currentGen != generation) return;
                if (listener != null) listener.onStarted(safeToken);
            }

            @Override
            public void onStartFailure(int errorCode) {
                if (currentGen != generation) return;
                if (!splitScanResponse && errorCode == ADVERTISE_FAILED_DATA_TOO_LARGE) {
                    startAdvertisingInternal(advertiser, safeToken, tokenBytes, true, currentGen, listener);
                    return;
                }
                if (listener != null) listener.onError("BLE advertise error code: " + errorCode);
            }
        };

        activeCallback = callback;
        try {
            if (scanResponse != null) {
                advertiser.startAdvertising(settings, advertiseData, scanResponse, callback);
            } else {
                advertiser.startAdvertising(settings, advertiseData, callback);
            }
        } catch (Exception e) {
            if (currentGen == generation && listener != null) {
                listener.onError("BLE advertise failed: " + e.getMessage());
            }
        }
    }

    @SuppressLint("MissingPermission")
    public void stopAdvertising() {
        generation++;
        if (activeAdvertiser != null && activeCallback != null) {
            try { activeAdvertiser.stopAdvertising(activeCallback); } catch (Exception ignored) {}
        }
        activeCallback = null;
        activeAdvertiser = null;
    }
}
