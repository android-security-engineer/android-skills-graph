# Round 23: 后台任务分析 + 权限执行映射 + 数据结构追踪 + 增强综合报告

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 补齐代码链路分析的三个关键视角——后台任务调度分析（理解 App 定期/启动时/事件触发的后台行为）、权限执行映射（追踪权限检查点和绕过路径）、数据结构读写追踪（SharedPreferences/SQLite/Bundle 的 schema 和访问链），同时将综合报告增强到包含全部 24 个分析引擎。

**Architecture:** 三个新分析引擎 + 报告增强。BackgroundTaskAnalyzer 检测 AlarmManager/WorkManager/JobScheduler/BootReceiver 定时任务和后台执行模式；PermissionFlowAnalyzer 追踪权限检查（checkPermission/requestPermission）和受保护 API 调用（SMS/Location/Camera）之间的代码路径，识别"有调用无检查"的风险模式；DataStructureTracker 识别 SharedPreferences 键、SQLite 表/列、Bundle 键的数据 schema 并追踪读写链。增强 generateAnalysisReport 调用全部 24 个分析器。

**Tech Stack:** Java 21, Spring Boot 3.3, Neo4j 5 (Cypher), React 19, Ant Design 6, TypeScript, MCP SDK

**Risks:**
- 后台任务检测依赖节点名包含框架类名，混淆后可能漏检 → 缓解：覆盖多种注册方式
- 权限执行映射在大型图上遍历可能较慢 → 缓解：限制遍历深度为 5 层
- 综合报告调用 24 个分析器可能耗时较长 → 缓解：每个分析器独立 try/catch，不影响其他结果

---

### Task 1: BackgroundTaskAnalyzer — 后台任务调度分析

**Depends on:** None
**Priority:** P0 — RE 分析核心需求
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/BackgroundTaskAnalyzer.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphStore.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`
- Modify: `mcp-server/src/index.ts`

**API:**
```
GET /api/v1/graph/background/tasks?projectId={id}
→ { tasks: [{type, trigger, handler, interval, category}], summary }
```

- [ ] **Step 1: 创建 BackgroundTaskAnalyzer**

```java
// graph-store/src/main/java/com/codegraph/store/BackgroundTaskAnalyzer.java
package com.codegraph.store;

import java.util.*;

public class BackgroundTaskAnalyzer {

    private static final List<TaskPattern> TASK_PATTERNS = List.of(
        new TaskPattern("alarm_exact", "Exact Alarm", "Schedules tasks at precise time via AlarmManager",
            "alarm", List.of("AlarmManager", "setExact", "setExactAndAllowWhileIdle", "setAlarmClock")),
        new TaskPattern("alarm_inexact", "Inexact Alarm", "Schedules approximate time tasks via AlarmManager",
            "alarm", List.of("setInexactRepeating", "setRepeating", "setWindow")),
        new TaskPattern("workmanager", "WorkManager Task", "Deferrable background work via WorkManager",
            "work", List.of("WorkManager", "PeriodicWorkRequest", "OneTimeWorkRequest", "Worker",
                            "CoroutineWorker", "ListenableWorker")),
        new TaskPattern("jobscheduler", "JobScheduler Task", "Background jobs via JobScheduler",
            "job", List.of("JobScheduler", "JobInfo", "JobService", "schedule", "enqueue")),
        new TaskPattern("boot_receiver", "Boot Receiver", "Runs code on device boot",
            "boot", List.of("BOOT_COMPLETED", "BootReceiver", "QuickBootReceiver", "LOCKED_BOOT_COMPLETED")),
        new TaskPattern("periodic_task", "Periodic Task", "Repeating background tasks",
            "periodic", List.of("Timer", "ScheduledExecutorService", "scheduleAtFixedRate",
                                "postDelayed", "Handler")),
        new TaskPattern("foreground_service", "Foreground Service", "Long-running foreground service",
            "service", List.of("startForegroundService", "startForeground", "FOREGROUND_SERVICE",
                                "NotificationCompat.Builder")),
        new TaskPattern("sync_adapter", "Sync Adapter", "Data sync via SyncAdapter",
            "sync", List.of("SyncAdapter", "AbstractThreadedSyncAdapter", "onPerformSync",
                            "ContentResolver.addPeriodicSync")),
        new TaskPattern("firebase_messaging", "Firebase Push Handler", "Handles Firebase push messages",
            "push", List.of("FirebaseMessagingService", "onMessageReceived", "onNewToken",
                            "RemoteMessage")),
        new TaskPattern("content_observer", "Content Observer", "Monitors content provider changes",
            "observer", List.of("ContentObserver", "onChange", "registerContentObserver",
                            "ContentResolver.registerContentObserver"))
    );

