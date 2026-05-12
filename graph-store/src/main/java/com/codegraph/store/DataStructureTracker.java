package com.codegraph.store;

import java.util.*;
import java.util.regex.*;

public class DataStructureTracker {

    private static final Pattern PREF_KEY_PATTERN = Pattern.compile(
        "getString|putString|getInt|putInt|getBoolean|putBoolean|getFloat|putFloat|getLong|putLong|getStringSet|putStringSet");
    private static final Pattern SQLITE_OP_PATTERN = Pattern.compile(
        "execSQL|insert|delete|update|query|rawQuery|compileStatement");
    private static final Pattern BUNDLE_KEY_PATTERN = Pattern.compile(
        "putExtra|getExtra|getStringExtra|getIntExtra|getBooleanExtra|getParcelableExtra|getSerializable");

    public static List<Map<String, Object>> detectStructures(Set<String> nodeNames) {
        List<Map<String, Object>> structures = new ArrayList<>();
        Map<String, Map<String, Object>> prefKeys = new LinkedHashMap<>();
        Map<String, Map<String, Object>> sqliteOps = new LinkedHashMap<>();
        Map<String, Map<String, Object>> bundleKeys = new LinkedHashMap<>();

        for (String name : nodeNames) {
            String truncated = name.length() > 80 ? name.substring(0, 80) + "..." : name;

            if (name.contains("SharedPreferences") || name.contains("getSharedPreferences")
                || PREF_KEY_PATTERN.matcher(name).find()) {
                String key = name.contains("SharedPreferences") ? "shared_prefs" : "pref_operation";
                prefKeys.computeIfAbsent(key, k -> {
                    Map<String, Object> s = new LinkedHashMap<>();
                    s.put("type", "SharedPreferences");
                    s.put("name", key);
                    s.put("operations", new ArrayList<String>());
                    return s;
                });
                @SuppressWarnings("unchecked")
                List<String> ops = (List<String>) prefKeys.get(key).get("operations");
                ops.add(truncated);
            }

            if (name.contains("SQLiteDatabase") || name.contains("SQLiteOpenHelper")
                || SQLITE_OP_PATTERN.matcher(name).find()) {
                sqliteOps.computeIfAbsent("sqlite_db", k -> {
                    Map<String, Object> s = new LinkedHashMap<>();
                    s.put("type", "SQLite");
                    s.put("name", "sqlite_db");
                    s.put("operations", new ArrayList<String>());
                    return s;
                });
                @SuppressWarnings("unchecked")
                List<String> ops = (List<String>) sqliteOps.get("sqlite_db").get("operations");
                ops.add(truncated);
            }

            if (BUNDLE_KEY_PATTERN.matcher(name).find()) {
                bundleKeys.computeIfAbsent("intent_extras", k -> {
                    Map<String, Object> s = new LinkedHashMap<>();
                    s.put("type", "Bundle/Intent");
                    s.put("name", "intent_extras");
                    s.put("operations", new ArrayList<String>());
                    return s;
                });
                @SuppressWarnings("unchecked")
                List<String> ops = (List<String>) bundleKeys.get("intent_extras").get("operations");
                ops.add(truncated);
            }

            if (name.contains("FileOutputStream") || name.contains("FileInputStream")
                || name.contains("openFileOutput") || name.contains("openFileInput")) {
                Map<String, Object> fileStruct = new LinkedHashMap<>();
                fileStruct.put("type", "FileIO");
                fileStruct.put("name", name.contains("openFile") ? "internal_file" : "file_io");
                fileStruct.put("operations", List.of(truncated));
                structures.add(fileStruct);
            }

            if (name.contains("RoomDatabase") || name.contains("@Entity") || name.contains("@Dao")
                || name.contains("Dao.") || name.contains("Repository")) {
                Map<String, Object> orm = new LinkedHashMap<>();
                orm.put("type", "ORM/Room");
                orm.put("name", name.contains("Dao") ? "room_dao" : "room_db");
                orm.put("operations", List.of(truncated));
                structures.add(orm);
            }
        }

        structures.addAll(prefKeys.values());
        structures.addAll(sqliteOps.values());
        structures.addAll(bundleKeys.values());
        return structures;
    }

    public static Map<String, Object> buildSummary(List<Map<String, Object>> structures) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalStructures", structures.size());
        Map<String, Long> byType = new LinkedHashMap<>();
        for (Map<String, Object> s : structures) {
            String type = String.valueOf(s.get("type"));
            byType.merge(type, 1L, Long::sum);
        }
        summary.put("byType", byType);
        summary.put("summary", "Data structures: " + structures.size() +
            " detected, types: " + byType);
        return summary;
    }
}
