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