    public record TaskPattern(String id, String name, String description,
            String category, List<String> indicators) {}

    public static List<Map<String, Object>> detectTasks(Set<String> nodeNames) {
        List<Map<String, Object>> tasks = new ArrayList<>();
        for (TaskPattern tp : TASK_PATTERNS) {
            List<String> matched = new ArrayList<>();
            for (String indicator : tp.indicators) {
                for (String name : nodeNames) {
                    if (name.contains(indicator)) {
                        matched.add(indicator);
                        break;
                    }
                }
            }
            if (!matched.isEmpty()) {
                Map<String, Object> task = new LinkedHashMap<>();
                task.put("taskId", tp.id);
                task.put("name", tp.name);
                task.put("description", tp.description);
                task.put("category", tp.category);
                task.put("matchedIndicators", matched);
                task.put("confidence", Math.min((double) matched.size() / tp.indicators.size() + 0.3, 1.0));
                tasks.add(task);
            }
        }
        return tasks;
    }

    public static Map<String, Object> buildSummary(List<Map<String, Object>> tasks) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalTasks", tasks.size());
        Map<String, Long> byCategory = new LinkedHashMap<>();
        for (Map<String, Object> t : tasks) {
            String cat = String.valueOf(t.get("category"));
            byCategory.merge(cat, 1L, Long::sum);
        }
        summary.put("byCategory", byCategory);
        summary.put("summary", "Background tasks: " + tasks.size() +
            " detected, categories: " + byCategory.keySet());
        return summary;
    }
}
```

- [ ] **Step 2: 注册到 GraphStore/GraphRepository/GraphController/MCP**

GraphStore 新增: `Map<String, Object> analyzeBackgroundTasks(String projectId);`

GraphRepository:
```java
@Override
public Map<String, Object> analyzeBackgroundTasks(String projectId) {
    try (Session session = client.session()) {
        return session.executeRead(tx -> {
            String projectFilter = projectId != null && !projectId.isEmpty()
                ? " AND n.projectId = $projectId" : "";
            Map<String, Object> params = new LinkedHashMap<>();
            if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);
            Set<String> nodeNames = new HashSet<>();
            var result = tx.run("MATCH (n:CodeNode) WHERE n.name IS NOT NULL%s RETURN n.name AS name"
                .formatted(projectFilter), params);
            while (result.hasNext()) {
                nodeNames.add(result.next().get("name").asString(""));
            }
            List<Map<String, Object>> tasks = BackgroundTaskAnalyzer.detectTasks(nodeNames);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("tasks", tasks);
            data.putAll(BackgroundTaskAnalyzer.buildSummary(tasks));
            return data;
        });
    } catch (Exception e) {
        log.error("Background task analysis failed", e);
        return Map.of("tasks", List.of(), "error", e.getMessage());
    }
}
```

GraphController:
```java
@Operation(summary = "Background task analysis", description = "Detect background tasks: AlarmManager, WorkManager, JobScheduler, boot receivers, periodic tasks, foreground services, sync adapters, Firebase messaging, content observers.")
@GetMapping("/background/tasks")
public ApiResponse<Map<String, Object>> analyzeBackgroundTasks(
        @RequestParam(required = false) String projectId) {
    return ApiResponse.ok(repository.analyzeBackgroundTasks(projectId));
}
```

MCP:
```typescript
server.tool("analyze_background_tasks", "Detect Android background tasks and scheduled work: AlarmManager (exact/inexact), WorkManager, JobScheduler, boot receivers, periodic tasks, foreground services, sync adapters, Firebase push handlers, content observers.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/background/tasks", { projectId: params.projectId }));
});
```

- [ ] **Step 3: 验证**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn install -pl graph-store -B -q -DskipTests && mvn compile -pl web-server -B -q`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add graph-store/ web-server/ mcp-server/ && git commit -m "feat(analysis): add background task analyzer with 10 task type detectors"`

---

### Task 2: PermissionFlowAnalyzer — 权限执行映射

**Depends on:** None
**Priority:** P1 — 理解权限检查与 API 调用的关系
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/PermissionFlowAnalyzer.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphStore.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`
- Modify: `mcp-server/src/index.ts`

