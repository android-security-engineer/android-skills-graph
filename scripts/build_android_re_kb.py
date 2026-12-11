#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
build_android_re_kb.py — Android 逆向知识图谱 (knowledge base) 生成器 / 校验器.

这是 seed/android-knowledge-graph.json 的**权威来源**。它以结构化 Python 数据描述
Android 开发 + 逆向工程领域的"知识点"节点(skills),以及节点之间作为学习/指引路径的
关系(DEPENDS_ON 前置、EXTENDS 进阶、COMPLEMENTS 协同、CONFLICTS_WITH 对抗)。

设计原则:
  * **附加式**:保留最初 23 个手工编写的知识点(它们被若干测试按 id/关系断言),
    只在其后追加新知识点。运行本脚本会重新生成整份 JSON,但前 23 项内容保持不变。
  * **引用完整性**:每条关系的 target 必须解析到一个已定义的 skill id,否则脚本报错退出。
  * **可复现**:改内容改这里,然后 `python3 scripts/build_android_re_kb.py`。

用法:
  python3 scripts/build_android_re_kb.py            # 生成并校验
  python3 scripts/build_android_re_kb.py --check     # 只校验现有 JSON,不写入
"""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SEED = ROOT / "web-server" / "src" / "main" / "resources" / "seed" / "android-knowledge-graph.json"
API_VERSION_SEED = ROOT / "web-server" / "src" / "main" / "resources" / "seed" / "android-api-version.json"

AUTHOR = "android-skills-graph"


def S(sid, name, desc, category, caps, relations=None, concepts=None, tools=None, parameters=None):
    """构造一个 skill 定义(知识点节点)。"""
    d = {
        "id": sid,
        "name": name,
        "description": desc,
        "category": category,
        "version": "1.0.0",
        "author": AUTHOR,
        "capabilities": caps,
    }
    if parameters:
        d["parameters"] = parameters
    if concepts:
        d["concepts"] = concepts
    if tools:
        d["tools"] = tools
    d["relations"] = relations or []
    return d


def R(rtype, target, desc, strength):
    return {"type": rtype, "target": target, "description": desc, "strength": strength}


def C(cid, name, desc, domain="reverse-engineering"):
    return {"id": cid, "name": name, "description": desc, "domain": domain}


def T(tid, name, desc, tool_type="custom"):
    return {"id": tid, "name": name, "description": desc, "tool_type": tool_type}


# ---------------------------------------------------------------------------
# 新增知识点 —— 主要深化 Android 逆向(逆向占绝大多数),并补齐系统底层与开发攻击面。
# 关系语义:DEPENDS_ON=先学它 / EXTENDS=它的进阶或分支 / COMPLEMENTS=搭配使用 /
#          CONFLICTS_WITH=互相对抗(攻防两端)。
# ---------------------------------------------------------------------------
NEW_SKILLS = [
    # ===== Android 系统底层 (android-internals) =====
    S("binder-internals", "Binder 驱动与 AIDL 深入",
      "深入 Binder:驱动、ServiceManager、Proxy/Stub、事务与 oneway,是理解系统服务与跨进程攻击面的核心。",
      "android-internals", ["binder", "ipc", "aidl"],
      [R("DEPENDS_ON", "android-fundamentals", "建立在进程与 IPC 模型之上", "strong"),
       R("COMPLEMENTS", "service-broadcast", "组件通信底层即 Binder", "medium")],
      concepts=[C("binder-driver", "Binder 驱动", "内核 /dev/binder,通过 ioctl 完成跨进程事务与内存映射。", "android")]),
    S("zygote-process", "Zygote 与应用进程孵化",
      "Zygote fork 出应用进程并共享预加载类;理解它有助于早期 Hook、进程注入与 spawn 时机选择。",
      "android-internals", ["zygote", "fork", "process-spawn"],
      [R("DEPENDS_ON", "android-fundamentals", "属于应用启动流程", "strong"),
       R("COMPLEMENTS", "dynamic-frida", "spawn 模式需理解孵化时机", "medium")]),
    S("art-internals", "ART 内部:OAT/DEX 加载与解释器",
      "ART 如何加载 DEX/OAT、ClassLinker、解释器与 JIT;脱壳的主动调用与内存 dump 都依赖这些内部机制。",
      "android-internals", ["art", "oat", "classloader"],
      [R("DEPENDS_ON", "android-fundamentals", "ART 是运行时基础", "strong"),
       R("COMPLEMENTS", "smali-bytecode", "字节码由 ART 执行", "medium")],
      concepts=[C("classloader", "ClassLoader", "PathClassLoader/DexClassLoader 负责加载 DEX,壳常自定义加载器。", "reverse-engineering")]),
    S("selinux-sandbox", "SELinux 与应用沙箱",
      "SELinux 强制访问控制、domain/context、以及它对 Root、frida-server、文件访问的影响。",
      "android-internals", ["selinux", "mac", "sandbox"],
      [R("DEPENDS_ON", "android-fundamentals", "沙箱是隔离基础", "medium")]),

    # ===== 开发侧攻击面补齐 (android-security / android-build) =====
    S("permission-model", "权限模型与运行时权限",
      "普通/危险/签名权限、运行时授权、权限提升与自定义权限的攻击面。",
      "android-security", ["permissions", "runtime-permission", "privilege"],
      [R("DEPENDS_ON", "android-manifest", "权限在清单声明", "strong")]),
    S("app-signing", "APK 签名机制 v1/v2/v3/v4",
      "JAR 签名、APK Signature Scheme v2/v3/v4、签名块结构与校验;是重签名与完整性校验对抗的基础。",
      "android-build", ["signing", "v2-signature", "apk-integrity"],
      [R("DEPENDS_ON", "android-fundamentals", "签名附于 APK 结构", "medium"),
       R("COMPLEMENTS", "integrity-check", "签名是完整性校验的依据", "strong")],
      concepts=[C("apk-signature-scheme", "APK 签名方案", "v1 基于 JAR、v2/v3 基于 APK Signing Block 全文件校验。", "security")]),
    S("deeplink-intent", "DeepLink 与 Intent 攻击面",
      "隐式 Intent、DeepLink/AppLink、组件劫持与 Intent 重定向等常见移动端漏洞面。",
      "android-security", ["deeplink", "intent-redirect", "component-hijack"],
      [R("DEPENDS_ON", "android-manifest", "intent-filter 在清单声明", "strong"),
       R("COMPLEMENTS", "activity-lifecycle", "入口组件相关", "medium")]),
    S("webview-security", "WebView 与 JS Bridge 安全",
      "addJavascriptInterface、file:// 访问、混合内容与 JS Bridge 逆向,常是协议与鉴权的突破口。",
      "android-security", ["webview", "js-bridge", "hybrid-app"],
      [R("DEPENDS_ON", "ui-view-compose", "WebView 属 UI 体系", "medium"),
       R("COMPLEMENTS", "deeplink-intent", "同为客户端攻击面", "medium")]),
    S("keystore-crypto", "Android Keystore 与硬件密钥",
      "AndroidKeyStore、TEE/StrongBox、密钥不出安全环境对密钥提取的影响与绕过思路。",
      "android-security", ["keystore", "tee", "hardware-key"],
      [R("DEPENDS_ON", "android-fundamentals", "系统密钥服务", "medium")]),

    # ===== 逆向环境 (re-tooling) =====
    S("re-environment", "逆向环境搭建:Root/Magisk/frida-server",
      "搭建可控逆向环境:Root 设备、Magisk、部署匹配架构的 frida-server、证书与代理配置。",
      "re-tooling", ["environment", "frida-server", "setup"],
      [R("DEPENDS_ON", "adb-tooling", "依赖 adb 部署与调试", "strong"),
       R("COMPLEMENTS", "dynamic-frida", "Frida 分析的前置环境", "strong")]),
    S("rooting-magisk", "Root 与 Magisk 深入",
      "systemless root、Zygisk、DenyList、模块化;既是逆向能力也是 Root 检测对抗的战场。",
      "re-tooling", ["root", "magisk", "zygisk"],
      [R("DEPENDS_ON", "re-environment", "环境搭建的一部分", "strong"),
       R("COMPLEMENTS", "dynamic-xposed", "LSPosed 依赖 Magisk/Zygisk", "medium")]),

    # ===== 静态分析深化 (re-static) =====
    S("control-flow-analysis", "控制流与数据流分析",
      "构建 CFG、追踪数据流与污点,定位关键分支与算法,是反混淆与漏洞挖掘的基础方法。",
      "re-static", ["cfg", "dataflow", "taint"],
      [R("DEPENDS_ON", "static-analysis-jadx", "在反编译结果上分析", "strong")]),
    S("string-constant-extraction", "字符串与常量提取",
      "提取明文字符串、URL、密钥常量与调试信息,快速定位加密/网络/日志相关代码。",
      "re-static", ["strings", "constants", "triage"],
      [R("DEPENDS_ON", "static-analysis-jadx", "从反编译产物提取", "strong"),
       R("COMPLEMENTS", "crypto-algorithm-id", "常量是算法指纹", "medium")]),
    S("cross-reference-analysis", "交叉引用与调用图",
      "利用 xref 与调用图从敏感 API 反向追溯调用者,快速缩小分析范围。",
      "re-static", ["xref", "callgraph", "navigation"],
      [R("DEPENDS_ON", "static-analysis-jadx", "基于反编译索引", "strong"),
       R("COMPLEMENTS", "control-flow-analysis", "调用图配合控制流", "strong")]),
    S("resource-arsc-analysis", "资源与 resources.arsc 分析",
      "解析 resources.arsc、资源混淆(AndResGuard)、string/xml 资源定位与还原。",
      "re-static", ["resources", "arsc", "resguard"],
      [R("DEPENDS_ON", "static-analysis-jadx", "apktool 还原资源", "medium")]),

    # ===== 字节码深化 (re-bytecode) =====
    S("dex-format-deep", "DEX 文件格式深入",
      "header、string_ids/type_ids/method_ids、map_list 与校验和;是脱壳修复与 DEX 操作的底层知识。",
      "re-bytecode", ["dex-format", "dex-repair", "binary"],
      [R("DEPENDS_ON", "smali-bytecode", "字节码承载于 DEX", "strong")],
      concepts=[C("dex-header", "DEX Header", "含 magic、checksum、signature 与各区偏移,dump 后需修复。", "reverse-engineering")]),
    S("multidex-dynamic-loading", "MultiDex 与动态加载 DEX",
      "MultiDex 分包、DexClassLoader 动态加载、插件化框架;脱壳常需处理运行时加载的 DEX。",
      "re-bytecode", ["multidex", "dynamic-dex", "plugin"],
      [R("DEPENDS_ON", "dex-format-deep", "需理解 DEX 结构", "strong"),
       R("COMPLEMENTS", "art-internals", "加载由 ClassLoader 完成", "medium")]),

    # ===== 混淆与反混淆 (re-obfuscation) =====
    S("identifier-obfuscation", "标识符混淆与还原",
      "类/方法/字段重命名、无意义命名与映射表(mapping),以及借助签名与调用关系恢复语义。",
      "re-obfuscation", ["renaming", "mapping", "deobfuscate"],
      [R("DEPENDS_ON", "static-analysis-jadx", "在反编译结果上识别", "strong"),
       R("EXTENDS", "app-hardening", "混淆是加固的一环", "medium")]),
    S("string-encryption-recovery", "字符串加密与解密还原",
      "识别字符串解密例程,静态模拟或动态 Hook 解密函数批量还原明文。",
      "re-obfuscation", ["string-decrypt", "runtime-recovery"],
      [R("DEPENDS_ON", "identifier-obfuscation", "同属混淆还原", "medium"),
       R("COMPLEMENTS", "dynamic-frida", "Hook 解密函数取明文", "strong"),
       R("COMPLEMENTS", "string-constant-extraction", "还原后再提取", "medium")]),
    S("control-flow-flattening", "控制流平坦化与反混淆",
      "识别 dispatcher/状态机式平坦化控制流,通过符号执行或模式匹配恢复原始逻辑。",
      "re-obfuscation", ["cff", "flattening", "deflatten"],
      [R("DEPENDS_ON", "control-flow-analysis", "需先能分析控制流", "strong"),
       R("CONFLICTS_WITH", "static-analysis-jadx", "平坦化直接对抗静态阅读", "strong")]),
    S("dex-vmp", "DEX 虚拟化保护 (VMP)",
      "将字节码翻译为自定义 VM 指令并由解释器执行;分析需还原 handler 与指令语义。",
      "re-obfuscation", ["vmp", "custom-vm", "devirtualize"],
      [R("DEPENDS_ON", "dex-format-deep", "需理解原始字节码", "strong"),
       R("EXTENDS", "control-flow-flattening", "更强的代码保护形态", "medium")]),

    # ===== 加固原理 (re-packing) =====
    S("packing-principles", "加固原理:DEX 加密/抽取/动态加载",
      "整体壳、函数抽取壳、DEX 加密与运行时释放的通用原理,决定脱壳策略。",
      "re-packing", ["packing", "dex-encryption", "protection"],
      [R("EXTENDS", "app-hardening", "加固的壳保护维度", "strong"),
       R("CONFLICTS_WITH", "unpacking", "加壳与脱壳是攻防两端", "strong")],
      concepts=[C("shell-vendor", "商业壳", "如梆梆/爱加密/360/腾讯乐固,各有不同释放与保护策略。", "security")]),
    S("dex-extraction-shell", "函数抽取型壳分析",
      "方法体被抽取、运行时按需回填(nop2dex);需在 JIT/解释器触发处 dump 真实指令。",
      "re-packing", ["extraction-shell", "method-restore"],
      [R("EXTENDS", "packing-principles", "抽取壳是加固的一种", "strong"),
       R("COMPLEMENTS", "art-internals", "回填发生在 ART 内部", "strong")]),
    S("vmp-shell", "VMP 加固壳分析",
      "厂商 VMP 壳将关键方法虚拟化;结合脱壳与 devirtualize 还原逻辑。",
      "re-packing", ["vmp-shell", "advanced-packing"],
      [R("EXTENDS", "packing-principles", "最强的加固形态之一", "medium"),
       R("COMPLEMENTS", "dex-vmp", "共享虚拟化分析方法", "strong")]),

    # ===== 脱壳深化 (re-unpacking) =====
    S("memory-dump-dex", "内存 DUMP DEX 脱壳",
      "在 DEX 解密加载后从内存 dump,处理整体壳最通用的手段。",
      "re-unpacking", ["memory-dump", "dex-dump"],
      [R("EXTENDS", "unpacking", "脱壳的具体手段", "strong"),
       R("COMPLEMENTS", "art-internals", "定位加载点需懂 ART", "strong")]),
    S("frida-dexdump", "FRIDA-DEXDump 自动脱壳",
      "用 FRIDA-DEXDump 扫描内存中的 dex magic 批量导出,适合快速处理常见壳。",
      "re-unpacking", ["auto-unpack", "frida-dexdump"],
      [R("DEPENDS_ON", "memory-dump-dex", "自动化内存 dump", "strong"),
       R("DEPENDS_ON", "dynamic-frida", "基于 Frida 实现", "strong")]),
    S("invoke-based-unpack", "主动调用脱壳",
      "对抽取壳,主动调用类方法触发回填,再 dump 出完整方法体。",
      "re-unpacking", ["active-call", "unpack-extraction"],
      [R("DEPENDS_ON", "memory-dump-dex", "在 dump 基础上主动触发", "strong"),
       R("COMPLEMENTS", "dex-extraction-shell", "针对抽取壳的对策", "strong")]),
    S("dex-fixup", "脱壳后 DEX 修复与重组",
      "修复 dump 出的 DEX header/校验和、合并 MultiDex,还原为可被 jadx 分析的产物。",
      "re-unpacking", ["dex-repair", "reassemble"],
      [R("DEPENDS_ON", "memory-dump-dex", "修复 dump 产物", "strong"),
       R("COMPLEMENTS", "dex-format-deep", "修复依赖格式知识", "strong"),
       R("COMPLEMENTS", "static-analysis-jadx", "修复后回到静态分析", "medium")]),

    # ===== 动态/Hook 深化 (re-dynamic / re-native) =====
    S("frida-scripting", "Frida 脚本进阶",
      "Java.perform、Interceptor、Memory/NativePointer、RPC 与 stalker,构建可复用的 Hook 工具。",
      "re-dynamic", ["frida-api", "interceptor", "rpc"],
      [R("EXTENDS", "dynamic-frida", "Frida 的深入应用", "strong"),
       R("COMPLEMENTS", "native-hook", "Java 与 native Hook 结合", "medium")],
      tools=[T("frida", "Frida", "动态插桩框架,支持 Java/Native Hook。")]),
    S("native-hook", "Native Hook:inline / PLT / GOT",
      "在 native 层做 inline hook、PLT/GOT 重定向(如 Dobby/xHook),Hook JNI 与 libc 关键函数。",
      "re-native", ["inline-hook", "plt-got", "dobby"],
      [R("DEPENDS_ON", "native-jni", "需懂 native 与 ELF", "strong"),
       R("COMPLEMENTS", "frida-scripting", "配合 Frida native 能力", "strong")]),
    S("il2cpp-analysis", "Unity IL2CPP 逆向",
      "解析 global-metadata.dat 与 il2cpp.so,借助 Il2CppDumper 还原符号并 Hook C# 逻辑。",
      "re-native", ["il2cpp", "unity", "metadata"],
      [R("DEPENDS_ON", "native-jni", "IL2CPP 编译为 native", "strong"),
       R("COMPLEMENTS", "frida-scripting", "Hook 还原后的方法", "medium")],
      tools=[T("il2cppdumper", "Il2CppDumper", "还原 IL2CPP 符号与结构。")]),
    S("flutter-analysis", "Flutter 应用逆向",
      "分析 libapp.so 的 Dart AOT、快照结构与 reFlutter 等工具,处理 Flutter 的独立 TLS 栈。",
      "re-native", ["flutter", "dart-aot", "reflutter"],
      [R("DEPENDS_ON", "native-jni", "Flutter 逻辑在 native", "strong"),
       R("COMPLEMENTS", "traffic-capture", "Flutter 需单独代理配置", "medium")]),

    # ===== 模拟执行 (re-emulation) =====
    S("unicorn-unidbg", "unidbg / Unicorn 模拟执行",
      "在 JVM/Unicorn 中模拟执行 native 函数,黑盒调用 so 中的加密/签名算法,免真机。",
      "re-emulation", ["unidbg", "unicorn", "emulate-so"],
      [R("DEPENDS_ON", "native-jni", "需理解 JNI 与 so", "strong"),
       R("COMPLEMENTS", "signature-algorithm-re", "模拟调用 sign 算法", "strong")],
      tools=[T("unidbg", "unidbg", "在 JVM 中模拟执行 Android native 函数。")]),
    S("qiling-emulation", "Qiling 全流程模拟",
      "用 Qiling 做更完整的系统调用模拟与自动化,处理复杂 native 逻辑。",
      "re-emulation", ["qiling", "full-emulation"],
      [R("EXTENDS", "unicorn-unidbg", "更完整的模拟方案", "medium")]),

    # ===== 密码学分析 (re-crypto) =====
    S("crypto-algorithm-id", "加密算法识别",
      "从常量表、S-box、魔数与 API 调用识别 AES/DES/RSA/MD5/SHA 及其魔改变种。",
      "re-crypto", ["crypto-id", "sbox", "magic-const"],
      [R("DEPENDS_ON", "static-analysis-jadx", "从代码识别算法", "medium"),
       R("COMPLEMENTS", "protocol-analysis", "协议还原离不开算法识别", "strong")],
      concepts=[C("crypto-primitive", "密码学原语", "对称/非对称/哈希/MAC,逆向中需先识别再定位密钥。", "security")]),
    S("whitebox-crypto", "白盒密码分析",
      "识别白盒 AES/DES 查表实现,理解其抗提取密钥设计与 DFA/BGE 等攻击思路。",
      "re-crypto", ["whitebox", "table-based", "dfa"],
      [R("DEPENDS_ON", "crypto-algorithm-id", "先识别算法形态", "strong"),
       R("COMPLEMENTS", "native-jni", "白盒常在 native 实现", "medium")]),
    S("key-extraction", "密钥定位与提取",
      "静态/动态定位密钥、IV 与盐;Hook 加解密入口在运行时截获真实密钥。",
      "re-crypto", ["key-locate", "secret-extract"],
      [R("DEPENDS_ON", "dynamic-frida", "运行时截获密钥", "strong"),
       R("COMPLEMENTS", "crypto-algorithm-id", "定位需结合算法", "strong"),
       R("CONFLICTS_WITH", "keystore-crypto", "对抗硬件密钥保护", "medium")]),

    # ===== 反逆向对抗深化 (re-antire) =====
    S("anti-debug-bypass", "反调试检测与绕过",
      "ptrace 自附加、TracerPid、时间差、断点检测等反调试手段及其绕过。",
      "re-antire", ["anti-debug", "ptrace", "bypass"],
      [R("EXTENDS", "anti-re", "反调试是反逆向的一维", "strong"),
       R("CONFLICTS_WITH", "dynamic-frida", "反调试对抗动态分析", "medium")]),
    S("root-detection-bypass", "Root / 模拟器检测绕过",
      "检测 su/Magisk/属性/文件特征与模拟器指纹,以及 Zygisk DenyList、Shamiko 等绕过方案。",
      "re-antire", ["root-detection", "emulator-detection", "bypass"],
      [R("EXTENDS", "anti-re", "环境检测是反逆向的一维", "strong"),
       R("DEPENDS_ON", "rooting-magisk", "绕过依赖 Magisk 生态", "strong")]),
    S("frida-detection-bypass", "Frida 检测与绕过",
      "端口/线程名/maps 中 frida 特征、D-Bus 探测等检测手段,及重命名/无端口注入等绕过。",
      "re-antire", ["frida-detection", "anti-instrumentation", "bypass"],
      [R("EXTENDS", "anti-re", "反插桩是反逆向的一维", "strong"),
       R("CONFLICTS_WITH", "dynamic-frida", "直接针对 Frida", "strong"),
       R("COMPLEMENTS", "frida-scripting", "用脚本对抗检测", "medium")]),

    # ===== 协议与网络深化 (re-protocol) =====
    S("traffic-capture", "流量抓包与代理配置",
      "配置系统/应用代理、透明代理、处理 NetworkSecurityConfig 与自定义 TLS,稳定抓取流量。",
      "re-protocol", ["proxy", "capture", "mitm"],
      [R("DEPENDS_ON", "bypass-ssl-pinning", "先绕过锁定再抓明文", "strong"),
       R("COMPLEMENTS", "adb-tooling", "端口转发与证书安装", "medium")]),
    S("protobuf-analysis", "Protobuf / gRPC 协议还原",
      "识别 protobuf 序列化、无 proto 时的字段推断与 gRPC over HTTP/2 还原。",
      "re-protocol", ["protobuf", "grpc", "serialization"],
      [R("DEPENDS_ON", "protocol-analysis", "在协议还原基础上", "strong")]),
    S("signature-algorithm-re", "请求签名 (sign) 算法还原",
      "还原接口防篡改的 sign/token 生成:定位参数拼接与加密,静态复现或 unidbg 模拟调用。",
      "re-protocol", ["sign-algorithm", "anti-tamper-api", "replay"],
      [R("DEPENDS_ON", "protocol-analysis", "针对协议中的签名字段", "strong"),
       R("COMPLEMENTS", "crypto-algorithm-id", "签名多为哈希/HMAC 组合", "strong"),
       R("COMPLEMENTS", "native-jni", "sign 常下沉到 native", "strong")]),

    # ===== 自动化与恶意分析 (re-automation / re-malware) =====
    S("batch-automation", "批量自动化分析",
      "以脚本串联反编译、特征扫描与 Frida,规模化处理样本或多版本 APK。",
      "re-automation", ["automation", "batch", "pipeline"],
      [R("DEPENDS_ON", "static-analysis-jadx", "自动化静态分析", "medium"),
       R("COMPLEMENTS", "frida-scripting", "自动化动态分析", "strong")]),
    S("malware-triage", "Android 恶意软件分析",
      "识别恶意行为:短信/扣费、远控、窃密、动态加载 payload;结合静动态快速定性。",
      "re-malware", ["malware", "triage", "behavior"],
      [R("DEPENDS_ON", "static-analysis-jadx", "静态定位可疑代码", "strong"),
       R("COMPLEMENTS", "dynamic-frida", "动态确认恶意行为", "strong"),
       R("COMPLEMENTS", "multidex-dynamic-loading", "恶意常动态加载 payload", "medium")]),
]


# ---------------------------------------------------------------------------
# 版本时间线知识库 (android-api-version) —— 接口跨版本演化演示数据。
#
# 与上面的 skill 库相互独立:产物是单独一份 JSON,GraphSeeder 走该产品自己
# 暴露的 CRUD 通道(upsertNode/upsertEdge)逐条注入 projectId=android-system-api,
# 不经 SkillImporter(它强制每条定义都是 SkillNode,承接不了 Version/Api)。
#
# 数据模型:一个逻辑接口 = 同一个 stableKey 下的多个版本快照 Api 节点,
# 节点 id 带 "@版本" 后缀;快照间以 EVOLVED_FROM 连成演化时间线,
# 快照以 DEFINED_IN 归属版本。六条接口覆盖四种演化形态:
#   * 稳定贯穿 (Binder.transact / Context.bindService)
#   * 新增     (Activity.onRequestPermissionsResult, API 23 起)
#   * 签名变化 (PackageManager.getInstalledPackages, API 33 换 PackageInfoFlags;
#               Notification.Builder API 26 起强制 channelId)
#   * deprecated(Activity.startActivityForResult, API 30 标记废弃)
# ---------------------------------------------------------------------------
API_VERSION_PROJECT = "android-system-api"

VERSIONS_DATA = [
    ("1", "2008-09-23", "Android 1.0 —— 首个公开正式版,确立 Activity/Binder/Dalvik 基础模型。"),
    ("14", "2011-10-18", "Android 4.0 Ice Cream Sandwich —— API 14,ActionBar 与片段体系成型。"),
    ("23", "2015-10-05", "Android 6.0 Marshmallow —— API 23,引入运行时权限模型(requestPermissions)。"),
    ("26", "2017-08-21", "Android 8.0 Oreo —— API 26,通知渠道(Notification Channel)与后台限制。"),
    ("30", "2020-09-08", "Android 11 —— API 30,分区存储强制执行与包可见性(Package Visibility)。"),
    ("33", "2022-08-15", "Android 13 —— API 33,通知运行时权限与 PackageInfoFlags。"),
]


def V(version_num, released_at, desc):
    """构造一个版本快照节点。"""
    return {
        "id": "Version:android:v" + version_num,
        "type": "Version",
        "layer": "version",
        "name": "Android API " + version_num,
        "version": version_num,
        "product": "android",
        "releasedAt": released_at,
        "description": desc,
    }


def P(*params):
    """把 (name, type, required) 参数元组序列化为 JSON 字符串。"""
    return json.dumps(
        [{"name": n, "type": t, "required": req} for (n, t, req) in params],
        ensure_ascii=False)


def A(cls_name, method, stable_key, snaps):
    """从快照列表构造一个逻辑接口的 Api 节点 + DEFINED_IN / EVOLVED_FROM 边。

    snaps 每项为 (version, signature, params, apiSince, deprecatedIn, change_desc):
      version      归属版本的版本号(数字字符串)
      change_desc  从「上一版本快照」演化到「本版本快照」的说明(EVOLVED_FROM 边描述)
    返回 (nodes, edges)。
    """
    nodes, edges = [], []
    prev_id = None
    for (ver, sig, params, since, dep, change) in snaps:
        nid = "Api:android:%s.%s@%s" % (cls_name, method, ver)
        nodes.append({
            "id": nid,
            "type": "Api",
            "layer": "api",
            "name": "%s.%s" % (cls_name, method),
            "stableKey": stable_key,
            "signature": sig,
            "params": params,
            "apiSince": str(since),
            "deprecatedIn": str(dep) if dep is not None else None,
            "version": ver,
        })
        edges.append({
            "sourceId": nid,
            "targetId": "Version:android:v" + ver,
            "type": "DEFINED_IN",
            "description": "%s.%s 定义于 Android API %s" % (cls_name, method, ver),
        })
        if prev_id is not None:
            edges.append({
                "sourceId": nid,
                "targetId": prev_id,
                "type": "EVOLVED_FROM",
                "description": change,
                "strength": "0.8",
            })
        prev_id = nid
    return nodes, edges


API_SNAPSHOTS = [
    # 1) Binder.transact —— 稳定贯穿 API 1→33(逆向 hook 点最稳定的接口)
    ("Binder", "transact", "android.os.Binder.transact", [
        ("1",
         "boolean transact(int code, Parcel data, Parcel reply, int flags)",
         P(("code", "int", True), ("data", "Parcel", True), ("reply", "Parcel", True), ("flags", "int", True)),
         1, None,
         "接口诞生:所有 Binder IPC 事务的最终出口,oneway 语义由 flags 位控制。"),
        ("14",
         "boolean transact(int code, Parcel data, Parcel reply, int flags)",
         P(("code", "int", True), ("data", "Parcel", True), ("reply", "Parcel", True), ("flags", "int", True)),
         1, None,
         "签名不变:内部改为经 BinderProxy 委托,公开契约保持稳定。"),
        ("23",
         "boolean transact(int code, Parcel data, Parcel reply, int flags)",
         P(("code", "int", True), ("data", "Parcel", True), ("reply", "Parcel", True), ("flags", "int", True)),
         1, None,
         "签名不变:增加 StrictMode 对未同步事务的惩罚,调用方契约不变。"),
        ("30",
         "boolean transact(int code, Parcel data, Parcel reply, int flags)",
         P(("code", "int", True), ("data", "Parcel", True), ("reply", "Parcel", True), ("flags", "int", True)),
         1, None,
         "签名不变:oneway 与事务状态机内部重构,返回值语义仍稳定。"),
        ("33",
         "boolean transact(int code, Parcel data, Parcel reply, int flags)",
         P(("code", "int", True), ("data", "Parcel", True), ("reply", "Parcel", True), ("flags", "int", True)),
         1, None,
         "签名不变:延续跨版本稳定,是逆向 hook 与系统服务调用的最终落脚点。"),
    ]),

    # 2) Activity.onRequestPermissionsResult —— API 23 新增,此后稳定
    ("Activity", "onRequestPermissionsResult", "android.app.Activity.onRequestPermissionsResult", [
        ("23",
         "void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults)",
         P(("requestCode", "int", True), ("permissions", "String[]", True), ("grantResults", "int[]", True)),
         23, None,
         "接口新增:配合 requestPermissions 的运行时授权回调,处理授权/拒绝/不再询问。"),
        ("26",
         "void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults)",
         P(("requestCode", "int", True), ("permissions", "String[]", True), ("grantResults", "int[]", True)),
         23, None,
         "签名不变:O 引入后台位置等新权限类别,回调语义保持一致。"),
        ("30",
         "void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults)",
         P(("requestCode", "int", True), ("permissions", "String[]", True), ("grantResults", "int[]", True)),
         23, None,
         "签名不变:分区存储粒度收紧,回调返回值含义不变。"),
        ("33",
         "void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults)",
         P(("requestCode", "int", True), ("permissions", "String[]", True), ("grantResults", "int[]", True)),
         23, None,
         "签名不变:细粒度媒体权限(POST_NOTIFICATIONS)引入,回调契约仍兼容。"),
    ]),

    # 3) PackageManager.getInstalledPackages —— API 33 签名变化(引入 PackageInfoFlags 重载)
    ("PackageManager", "getInstalledPackages", "android.content.pm.PackageManager.getInstalledPackages", [
        ("1",
         "List<PackageInfo> getInstalledPackages(int flags)",
         P(("flags", "int", True)),
         1, None,
         "接口诞生:int flags 位(SIGNATURE/META_DATA 等)描述要带回的包信息。"),
        ("14",
         "List<PackageInfo> getInstalledPackages(int flags)",
         P(("flags", "int", True)),
         1, None,
         "签名不变:包信息项随版本小幅扩张,方法签名稳定。"),
        ("23",
         "List<PackageInfo> getInstalledPackages(int flags)",
         P(("flags", "int", True)),
         1, None,
         "签名不变:M 起权限收紧,本接口仍返回全部已安装包(常被恶意 app 探测)。"),
        ("30",
         "List<PackageInfo> getInstalledPackages(int flags)",
         P(("flags", "int", True)),
         1, None,
         "签名不变:包可见性(Package Visibility)收窄常见客户端可见包,返回集缩小。"),
        ("33",
         "List<PackageInfo> getInstalledPackages(PackageInfoFlags flags)",
         P(("flags", "PackageInfoFlags", True)),
         33, None,
         "签名变化:int flags 折合为 PackageInfoFlags 位掩码对象,便于未来扩展标志位。"),
    ]),

    # 4) Activity.startActivityForResult —— API 30 deprecated,且 v14 起新增 options 重载
    ("Activity", "startActivityForResult", "android.app.Activity.startActivityForResult", [
        ("1",
         "void startActivityForResult(Intent intent, int requestCode)",
         P(("intent", "Intent", True), ("requestCode", "int", True)),
         1, 30,
         "接口诞生:经典 startActivityForResult 双参形态,以 requestCode 区分回调。"),
        ("14",
         "void startActivityForResult(Intent intent, int requestCode, Bundle options)",
         P(("intent", "Intent", True), ("requestCode", "int", True), ("options", "Bundle", False)),
         1, 30,
         "签名变化:新增可选 options Bundle(过渡动画),双参重载保留为委托。"),
        ("23",
         "void startActivityForResult(Intent intent, int requestCode, Bundle options)",
         P(("intent", "Intent", True), ("requestCode", "int", True), ("options", "Bundle", False)),
         1, 30,
         "签名不变:M 起结果传递概念演进,本方法继续可用。"),
        ("26",
         "void startActivityForResult(Intent intent, int requestCode, Bundle options)",
         P(("intent", "Intent", True), ("requestCode", "int", True), ("options", "Bundle", False)),
         1, 30,
         "签名不变:多窗口/画中画场景仍大量使用,签名无变化。"),
        ("30",
         "void startActivityForResult(Intent intent, int requestCode, Bundle options)",
         P(("intent", "Intent", True), ("requestCode", "int", True), ("options", "Bundle", False)),
         1, 30,
         "废弃:官方建议改用 Activity Result API(registerForActivityResult),本方法标记 @Deprecated 但保留兼容。"),
    ]),

    # 5) Notification.Builder —— API 26 构造签名变化(强制 channelId)
    ("Notification", "Builder", "android.app.Notification.Builder", [
        ("14",
         "Notification.Builder(Context context)",
         P(("context", "Context", True)),
         11, 26,
         "接口诞生:链式构建 Notification(setSmallIcon/setContentTitle 等),构造仅需 Context。"),
        ("23",
         "Notification.Builder(Context context)",
         P(("context", "Context", True)),
         11, 26,
         "签名不变:渠道概念落地前的最后一个无 channelId 版本。"),
        ("26",
         "Notification.Builder(Context context, String channelId)",
         P(("context", "Context", True), ("channelId", "String", True)),
         26, None,
         "签名变化:构造强制要求 channelId(通知渠道),旧构造在 O 上不显示通知并标记 deprecated。"),
        ("30",
         "Notification.Builder(Context context, String channelId)",
         P(("context", "Context", True), ("channelId", "String", True)),
         26, None,
         "签名不变:渠道可用性检查与涟漪响应内化,契约不变。"),
        ("33",
         "Notification.Builder(Context context, String channelId)",
         P(("context", "Context", True), ("channelId", "String", True)),
         26, None,
         "签名不变:POST_NOTIFICATIONS 运行时权限叠加,构造签名继续稳定。"),
    ]),

    # 6) Context.bindService —— 稳定贯穿 API 1→33
    ("Context", "bindService", "android.content.Context.bindService", [
        ("1",
         "boolean bindService(Intent service, ServiceConnection conn, int flags)",
         P(("service", "Intent", True), ("conn", "ServiceConnection", True), ("flags", "int", True)),
         1, None,
         "接口诞生:绑定 Service 获取 IBinder,flags 决定 BIND_AUTO_CREATE 等行为。"),
        ("14",
         "boolean bindService(Intent service, ServiceConnection conn, int flags)",
         P(("service", "Intent", True), ("conn", "ServiceConnection", True), ("flags", "int", True)),
         1, None,
         "签名不变:多进程绑定语义细化,公开签名不变。"),
        ("23",
         "boolean bindService(Intent service, ServiceConnection conn, int flags)",
         P(("service", "Intent", True), ("conn", "ServiceConnection", True), ("flags", "int", True)),
         1, None,
         "签名不变:M 起推荐显式绑定服务,本接口保持稳定。"),
        ("26",
         "boolean bindService(Intent service, ServiceConnection conn, int flags)",
         P(("service", "Intent", True), ("conn", "ServiceConnection", True), ("flags", "int", True)),
         1, None,
         "签名不变:O 开始限制后台服务绑定,但公开契约不变。"),
        ("30",
         "boolean bindService(Intent service, ServiceConnection conn, int flags)",
         P(("service", "Intent", True), ("conn", "ServiceConnection", True), ("flags", "int", True)),
         1, None,
         "签名不变:包可见性影响隐式绑定目标可见度,签名稳定。"),
        ("33",
         "boolean bindService(Intent service, ServiceConnection conn, int flags)",
         P(("service", "Intent", True), ("conn", "ServiceConnection", True), ("flags", "int", True)),
         1, None,
         "签名不变:延续稳定,系统服务绑定首选入口。"),
    ]),
]


def build_api_version_lib():
    """生成独立的版本时间线知识库 android-api-version.json。

    产物是「顶层 list 的 node/edge 混合条目」,由源码数据构建后先校验
    (节点 id 唯一、边的两端必须解析到已定义节点),再写文件;
    --check 只校验不写入。
    """
    nodes = [V(v, released, desc) for (v, released, desc) in VERSIONS_DATA]
    edges = []
    for (cls_name, method, stable_key, snaps) in API_SNAPSHOTS:
        ns, es = A(cls_name, method, stable_key, snaps)
        nodes.extend(ns)
        edges.extend(es)

    node_ids = [n["id"] for n in nodes]
    dup = {i for i in node_ids if node_ids.count(i) > 1}
    if dup:
        sys.exit("ERROR: duplicate api-version node ids: %s" % sorted(dup))
    idset = set(node_ids)
    for e in edges:
        for k in ("sourceId", "targetId"):
            if e[k] not in idset:
                sys.exit("ERROR: api-version dangling edge %s at %s %s" % (e["type"], k, e[k]))

    version_cnt = len(VERSIONS_DATA)
    print("api-version:  %d 版本快照 + %d 接口快照 = %d 节点, %d 边 (projectId=%s)"
          % (version_cnt, len(nodes) - version_cnt, len(nodes), len(edges), API_VERSION_PROJECT))

    if "--check" in sys.argv:
        print("--check: api-version 校验通过,未写入。")
        return

    API_VERSION_SEED.write_text(json.dumps(nodes + edges, ensure_ascii=False, indent=2) + "\n",
                                encoding="utf-8")
    print("已写入 %s" % API_VERSION_SEED.relative_to(ROOT))


def main():
    check_only = "--check" in sys.argv
    existing = json.loads(SEED.read_text(encoding="utf-8"))
    baseline_count = 23
    base = existing[:baseline_count]  # 保留最初 23 个手工知识点不变

    merged = base + NEW_SKILLS

    # ---- 引用完整性校验 ----
    ids = [s["id"] for s in merged]
    dup = {i for i in ids if ids.count(i) > 1}
    if dup:
        sys.exit(f"ERROR: duplicate skill ids: {sorted(dup)}")
    idset = set(ids)
    errors = []
    rel_counts = {}
    for s in merged:
        for r in s.get("relations", []):
            rel_counts[r["type"]] = rel_counts.get(r["type"], 0) + 1
            tgt = r["target"]
            resolved = tgt if ":" in tgt else tgt  # 全部使用裸 skill id
            if resolved not in idset:
                errors.append(f"{s['id']} -[{r['type']}]-> {tgt} (未定义的目标)")
    if errors:
        sys.exit("ERROR: dangling relation targets:\n  " + "\n  ".join(errors))

    # ---- 统计 ----
    categories = sorted({s["category"] for s in merged})
    concept_ids = {c["id"] for s in merged for c in s.get("concepts", [])}
    tool_ids = {t["id"] for s in merged for t in s.get("tools", [])}
    param_count = sum(len(s.get("parameters", [])) for s in merged)
    total_nodes = len(merged) + len(categories) + len(concept_ids) + len(tool_ids) + param_count

    print(f"skills:      {len(merged)}  (baseline {baseline_count} + new {len(NEW_SKILLS)})")
    print(f"categories:  {len(categories)}")
    print(f"concepts:    {len(concept_ids)}")
    print(f"tools:       {len(tool_ids)}")
    print(f"parameters:  {param_count}")
    print(f"~total nodes:{total_nodes}")
    print(f"relations:   {sum(rel_counts.values())}  {rel_counts}")

    if check_only:
        print("\n--check: 校验通过,未写入。")
    else:
        SEED.write_text(json.dumps(merged, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        print(f"\n已写入 {SEED.relative_to(ROOT)}")

    build_api_version_lib()


if __name__ == "__main__":
    main()
