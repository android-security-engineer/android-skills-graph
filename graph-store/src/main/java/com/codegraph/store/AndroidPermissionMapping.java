package com.codegraph.store;

import java.util.*;

public class AndroidPermissionMapping {

    private static final Map<String, List<String>> METHOD_PERMISSIONS = new LinkedHashMap<>();

    static {
        // Network
        add("openConnection", "android.permission.INTERNET");
        add("getInputStream", "android.permission.INTERNET");
        add("getOutputStream", "android.permission.INTERNET");
        add("HttpURLConnection", "android.permission.INTERNET");
        add("URLConnection", "android.permission.INTERNET");

        // File I/O
        add("FileInputStream", "android.permission.READ_EXTERNAL_STORAGE");
        add("FileOutputStream", "android.permission.WRITE_EXTERNAL_STORAGE");
        add("openFileOutput", "android.permission.WRITE_EXTERNAL_STORAGE");
        add("openFileInput", "android.permission.READ_EXTERNAL_STORAGE");
        add("createNewFile", "android.permission.WRITE_EXTERNAL_STORAGE");
        add("deleteFile", "android.permission.WRITE_EXTERNAL_STORAGE");

        // Camera
        add("takePicture", "android.permission.CAMERA");
        add("takeVideo", "android.permission.CAMERA");
        add("Camera.open", "android.permission.CAMERA");

        // Location
        add("getLastKnownLocation", "android.permission.ACCESS_FINE_LOCATION");
        add("requestLocationUpdates", "android.permission.ACCESS_FINE_LOCATION");
        add("getLatitude", "android.permission.ACCESS_FINE_LOCATION");
        add("getLongitude", "android.permission.ACCESS_FINE_LOCATION");
        add("Geocoder", "android.permission.ACCESS_FINE_LOCATION");

        // Phone state
        add("getDeviceId", "android.permission.READ_PHONE_STATE");
        add("getSubscriberId", "android.permission.READ_PHONE_STATE");
        add("getLine1Number", "android.permission.READ_PHONE_STATE");
        add("getSimSerialNumber", "android.permission.READ_PHONE_STATE");

        // Contacts
        add("ContactsContract", "android.permission.READ_CONTACTS");
        add("insert", "android.permission.WRITE_CONTACTS");
        add("delete", "android.permission.WRITE_CONTACTS");

        // SMS
        add("sendTextMessage", "android.permission.SEND_SMS");
        add("sendMultipartTextMessage", "android.permission.SEND_SMS");
        add("getDefault", "android.permission.READ_SMS");

        // Call log
        add("CallLog", "android.permission.READ_CALL_LOG");

        // WiFi
        add("getConnectionInfo", "android.permission.ACCESS_WIFI_STATE");
        add("getScanResults", "android.permission.ACCESS_WIFI_STATE");
        add("startScan", "android.permission.ACCESS_WIFI_STATE");

        // Bluetooth
        add("getDefaultAdapter", "android.permission.BLUETOOTH_CONNECT");
        add("startDiscovery", "android.permission.BLUETOOTH_SCAN");

        // Audio recording
        add("MediaRecorder", "android.permission.RECORD_AUDIO");
        add("startRecording", "android.permission.RECORD_AUDIO");
        add("AudioRecord", "android.permission.RECORD_AUDIO");

        // Calendar
        add("Events", "android.permission.READ_CALENDAR");
        add("CalendarContract", "android.permission.READ_CALENDAR");
    }

    private static void add(String methodPattern, String... permissions) {
        METHOD_PERMISSIONS.put(methodPattern, List.of(permissions));
    }

    public static List<Map<String, Object>> analyze(List<Map<String, Object>> nodes) {
        List<Map<String, Object>> findings = new ArrayList<>();
        Set<String> seenNodeIds = new HashSet<>();
        for (Map<String, Object> node : nodes) {
            String name = String.valueOf(node.getOrDefault("name", ""));
            String nodeId = String.valueOf(node.getOrDefault("id", ""));
            if (seenNodeIds.contains(nodeId)) continue;
            for (var entry : METHOD_PERMISSIONS.entrySet()) {
                if (name.contains(entry.getKey())) {
                    Map<String, Object> finding = new LinkedHashMap<>();
                    finding.put("nodeId", nodeId);
                    finding.put("nodeName", name);
                    finding.put("nodeType", node.getOrDefault("type", "Unknown"));
                    finding.put("permissions", entry.getValue());
                    finding.put("matchedPattern", entry.getKey());
                    findings.add(finding);
                    seenNodeIds.add(nodeId);
                    break;
                }
            }
        }
        return findings;
    }

    public static Set<String> collectUniquePermissions(List<Map<String, Object>> findings) {
        Set<String> permissions = new LinkedHashSet<>();
        for (Map<String, Object> finding : findings) {
            @SuppressWarnings("unchecked")
            List<String> perms = (List<String>) finding.get("permissions");
            permissions.addAll(perms);
        }
        return permissions;
    }
}
