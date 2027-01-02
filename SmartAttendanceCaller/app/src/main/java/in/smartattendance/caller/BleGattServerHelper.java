package in.smartattendance.caller;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattServer;
import android.bluetooth.BluetoothGattServerCallback;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArraySet;

public class BleGattServerHelper {
    private static final String TAG = "BLE_GATT";
    private static final int MAX_BUFFER_BYTES = 4096;

    public static final UUID SERVICE_UUID =
        UUID.fromString("0000FD01-0000-1000-8000-00805F9B34FB");
    public static final UUID TOKEN_CHAR_UUID =
        UUID.fromString("0000FD02-0000-1000-8000-00805F9B34FB");
    public static final UUID CHECKIN_CHAR_UUID =
        UUID.fromString("0000FD03-0000-1000-8000-00805F9B34FB");
    public static final UUID CCCD_UUID =
        UUID.fromString("00002902-0000-1000-8000-00805F9B34FB");

    public static class CheckInPayload {
        public final String roll;
        public final String name;
        public final String className;
        public final String deviceId;
        public final String token;
        public final int rssi;
        public final long receivedAtMs;

        public CheckInPayload(
            String roll,
            String name,
            String className,
            String deviceId,
            String token,
            int rssi,
            long receivedAtMs
        ) {
            this.roll = roll;
            this.name = name;
            this.className = className;
            this.deviceId = deviceId;
            this.token = token;
            this.rssi = rssi;
            this.receivedAtMs = receivedAtMs;
        }
    }

    public interface ServerListener {
        void onServerReady();
        void onServerError(String message);
        void onCheckInAccepted(CheckInPayload payload);
        void onCheckInRejected(String reason, String roll, String deviceId);
    }

    private final Context appContext;
    private final BluetoothManager bluetoothManager;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Object stateLock = new Object();

    private BluetoothGattServer gattServer;
    private BluetoothGattCharacteristic tokenCharacteristic;
    private ServerListener listener;

    private boolean sessionActive = false;
    private String activeClassName = "";
    private String currentToken = "";
    private String previousToken = "";

    private final HashMap<String, CheckInPayload> checkInsByRoll = new HashMap<>();
    private final HashMap<String, String> rollByDeviceId = new HashMap<>();
    private final Set<String> subscribedDevices = new CopyOnWriteArraySet<>();
    private final HashMap<String, ByteArrayOutputStream> preparedWriteBuffers = new HashMap<>();
    private final HashMap<String, ByteArrayOutputStream> streamWriteBuffers = new HashMap<>();