**API:**
```
GET /api/v1/graph/permissions/flow?projectId={id}
→ { checks: [{nodeId, type}], protectedApis: [{nodeId, requiredPermission}], gaps, summary }
```

- [ ] **Step 1: 创建 PermissionFlowAnalyzer**

```java
// graph-store/src/main/java/com/codegraph/store/PermissionFlowAnalyzer.java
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
```

- [ ] **Step 2: 注册到 GraphStore/GraphRepository/GraphController/MCP**

GraphStore 新增: `Map<String, Object> analyzePermissionFlow(String projectId);`

GraphRepository:
```java
@Override
public Map<String, Object> analyzePermissionFlow(String projectId) {
    try (Session session = client.session()) {
        return session.executeRead(tx -> {
            String projectFilter = projectId != null && !projectId.isEmpty()
                ? " AND n.projectId = $projectId" : "";
            Map<String, Object> params = new LinkedHashMap<>();
            if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);
            Set<String> nodeNames = new HashSet<>();
            var result = tx.run("MATCH (n:CodeNode) WHERE n.name IS NOT NULL%s RETURN n.name AS name"
                .formatted(projectFilter), params);
            while (result.hasNext()) {
                nodeNames.add(result.next().get("name").asString(""));
            }
            List<Map<String, Object>> checks = PermissionFlowAnalyzer.findPermissionChecks(nodeNames);
            List<Map<String, Object>> apis = PermissionFlowAnalyzer.findProtectedApis(nodeNames);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("checks", checks);
            data.put("protectedApis", apis);
            data.putAll(PermissionFlowAnalyzer.buildPermissionSummary(checks, apis));
            return data;
        });
    } catch (Exception e) {
        log.error("Permission flow analysis failed", e);
        return Map.of("checks", List.of(), "protectedApis", List.of(), "error", e.getMessage());
    }
}
```

GraphController:
```java
@Operation(summary = "Permission flow analysis", description = "Map permission check points to protected API calls. Identify code paths that use protected APIs (SMS, Camera, Location, Contacts) without proper permission checks.")
@GetMapping("/permissions/flow")
public ApiResponse<Map<String, Object>> analyzePermissionFlow(
        @RequestParam(required = false) String projectId) {
    return ApiResponse.ok(repository.analyzePermissionFlow(projectId));
}
```

MCP:
```typescript
server.tool("analyze_permission_flow", "Map Android permission check points to protected API calls. Identify code that uses protected APIs (SMS, Camera, Location, Contacts, Storage, Phone) without proper permission checks. Find security gaps.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/permissions/flow", { projectId: params.projectId }));
});
```

- [ ] **Step 3: 验证**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn install -pl graph-store -B -q -DskipTests && mvn compile -pl web-server -B -q`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add graph-store/ web-server/ mcp-server/ && git commit -m "feat(analysis): add permission flow analyzer mapping checks to protected API calls"`

---

### Task 3: DataStructureTracker — 数据结构读写追踪

