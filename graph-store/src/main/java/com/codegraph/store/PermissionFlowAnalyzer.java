package com.codegraph.store;

import java.util.*;

public class PermissionFlowAnalyzer {

    private static final Map<String, String> PERMISSION_API_MAP = Map.ofEntries(
        Map.entry("sendTextMessage", "SEND_SMS"),
        Map.entry("SmsManager", "SEND_SMS"),
        Map.entry("CAMERA", "CAMERA"),
        Map.entry("openCamera", "CAMERA"),
        Map.entry("MediaRecorder", "RECORD_AUDIO"),
        Map.entry("AudioRecord", "RECORD_AUDIO"),
        Map.entry("ACCESS_FINE_LOCATION", "ACCESS_FINE_LOCATION"),
        Map.entry("getLastKnownLocation", "ACCESS_FINE_LOCATION"),
        Map.entry("requestLocationUpdates", "ACCESS_FINE_LOCATION"),
        Map.entry("READ_CONTACTS", "READ_CONTACTS"),
        Map.entry("ContactsContract", "READ_CONTACTS"),
        Map.entry("READ_CALL_LOG", "READ_CALL_LOG"),
        Map.entry("CALL_PHONE", "CALL_PHONE"),
        Map.entry("BLUETOOTH_CONNECT", "BLUETOOTH_CONNECT"),
        Map.entry("READ_EXTERNAL_STORAGE", "READ_EXTERNAL_STORAGE"),
        Map.entry("WRITE_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE"),
        Map.entry("getExternalStorageDirectory", "WRITE_EXTERNAL_STORAGE"),
        Map.entry("READ_PHONE_STATE", "READ_PHONE_STATE"),
        Map.entry("getDeviceId", "READ_PHONE_STATE"),
        Map.entry("getBodySensors", "BODY_SENSORS"),
        Map.entry("RECORD_AUDIO", "RECORD_AUDIO"),
        Map.entry("processOutgoingCalls", "PROCESS_OUTGOING_CALLS")
    );

    private static final Set<String> CHECK_INDICATORS = Set.of(
        "checkPermission", "checkSelfPermission", "requestPermissions",
        "onRequestPermissionsResult", "isGranted", "shouldShowRequestPermissionRationale",
        "PackageManager.PERMISSION_GRANTED", "ContextCompat.checkSelfPermission",
        "ActivityCompat.requestPermissions"
    );

    public static List<Map<String, Object>> findProtectedApis(Set<String> nodeNames) {
        List<Map<String, Object>> apis = new ArrayList<>();
        for (String name : nodeNames) {
            for (Map.Entry<String, String> entry : PERMISSION_API_MAP.entrySet()) {
                if (name.contains(entry.getKey())) {
                    Map<String, Object> api = new LinkedHashMap<>();
                    api.put("nodeName", name);
                    api.put("requiredPermission", entry.getValue());
                    api.put("trigger", entry.getKey());
                    apis.add(api);
                    break;
                }
            }
        }
        return apis;
    }

    public static List<Map<String, Object>> findPermissionChecks(Set<String> nodeNames) {
        List<Map<String, Object>> checks = new ArrayList<>();
        for (String name : nodeNames) {
            for (String indicator : CHECK_INDICATORS) {
                if (name.contains(indicator)) {
                    Map<String, Object> check = new LinkedHashMap<>();
                    check.put("nodeName", name);
                    check.put("checkType", indicator);
                    checks.add(check);
                    break;
                }
            }
        }
        return checks;
    }

    public static Map<String, Object> buildPermissionSummary(
            List<Map<String, Object>> checks, List<Map<String, Object>> apis) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("permissionCheckCount", checks.size());
        summary.put("protectedApiCount", apis.size());

        Set<String> checkedPerms = new HashSet<>();
        for (Map<String, Object> c : checks) {
            String name = String.valueOf(c.get("nodeName")).toLowerCase();
            if (name.contains("sms")) checkedPerms.add("SEND_SMS");
            if (name.contains("camera")) checkedPerms.add("CAMERA");
            if (name.contains("location")) checkedPerms.add("ACCESS_FINE_LOCATION");
            if (name.contains("contact")) checkedPerms.add("READ_CONTACTS");
            if (name.contains("audio") || name.contains("record")) checkedPerms.add("RECORD_AUDIO");
            if (name.contains("storage")) checkedPerms.add("WRITE_EXTERNAL_STORAGE");
        }

        Set<String> usedPerms = new HashSet<>();
        for (Map<String, Object> a : apis) {
            usedPerms.add(String.valueOf(a.get("requiredPermission")));
        }

        Set<String> uncheckedPerms = new LinkedHashSet<>(usedPerms);
        uncheckedPerms.removeAll(checkedPerms);
        summary.put("uncheckedPermissions", new ArrayList<>(uncheckedPerms));
        summary.put("summary", "Permission flow: " + apis.size() +
            " protected API call(s), " + checks.size() + " permission check(s), " +
            uncheckedPerms.size() + " unchecked permission(s)");
        return summary;
    }
}
