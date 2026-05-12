package com.codegraph.store;

import java.util.*;

public class JniInteractionAnalyzer {

    private static final Set<String> JNI_LOAD_INDICATORS = Set.of(
        "JNI_OnLoad", "RegisterNatives", "GetMethodID", "GetStaticMethodID",
        "FindClass", "NewStringUTF", "CallVoidMethod", "CallObjectMethod",
        "CallStaticVoidMethod", "GetFieldID", "SetObjectField"
    );

    private static final Set<String> CALLBACK_PATTERNS = Set.of(
        "CallVoidMethod", "CallObjectMethod", "CallBooleanMethod",
        "CallIntMethod", "CallLongMethod", "CallStaticVoidMethod",
        "CallStaticObjectMethod", "NewObject", "DeleteLocalRef",
        "PushLocalFrame", "PopLocalFrame"
    );

    private static final Set<String> NATIVE_METHOD_SUFFIXES = Set.of(
        "native", "Native", "jni", "JNI", "Ndk", "ndk"
    );

    public static List<Map<String, Object>> findNativeMethods(Set<String> nodeNames) {
        List<Map<String, Object>> methods = new ArrayList<>();
        for (String name : nodeNames) {
            if (name.contains("native ") || name.contains("nativeMethod")
                || NATIVE_METHOD_SUFFIXES.stream().anyMatch(name::contains)) {
                boolean isDeclared = name.contains("native ");
                Map<String, Object> method = new LinkedHashMap<>();
                method.put("nodeName", name);
                method.put("isDeclaredNative", isDeclared);
                method.put("category", categorizeNativeMethod(name));
                methods.add(method);
            }
        }
        return methods;
    }

    public static List<Map<String, Object>> findJniBridges(Set<String> nodeNames) {
        List<Map<String, Object>> bridges = new ArrayList<>();
        for (String name : nodeNames) {
            if (JNI_LOAD_INDICATORS.stream().anyMatch(name::contains)) {
                Map<String, Object> bridge = new LinkedHashMap<>();
                bridge.put("nodeName", name);
                bridge.put("bridgeType", categorizeJniBridge(name));
                bridge.put("risk", assessJniRisk(name));
                bridges.add(bridge);
            }
        }
        return bridges;
    }

    public static List<Map<String, Object>> findDynamicRegistrations(Set<String> nodeNames) {
        List<Map<String, Object>> registrations = new ArrayList<>();
        boolean hasJniOnLoad = false;
        boolean hasRegisterNatives = false;
        for (String name : nodeNames) {
            if (name.contains("JNI_OnLoad")) hasJniOnLoad = true;
            if (name.contains("RegisterNatives")) hasRegisterNatives = true;
        }
        if (hasJniOnLoad || hasRegisterNatives) {
            Map<String, Object> reg = new LinkedHashMap<>();
            reg.put("type", "dynamic_registration");
            reg.put("hasJniOnLoad", hasJniOnLoad);
            reg.put("hasRegisterNatives", hasRegisterNatives);
            reg.put("risk", hasRegisterNatives ? "high" : "medium");
            reg.put("description", hasRegisterNatives
                ? "Dynamic JNI registration via RegisterNatives — method binding determined at runtime, harder to analyze statically"
                : "JNI_OnLoad found — may contain dynamic registration");
            registrations.add(reg);
        }
        return registrations;
    }

    public static List<Map<String, Object>> findCallbacks(Set<String> nodeNames) {
        List<Map<String, Object>> callbacks = new ArrayList<>();
        for (String name : nodeNames) {
            if (CALLBACK_PATTERNS.stream().anyMatch(name::contains)) {
                Map<String, Object> cb = new LinkedHashMap<>();
                cb.put("nodeName", name);
                cb.put("callbackType", name.contains("NewObject") ? "object_creation"
                    : name.contains("CallStatic") ? "static_callback" : "instance_callback");
                callbacks.add(cb);
            }
        }
        return callbacks;
    }

    private static String categorizeNativeMethod(String name) {
        if (name.contains("encrypt") || name.contains("decrypt") || name.contains("cipher")) return "crypto";
        if (name.contains("hash") || name.contains("digest")) return "hash";
        if (name.contains("socket") || name.contains("connect")) return "network";
        if (name.contains("file") || name.contains("read") || name.contains("write")) return "io";
        if (name.contains("auth") || name.contains("login") || name.contains("token")) return "auth";
        return "general";
    }

    private static String categorizeJniBridge(String name) {
        if (name.contains("JNI_OnLoad")) return "initialization";
        if (name.contains("RegisterNatives")) return "dynamic_binding";
        if (name.contains("FindClass")) return "class_lookup";
        if (name.contains("GetMethodID") || name.contains("GetStaticMethodID")) return "method_resolution";
        if (name.contains("Call")) return "java_callback";
        return "jni_operation";
    }

    private static String assessJniRisk(String name) {
        if (name.contains("RegisterNatives")) return "high";
        if (name.contains("JNI_OnLoad")) return "high";
        if (name.contains("FindClass") && (name.contains("security") || name.contains("crypto"))) return "high";
        return "medium";
    }

    public static Map<String, Object> buildSummary(List<Map<String, Object>> nativeMethods,
            List<Map<String, Object>> bridges, List<Map<String, Object>> dynamicRegs,
            List<Map<String, Object>> callbacks) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("nativeMethodCount", nativeMethods.size());
        summary.put("jniBridgeCount", bridges.size());
        summary.put("dynamicRegistrationCount", dynamicRegs.size());
        summary.put("callbackCount", callbacks.size());
        boolean hasDynamic = !dynamicRegs.isEmpty();
        summary.put("riskLevel", hasDynamic ? "high" : "medium");
        summary.put("summary", "JNI interaction: " + nativeMethods.size() +
            " native method(s), " + bridges.size() + " JNI bridge(s), " +
            dynamicRegs.size() + " dynamic registration(s), " +
            callbacks.size() + " callback(s)");
        return summary;
    }
}