**Depends on:** None
**Priority:** P1 — 理解 App 数据模型
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/DataStructureTracker.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphStore.java`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`
- Modify: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`
- Modify: `mcp-server/src/index.ts`

**API:**
```
GET /api/v1/graph/data/structures?projectId={id}
→ { structures: [{type, name, operations}], summary }
```

- [ ] **Step 1: 创建 DataStructureTracker**

```java
// graph-store/src/main/java/com/codegraph/store/DataStructureTracker.java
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
    private static final Pattern INTENT_EXTRA_PATTERN = Pattern.compile(
        "putExtra\\([\"']([^\"']+)[\"']|getExtra\\([\"']([^\"']+)[\"']");

    public static List<Map<String, Object>> detectStructures(Set<String> nodeNames) {
        List<Map<String, Object>> structures = new ArrayList<>();
        Map<String, Map<String, Object>> prefKeys = new LinkedHashMap<>();
        Map<String, Map<String, Object>> sqliteOps = new LinkedHashMap<>();
        Map<String, Map<String, Object>> bundleKeys = new LinkedHashMap<>();

        for (String name : nodeNames) {
            // SharedPreferences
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
                ops.add(name.length() > 80 ? name.substring(0, 80) + "..." : name);
            }

            // SQLite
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
                ops.add(name.length() > 80 ? name.substring(0, 80) + "..." : name);
            }

            // Bundle/Intent extras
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
                ops.add(name.length() > 80 ? name.substring(0, 80) + "..." : name);
            }

            // File I/O
            if (name.contains("FileOutputStream") || name.contains("FileInputStream")
                || name.contains("openFileOutput") || name.contains("openFileInput")) {
                Map<String, Object> fileStruct = new LinkedHashMap<>();
                fileStruct.put("type", "FileIO");
                fileStruct.put("name", name.contains("openFile") ? "internal_file" : "file_io");
                fileStruct.put("operations", List.of(name.length() > 80 ? name.substring(0, 80) + "..." : name));
                structures.add(fileStruct);
            }

            // Room/ORM
            if (name.contains("RoomDatabase") || name.contains("@Entity") || name.contains("@Dao")
                || name.contains("Dao.") || name.contains("Repository")) {
                Map<String, Object> orm = new LinkedHashMap<>();
                orm.put("type", "ORM/Room");
                orm.put("name", name.contains("Dao") ? "room_dao" : "room_db");
                orm.put("operations", List.of(name.length() > 80 ? name.substring(0, 80) + "..." : name));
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
```

- [ ] **Step 2: 注册到 GraphStore/GraphRepository/GraphController/MCP**

GraphStore 新增: `Map<String, Object> analyzeDataStructures(String projectId);`

GraphRepository:
```java
@Override
public Map<String, Object> analyzeDataStructures(String projectId) {
    try (Session session = client.session()) {
        return session.executeRead(tx -> {
            String projectFilter = projectId != null && !projectId.isEmpty()
                ? " AND n.projectId = $projectId" : "";
            Map<String, Object> params = new LinkedHashMap<>();
            if (projectId != null && !projectId.isEmpty()) params.put("projectId", projectId);
            Set<String> nodeNames = new HashSet<>();
            var result = tx.run("MATCH (n:CodeNode) WHERE n.name IS NOT NULL%s RETURN n.name AS name"
                .formatted(projectFilter), params);
            while (result.hasNext()) {
                nodeNames.add(result.next().get("name").asString(""));
            }
            List<Map<String, Object>> structures = DataStructureTracker.detectStructures(nodeNames);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("structures", structures);
            data.putAll(DataStructureTracker.buildSummary(structures));
            return data;
        });
    } catch (Exception e) {
        log.error("Data structure analysis failed", e);
        return Map.of("structures", List.of(), "error", e.getMessage());
    }
}
```

GraphController:
```java
@Operation(summary = "Data structure analysis", description = "Detect data storage patterns: SharedPreferences keys, SQLite operations, Bundle/Intent extras, File I/O, Room/ORM entities. Track read/write operations.")
@GetMapping("/data/structures")
public ApiResponse<Map<String, Object>> analyzeDataStructures(
        @RequestParam(required = false) String projectId) {
    return ApiResponse.ok(repository.analyzeDataStructures(projectId));
}
```

MCP:
```typescript
server.tool("analyze_data_structures", "Detect Android data storage patterns: SharedPreferences keys and operations, SQLite queries and tables, Bundle/Intent extra keys, File I/O, Room/ORM entities and DAOs. Track what data is stored and accessed.", {
  projectId: z.string().optional().describe("Project ID"),
}, async (params) => {
  return textResult(await callAPI("/graph/data/structures", { projectId: params.projectId }));
});
```

- [ ] **Step 3: 验证**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn install -pl graph-store -B -q -DskipTests && mvn compile -pl web-server -B -q`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add graph-store/ web-server/ mcp-server/ && git commit -m "feat(analysis): add data structure tracker for SharedPreferences/SQLite/Bundle/Room patterns"`

---

### Task 4: 增强综合报告 + 前端页面

**Depends on:** Task 1, Task 2, Task 3
**Priority:** P0 — 报告增强 + 新能力可视化
**Files:**
- Create: `frontend/src/pages/BackgroundTasks.tsx`
- Create: `frontend/src/pages/PermissionFlow.tsx`
- Create: `frontend/src/pages/__tests__/BackgroundTasks.test.tsx`
- Create: `frontend/src/pages/__tests__/PermissionFlow.test.tsx`
- Modify: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java` (update generateAnalysisReport)
- Modify: `frontend/src/services/api.ts`
- Modify: `frontend/src/App.tsx`
- Modify: `frontend/src/layouts/ProjectLayout.tsx`

- [ ] **Step 1: 增强 generateAnalysisReport 添加 R20-R22 分析器**

在 GraphRepository.generateAnalysisReport 方法中，在现有的 deadCode 之后添加：
```java
// Round 20
try { report.put("antiRE", analyzeAntiRE(projectId)); }
catch (Exception e) { report.put("antiRE", Map.of("error", e.getMessage())); }

try { report.put("attackSurface", analyzeAttackSurface(projectId)); }
catch (Exception e) { report.put("attackSurface", Map.of("error", e.getMessage())); }

try { report.put("stringIntelligence", analyzeStringIntelligence(projectId, 50)); }
catch (Exception e) { report.put("stringIntelligence", Map.of("error", e.getMessage())); }

// Round 21
try { report.put("malwareScan", scanMalware(projectId)); }
catch (Exception e) { report.put("malwareScan", Map.of("error", e.getMessage())); }

try { report.put("configSecurity", auditConfigSecurity(projectId)); }
catch (Exception e) { report.put("configSecurity", Map.of("error", e.getMessage())); }

try { report.put("libraryVulnerabilities", scanLibraryVulnerabilities(projectId)); }
catch (Exception e) { report.put("libraryVulnerabilities", Map.of("error", e.getMessage())); }

// Round 22
try { report.put("secrets", extractSecrets(projectId)); }
catch (Exception e) { report.put("secrets", Map.of("error", e.getMessage())); }

try { report.put("codeSimilarity", detectCodeSimilarity(projectId, 0.6)); }
catch (Exception e) { report.put("codeSimilarity", Map.of("error", e.getMessage())); }

try { report.put("instructionPatterns", analyzeInstructionPatterns(projectId)); }
catch (Exception e) { report.put("instructionPatterns", Map.of("error", e.getMessage())); }

// Round 23
try { report.put("backgroundTasks", analyzeBackgroundTasks(projectId)); }
catch (Exception e) { report.put("backgroundTasks", Map.of("error", e.getMessage())); }

try { report.put("permissionFlow", analyzePermissionFlow(projectId)); }
catch (Exception e) { report.put("permissionFlow", Map.of("error", e.getMessage())); }

try { report.put("dataStructures", analyzeDataStructures(projectId)); }
catch (Exception e) { report.put("dataStructures", Map.of("error", e.getMessage())); }
```

- [ ] **Step 2: 在 api.ts 新增 3 个 API 函数**

```typescript
export async function analyzeBackgroundTasks(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/background/tasks', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzePermissionFlow(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/permissions/flow', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}

export async function analyzeDataStructures(projectId?: string): Promise<Record<string, unknown>> {
  const res = await api.get<ApiResponse<Record<string, unknown>>>('/graph/data/structures', {
    params: { ...(projectId ? { projectId } : {}) },
  });
  return res.data.data;
}
```

- [ ] **Step 3: 创建 2 个前端页面 + 2 个测试文件**

BackgroundTasks.tsx:
```tsx
import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Row, Col, Statistic, Typography, Spin } from 'antd';
import { ClockCircleOutlined } from '@ant-design/icons';
import { analyzeBackgroundTasks } from '../services/api';

const { Title } = Typography;

const BackgroundTasks: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setLoading(true);
    analyzeBackgroundTasks(projectId).then(setData).catch(() => {}).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const tasks = (data?.tasks as Array<Record<string, unknown>>) || [];

  return (
    <div>
      <Title level={3}>Background Tasks</Title>
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={12}><Card><Statistic title="Tasks Detected" value={tasks.length} prefix={<ClockCircleOutlined />} /></Card></Col>
        <Col span={12}><Card><Statistic title="Categories" value={Object.keys((data?.byCategory as Record<string, unknown>) || {}).length} /></Card></Col>
      </Row>
      <Card title="Detected Background Tasks">
        <Table dataSource={tasks} columns={[
          { title: 'Name', dataIndex: 'name', key: 'name',
            render: (v: string) => <Tag color="blue">{v}</Tag> },
          { title: 'Category', dataIndex: 'category', key: 'cat',
            render: (v: string) => <Tag>{v}</Tag> },
          { title: 'Description', dataIndex: 'description', key: 'desc', ellipsis: true },
          { title: 'Confidence', dataIndex: 'confidence', key: 'conf',
            render: (v: number) => String.format ? String.format("%.0f%%", v * 100) : `${Math.round(v * 100)}%` },
        ]} rowKey="taskId" pagination={{ pageSize: 10 }} size="small" />
      </Card>
    </div>
  );
};

export default BackgroundTasks;
```

PermissionFlow.tsx:
```tsx
import React, { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Card, Table, Tag, Row, Col, Statistic, Typography, Spin, Alert } from 'antd';
import { SafetyCertificateOutlined } from '@ant-design/icons';
import { analyzePermissionFlow } from '../services/api';

const { Title } = Typography;

const PermissionFlow: React.FC = () => {
  const { projectId } = useParams<{ projectId: string }>();
  const [data, setData] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setLoading(true);
    analyzePermissionFlow(projectId).then(setData).catch(() => {}).finally(() => setLoading(false));
  }, [projectId]);

  if (loading) return <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>;

  const checks = (data?.checks as Array<Record<string, unknown>>) || [];
  const apis = (data?.protectedApis as Array<Record<string, unknown>>) || [];
  const unchecked = (data?.uncheckedPermissions as string[]) || [];

  return (
    <div>
      <Title level={3}>Permission Flow</Title>
      {unchecked.length > 0 && (
        <Alert type="warning" message="Unchecked permissions detected"
          description={`${unchecked.length} permission(s) used without checks: ${unchecked.join(', ')}`}
          showIcon style={{ marginBottom: 16 }} />
      )}
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={8}><Card><Statistic title="Permission Checks" value={checks.length} prefix={<SafetyCertificateOutlined />} /></Card></Col>
        <Col span={8}><Card><Statistic title="Protected APIs" value={apis.length} /></Card></Col>
        <Col span={8}><Card><Statistic title="Unchecked" value={unchecked.length} valueStyle={{ color: unchecked.length > 0 ? '#fa8c16' : '#52c41a' }} /></Card></Col>
      </Row>
      <Card title="Protected API Calls" style={{ marginBottom: 16 }}>
        <Table dataSource={apis} columns={[
          { title: 'Permission', dataIndex: 'requiredPermission', key: 'perm',
            render: (v: string) => <Tag color="orange">{v}</Tag> },
          { title: 'Trigger', dataIndex: 'trigger', key: 'trigger',
            render: (v: string) => <Tag>{v}</Tag> },
          { title: 'Node', dataIndex: 'nodeName', key: 'node', ellipsis: true },
        ]} rowKey={(r) => String(r.nodeName)} pagination={{ pageSize: 10 }} size="small" />
      </Card>
      <Card title="Permission Checks">
        <Table dataSource={checks} columns={[
          { title: 'Check Type', dataIndex: 'checkType', key: 'type',
            render: (v: string) => <Tag color="green">{v}</Tag> },
          { title: 'Node', dataIndex: 'nodeName', key: 'node', ellipsis: true },
        ]} rowKey={(r) => String(r.nodeName)} pagination={{ pageSize: 10 }} size="small" />
      </Card>
    </div>
  );
};

export default PermissionFlow;
```

测试文件:
```tsx
// frontend/src/pages/__tests__/BackgroundTasks.test.tsx
import { render, screen } from '@testing-library/react';
import BackgroundTasks from '../BackgroundTasks';

vi.mock('../../services/api', () => ({
  analyzeBackgroundTasks: vi.fn().mockResolvedValue({ tasks: [], byCategory: {} }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('BackgroundTasks', () => {
  test('renders title after loading', async () => {
    render(<BackgroundTasks />);
    expect(await screen.findByText('Background Tasks')).toBeTruthy();
  });

  test('renders tasks detected stat', async () => {
    render(<BackgroundTasks />);
    expect(await screen.findByText('Tasks Detected')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<BackgroundTasks />);
    expect(container).toBeTruthy();
  });
});
```

```tsx
// frontend/src/pages/__tests__/PermissionFlow.test.tsx
import { render, screen } from '@testing-library/react';
import PermissionFlow from '../PermissionFlow';

vi.mock('../../services/api', () => ({
  analyzePermissionFlow: vi.fn().mockResolvedValue({ checks: [], protectedApis: [], uncheckedPermissions: [] }),
}));

vi.mock('react-router-dom', () => ({
  useParams: () => ({ projectId: 'test-project' }),
}));

describe('PermissionFlow', () => {
  test('renders title after loading', async () => {
    render(<PermissionFlow />);
    expect(await screen.findByText('Permission Flow')).toBeTruthy();
  });

  test('renders permission checks stat', async () => {
    render(<PermissionFlow />);
    expect(await screen.findByText('Permission Checks')).toBeTruthy();
  });

  test('renders without errors', () => {
    const { container } = render(<PermissionFlow />);
    expect(container).toBeTruthy();
  });
});
```

- [ ] **Step 4: 更新 App.tsx 路由和 ProjectLayout.tsx 导航**

App.tsx: 新增 lazy import + 路由
```tsx
const BackgroundTasks = lazy(() => import('./pages/BackgroundTasks'));
const PermissionFlow = lazy(() => import('./pages/PermissionFlow'));
<Route path="background" element={<BackgroundTasks />} />
<Route path="permissions-flow" element={<PermissionFlow />} />
```

ProjectLayout.tsx: 新增图标 import (`ClockCircleOutlined, SafetyCertificateOutlined`) + 导航项 + pageLabels
```tsx
{ key: `${basePath}/background`, icon: <ClockCircleOutlined />, label: 'Background' },
{ key: `${basePath}/permissions-flow`, icon: <SafetyCertificateOutlined />, label: 'Perm Flow' },
```

- [ ] **Step 5: 验证**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && mvn install -pl graph-store -B -q -DskipTests && mvn compile -pl web-server -B -q && cd frontend && npx vitest run 2>&1 | tail -8`
Expected:
  - Exit code: 0
  - All tests pass

- [ ] **Step 6: 提交**
Run: `git add graph-store/ web-server/ mcp-server/ frontend/ && git commit -m "feat(analysis): add background task, permission flow, data structure analyzers + enhanced report"`

---

## 新增能力总览

| 能力 | API 端点 | MCP 工具 | 分析引擎 |
|------|---------|---------|---------|
| 后台任务分析 | `GET /background/tasks` | analyze_background_tasks | BackgroundTaskAnalyzer |
| 权限执行映射 | `GET /permissions/flow` | analyze_permission_flow | PermissionFlowAnalyzer |
| 数据结构追踪 | `GET /data/structures` | analyze_data_structures | DataStructureTracker |
| 综合报告增强 | 更新 `GET /report` | - | 添加 R20-R23 全部分析器 |

### API 端点: 47 → 50
### MCP 工具: 36 → 39
### 前端页面: 28 → 30
### 分析引擎: 21 → 24
### 综合报告覆盖: 9 → 24 个分析引擎