    private final BluetoothGattServerCallback gattCallback = new BluetoothGattServerCallback() {
        @Override
        public void onConnectionStateChange(BluetoothDevice device, int status, int newState) {
            if (device != null && newState == BluetoothGatt.STATE_DISCONNECTED) {
                String addr = device.getAddress();
                subscribedDevices.remove(addr);
                synchronized (stateLock) {
                    preparedWriteBuffers.remove(addr);
                    streamWriteBuffers.remove(addr);
                }
            }
        }

        @Override
        @SuppressLint("MissingPermission")
        public void onCharacteristicReadRequest(
            BluetoothDevice device,
            int requestId,
            int offset,
            BluetoothGattCharacteristic characteristic
        ) {
            if (gattServer == null || characteristic == null) return;
            if (!TOKEN_CHAR_UUID.equals(characteristic.getUuid())) {
                gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED, 0, null);
                return;
            }
            byte[] payload = buildTokenPacketBytes();
            if (offset >= payload.length) {
                gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, new byte[0]);
                return;
            }
            byte[] slice = new byte[payload.length - offset];
            System.arraycopy(payload, offset, slice, 0, slice.length);
            gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, slice);
        }

        @Override
        @SuppressLint("MissingPermission")
        public void onDescriptorReadRequest(
            BluetoothDevice device,
            int requestId,
            int offset,
            BluetoothGattDescriptor descriptor
        ) {
            if (gattServer == null || descriptor == null) return;
            byte[] value = descriptor.getValue() != null ? descriptor.getValue() : new byte[0];
            if (offset >= value.length) {
                gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, new byte[0]);
                return;
            }
            byte[] slice = new byte[value.length - offset];
            System.arraycopy(value, offset, slice, 0, slice.length);
            gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, slice);
        }

        @Override
        @SuppressLint("MissingPermission")
        public void onDescriptorWriteRequest(
            BluetoothDevice device,
            int requestId,
            BluetoothGattDescriptor descriptor,
            boolean preparedWrite,
            boolean responseNeeded,
            int offset,
            byte[] value
        ) {
            if (gattServer == null || descriptor == null) return;
            if (CCCD_UUID.equals(descriptor.getUuid()) && value != null && value.length >= 2) {
                descriptor.setValue(value);
                if (device != null) {
                    if ((value[0] & 0x01) != 0) subscribedDevices.add(device.getAddress());
                    else subscribedDevices.remove(device.getAddress());
                }
                if (responseNeeded) {
                    gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value);
                }
                return;
            }
            if (responseNeeded) {
                gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_WRITE_NOT_PERMITTED, offset, null);
            }
        }

        @Override
        @SuppressLint("MissingPermission")
        public void onCharacteristicWriteRequest(
            BluetoothDevice device,
            int requestId,
            BluetoothGattCharacteristic characteristic,
            boolean preparedWrite,
            boolean responseNeeded,
            int offset,
            byte[] value
        ) {
            if (gattServer == null || characteristic == null) return;
            if (!CHECKIN_CHAR_UUID.equals(characteristic.getUuid())) {
                if (responseNeeded) {
                    gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED, offset, null);
                }
                return;
            }

            String addr = device != null ? device.getAddress() : "unknown";

            if (preparedWrite) {
                boolean overflow = appendBuffer(preparedWriteBuffers, addr, value);
                if (overflow) {
                    if (responseNeeded) {
                        gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_INVALID_ATTRIBUTE_LENGTH, offset, null);
                    }
                    notifyRejected("PAYLOAD_TOO_LARGE", "", "");
                    return;
                }
                if (responseNeeded) {
                    gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value);
                }
                return;
            }

            if (value == null || value.length == 0) {
                if (responseNeeded) {
                    gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_INVALID_ATTRIBUTE_LENGTH, offset, null);
                }
                notifyRejected("EMPTY_PAYLOAD", "", "");
                return;
            }

            // Reassemble MTU-split chunks delimited by '\n' (or process immediately if single complete JSON)
            String completeJson = null;
            boolean overflow = false;
            synchronized (stateLock) {
                ByteArrayOutputStream buf = streamWriteBuffers.get(addr);
                boolean hasPartial = (buf != null && buf.size() > 0);
                int newlineIdx = indexOfByte(value, (byte) '\n');

                if (!hasPartial && newlineIdx < 0) {
                    String candidate = new String(value, StandardCharsets.UTF_8).trim();
                    if (candidate.startsWith("{") && candidate.endsWith("}")) {
                        completeJson = candidate;
                    }
                }

                if (completeJson == null) {
                    if (buf == null) {
                        buf = new ByteArrayOutputStream();
                        streamWriteBuffers.put(addr, buf);
                    }
                    if (buf.size() + value.length > MAX_BUFFER_BYTES) {
                        streamWriteBuffers.remove(addr);
                        overflow = true;
                    } else {
                        buf.write(value, 0, value.length);
                        byte[] all = buf.toByteArray();
                        int endIdx = indexOfByte(all, (byte) '\n');
                        if (endIdx >= 0) {
                            completeJson = new String(all, 0, endIdx, StandardCharsets.UTF_8).trim();
                            ByteArrayOutputStream remainder = new ByteArrayOutputStream();
                            if (endIdx + 1 < all.length) {
                                remainder.write(all, endIdx + 1, all.length - (endIdx + 1));
                            }
                            if (remainder.size() > 0) streamWriteBuffers.put(addr, remainder);
                            else streamWriteBuffers.remove(addr);
                        }
                    }
                }
            }

            if (overflow) {
                if (responseNeeded) {
                    gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_INVALID_ATTRIBUTE_LENGTH, offset, null);
                }
                notifyRejected("PAYLOAD_TOO_LARGE", "", "");
                return;
            }

            if (completeJson == null) {
                // Waiting for remaining chunk(s)
                if (responseNeeded) {
                    gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null);
                }
                return;
            }

            processCheckInJson(device, requestId, offset, responseNeeded, completeJson);
        }

        @Override
        @SuppressLint("MissingPermission")
        public void onExecuteWrite(BluetoothDevice device, int requestId, boolean execute) {
            if (gattServer == null) return;
            String addr = device != null ? device.getAddress() : "unknown";
            ByteArrayOutputStream buf;
            synchronized (stateLock) {
                buf = preparedWriteBuffers.remove(addr);
            }
            if (!execute || buf == null) {
                gattServer.sendResponse(
                    device,
                    requestId,
                    execute ? BluetoothGatt.GATT_SUCCESS : BluetoothGatt.GATT_FAILURE,
                    0,
                    null
                );
                return;
            }
            String rawJson = new String(buf.toByteArray(), StandardCharsets.UTF_8).trim();
            processCheckInJson(device, requestId, 0, true, rawJson);
        }
    };

    private boolean appendBuffer(HashMap<String, ByteArrayOutputStream> map, String addr, byte[] value) {
        synchronized (stateLock) {
            ByteArrayOutputStream buf = map.get(addr);
            if (buf == null) {
                buf = new ByteArrayOutputStream();
                map.put(addr, buf);
            }
            if (value != null && value.length > 0) {
                if (buf.size() + value.length > MAX_BUFFER_BYTES) {
                    map.remove(addr);
                    return true;
                }
                buf.write(value, 0, value.length);
            }
            return false;
        }
    }

    private int indexOfByte(byte[] data, byte target) {
        for (int i = 0; i < data.length; i++) {
            if (data[i] == target) return i;
        }
        return -1;
    }

    @SuppressLint("MissingPermission")
    private void processCheckInJson(
        BluetoothDevice device,
        int requestId,
        int offset,
        boolean responseNeeded,
        String rawJson
    ) {
        ValidationResult result = validateAndStoreCheckIn(rawJson);
        if (responseNeeded && gattServer != null) {
            int status = result.accepted ? BluetoothGatt.GATT_SUCCESS : BluetoothGatt.GATT_FAILURE;
            gattServer.sendResponse(
                device,
                requestId,
                status,
                offset,
                result.reason.getBytes(StandardCharsets.UTF_8)
            );
        }
        if (result.accepted) {
            mainHandler.post(() -> { if (listener != null) listener.onCheckInAccepted(result.payload); });
        } else {
            notifyRejected(result.reason, result.roll, result.deviceId);
        }
    }

    public BleGattServerHelper(Context context) {
        this.appContext = context.getApplicationContext();
        this.bluetoothManager = (BluetoothManager) appContext.getSystemService(Context.BLUETOOTH_SERVICE);
    }

    public void setListener(ServerListener listener) { this.listener = listener; }

    @SuppressLint("MissingPermission")
    public boolean startServer(String className, String initialToken, String prevToken) {
        stopServer();
        if (bluetoothManager == null || bluetoothManager.getAdapter() == null || !bluetoothManager.getAdapter().isEnabled()) {
            notifyError("Bluetooth is off or unavailable for GATT server.");
            return false;
        }
        synchronized (stateLock) {
            sessionActive = true;
            activeClassName = className == null ? "" : className.trim();
            currentToken = initialToken == null ? "" : initialToken.trim();
            previousToken = prevToken == null ? "" : prevToken.trim();
            checkInsByRoll.clear();
            rollByDeviceId.clear();
            subscribedDevices.clear();
            preparedWriteBuffers.clear();
            streamWriteBuffers.clear();
        }
        try {
            gattServer = bluetoothManager.openGattServer(appContext, gattCallback);
            if (gattServer == null) {
                notifyError("Could not open Bluetooth GATT server.");
                return false;
            }
            BluetoothGattService service = new BluetoothGattService(
                SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY
            );
            tokenCharacteristic = new BluetoothGattCharacteristic(
                TOKEN_CHAR_UUID,
                BluetoothGattCharacteristic.PROPERTY_READ | BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PERMISSION_READ
            );
            tokenCharacteristic.setValue(buildTokenPacketBytes());

            BluetoothGattDescriptor cccd = new BluetoothGattDescriptor(
                CCCD_UUID,
                BluetoothGattDescriptor.PERMISSION_READ | BluetoothGattDescriptor.PERMISSION_WRITE
            );
            cccd.setValue(BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE);
            tokenCharacteristic.addDescriptor(cccd);

            BluetoothGattCharacteristic checkInCharacteristic = new BluetoothGattCharacteristic(
                CHECKIN_CHAR_UUID,
                BluetoothGattCharacteristic.PROPERTY_WRITE | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
                BluetoothGattCharacteristic.PERMISSION_WRITE
            );

            service.addCharacteristic(tokenCharacteristic);
            service.addCharacteristic(checkInCharacteristic);

            if (!gattServer.addService(service)) {
                notifyError("Failed to register attendance GATT service.");
                stopServer();
                return false;
            }
            mainHandler.post(() -> { if (listener != null) listener.onServerReady(); });
            return true;
        } catch (Exception e) {
            notifyError("GATT server error: " + e.getMessage());
            stopServer();
            return false;
        }
    }

    @SuppressLint("MissingPermission")
    public void updateTokens(String newCurrentToken, String newPreviousToken, boolean active) {
        byte[] bytes;
        synchronized (stateLock) {
            this.currentToken = newCurrentToken == null ? "" : newCurrentToken.trim();
            this.previousToken = newPreviousToken == null ? "" : newPreviousToken.trim();
            this.sessionActive = active;
            bytes = buildTokenPacketBytes();
        }
        if (gattServer != null && tokenCharacteristic != null) {
            tokenCharacteristic.setValue(bytes);
            for (BluetoothDevice device : bluetoothManager.getConnectedDevices(BluetoothGattServer.GATT)) {
                if (subscribedDevices.contains(device.getAddress())) {
                    try { gattServer.notifyCharacteristicChanged(device, tokenCharacteristic, false); } catch (Exception ignored) {}
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    public void stopServer() {
        synchronized (stateLock) {
            sessionActive = false;
            currentToken = "";
            previousToken = "";
            subscribedDevices.clear();
            preparedWriteBuffers.clear();
            streamWriteBuffers.clear();
        }
        if (gattServer != null) {
            try { gattServer.clearServices(); } catch (Exception ignored) {}
            try { gattServer.close(); } catch (Exception ignored) {}
            gattServer = null;
            tokenCharacteristic = null;
        }
    }

    public HashMap<String, CheckInPayload> getSnapshotCopy() {
        synchronized (stateLock) { return new HashMap<>(checkInsByRoll); }
    }

    public void recordManualRoll(String roll, String name, String className) {
        String normRoll = normalizeRoll(roll);
        if (normRoll.isEmpty()) return;
        synchronized (stateLock) {
            checkInsByRoll.put(normRoll, new CheckInPayload(
                roll.trim(),
                name == null ? "" : name.trim(),
                className == null ? activeClassName : className.trim(),
                "MANUAL",
                currentToken,
                0,
                System.currentTimeMillis()
            ));
        }
    }

    public void removeManualRoll(String roll) {
        String normRoll = normalizeRoll(roll);
        if (normRoll.isEmpty()) return;
        synchronized (stateLock) { checkInsByRoll.remove(normRoll); }
    }

    private byte[] buildTokenPacketBytes() {
        return (currentToken + "|" + previousToken + "|" + (sessionActive ? "1" : "0"))
            .getBytes(StandardCharsets.UTF_8);
    }

    private static class ValidationResult {
        final boolean accepted;
        final String reason, roll, deviceId;
        final CheckInPayload payload;

        ValidationResult(boolean accepted, String reason, String roll, String deviceId, CheckInPayload payload) {
            this.accepted = accepted;
            this.reason = reason;
            this.roll = roll;
            this.deviceId = deviceId;
            this.payload = payload;
        }
    }

    private ValidationResult validateAndStoreCheckIn(String rawJson) {
        try {
            JSONObject obj = new JSONObject(rawJson);
            String rollRaw = obj.optString("r", obj.optString("roll", "")).trim();
            String name = obj.optString("n", obj.optString("name", "")).trim();
            String className = obj.optString("c", obj.optString("className", "")).trim();
            String deviceId = obj.optString("d", obj.optString("deviceId", "")).trim();
            String token = obj.optString("t", obj.optString("token", "")).trim();
            int rssi = obj.has("s") ? obj.optInt("s", 0) : obj.optInt("rssi", 0);

            String normRoll = normalizeRoll(rollRaw);
            if (normRoll.isEmpty() || deviceId.isEmpty() || token.isEmpty()) {
                return new ValidationResult(false, "MISSING_FIELDS", rollRaw, deviceId, null);
            }
            synchronized (stateLock) {
                if (!sessionActive) return new ValidationResult(false, "SESSION_CLOSED", normRoll, deviceId, null);
                if (!activeClassName.isEmpty() && !className.isEmpty()
                    && !sanitizeKey(activeClassName).equalsIgnoreCase(sanitizeKey(className))) {
                    return new ValidationResult(false, "CLASS_MISMATCH", normRoll, deviceId, null);
                }
                boolean tokenMatches = token.equals(currentToken)
                    || (!previousToken.isEmpty() && token.equals(previousToken));
                if (!tokenMatches) return new ValidationResult(false, "TOKEN_EXPIRED", normRoll, deviceId, null);

                String existingRollForDevice = rollByDeviceId.get(deviceId);
                if (existingRollForDevice != null && !existingRollForDevice.equals(normRoll)) {
                    return new ValidationResult(false, "DEVICE_ALREADY_USED", normRoll, deviceId, null);
                }
                CheckInPayload existing = checkInsByRoll.get(normRoll);
                if (existing != null && !"MANUAL".equals(existing.deviceId) && !existing.deviceId.equals(deviceId)) {
                    return new ValidationResult(false, "ROLL_ALREADY_MARKED", normRoll, deviceId, null);
                }
                CheckInPayload payload = new CheckInPayload(
                    rollRaw,
                    name,
                    activeClassName.isEmpty() ? className : activeClassName,
                    deviceId,
                    token,
                    rssi,
                    System.currentTimeMillis()
                );
                checkInsByRoll.put(normRoll, payload);
                rollByDeviceId.put(deviceId, normRoll);
                return new ValidationResult(true, "OK", normRoll, deviceId, payload);
            }
        } catch (Exception e) {
            Log.w(TAG, "INVALID_JSON len=" + (rawJson != null ? rawJson.length() : 0) + ": " + rawJson, e);
            return new ValidationResult(false, "INVALID_JSON", "", "", null);
        }
    }

    private void notifyRejected(String reason, String roll, String deviceId) {
        mainHandler.post(() -> { if (listener != null) listener.onCheckInRejected(reason, roll, deviceId); });
    }

    private void notifyError(String message) {
        mainHandler.post(() -> { if (listener != null) listener.onServerError(message); });
    }

    public static String normalizeRoll(String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.matches("\\d+")) return trimmed.replaceFirst("^0+(?!$)", "");
        return trimmed.toUpperCase(Locale.ROOT);
    }

    private static String sanitizeKey(String raw) {
        return raw == null ? "" : raw.trim().replaceAll("[^a-zA-Z0-9_-]", "_");
    }
}
