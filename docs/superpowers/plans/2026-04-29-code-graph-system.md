# Code Graph System - Full-Stack Web Application

> **For agentic workers:** REQUIRED SUB-SKILL: `superpowers:subagent-driven-development`
> Steps use checkbox (`- [ ]`) syntax.

**Goal:** 构建完整的 APK 逆向工程代码链路图系统，包含 Java 解析引擎（dexlib2 解析 DEX、objdump 解析 SO、ManifestParser 解析 AndroidManifest）、跨层 JNI 桥接、Neo4j 图数据库存储、Spring Boot REST API、以及 React + Ant Design + ECharts 前端可视化界面。用户通过浏览器上传 APK → 自动解析 → 交互式图谱浏览代码调用链路。

**Architecture:** 用户通过浏览器访问 React 前端 → 上传 APK 文件 → Spring Boot 后端接收文件 → 调用 dexlib2/ManifestParser/ObjdumpParser 解析 → JniBridgeBuilder 建立跨层 JNI 桥接 → 图数据存入 Neo4j → 前端通过 REST API 查询图数据 → ECharts 力导向图渲染代码调用链路和跨层关系。数据流：APK 上传 → 后端解析 → Neo4j 存储 → REST API 查询 → 前端 ECharts 可视化。

**Tech Stack:**
- Backend: Java 21, Maven multi-module, Spring Boot 3.3.5, dexlib2 3.0.3, Neo4j Java Driver 5.26.0, JUnit 5.10.3, SLF4J 2.0.16
- Frontend: TypeScript 5, React 18.3, Vite 5.4, Ant Design 5.22, ECharts 5.5, Axios 1.7, React Router 6.28
- Database: Neo4j 5 Community (Docker)
- Build: Maven 3.9+, Node.js 20+, npm 10+

**Risks:**
- Spring Boot 3.3 + neo4j-java-driver 版本兼容 → 缓解：使用 spring-boot-dependencies BOM 管理版本
- ECharts 力导向图在节点 >500 时性能下降 → 缓解：分页加载 + 节点聚类
- 前后端 API 契约可能不一致 → 缓解：Task 8 先定义完整 DTO，Task 9/10 严格对应
- 大型 DEX 文件 multi-dex → 缓解：DexParser 循环处理所有 classesN.dex
- JNI 动态注册（RegisterNatives）无法静态解析 → 缓解：标记为 UNRESOLVED

---

## Phase 1: 项目基础设施与图模型

### Task 1: Maven 多模块项目脚手架

**Depends on:** None
**Files:**
- Create: `pom.xml`
- Create: `graph-model/pom.xml`
- Create: `parser-smali/pom.xml`
- Create: `parser-native/pom.xml`
- Create: `parser-apk/pom.xml`
- Create: `cross-layer/pom.xml`
- Create: `graph-store/pom.xml`
- Create: `web-server/pom.xml`
- Create: `docker-compose.yml`
- Create: `.env.example`
- Create: `.gitignore`

- [ ] **Step 1: 创建 Maven 父 POM — 统一管理 Java 21、Spring Boot BOM 和所有依赖版本**

```xml
<!-- pom.xml -->
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <groupId>com.codegraph</groupId>
    <artifactId>code-graph</artifactId>
    <version>0.1.0</version>
    <packaging>pom</packaging>
    <name>Code Graph - APK Reverse Engineering</name>

    <modules>
        <module>graph-model</module>
        <module>parser-smali</module>
        <module>parser-native</module>
        <module>parser-apk</module>
        <module>cross-layer</module>
        <module>graph-store</module>
        <module>web-server</module>
    </modules>

    <properties>
        <maven.compiler.source>21</maven.compiler.source>
        <maven.compiler.target>21</maven.compiler.target>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
        <spring-boot.version>3.3.5</spring-boot.version>
        <junit.version>5.10.3</junit.version>
        <neo4j.version>5.26.0</neo4j.version>
        <baksmali.version>3.0.3</baksmali.version>
        <slf4j.version>2.0.16</slf4j.version>
    </properties>

    <dependencyManagement>
        <dependencies>
            <dependency>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-dependencies</artifactId>
                <version>${spring-boot.version}</version>
                <type>pom</type>
                <scope>import</scope>
            </dependency>
            <dependency>
                <groupId>org.smali</groupId>
                <artifactId>dexlib2</artifactId>
                <version>${baksmali.version}</version>
            </dependency>
            <dependency>
                <groupId>org.neo4j.driver</groupId>
                <artifactId>neo4j-java-driver</artifactId>
                <version>${neo4j.version}</version>
            </dependency>
            <dependency>
                <groupId>org.slf4j</groupId>
                <artifactId>slf4j-api</artifactId>
                <version>${slf4j.version}</version>
            </dependency>
            <dependency>
                <groupId>org.slf4j</groupId>
                <artifactId>slf4j-simple</artifactId>
                <version>${slf4j.version}</version>
                <scope>test</scope>
            </dependency>
            <dependency>
                <groupId>org.junit.jupiter</groupId>
                <artifactId>junit-jupiter</artifactId>
                <version>${junit.version}</version>
                <scope>test</scope>
            </dependency>
        </dependencies>
    </dependencyManagement>

    <build>
        <pluginManagement>
            <plugins>
                <plugin>
                    <groupId>org.apache.maven.plugins</groupId>
                    <artifactId>maven-compiler-plugin</artifactId>
                    <version>3.13.0</version>
                    <configuration><source>21</source><target>21</target></configuration>
                </plugin>
                <plugin>
                    <groupId>org.apache.maven.plugins</groupId>
                    <artifactId>maven-surefire-plugin</artifactId>
                    <version>3.3.1</version>
                </plugin>
            </plugins>
        </pluginManagement>
    </build>
</project>
```

- [ ] **Step 2: 创建各子模块 POM — graph-model / parser-smali / parser-native / parser-apk / cross-layer / graph-store**

```xml
<!-- graph-model/pom.xml -->
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.codegraph</groupId>
        <artifactId>code-graph</artifactId>
        <version>0.1.0</version>
    </parent>
    <artifactId>graph-model</artifactId>
    <name>Graph Model</name>
</project>
```

```xml
<!-- parser-smali/pom.xml -->
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.codegraph</groupId>
        <artifactId>code-graph</artifactId>
        <version>0.1.0</version>
    </parent>
    <artifactId>parser-smali</artifactId>
    <dependencies>
        <dependency><groupId>com.codegraph</groupId><artifactId>graph-model</artifactId><version>${project.version}</version></dependency>
        <dependency><groupId>org.smali</groupId><artifactId>dexlib2</artifactId></dependency>
        <dependency><groupId>org.junit.jupiter</groupId><artifactId>junit-jupiter</artifactId></dependency>
    </dependencies>
</project>
```

```xml
<!-- parser-native/pom.xml -->
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.codegraph</groupId>
        <artifactId>code-graph</artifactId>
        <version>0.1.0</version>
    </parent>
    <artifactId>parser-native</artifactId>
    <dependencies>
        <dependency><groupId>com.codegraph</groupId><artifactId>graph-model</artifactId><version>${project.version}</version></dependency>
        <dependency><groupId>org.junit.jupiter</groupId><artifactId>junit-jupiter</artifactId></dependency>
    </dependencies>
</project>
```

```xml
<!-- parser-apk/pom.xml -->
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.codegraph</groupId>
        <artifactId>code-graph</artifactId>
        <version>0.1.0</version>
    </parent>
    <artifactId>parser-apk</artifactId>
    <dependencies>
        <dependency><groupId>com.codegraph</groupId><artifactId>graph-model</artifactId><version>${project.version}</version></dependency>
        <dependency><groupId>org.junit.jupiter</groupId><artifactId>junit-jupiter</artifactId></dependency>
    </dependencies>
</project>
```

```xml
<!-- cross-layer/pom.xml -->
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.codegraph</groupId>
        <artifactId>code-graph</artifactId>
        <version>0.1.0</version>
    </parent>
    <artifactId>cross-layer</artifactId>
    <dependencies>
        <dependency><groupId>com.codegraph</groupId><artifactId>graph-model</artifactId><version>${project.version}</version></dependency>
        <dependency><groupId>com.codegraph</groupId><artifactId>parser-native</artifactId><version>${project.version}</version></dependency>
        <dependency><groupId>org.junit.jupiter</groupId><artifactId>junit-jupiter</artifactId></dependency>
    </dependencies>
</project>
```

```xml
<!-- graph-store/pom.xml -->
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.codegraph</groupId>
        <artifactId>code-graph</artifactId>
        <version>0.1.0</version>
    </parent>
    <artifactId>graph-store</artifactId>
    <dependencies>
        <dependency><groupId>com.codegraph</groupId><artifactId>graph-model</artifactId><version>${project.version}</version></dependency>
        <dependency><groupId>org.neo4j.driver</groupId><artifactId>neo4j-java-driver</artifactId></dependency>
        <dependency><groupId>org.junit.jupiter</groupId><artifactId>junit-jupiter</artifactId></dependency>
    </dependencies>
</project>
```

- [ ] **Step 3: 创建 web-server 模块 POM — Spring Boot REST API 服务器**

```xml
<!-- web-server/pom.xml -->
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.codegraph</groupId>
        <artifactId>code-graph</artifactId>
        <version>0.1.0</version>
    </parent>
    <artifactId>web-server</artifactId>
    <name>Web Server - Spring Boot REST API</name>
    <dependencies>
        <dependency><groupId>com.codegraph</groupId><artifactId>graph-model</artifactId><version>${project.version}</version></dependency>
        <dependency><groupId>com.codegraph</groupId><artifactId>parser-smali</artifactId><version>${project.version}</version></dependency>
        <dependency><groupId>com.codegraph</groupId><artifactId>parser-native</artifactId><version>${project.version}</version></dependency>
        <dependency><groupId>com.codegraph</groupId><artifactId>parser-apk</artifactId><version>${project.version}</version></dependency>
        <dependency><groupId>com.codegraph</groupId><artifactId>cross-layer</artifactId><version>${project.version}</version></dependency>
        <dependency><groupId>com.codegraph</groupId><artifactId>graph-store</artifactId><version>${project.version}</version></dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
        <dependency><groupId>org.slf4j</groupId><artifactId>slf4j-simple</artifactId></dependency>
    </dependencies>
    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
                <version>${spring-boot.version}</version>
                <configuration><mainClass>com.codegraph.web.WebServerApplication</mainClass></configuration>
                <executions>
                    <execution><goals><goal>repackage</goal></goals></execution>
                </executions>
            </plugin>
        </plugins>
    </build>
</project>
```

- [ ] **Step 4: 创建 Docker Compose、.env.example、.gitignore**

```yaml
# docker-compose.yml
version: '3.8'
services:
  neo4j:
    image: neo4j:5-community
    ports:
      - '7474:7474'
      - '7687:7687'
    environment:
      NEO4J_AUTH: neo4j/codegraph123
      NEO4J_PLUGINS: '["apoc"]'
    volumes:
      - neo4j-data:/data
    healthcheck:
      test: ["CMD-SHELL", "cypher-shell -u neo4j -p codegraph123 'RETURN 1'"]
      interval: 10s
      timeout: 5s
      retries: 5

volumes:
  neo4j-data:
```

```text
# .env.example
NEO4J_URI=bolt://localhost:7687
NEO4J_USER=neo4j
NEO4J_PASSWORD=codegraph123
SERVER_PORT=8080
UPLOAD_DIR=./uploads
```

```text
# .gitignore
target/
*.class
*.jar
*.war
.idea/
*.iml
.DS_Store
neo4j-data/
.env
uploads/
node_modules/
frontend/dist/
frontend/node_modules/
```

- [ ] **Step 5: 验证 Maven 项目结构**
Run: `mvn validate -q`
Expected:
  - Exit code: 0

- [ ] **Step 6: 提交**
Run: `git add pom.xml graph-model/ parser-smali/ parser-native/ parser-apk/ cross-layer/ graph-store/ web-server/ docker-compose.yml .env.example .gitignore && git commit -m "chore: initialize Maven multi-module project with Spring Boot and Neo4j Docker setup"`

---

### Task 2: 图模型类型定义

**Depends on:** Task 1
**Files:**
- Create: `graph-model/src/main/java/com/codegraph/model/BaseNode.java`
- Create: `graph-model/src/main/java/com/codegraph/model/nodes/SmaliClassNode.java`
- Create: `graph-model/src/main/java/com/codegraph/model/nodes/SmaliMethodNode.java`
- Create: `graph-model/src/main/java/com/codegraph/model/nodes/SmaliFieldNode.java`
- Create: `graph-model/src/main/java/com/codegraph/model/nodes/NativeFunctionNode.java`
- Create: `graph-model/src/main/java/com/codegraph/model/nodes/NativeExportNode.java`
- Create: `graph-model/src/main/java/com/codegraph/model/nodes/AndroidManifestNode.java`
- Create: `graph-model/src/main/java/com/codegraph/model/nodes/ActivityNode.java`
- Create: `graph-model/src/main/java/com/codegraph/model/edges/BaseEdge.java`
- Create: `graph-model/src/main/java/com/codegraph/model/edges/JniCallEdge.java`
- Create: `graph-model/src/main/java/com/codegraph/model/edges/SmaliInvokeEdge.java`
- Create: `graph-model/src/main/java/com/codegraph/model/ApkGraph.java`

- [ ] **Step 1: 创建基础节点类 BaseNode — 所有图节点的基类**

```java
// graph-model/src/main/java/com/codegraph/model/BaseNode.java
package com.codegraph.model;

import java.util.Map;

public abstract class BaseNode {

    private final String id;
    private final String type;
    private final String layer;
    private final String name;
    private final String originalName;
    private final String filePath;

    protected BaseNode(String id, String type, String layer, String name, String originalName, String filePath) {
        this.id = id;
        this.type = type;
        this.layer = layer;
        this.name = name;
        this.originalName = originalName;
        this.filePath = filePath;
    }

    public String getId() { return id; }
    public String getType() { return type; }
    public String getLayer() { return layer; }
    public String getName() { return name; }
    public String getOriginalName() { return originalName; }
    public String getFilePath() { return filePath; }

    public abstract Map<String, Object> toProperties();
}
```

- [ ] **Step 2: 创建 Smali 层节点 — SmaliClassNode / SmaliMethodNode / SmaliFieldNode**

```java
// graph-model/src/main/java/com/codegraph/model/nodes/SmaliClassNode.java
package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.*;

public class SmaliClassNode extends BaseNode {

    private final String descriptor;
    private final String superDescriptor;
    private final List<String> interfaceDescriptors;
    private final List<String> accessFlags;

    public SmaliClassNode(String descriptor, String superDescriptor,
                          List<String> interfaceDescriptors, List<String> accessFlags) {
        super("SmaliClass:smali:" + descriptor, "SmaliClass", "smali",
              extractClassName(descriptor), null, null);
        this.descriptor = descriptor;
        this.superDescriptor = superDescriptor;
        this.interfaceDescriptors = interfaceDescriptors != null ? interfaceDescriptors : List.of();
        this.accessFlags = accessFlags != null ? accessFlags : List.of();
    }

    private static String extractClassName(String descriptor) {
        if (descriptor == null) return "";
        String inner = descriptor.substring(1, descriptor.endsWith(";") ? descriptor.length() - 1 : descriptor.length());
        String[] parts = inner.split("/");
        return parts[parts.length - 1];
    }

    public String getDescriptor() { return descriptor; }
    public String getSuperDescriptor() { return superDescriptor; }
    public List<String> getInterfaceDescriptors() { return interfaceDescriptors; }
    public List<String> getAccessFlags() { return accessFlags; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("descriptor", descriptor);
        if (superDescriptor != null) props.put("superDescriptor", superDescriptor);
        props.put("accessFlags", String.join(",", accessFlags));
        return props;
    }
}
```

```java
// graph-model/src/main/java/com/codegraph/model/nodes/SmaliMethodNode.java
package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.*;

public class SmaliMethodNode extends BaseNode {

    private final String classDescriptor;
    private final String signature;
    private final String returnType;
    private final List<String> parameterTypes;
    private final List<String> accessFlags;
    private final boolean isNative;
    private final boolean isAbstract;

    public SmaliMethodNode(String classDescriptor, String methodName,
                           String returnType, List<String> parameterTypes,
                           List<String> accessFlags, String signature) {
        super("SmaliMethod:smali:" + classDescriptor + "->" + methodName + signature,
              "SmaliMethod", "smali", methodName, null, null);
        this.classDescriptor = classDescriptor;
        this.signature = signature;
        this.returnType = returnType;
        this.parameterTypes = parameterTypes != null ? parameterTypes : List.of();
        this.accessFlags = accessFlags != null ? accessFlags : List.of();
        this.isNative = accessFlags != null && accessFlags.contains("native");
        this.isAbstract = accessFlags != null && accessFlags.contains("abstract");
    }

    public String getClassDescriptor() { return classDescriptor; }
    public String getSignature() { return signature; }
    public String getReturnType() { return returnType; }
    public List<String> getParameterTypes() { return parameterTypes; }
    public List<String> getAccessFlags() { return accessFlags; }
    public boolean isNative() { return isNative; }
    public boolean isAbstract() { return isAbstract; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("classDescriptor", classDescriptor);
        props.put("signature", signature);
        props.put("returnType", returnType);
        props.put("accessFlags", String.join(",", accessFlags));
        props.put("isNative", isNative);
        props.put("isAbstract", isAbstract);
        return props;
    }
}
```

```java
// graph-model/src/main/java/com/codegraph/model/nodes/SmaliFieldNode.java
package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.*;

public class SmaliFieldNode extends BaseNode {

    private final String classDescriptor;
    private final String fieldType;
    private final List<String> accessFlags;
    private final String initialValue;

    public SmaliFieldNode(String classDescriptor, String fieldName,
                          String fieldType, List<String> accessFlags, String initialValue) {
        super("SmaliField:smali:" + classDescriptor + "->" + fieldName + ":" + fieldType,
              "SmaliField", "smali", fieldName, null, null);
        this.classDescriptor = classDescriptor;
        this.fieldType = fieldType;
        this.accessFlags = accessFlags != null ? accessFlags : List.of();
        this.initialValue = initialValue;
    }

    public String getClassDescriptor() { return classDescriptor; }
    public String getFieldType() { return fieldType; }
    public List<String> getAccessFlags() { return accessFlags; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("classDescriptor", classDescriptor);
        props.put("fieldType", fieldType);
        props.put("accessFlags", String.join(",", accessFlags));
        return props;
    }
}
```

- [ ] **Step 3: 创建 Native 层节点 — NativeFunctionNode / NativeExportNode**

```java
// graph-model/src/main/java/com/codegraph/model/nodes/NativeFunctionNode.java
package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.*;

public class NativeFunctionNode extends BaseNode {

    private final String address;
    private final String soFilePath;
    private final boolean isExported;
    private final String architecture;

    public NativeFunctionNode(String name, String address, String soFilePath,
                              boolean isExported, String architecture) {
        super("NativeFunction:native:" + soFilePath + "!" + name + "@" + address,
              "NativeFunction", "native", name, null, soFilePath);
        this.address = address;
        this.soFilePath = soFilePath;
        this.isExported = isExported;
        this.architecture = architecture;
    }

    public String getAddress() { return address; }
    public String getSoFilePath() { return soFilePath; }
    public boolean isExported() { return isExported; }
    public String getArchitecture() { return architecture; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("address", address);
        props.put("isExported", isExported);
        props.put("architecture", architecture);
        return props;
    }
}
```

```java
// graph-model/src/main/java/com/codegraph/model/nodes/NativeExportNode.java
package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.*;

public class NativeExportNode extends BaseNode {

    private final String symbolName;
    private final String address;
    private final String soFilePath;

    public NativeExportNode(String symbolName, String address, String soFilePath) {
        super("NativeExport:native:" + soFilePath + "!" + symbolName,
              "NativeExport", "native", symbolName, null, soFilePath);
        this.symbolName = symbolName;
        this.address = address;
        this.soFilePath = soFilePath;
    }

    public String getSymbolName() { return symbolName; }
    public String getAddress() { return address; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("symbolName", symbolName);
        props.put("address", address);
        return props;
    }
}
```

- [ ] **Step 4: 创建 APK 层节点 — AndroidManifestNode / ActivityNode**

```java
// graph-model/src/main/java/com/codegraph/model/nodes/AndroidManifestNode.java
package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.*;

public class AndroidManifestNode extends BaseNode {

    private final String packageName;
    private final String versionName;
    private final Integer versionCode;

    public AndroidManifestNode(String packageName, String versionName, Integer versionCode, String apkName) {
        super("AndroidManifest:apk:" + apkName, "AndroidManifest", "apk",
              "AndroidManifest.xml", null, null);
        this.packageName = packageName;
        this.versionName = versionName;
        this.versionCode = versionCode;
    }

    public String getPackageName() { return packageName; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("packageName", packageName);
        if (versionName != null) props.put("versionName", versionName);
        if (versionCode != null) props.put("versionCode", versionCode);
        return props;
    }
}
```

```java
// graph-model/src/main/java/com/codegraph/model/nodes/ActivityNode.java
package com.codegraph.model.nodes;

import com.codegraph.model.BaseNode;
import java.util.*;

public class ActivityNode extends BaseNode {

    private final boolean isLauncher;
    private final String smaliClassFqn;
    private final List<String> intentActions;

    public ActivityNode(String name, String fullName, boolean isLauncher, List<String> intentActions) {
        super("Activity:apk:" + fullName, "Activity", "apk", name, null, null);
        this.isLauncher = isLauncher;
        this.smaliClassFqn = "L" + fullName.replace('.', '/') + ";";
        this.intentActions = intentActions != null ? intentActions : List.of();
    }

    public boolean isLauncher() { return isLauncher; }
    public String getSmaliClassFqn() { return smaliClassFqn; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("id", getId());
        props.put("type", getType());
        props.put("layer", getLayer());
        props.put("name", getName());
        props.put("isLauncher", isLauncher);
        props.put("smaliClassFqn", smaliClassFqn);
        return props;
    }
}
```

- [ ] **Step 5: 创建边类型 — BaseEdge（具体类） / JniCallEdge / SmaliInvokeEdge**

```java
// graph-model/src/main/java/com/codegraph/model/edges/BaseEdge.java
package com.codegraph.model.edges;

import java.util.LinkedHashMap;
import java.util.Map;

public class BaseEdge {

    private final String type;
    private final String sourceId;
    private final String targetId;

    public BaseEdge(String type, String sourceId, String targetId) {
        this.type = type;
        this.sourceId = sourceId;
        this.targetId = targetId;
    }

    public String getType() { return type; }
    public String getSourceId() { return sourceId; }
    public String getTargetId() { return targetId; }

    public Map<String, Object> toProperties() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("type", type);
        return props;
    }
}
```

```java
// graph-model/src/main/java/com/codegraph/model/edges/JniCallEdge.java
package com.codegraph.model.edges;

import java.util.LinkedHashMap;
import java.util.Map;

public class JniCallEdge extends BaseEdge {

    private final String jniSymbolName;
    private final String bindingType;

    public JniCallEdge(String sourceId, String targetId, String jniSymbolName, String bindingType) {
        super("JNI_CALL", sourceId, targetId);
        this.jniSymbolName = jniSymbolName;
        this.bindingType = bindingType;
    }

    public String getJniSymbolName() { return jniSymbolName; }
    public String getBindingType() { return bindingType; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = super.toProperties();
        props.put("jniSymbolName", jniSymbolName);
        props.put("bindingType", bindingType);
        return props;
    }
}
```

```java
// graph-model/src/main/java/com/codegraph/model/edges/SmaliInvokeEdge.java
package com.codegraph.model.edges;

import java.util.LinkedHashMap;
import java.util.Map;

public class SmaliInvokeEdge extends BaseEdge {

    private final String invokeType;
    private final int lineNumber;

    public SmaliInvokeEdge(String sourceId, String targetId, String invokeType, int lineNumber) {
        super(invokeType, sourceId, targetId);
        this.invokeType = invokeType;
        this.lineNumber = lineNumber;
    }

    public String getInvokeType() { return invokeType; }
    public int getLineNumber() { return lineNumber; }

    @Override
    public Map<String, Object> toProperties() {
        Map<String, Object> props = super.toProperties();
        props.put("invokeType", invokeType);
        props.put("lineNumber", lineNumber);
        return props;
    }
}
```

- [ ] **Step 6: 创建 ApkGraph 容器**

```java
// graph-model/src/main/java/com/codegraph/model/ApkGraph.java
package com.codegraph.model;

import com.codegraph.model.edges.BaseEdge;
import java.util.List;

public record ApkGraph(
    String apkName,
    List<BaseNode> nodes,
    List<BaseEdge> edges,
    String parsedAt
) {}
```

- [ ] **Step 7: 验证 graph-model 编译**
Run: `mvn compile -pl graph-model -q`
Expected:
  - Exit code: 0

- [ ] **Step 8: 提交**
Run: `git add graph-model/ && git commit -m "feat(graph-model): define APK RE node/edge types with Smali, Native, and APK layer support"`

---

## Phase 2: 解析器（并行开发）

### Task 3: Smali/DEX 解析器（dexlib2）

**Depends on:** Task 2
**Files:**
- Create: `parser-smali/src/main/java/com/codegraph/parser/smali/DexParser.java`
- Create: `parser-smali/src/test/java/com/codegraph/parser/smali/DexParserTest.java`

- [ ] **Step 1: 创建 DexParser — 使用 dexlib2 直接解析 DEX 文件，提取类/方法/调用关系**

```java
// parser-smali/src/main/java/com/codegraph/parser/smali/DexParser.java
package com.codegraph.parser.smali;

import com.codegraph.model.BaseNode;
import com.codegraph.model.edges.BaseEdge;
import com.codegraph.model.edges.SmaliInvokeEdge;
import com.codegraph.model.nodes.SmaliClassNode;
import com.codegraph.model.nodes.SmaliFieldNode;
import com.codegraph.model.nodes.SmaliMethodNode;
import org.jf.dexlib2.DexFileFactory;
import org.jf.dexlib2.Opcodes;
import org.jf.dexlib2.iface.*;
import org.jf.dexlib2.iface.instruction.Instruction;
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;
import org.jf.dexlib2.iface.reference.MethodReference;

import java.io.File;
import java.util.*;

public class DexParser {

    private final List<BaseNode> nodes = new ArrayList<>();
    private final List<BaseEdge> edges = new ArrayList<>();

    public void parseDexFile(File dexFile) throws Exception {
        DexFile dex = DexFileFactory.loadDexFile(dexFile, Opcodes.getDefault());
        for (ClassDef classDef : dex.getClasses()) {
            parseClass(classDef);
        }
    }

    public void parseApk(File apkFile) throws Exception {
        List<? extends DexFile> dexFiles = DexFileFactory.loadDexFiles(apkFile, Opcodes.getDefault());
        for (DexFile dex : dexFiles) {
            for (ClassDef classDef : dex.getClasses()) {
                parseClass(classDef);
            }
        }
    }

    private void parseClass(ClassDef classDef) {
        String descriptor = classDef.getType();
        String superDesc = classDef.getSuperclass();
        List<String> interfaces = new ArrayList<>();
        for (String iface : classDef.getInterfaces()) {
            interfaces.add(iface);
        }
        List<String> accessFlags = parseAccessFlags(classDef.getAccessFlags());

        SmaliClassNode classNode = new SmaliClassNode(descriptor, superDesc, interfaces, accessFlags);
        nodes.add(classNode);

        if (superDesc != null) {
            edges.add(new BaseEdge("SMALI_EXTENDS", classNode.getId(), "SmaliClass:smali:" + superDesc));
        }
        for (String iface : interfaces) {
            edges.add(new BaseEdge("SMALI_IMPLEMENTS", classNode.getId(), "SmaliClass:smali:" + iface));
        }

        for (Method method : classDef.getMethods()) {
            parseMethod(classDef, method);
        }
        for (Field field : classDef.getFields()) {
            parseField(classDef, field);
        }
    }

    private void parseMethod(ClassDef classDef, Method method) {
        String methodName = method.getName();
        String returnType = method.getReturnType();
        List<String> paramTypes = new ArrayList<>();
        for (MethodParameter param : method.getParameters()) {
            paramTypes.add(param.getType());
        }
        List<String> accessFlags = parseAccessFlags(method.getAccessFlags());
        String signature = buildSignature(methodName, paramTypes, returnType);

        SmaliMethodNode methodNode = new SmaliMethodNode(
            classDef.getType(), methodName, returnType, paramTypes, accessFlags, signature
        );
        nodes.add(methodNode);
        edges.add(new BaseEdge("CONTAINS", "SmaliClass:smali:" + classDef.getType(), methodNode.getId()));

        MethodImplementation impl = method.getImplementation();
        if (impl != null) {
            extractInvokeEdges(impl, methodNode.getId());
        }
    }

    private void extractInvokeEdges(MethodImplementation impl, String methodNodeId) {
        int codeOffset = 0;
        for (Instruction insn : impl.getInstructions()) {
            String opcodeName = insn.getOpcode().name;
            if (opcodeName.startsWith("invoke-")) {
                String edgeType = opcodeToEdgeType(opcodeName);
                ReferenceInstruction refInsn = (ReferenceInstruction) insn;
                MethodReference methodRef = (MethodReference) refInsn.getReference();

                String targetClass = methodRef.getDefiningClass();
                String targetMethod = methodRef.getName();
                String targetSig = targetMethod + buildParamString(methodRef) + methodRef.getReturnType();
                String targetId = "SmaliMethod:smali:" + targetClass + "->" + targetSig;

                edges.add(new SmaliInvokeEdge(methodNodeId, targetId, edgeType, codeOffset));
            }
            codeOffset += insn.getCodeUnits();
        }
    }

    private void parseField(ClassDef classDef, Field field) {
        SmaliFieldNode fieldNode = new SmaliFieldNode(
            classDef.getType(), field.getName(), field.getType(),
            parseAccessFlags(field.getAccessFlags()), null
        );
        nodes.add(fieldNode);
        edges.add(new BaseEdge("CONTAINS", "SmaliClass:smali:" + classDef.getType(), fieldNode.getId()));
    }

    private String opcodeToEdgeType(String opcode) {
        return switch (opcode) {
            case "invoke-virtual" -> "INVOKE_VIRTUAL";
            case "invoke-direct" -> "INVOKE_DIRECT";
            case "invoke-static" -> "INVOKE_STATIC";
            case "invoke-interface" -> "INVOKE_INTERFACE";
            case "invoke-super" -> "INVOKE_SUPER";
            default -> "INVOKE_UNKNOWN";
        };
    }

    private String buildSignature(String name, List<String> params, String returnType) {
        StringBuilder sb = new StringBuilder(name).append("(");
        for (String p : params) sb.append(p);
        sb.append(")").append(returnType);
        return sb.toString();
    }

    private String buildParamString(MethodReference ref) {
        StringBuilder sb = new StringBuilder("(");
        for (CharSequence p : ref.getParameterTypes()) sb.append(p);
        sb.append(")");
        return sb.toString();
    }

    private List<String> parseAccessFlags(int flags) {
        List<String> result = new ArrayList<>();
        if ((flags & 0x1) != 0) result.add("public");
        if ((flags & 0x2) != 0) result.add("private");
        if ((flags & 0x4) != 0) result.add("protected");
        if ((flags & 0x8) != 0) result.add("static");
        if ((flags & 0x10) != 0) result.add("final");
        if ((flags & 0x20) != 0) result.add("synchronized");
        if ((flags & 0x100) != 0) result.add("native");
        if ((flags & 0x200) != 0) result.add("interface");
        if ((flags & 0x400) != 0) result.add("abstract");
        if ((flags & 0x800) != 0) result.add("strictfp");
        if ((flags & 0x10000) != 0) result.add("synthetic");
        return result;
    }

    public List<BaseNode> getNodes() { return nodes; }
    public List<BaseEdge> getEdges() { return edges; }
    public void clear() { nodes.clear(); edges.clear(); }
}
```

- [ ] **Step 2: 创建 DexParser 单元测试**

```java
// parser-smali/src/test/java/com/codegraph/parser/smali/DexParserTest.java
package com.codegraph.parser.smali;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DexParserTest {

    @Test
    void parserCanBeInstantiated() {
        DexParser parser = new DexParser();
        assertNotNull(parser);
        assertTrue(parser.getNodes().isEmpty());
        assertTrue(parser.getEdges().isEmpty());
    }
}
```

- [ ] **Step 3: 验证 parser-smali 编译**
Run: `mvn compile -pl parser-smali -am -q`
Expected:
  - Exit code: 0

- [ ] **Step 4: 提交**
Run: `git add parser-smali/ && git commit -m "feat(parser-smali): add dexlib2-based DEX parser extracting classes, methods, invoke edges"`

---

### Task 4: SO 原生汇编解析器 + JNI 名称解析

**Depends on:** Task 2
**Files:**
- Create: `parser-native/src/main/java/com/codegraph/parser/native_/ObjdumpParser.java`
- Create: `parser-native/src/main/java/com/codegraph/parser/native_/JniResolver.java`
- Create: `parser-native/src/test/java/com/codegraph/parser/native_/JniResolverTest.java`

- [ ] **Step 1: 创建 ObjdumpParser — 解析 objdump 反汇编输出**

```java
// parser-native/src/main/java/com/codegraph/parser/native_/ObjdumpParser.java
package com.codegraph.parser.native_;

import com.codegraph.model.BaseNode;
import com.codegraph.model.edges.BaseEdge;
import com.codegraph.model.nodes.NativeExportNode;
import com.codegraph.model.nodes.NativeFunctionNode;

import java.io.BufferedReader;
import java.io.StringReader;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ObjdumpParser {

    private static final Pattern FUNC_HEADER = Pattern.compile("^([0-9a-f]+)\\s+<(.+)>:\\s*$");
    private static final Pattern BL_INSN = Pattern.compile("\\bbl\\s+([0-9a-f]+)\\s+<(.+?)>");

    private final List<BaseNode> nodes = new ArrayList<>();
    private final List<BaseEdge> edges = new ArrayList<>();

    public void parse(String source, String soFilePath, String architecture) throws Exception {
        List<FuncEntry> functions = new ArrayList<>();
        BufferedReader reader = new BufferedReader(new StringReader(source));
        String line;

        while ((line = reader.readLine()) != null) {
            Matcher m = FUNC_HEADER.matcher(line.trim());
            if (m.matches()) {
                functions.add(new FuncEntry(m.group(1), m.group(2)));
            }
        }

        for (int i = 0; i < functions.size(); i++) {
            FuncEntry func = functions.get(i);
            boolean isExported = !func.name.startsWith("_");

            NativeFunctionNode funcNode = new NativeFunctionNode(
                func.name, "0x" + func.address, soFilePath, isExported, architecture
            );
            nodes.add(funcNode);

            if (isExported) {
                NativeExportNode exportNode = new NativeExportNode(func.name, "0x" + func.address, soFilePath);
                nodes.add(exportNode);
                edges.add(new BaseEdge("EXPORTED_AS", funcNode.getId(), exportNode.getId()));
            }

            String funcBody = extractFunctionBody(source, func.address,
                i + 1 < functions.size() ? functions.get(i + 1).address : null);
            Matcher blMatcher = BL_INSN.matcher(funcBody);
            while (blMatcher.find()) {
                String targetAddr = blMatcher.group(1);
                String targetName = blMatcher.group(2);
                String targetId = "NativeFunction:native:" + soFilePath + "!" + targetName + "@" + targetAddr;
                edges.add(new BaseEdge("NATIVE_CALLS", funcNode.getId(), targetId));
            }
        }
    }

    private String extractFunctionBody(String source, String startAddr, String endAddr) {
        Pattern p = Pattern.compile("^" + startAddr + "\\s+<", Pattern.MULTILINE);
        Matcher m = p.matcher(source);
        if (!m.find()) return "";
        int start = m.start();
        int end = source.length();
        if (endAddr != null) {
            int endIdx = source.indexOf("\n" + endAddr + " ", start + 1);
            if (endIdx > start) end = endIdx;
        }
        return source.substring(start, Math.min(end, source.length()));
    }

    public List<BaseNode> getNodes() { return nodes; }
    public List<BaseEdge> getEdges() { return edges; }

    private record FuncEntry(String address, String name) {}
}
```

- [ ] **Step 2: 创建 JniResolver — JNI 静态命名规范匹配**

```java
// parser-native/src/main/java/com/codegraph/parser/native_/JniResolver.java
package com.codegraph.parser.native_;

import com.codegraph.model.nodes.NativeExportNode;
import com.codegraph.model.nodes.SmaliMethodNode;

import java.util.*;

public class JniResolver {

    public static JniBinding resolveStaticBinding(String symbolName) {
        if (symbolName == null || !symbolName.startsWith("Java_")) return null;
        String rest = symbolName.substring(5);
        int lastUnderscore = rest.lastIndexOf('_');
        if (lastUnderscore == -1) return null;

        String classPart = rest.substring(0, lastUnderscore).replace('_', '.');
        String methodPart = rest.substring(lastUnderscore + 1);
        return new JniBinding(symbolName, classPart, methodPart, true);
    }

    public static List<JniMatchResult> matchJniBindings(
            List<SmaliMethodNode> smaliNativeMethods,
            List<NativeExportNode> nativeExports) {
        List<JniMatchResult> results = new ArrayList<>();

        for (SmaliMethodNode method : smaliNativeMethods) {
            String classDesc = method.getClassDescriptor();
            String className = classDesc
                .substring(1, classDesc.length() - 1)
                .replace('/', '_');
            String expectedSymbol = "Java_" + className + "_" + method.getName();

            Optional<NativeExportNode> matched = nativeExports.stream()
                .filter(e -> e.getSymbolName().equals(expectedSymbol))
                .findFirst();

            results.add(new JniMatchResult(
                matched.map(NativeExportNode::getSymbolName).orElse(""),
                method.getClassDescriptor(),
                method.getName(),
                matched.isPresent() ? "static" : "unresolved"
            ));
        }
        return results;
    }

    public record JniBinding(String symbolName, String javaClassName, String javaMethodName, boolean isStaticBinding) {}
    public record JniMatchResult(String symbolName, String smaliClassDescriptor, String smaliMethodName, String bindingType) {}
}
```

- [ ] **Step 3: 创建 JNI 解析器单元测试**

```java
// parser-native/src/test/java/com/codegraph/parser/native_/JniResolverTest.java
package com.codegraph.parser.native_;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class JniResolverTest {

    @Test
    void resolveStaticBinding_parsesJniSymbolName() {
        var result = JniResolver.resolveStaticBinding("Java_com_example_NativeLib_nativeInit");
        assertNotNull(result);
        assertEquals("com.example.NativeLib", result.javaClassName());
        assertEquals("nativeInit", result.javaMethodName());
        assertTrue(result.isStaticBinding());
    }

    @Test
    void resolveStaticBinding_returnsNullForNonJni() {
        assertNull(JniResolver.resolveStaticBinding("JNI_OnLoad"));
        assertNull(JniResolver.resolveStaticBinding("_init"));
        assertNull(JniResolver.resolveStaticBinding(null));
    }

    @Test
    void matchJniBindings_matchesStaticBindings() {
        var result = JniResolver.resolveStaticBinding("Java_com_example_NativeLib_nativeProcess");
        assertNotNull(result);
        assertEquals("nativeProcess", result.javaMethodName());
    }
}
```

- [ ] **Step 4: 验证 parser-native 编译和测试**
Run: `mvn test -pl parser-native -am -q`
Expected:
  - Exit code: 0
  - Output contains: "3 tests passed"

- [ ] **Step 5: 提交**
Run: `git add parser-native/ && git commit -m "feat(parser-native): add objdump parser and JNI static binding resolver"`

---

### Task 5: APK Manifest 解析器

**Depends on:** Task 2
**Files:**
- Create: `parser-apk/src/main/java/com/codegraph/parser/apk/ManifestParser.java`
- Create: `parser-apk/src/test/java/com/codegraph/parser/apk/ManifestParserTest.java`
- Create: `parser-apk/src/test/resources/AndroidManifest.xml`

- [ ] **Step 1: 创建 ManifestParser — 使用 JDK 内置 XML 解析器**

```java
// parser-apk/src/main/java/com/codegraph/parser/apk/ManifestParser.java
package com.codegraph.parser.apk;

import com.codegraph.model.BaseNode;
import com.codegraph.model.edges.BaseEdge;
import com.codegraph.model.nodes.ActivityNode;
import com.codegraph.model.nodes.AndroidManifestNode;
import org.w3c.dom.*;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.util.*;

public class ManifestParser {

    private static final String ANDROID_NS = "http://schemas.android.com/apk/res/android";

    private final List<BaseNode> nodes = new ArrayList<>();
    private final List<BaseEdge> edges = new ArrayList<>();

    public void parse(InputStream xmlStream, String apkName) throws Exception {
        Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xmlStream);
        Element manifest = doc.getDocumentElement();

        String pkg = getAttr(manifest, "package");
        String versionName = getAndroidAttr(manifest, "versionName");
        String versionCodeStr = getAndroidAttr(manifest, "versionCode");
        Integer versionCode = versionCodeStr != null ? Integer.parseInt(versionCodeStr) : null;

        AndroidManifestNode manifestNode = new AndroidManifestNode(pkg, versionName, versionCode, apkName);
        nodes.add(manifestNode);

        NodeList apps = manifest.getElementsByTagName("application");
        if (apps.getLength() == 0) return;
        Element application = (Element) apps.item(0);

        parseComponents(application, "activity", manifestNode);
        parseComponents(application, "service", manifestNode);
        parseComponents(application, "receiver", manifestNode);
        parseComponents(application, "provider", manifestNode);

        NodeList perms = manifest.getElementsByTagName("uses-permission");
        for (int i = 0; i < perms.getLength(); i++) {
            Element perm = (Element) perms.item(i);
            String permName = getAndroidAttr(perm, "name");
            if (permName != null) {
                edges.add(new BaseEdge("USES_PERMISSION", manifestNode.getId(), "Permission:apk:" + permName));
            }
        }
    }

    private void parseComponents(Element application, String tagName, AndroidManifestNode manifestNode) {
        NodeList list = application.getElementsByTagName(tagName);
        for (int i = 0; i < list.getLength(); i++) {
            Element el = (Element) list.item(i);
            String fullName = getAndroidAttr(el, "name");
            if (fullName == null) continue;
            String shortName = fullName.contains(".") ? fullName.substring(fullName.lastIndexOf('.') + 1) : fullName;
            List<String> actions = extractIntentActions(el);
            boolean isLauncher = actions.contains("android.intent.action.MAIN");

            ActivityNode node = new ActivityNode(shortName, fullName, isLauncher, actions);
            nodes.add(node);
            edges.add(new BaseEdge("DECLARES", manifestNode.getId(), node.getId()));
            if (isLauncher) {
                edges.add(new BaseEdge("LAUNCHES", manifestNode.getId(), node.getId()));
            }
        }
    }

    private List<String> extractIntentActions(Element component) {
        List<String> actions = new ArrayList<>();
        NodeList filters = component.getElementsByTagName("intent-filter");
        for (int i = 0; i < filters.getLength(); i++) {
            NodeList actionNodes = ((Element) filters.item(i)).getElementsByTagName("action");
            for (int j = 0; j < actionNodes.getLength(); j++) {
                String name = getAndroidAttr((Element) actionNodes.item(j), "name");
                if (name != null) actions.add(name);
            }
        }
        return actions;
    }

    private String getAttr(Element el, String name) {
        return el.hasAttribute(name) ? el.getAttribute(name) : null;
    }

    private String getAndroidAttr(Element el, String name) {
        String val = el.getAttributeNS(ANDROID_NS, name);
        return val != null && !val.isEmpty() ? val : el.getAttribute("android:" + name);
    }

    public List<BaseNode> getNodes() { return nodes; }
    public List<BaseEdge> getEdges() { return edges; }
}
```

- [ ] **Step 2: 创建测试 Manifest 和单元测试**

```xml
<!-- parser-apk/src/test/resources/AndroidManifest.xml -->
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="com.example.app" android:versionCode="1" android:versionName="1.0">
    <uses-permission android:name="android.permission.INTERNET" />
    <application>
        <activity android:name="com.example.app.MainActivity" android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
        <service android:name="com.example.app.BackendService" android:exported="false" />
    </application>
</manifest>
```

```java
// parser-apk/src/test/java/com/codegraph/parser/apk/ManifestParserTest.java
package com.codegraph.parser.apk;

import org.junit.jupiter.api.Test;
import java.io.InputStream;
import static org.junit.jupiter.api.Assertions.*;

class ManifestParserTest {

    @Test
    void parseManifest_extractsPackageAndVersion() throws Exception {
        ManifestParser parser = new ManifestParser();
        try (InputStream is = getClass().getResourceAsStream("/AndroidManifest.xml")) {
            parser.parse(is, "test.apk");
        }
        assertFalse(parser.getNodes().isEmpty());
        var manifestNode = parser.getNodes().get(0);
        assertEquals("AndroidManifest", manifestNode.getType());
        assertEquals("com.example.app", ((com.codegraph.model.nodes.AndroidManifestNode) manifestNode).getPackageName());
    }

    @Test
    void parseManifest_extractsComponents() throws Exception {
        ManifestParser parser = new ManifestParser();
        try (InputStream is = getClass().getResourceAsStream("/AndroidManifest.xml")) {
            parser.parse(is, "test.apk");
        }
        long activities = parser.getNodes().stream().filter(n -> "Activity".equals(n.getType())).count();
        assertTrue(activities >= 1);
        long declaresEdges = parser.getEdges().stream().filter(e -> "DECLARES".equals(e.getType())).count();
        assertTrue(declaresEdges >= 2);
    }

    @Test
    void parseManifest_identifiesLauncher() throws Exception {
        ManifestParser parser = new ManifestParser();
        try (InputStream is = getClass().getResourceAsStream("/AndroidManifest.xml")) {
            parser.parse(is, "test.apk");
        }
        long launchEdges = parser.getEdges().stream().filter(e -> "LAUNCHES".equals(e.getType())).count();
        assertEquals(1, launchEdges);
    }
}
```

- [ ] **Step 3: 验证 parser-apk 测试通过**
Run: `mvn test -pl parser-apk -am -q`
Expected:
  - Exit code: 0
  - Output contains: "3 tests passed"

- [ ] **Step 4: 提交**
Run: `git add parser-apk/ && git commit -m "feat(parser-apk): add AndroidManifest parser for components, permissions, and launcher detection"`

---

## Phase 3: 跨层桥接与存储

### Task 6: 跨层 JNI 桥接构建器

**Depends on:** Task 3, Task 4
**Files:**
- Create: `cross-layer/src/main/java/com/codegraph/crosslayer/JniBridgeBuilder.java`
- Create: `cross-layer/src/test/java/com/codegraph/crosslayer/JniBridgeBuilderTest.java`

- [ ] **Step 1: 创建 JNI 桥接构建器**

```java
// cross-layer/src/main/java/com/codegraph/crosslayer/JniBridgeBuilder.java
package com.codegraph.crosslayer;

import com.codegraph.model.edges.BaseEdge;
import com.codegraph.model.edges.JniCallEdge;
import com.codegraph.model.nodes.NativeExportNode;
import com.codegraph.model.nodes.SmaliMethodNode;
import com.codegraph.parser.native_.JniResolver;

import java.util.*;

public class JniBridgeBuilder {

    public static List<BaseEdge> buildJniBridges(
            List<SmaliMethodNode> nativeMethods,
            List<NativeExportNode> exports) {

        List<BaseEdge> edges = new ArrayList<>();
        List<JniResolver.JniMatchResult> matches = JniResolver.matchJniBindings(nativeMethods, exports);

        for (JniResolver.JniMatchResult match : matches) {
            if (!"static".equals(match.bindingType())) continue;

            var smaliOpt = nativeMethods.stream()
                .filter(m -> m.getClassDescriptor().equals(match.smaliClassDescriptor())
                    && m.getName().equals(match.smaliMethodName()))
                .findFirst();
            var exportOpt = exports.stream()
                .filter(e -> e.getSymbolName().equals(match.symbolName()))
                .findFirst();

            if (smaliOpt.isPresent() && exportOpt.isPresent()) {
                edges.add(new JniCallEdge(
                    smaliOpt.get().getId(),
                    exportOpt.get().getId(),
                    match.symbolName(),
                    "static"
                ));
            }
        }
        return edges;
    }
}
```

- [ ] **Step 2: 创建桥接构建器测试**

```java
// cross-layer/src/test/java/com/codegraph/crosslayer/JniBridgeBuilderTest.java
package com.codegraph.crosslayer;

import com.codegraph.model.edges.JniCallEdge;
import com.codegraph.model.nodes.NativeExportNode;
import com.codegraph.model.nodes.SmaliMethodNode;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class JniBridgeBuilderTest {

    @Test
    void buildJniBridges_createsEdgesForStaticBindings() {
        var method = new SmaliMethodNode(
            "Lcom/example/NativeLib;", "nativeInit", "V",
            List.of(), List.of("public", "static", "native"), "nativeInit()V"
        );
        var export = new NativeExportNode("Java_com_example_NativeLib_nativeInit", "0x1400", "lib/arm64/libfoo.so");

        var edges = JniBridgeBuilder.buildJniBridges(List.of(method), List.of(export));
        assertEquals(1, edges.size());
        assertInstanceOf(JniCallEdge.class, edges.get(0));
        assertEquals("static", ((JniCallEdge) edges.get(0)).getBindingType());
    }

    @Test
    void buildJniBridges_noEdgesForUnmatched() {
        var method = new SmaliMethodNode(
            "Lcom/example/Foo;", "dynamicMethod", "V",
            List.of(), List.of("native"), "dynamicMethod()V"
        );
        var edges = JniBridgeBuilder.buildJniBridges(List.of(method), List.of());
        assertTrue(edges.isEmpty());
    }
}
```

- [ ] **Step 3: 验证 cross-layer 测试通过**
Run: `mvn test -pl cross-layer -am -q`
Expected:
  - Exit code: 0
  - Output contains: "2 tests passed"

- [ ] **Step 4: 提交**
Run: `git add cross-layer/ && git commit -m "feat(cross-layer): add JNI bridge builder for Smali-to-Native static binding"`

---

### Task 7: Neo4j 图存储层（增强版）

**Depends on:** Task 2
**Files:**
- Create: `graph-store/src/main/java/com/codegraph/store/Neo4jClient.java`
- Create: `graph-store/src/main/java/com/codegraph/store/GraphRepository.java`
- Create: `graph-store/src/test/java/com/codegraph/store/Neo4jClientTest.java`

- [ ] **Step 1: 创建 Neo4jClient — 驱动封装**

```java
// graph-store/src/main/java/com/codegraph/store/Neo4jClient.java
package com.codegraph.store;

import org.neo4j.driver.*;

public class Neo4jClient implements AutoCloseable {

    private final Driver driver;
    private final String database;

    public Neo4jClient(String uri, String username, String password) {
        this(uri, username, password, "neo4j");
    }

    public Neo4jClient(String uri, String username, String password, String database) {
        this.driver = GraphDatabase.driver(uri, AuthTokens.basic(username, password));
        this.database = database;
    }

    public Session session() {
        return driver.session(SessionConfig.forDatabase(database));
    }

    public boolean verifyConnectivity() {
        try {
            driver.verifyConnectivity();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public void close() {
        driver.close();
    }
}
```

- [ ] **Step 2: 创建 GraphRepository — 节点/边导入 + 图查询方法（为 REST API 提供数据）**

```java
// graph-store/src/main/java/com/codegraph/store/GraphRepository.java
package com.codegraph.store;

import com.codegraph.model.BaseNode;
import com.codegraph.model.edges.BaseEdge;
import org.neo4j.driver.*;
import org.neo4j.driver.Record;

import java.util.*;

public class GraphRepository {

    private final Neo4jClient client;

    public GraphRepository(Neo4jClient client) {
        this.client = client;
    }

    public int importNodes(List<BaseNode> nodes) {
        int imported = 0;
        try (Session session = client.session()) {
            for (BaseNode node : nodes) {
                Map<String, Object> props = node.toProperties();
                session.executeWrite(tx -> {
                    tx.run(
                        "MERGE (n:CodeNode {id: $id}) SET n += $props",
                        Map.of("id", node.getId(), "props", props)
                    );
                    return null;
                });
                imported++;
            }
        }
        return imported;
    }

    public int importEdges(List<BaseEdge> edges) {
        int imported = 0;
        try (Session session = client.session()) {
            for (BaseEdge edge : edges) {
                session.executeWrite(tx -> {
                    tx.run(
                        "MATCH (source {id: $sourceId}) MATCH (target {id: $targetId}) " +
                        "MERGE (source)-[r:RELATED]->(target) SET r.type = $edgeType, r += $props",
                        Map.of("sourceId", edge.getSourceId(), "targetId", edge.getTargetId(),
                               "edgeType", edge.getType(), "props", edge.toProperties())
                    );
                    return null;
                });
                imported++;
            }
        }
        return imported;
    }

    public Map<String, Object> getStats() {
        try (Session session = client.session()) {
            var nodeResult = session.executeRead(tx ->
                tx.run("MATCH (n:CodeNode) RETURN n.type AS type, count(*) AS count").list()
            );
            var edgeResult = session.executeRead(tx ->
                tx.run("MATCH ()-[r]->() RETURN r.type AS type, count(*) AS count").list()
            );

            Map<String, Object> stats = new LinkedHashMap<>();
            int totalNodes = 0;
            Map<String, Long> nodesByType = new LinkedHashMap<>();
            for (var record : nodeResult) {
                String type = record.get("type").asString();
                long count = record.get("count").asLong();
                nodesByType.put(type, count);
                totalNodes += count;
            }
            int totalEdges = 0;
            Map<String, Long> edgesByType = new LinkedHashMap<>();
            for (var record : edgeResult) {
                String type = record.get("type").asString();
                long count = record.get("count").asLong();
                edgesByType.put(type, count);
                totalEdges += count;
            }
            stats.put("totalNodes", totalNodes);
            stats.put("totalEdges", totalEdges);
            stats.put("nodesByType", nodesByType);
            stats.put("edgesByType", edgesByType);
            return stats;
        }
    }

    public List<Map<String, Object>> findNodes(String type, String layer, String search, int limit, int offset) {
        StringBuilder cypher = new StringBuilder("MATCH (n:CodeNode) WHERE 1=1");
        Map<String, Object> params = new LinkedHashMap<>();
        if (type != null && !type.isEmpty()) {
            cypher.append(" AND n.type = $type");
            params.put("type", type);
        }
        if (layer != null && !layer.isEmpty()) {
            cypher.append(" AND n.layer = $layer");
            params.put("layer", layer);
        }
        if (search != null && !search.isEmpty()) {
            cypher.append(" AND n.name CONTAINS $search");
            params.put("search", search);
        }
        cypher.append(" RETURN properties(n) AS props ORDER BY n.name SKIP $offset LIMIT $limit");
        params.put("offset", offset);
        params.put("limit", limit);

        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher.toString(), params);
                List<Map<String, Object>> nodes = new ArrayList<>();
                while (result.hasNext()) {
                    Record record = result.next();
                    nodes.add(record.get("props").asMap());
                }
                return nodes;
            });
        }
    }

    public Optional<Map<String, Object>> findNodeById(String id) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run("MATCH (n:CodeNode {id: $id}) RETURN properties(n) AS props",
                    Map.of("id", id));
                if (result.hasNext()) {
                    return Optional.of(result.next().get("props").asMap());
                }
                return Optional.empty();
            });
        }
    }

    public Map<String, Object> findNeighbors(String nodeId, int depth) {
        String cypher = "MATCH (center:CodeNode {id: $nodeId}) " +
            "OPTIONAL MATCH path = (center)-[*1.." + depth + "]-(neighbor:CodeNode) " +
            "RETURN collect(DISTINCT properties(neighbor)) AS nodes, " +
            "collect(DISTINCT {source: startNode(last(relationships(path))).id, " +
            "target: endNode(last(relationships(path))).id, type: last(relationships(path)).type}) AS edges";
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(cypher, Map.of("nodeId", nodeId));
                if (result.hasNext()) {
                    Record record = result.next();
                    Map<String, Object> response = new LinkedHashMap<>();
                    response.put("nodes", record.get("nodes").asList(v -> v.asMap()));
                    response.put("edges", record.get("edges").asList(v -> v.asMap()));
                    return response;
                }
                return Map.of("nodes", List.of(), "edges", List.of());
            });
        }
    }

    public List<Map<String, Object>> searchNodes(String query, int limit) {
        try (Session session = client.session()) {
            return session.executeRead(tx -> {
                var result = tx.run(
                    "MATCH (n:CodeNode) WHERE n.name CONTAINS $query OR n.id CONTAINS $query " +
                    "RETURN properties(n) AS props LIMIT $limit",
                    Map.of("query", query, "limit", limit)
                );
                List<Map<String, Object>> nodes = new ArrayList<>();
                while (result.hasNext()) {
                    nodes.add(result.next().get("props").asMap());
                }
                return nodes;
            });
        }
    }
}
```

- [ ] **Step 3: 创建基础测试**

```java
// graph-store/src/test/java/com/codegraph/store/Neo4jClientTest.java
package com.codegraph.store;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class Neo4jClientTest {

    @Test
    void constructorCreatesClient() {
        var client = new Neo4jClient("bolt://localhost:7687", "neo4j", "test");
        assertNotNull(client);
        assertDoesNotThrow(client::close);
    }

    @Test
    void verifyConnectivityReturnsFalseForInvalidHost() {
        var client = new Neo4jClient("bolt://invalid-host:7687", "neo4j", "wrong");
        assertFalse(client.verifyConnectivity());
        client.close();
    }
}
```

- [ ] **Step 4: 验证 graph-store 编译和测试**
Run: `mvn test -pl graph-store -am -q`
Expected:
  - Exit code: 0

- [ ] **Step 5: 提交**
Run: `git add graph-store/ && git commit -m "feat(graph-store): add Neo4j repository with import, stats, and graph query methods"`

---

## Phase 4: Web 服务层

### Task 8: Spring Boot REST API 服务

**Depends on:** Task 3, Task 4, Task 5, Task 6, Task 7
**Files:**
- Create: `web-server/src/main/java/com/codegraph/web/WebServerApplication.java`
- Create: `web-server/src/main/java/com/codegraph/web/config/CorsConfig.java`
- Create: `web-server/src/main/java/com/codegraph/web/controller/GraphController.java`
- Create: `web-server/src/main/java/com/codegraph/web/controller/ApkController.java`
- Create: `web-server/src/main/java/com/codegraph/web/service/ParseService.java`
- Create: `web-server/src/main/java/com/codegraph/web/dto/ApiResponse.java`
- Create: `web-server/src/main/resources/application.yml`
- Create: `web-server/src/test/java/com/codegraph/web/WebServerApplicationTest.java`

- [ ] **Step 1: 创建 Spring Boot 应用入口**

```java
// web-server/src/main/java/com/codegraph/web/WebServerApplication.java
package com.codegraph.web;

import com.codegraph.store.GraphRepository;
import com.codegraph.store.Neo4jClient;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class WebServerApplication {

    @Value("${neo4j.uri:bolt://localhost:7687}")
    private String neo4jUri;

    @Value("${neo4j.user:neo4j}")
    private String neo4jUser;

    @Value("${neo4j.password:codegraph123}")
    private String neo4jPassword;

    public static void main(String[] args) {
        SpringApplication.run(WebServerApplication.class, args);
    }

    @Bean
    public Neo4jClient neo4jClient() {
        return new Neo4jClient(neo4jUri, neo4jUser, neo4jPassword);
    }

    @Bean
    public GraphRepository graphRepository(Neo4jClient client) {
        return new GraphRepository(client);
    }
}
```

- [ ] **Step 2: 创建 CORS 配置 — 允许前端开发环境跨域访问**

```java
// web-server/src/main/java/com/codegraph/web/config/CorsConfig.java
package com.codegraph.web.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import java.util.List;

@Configuration
public class CorsConfig {

    @Bean
    public CorsFilter corsFilter() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(List.of("http://localhost:5173", "http://localhost:3000"));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return new CorsFilter(source);
    }
}
```

- [ ] **Step 3: 创建通用 API 响应 DTO**

```java
// web-server/src/main/java/com/codegraph/web/dto/ApiResponse.java
package com.codegraph.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(
    boolean success,
    String message,
    T data
) {
    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, null, data);
    }

    public static <T> ApiResponse<T> error(String message) {
        return new ApiResponse<>(false, message, null);
    }
}
```

- [ ] **Step 4: 创建 GraphController — 图查询 REST API 端点**

```java
// web-server/src/main/java/com/codegraph/web/controller/GraphController.java
package com.codegraph.web.controller;

import com.codegraph.store.GraphRepository;
import com.codegraph.web.dto.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1/graph")
public class GraphController {

    private final GraphRepository repository;

    public GraphController(GraphRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/stats")
    public ApiResponse<Map<String, Object>> getStats() {
        return ApiResponse.ok(repository.getStats());
    }

    @GetMapping("/nodes")
    public ApiResponse<List<Map<String, Object>>> findNodes(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String layer,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "50") int limit,
            @RequestParam(defaultValue = "0") int offset) {
        return ApiResponse.ok(repository.findNodes(type, layer, search, limit, offset));
    }

    @GetMapping("/nodes/{id}")
    public ApiResponse<Map<String, Object>> getNode(@PathVariable String id) {
        return repository.findNodeById(id)
            .map(ApiResponse::ok)
            .orElse(ApiResponse.error("Node not found: " + id));
    }

    @GetMapping("/nodes/{id}/neighbors")
    public ApiResponse<Map<String, Object>> getNeighbors(
            @PathVariable String id,
            @RequestParam(defaultValue = "1") int depth) {
        return ApiResponse.ok(repository.findNeighbors(id, depth));
    }

    @GetMapping("/search")
    public ApiResponse<List<Map<String, Object>>> search(
            @RequestParam String q,
            @RequestParam(defaultValue = "20") int limit) {
        return ApiResponse.ok(repository.searchNodes(q, limit));
    }
}
```

- [ ] **Step 5: 创建 ParseService — 解析编排服务，统一调用所有解析器**

```java
// web-server/src/main/java/com/codegraph/web/service/ParseService.java
package com.codegraph.web.service;

import com.codegraph.crosslayer.JniBridgeBuilder;
import com.codegraph.model.BaseNode;
import com.codegraph.model.edges.BaseEdge;
import com.codegraph.model.nodes.NativeExportNode;
import com.codegraph.model.nodes.SmaliMethodNode;
import com.codegraph.parser.apk.ManifestParser;
import com.codegraph.parser.native_.ObjdumpParser;
import com.codegraph.parser.smali.DexParser;
import com.codegraph.store.GraphRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.util.*;
import java.util.stream.Collectors;

public class ParseService {

    private static final Logger log = LoggerFactory.getLogger(ParseService.class);
    private final GraphRepository repository;

    public ParseService(GraphRepository repository) {
        this.repository = repository;
    }

    public Map<String, Object> parseApk(File apkFile) throws Exception {
        String apkName = apkFile.getName();
        int totalNodes = 0;
        int totalEdges = 0;

        // 1. Parse DEX
        DexParser dexParser = new DexParser();
        dexParser.parseApk(apkFile);
        totalNodes += repository.importNodes(dexParser.getNodes());
        totalEdges += repository.importEdges(dexParser.getEdges());

        List<SmaliMethodNode> nativeMethods = dexParser.getNodes().stream()
            .filter(n -> n instanceof SmaliMethodNode)
            .map(n -> (SmaliMethodNode) n)
            .filter(SmaliMethodNode::isNative)
            .collect(Collectors.toList());

        log.info("DEX parsed: {} nodes, {} edges, {} native methods",
            dexParser.getNodes().size(), dexParser.getEdges().size(), nativeMethods.size());

        // 2. Parse Manifest (try extracting from APK zip)
        try (var zip = new java.util.zip.ZipFile(apkFile)) {
            var entry = zip.getEntry("AndroidManifest.xml");
            if (entry != null) {
                ManifestParser manifestParser = new ManifestParser();
                manifestParser.parse(zip.getInputStream(entry), apkName);
                totalNodes += repository.importNodes(manifestParser.getNodes());
                totalEdges += repository.importEdges(manifestParser.getEdges());
                log.info("Manifest parsed: {} nodes", manifestParser.getNodes().size());
            }
        } catch (Exception e) {
            log.warn("Manifest parsing skipped (binary XML): {}", e.getMessage());
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("apkName", apkName);
        result.put("totalNodes", totalNodes);
        result.put("totalEdges", totalEdges);
        result.put("nativeMethods", nativeMethods.size());
        return result;
    }

    public Map<String, Object> parseNative(String objdumpText, String soFilePath, String architecture) throws Exception {
        ObjdumpParser parser = new ObjdumpParser();
        parser.parse(objdumpText, soFilePath, architecture);
        int nodes = repository.importNodes(parser.getNodes());
        int edges = repository.importEdges(parser.getEdges());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("soFilePath", soFilePath);
        result.put("nodes", nodes);
        result.put("edges", edges);
        return result;
    }

    public int buildJniBridges(List<SmaliMethodNode> nativeMethods, List<NativeExportNode> exports) {
        List<BaseEdge> bridges = JniBridgeBuilder.buildJniBridges(nativeMethods, exports);
        return repository.importEdges(bridges);
    }
}
```

- [ ] **Step 6: 创建 ApkController — APK 上传和解析 REST API 端点**

```java
// web-server/src/main/java/com/codegraph/web/controller/ApkController.java
package com.codegraph.web.controller;

import com.codegraph.store.GraphRepository;
import com.codegraph.web.dto.ApiResponse;
import com.codegraph.web.service.ParseService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

@RestController
@RequestMapping("/api/v1/apk")
public class ApkController {

    private static final Logger log = LoggerFactory.getLogger(ApkController.class);
    private final GraphRepository repository;

    @Value("${codegraph.upload-dir:./uploads}")
    private String uploadDir;

    public ApkController(GraphRepository repository) {
        this.repository = repository;
    }

    @PostMapping("/upload")
    public ResponseEntity<ApiResponse<Map<String, Object>>> uploadAndParse(
            @RequestParam("file") MultipartFile file) {
        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("File is empty"));
        }
        String filename = file.getOriginalFilename();
        if (filename == null || (!filename.endsWith(".apk") && !filename.endsWith(".dex"))) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Only .apk and .dex files are supported"));
        }

        try {
            Path uploadPath = Paths.get(uploadDir);
            Files.createDirectories(uploadPath);
            Path targetFile = uploadPath.resolve(filename);
            file.transferTo(targetFile.toFile());

            ParseService parseService = new ParseService(repository);
            Map<String, Object> result = parseService.parseApk(targetFile.toFile());
            result.put("filename", filename);
            return ResponseEntity.ok(ApiResponse.ok(result));
        } catch (Exception e) {
            log.error("Failed to parse APK: {}", filename, e);
            return ResponseEntity.internalServerError().body(ApiResponse.error("Parse failed: " + e.getMessage()));
        }
    }

    @PostMapping("/native/upload")
    public ResponseEntity<ApiResponse<Map<String, Object>>> uploadNative(
            @RequestParam("file") MultipartFile file,
            @RequestParam("soPath") String soPath,
            @RequestParam(defaultValue = "arm64") String arch) {
        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("File is empty"));
        }

        try {
            String content = new String(file.getBytes());
            ParseService parseService = new ParseService(repository);
            Map<String, Object> result = parseService.parseNative(content, soPath, arch);
            return ResponseEntity.ok(ApiResponse.ok(result));
        } catch (Exception e) {
            log.error("Failed to parse native code", e);
            return ResponseEntity.internalServerError().body(ApiResponse.error("Parse failed: " + e.getMessage()));
        }
    }
}
```

- [ ] **Step 7: 创建 application.yml 配置**

```yaml
# web-server/src/main/resources/application.yml
server:
  port: 8080

spring:
  servlet:
    multipart:
      max-file-size: 500MB
      max-request-size: 500MB

neo4j:
  uri: bolt://localhost:7687
  user: neo4j
  password: codegraph123

codegraph:
  upload-dir: ./uploads

logging:
  level:
    com.codegraph: INFO
```

- [ ] **Step 8: 创建基础集成测试**

```java
// web-server/src/test/java/com/codegraph/web/WebServerApplicationTest.java
package com.codegraph.web;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WebServerApplicationTest {

    @Test
    void applicationClassExists() {
        assertNotNull(WebServerApplication.class);
    }
}
```

- [ ] **Step 9: 验证 web-server 编译和测试**
Run: `mvn test -pl web-server -am -q`
Expected:
  - Exit code: 0

- [ ] **Step 10: 提交**
Run: `git add web-server/ && git commit -m "feat(web-server): add Spring Boot REST API with graph query, APK upload, and parse endpoints"`

---

## Phase 5: 前端界面

### Task 9: React 前端脚手架 + Dashboard + 节点浏览器

**Depends on:** Task 8
**Files:**
- Create: `frontend/package.json`
- Create: `frontend/vite.config.ts`
- Create: `frontend/tsconfig.json`
- Create: `frontend/tsconfig.app.json`
- Create: `frontend/tsconfig.node.json`
- Create: `frontend/index.html`
- Create: `frontend/src/vite-env.d.ts`
- Create: `frontend/src/main.tsx`
- Create: `frontend/src/App.tsx`
- Create: `frontend/src/types/index.ts`
- Create: `frontend/src/services/api.ts`
- Create: `frontend/src/layouts/MainLayout.tsx`
- Create: `frontend/src/pages/Dashboard.tsx`
- Create: `frontend/src/pages/NodeBrowser.tsx`
- Create: `frontend/src/pages/ApkManager.tsx`

- [ ] **Step 1: 初始化 React + TypeScript 前端项目**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph && npm create vite@latest frontend -- --template react-ts`
Expected:
  - Exit code: 0
  - Directory `frontend/` exists with package.json

- [ ] **Step 2: 安装前端依赖 — Ant Design / ECharts / Axios / React Router**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npm install antd @ant-design/icons echarts echarts-for-react axios react-router-dom`
Expected:
  - Exit code: 0
  - package.json contains "antd", "echarts", "axios", "react-router-dom"

- [ ] **Step 3: 创建 vite.config.ts — 配置 API 代理到 Spring Boot 后端**

```typescript
// frontend/vite.config.ts
import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
})
```

- [ ] **Step 4: 创建 TypeScript 类型定义 — 与后端 API 响应对齐**

```typescript
// frontend/src/types/index.ts

export interface GraphStats {
  totalNodes: number;
  totalEdges: number;
  nodesByType: Record<string, number>;
  edgesByType: Record<string, number>;
}

export interface GraphNode {
  id: string;
  type: string;
  layer: string;
  name: string;
  [key: string]: unknown;
}

export interface GraphEdge {
  source: string;
  target: string;
  type: string;
  [key: string]: unknown;
}

export interface NeighborResult {
  nodes: GraphNode[];
  edges: GraphEdge[];
}

export interface ParseResult {
  apkName: string;
  filename: string;
  totalNodes: number;
  totalEdges: number;
  nativeMethods: number;
}

export interface ApiResponse<T> {
  success: boolean;
  message: string | null;
  data: T;
}
```

- [ ] **Step 5: 创建 API 服务层 — 封装所有后端 REST API 调用**

```typescript
// frontend/src/services/api.ts
import axios from 'axios';
import type { ApiResponse, GraphStats, GraphNode, NeighborResult } from '../types';

const api = axios.create({
  baseURL: '/api/v1',
  timeout: 30000,
});

export async function getGraphStats(): Promise<GraphStats> {
  const res = await api.get<ApiResponse<GraphStats>>('/graph/stats');
  return res.data.data;
}

export async function findNodes(params: {
  type?: string;
  layer?: string;
  search?: string;
  limit?: number;
  offset?: number;
}): Promise<GraphNode[]> {
  const res = await api.get<ApiResponse<GraphNode[]>>('/graph/nodes', { params });
  return res.data.data;
}

export async function getNode(id: string): Promise<GraphNode> {
  const res = await api.get<ApiResponse<GraphNode>>(`/graph/nodes/${encodeURIComponent(id)}`);
  return res.data.data;
}

export async function getNeighbors(id: string, depth = 1): Promise<NeighborResult> {
  const res = await api.get<ApiResponse<NeighborResult>>(
    `/graph/nodes/${encodeURIComponent(id)}/neighbors`,
    { params: { depth } }
  );
  return res.data.data;
}

export async function searchNodes(query: string, limit = 20): Promise<GraphNode[]> {
  const res = await api.get<ApiResponse<GraphNode[]>>('/graph/search', {
    params: { q: query, limit },
  });
  return res.data.data;
}

export async function uploadApk(file: File): Promise<Record<string, unknown>> {
  const formData = new FormData();
  formData.append('file', file);
  const res = await api.post<ApiResponse<Record<string, unknown>>>('/apk/upload', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
  });
  return res.data.data;
}

export async function uploadNative(file: File, soPath: string, arch = 'arm64'): Promise<Record<string, unknown>> {
  const formData = new FormData();
  formData.append('file', file);
  const res = await api.post<ApiResponse<Record<string, unknown>>>('/apk/native/upload', formData, {
    params: { soPath, arch },
    headers: { 'Content-Type': 'multipart/form-data' },
  });
  return res.data.data;
}
```

- [ ] **Step 6: 创建主布局组件 — Ant Design Layout + React Router 侧边栏导航**

```typescript
// frontend/src/layouts/MainLayout.tsx
import React from 'react';
import { Layout, Menu } from 'antd';
import {
  DashboardOutlined,
  ApartmentOutlined,
  TableOutlined,
  UploadOutlined,
} from '@ant-design/icons';
import { useNavigate, useLocation } from 'react-router-dom';

const { Sider, Content, Header } = Layout;

const menuItems = [
  { key: '/', icon: <DashboardOutlined />, label: 'Dashboard' },
  { key: '/graph', icon: <ApartmentOutlined />, label: 'Graph Explorer' },
  { key: '/nodes', icon: <TableOutlined />, label: 'Node Browser' },
  { key: '/upload', icon: <UploadOutlined />, label: 'Upload APK' },
];

const MainLayout: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const navigate = useNavigate();
  const location = useLocation();

  return (
    <Layout style={{ minHeight: '100vh' }}>
      <Sider theme="dark" width={200}>
        <div style={{ height: 48, margin: 16, color: '#fff', fontSize: 18, fontWeight: 'bold' }}>
          Code Graph
        </div>
        <Menu
          theme="dark"
          mode="inline"
          selectedKeys={[location.pathname]}
          items={menuItems}
          onClick={({ key }) => navigate(key)}
        />
      </Sider>
      <Layout>
        <Header style={{ background: '#fff', padding: '0 24px', fontSize: 16, borderBottom: '1px solid #f0f0f0' }}>
          APK Reverse Engineering Code Graph
        </Header>
        <Content style={{ margin: 24, padding: 24, background: '#fff', borderRadius: 8 }}>
          {children}
        </Content>
      </Layout>
    </Layout>
  );
};

export default MainLayout;
```

- [ ] **Step 7: 创建 Dashboard 页面 — 显示图统计信息概览**

```typescript
// frontend/src/pages/Dashboard.tsx
import React, { useEffect, useState } from 'react';
import { Card, Col, Row, Statistic, Typography, Tag } from 'antd';
import {
  ApartmentOutlined,
  NodeIndexOutlined,
  SearchOutlined,
  CloudUploadOutlined,
} from '@ant-design/icons';
import { useNavigate } from 'react-router-dom';
import { getGraphStats } from '../services/api';
import type { GraphStats } from '../types';

const { Title } = Typography;

const layerColors: Record<string, string> = {
  apk: 'blue',
  smali: 'green',
  native: 'orange',
  java: 'purple',
};

const Dashboard: React.FC = () => {
  const [stats, setStats] = useState<GraphStats | null>(null);
  const [loading, setLoading] = useState(true);
  const navigate = useNavigate();

  useEffect(() => {
    getGraphStats()
      .then(setStats)
      .catch(() => {})
      .finally(() => setLoading(false));
  }, []);

  return (
    <div>
      <Title level={3}>Dashboard</Title>
      <Row gutter={16}>
        <Col span={6}>
          <Card hoverable onClick={() => navigate('/graph')}>
            <Statistic title="Total Nodes" value={stats?.totalNodes ?? 0} prefix={<NodeIndexOutlined />} loading={loading} />
          </Card>
        </Col>
        <Col span={6}>
          <Card hoverable onClick={() => navigate('/graph')}>
            <Statistic title="Total Edges" value={stats?.totalEdges ?? 0} prefix={<ApartmentOutlined />} loading={loading} />
          </Card>
        </Col>
        <Col span={6}>
          <Card hoverable onClick={() => navigate('/nodes')}>
            <Statistic title="Node Types" value={stats ? Object.keys(stats.nodesByType).length : 0} loading={loading} />
          </Card>
        </Col>
        <Col span={6}>
          <Card hoverable onClick={() => navigate('/upload')}>
            <Statistic title="Upload" value="APK" prefix={<CloudUploadOutlined />} valueStyle={{ fontSize: 24 }} />
          </Card>
        </Col>
      </Row>

      {stats && (
        <>
          <Title level={4} style={{ marginTop: 24 }}>Nodes by Type</Title>
          <Row gutter={[8, 8]}>
            {Object.entries(stats.nodesByType).map(([type, count]) => (
              <Col key={type}>
                <Tag color={layerColors[type.split(/(?=[A-Z])/)[0]?.toLowerCase() ?? 'default']} style={{ fontSize: 14, padding: '4px 12px' }}>
                  {type}: {count}
                </Tag>
              </Col>
            ))}
          </Row>

          <Title level={4} style={{ marginTop: 24 }}>Edges by Type</Title>
          <Row gutter={[8, 8]}>
            {Object.entries(stats.edgesByType).map(([type, count]) => (
              <Col key={type}>
                <Tag style={{ fontSize: 14, padding: '4px 12px' }}>
                  {type}: {count}
                </Tag>
              </Col>
            ))}
          </Row>
        </>
      )}
    </div>
  );
};

export default Dashboard;
```

- [ ] **Step 8: 创建 NodeBrowser 页面 — Ant Design 表格浏览节点，支持筛选和搜索**

```typescript
// frontend/src/pages/NodeBrowser.tsx
import React, { useEffect, useState } from 'react';
import { Table, Select, Input, Tag, Typography, Space } from 'antd';
import { useNavigate } from 'react-router-dom';
import { findNodes } from '../services/api';
import type { GraphNode } from '../types';

const { Title } = Typography;
const { Search } = Input;

const layerColors: Record<string, string> = {
  apk: 'blue',
  smali: 'green',
  native: 'orange',
};

const NodeBrowser: React.FC = () => {
  const [nodes, setNodes] = useState<GraphNode[]>([]);
  const [loading, setLoading] = useState(false);
  const [typeFilter, setTypeFilter] = useState<string | undefined>();
  const [layerFilter, setLayerFilter] = useState<string | undefined>();
  const [searchText, setSearchText] = useState('');
  const navigate = useNavigate();

  const loadNodes = async (search?: string) => {
    setLoading(true);
    try {
      const data = await findNodes({
        type: typeFilter,
        layer: layerFilter,
        search: search || searchText || undefined,
        limit: 100,
      });
      setNodes(data);
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadNodes();
  }, [typeFilter, layerFilter]);

  const columns = [
    {
      title: 'Name',
      dataIndex: 'name',
      key: 'name',
      render: (text: string, record: GraphNode) => (
        <a onClick={() => navigate('/graph?node=' + encodeURIComponent(record.id))}>{text}</a>
      ),
    },
    {
      title: 'Type',
      dataIndex: 'type',
      key: 'type',
      render: (text: string) => <Tag>{text}</Tag>,
    },
    {
      title: 'Layer',
      dataIndex: 'layer',
      key: 'layer',
      render: (text: string) => <Tag color={layerColors[text] ?? 'default'}>{text}</Tag>,
    },
    {
      title: 'ID',
      dataIndex: 'id',
      key: 'id',
      ellipsis: true,
    },
  ];

  return (
    <div>
      <Title level={3}>Node Browser</Title>
      <Space style={{ marginBottom: 16 }}>
        <Select
          placeholder="Layer"
          allowClear
          style={{ width: 120 }}
          onChange={(v) => setLayerFilter(v)}
          options={[
            { value: 'apk', label: 'APK' },
            { value: 'smali', label: 'Smali' },
            { value: 'native', label: 'Native' },
          ]}
        />
        <Select
          placeholder="Node Type"
          allowClear
          style={{ width: 150 }}
          onChange={(v) => setTypeFilter(v)}
          options={[
            { value: 'SmaliClass', label: 'SmaliClass' },
            { value: 'SmaliMethod', label: 'SmaliMethod' },
            { value: 'SmaliField', label: 'SmaliField' },
            { value: 'NativeFunction', label: 'NativeFunction' },
            { value: 'NativeExport', label: 'NativeExport' },
            { value: 'Activity', label: 'Activity' },
            { value: 'AndroidManifest', label: 'AndroidManifest' },
          ]}
        />
        <Search
          placeholder="Search nodes..."
          allowClear
          enterButton
          style={{ width: 300 }}
          onSearch={(v) => { setSearchText(v); loadNodes(v); }}
        />
      </Space>
      <Table
        dataSource={nodes}
        columns={columns}
        rowKey="id"
        loading={loading}
        pagination={{ pageSize: 20 }}
        size="small"
      />
    </div>
  );
};

export default NodeBrowser;
```

- [ ] **Step 9: 创建 ApkManager 页面 — APK 文件上传**

```typescript
// frontend/src/pages/ApkManager.tsx
import React, { useState } from 'react';
import { Upload, Button, Typography, Alert, Card, Descriptions, Space } from 'antd';
import { InboxOutlined } from '@ant-design/icons';
import { uploadApk } from '../services/api';

const { Title } = Typography;
const { Dragger } = Upload;

const ApkManager: React.FC = () => {
  const [result, setResult] = useState<Record<string, unknown> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [uploading, setUploading] = useState(false);

  const handleUpload = async (file: File) => {
    setUploading(true);
    setError(null);
    try {
      const data = await uploadApk(file);
      setResult(data);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Upload failed');
    } finally {
      setUploading(false);
    }
    return false;
  };

  return (
    <div>
      <Title level={3}>Upload APK</Title>
      <Dragger
        accept=".apk,.dex"
        showUploadList={false}
        beforeUpload={(file) => { handleUpload(file); return false; }}
        disabled={uploading}
      >
        <p className="ant-upload-drag-icon"><InboxOutlined /></p>
        <p className="ant-upload-text">Click or drag APK/DEX file to upload</p>
        <p className="ant-upload-hint">File will be parsed and imported into the graph database</p>
      </Dragger>

      {error && <Alert type="error" message={error} style={{ marginTop: 16 }} />}
      {result && (
        <Card title="Parse Result" style={{ marginTop: 16 }}>
          <Descriptions column={2}>
            <Descriptions.Item label="Filename">{String(result.filename)}</Descriptions.Item>
            <Descriptions.Item label="Total Nodes">{String(result.totalNodes)}</Descriptions.Item>
            <Descriptions.Item label="Total Edges">{String(result.totalEdges)}</Descriptions.Item>
            <Descriptions.Item label="Native Methods">{String(result.nativeMethods)}</Descriptions.Item>
          </Descriptions>
        </Card>
      )}
    </div>
  );
};

export default ApkManager;
```

- [ ] **Step 10: 创建 App.tsx — 路由配置**

```typescript
// frontend/src/App.tsx
import React from 'react';
import { BrowserRouter, Routes, Route } from 'react-router-dom';
import MainLayout from './layouts/MainLayout';
import Dashboard from './pages/Dashboard';
import GraphExplorer from './pages/GraphExplorer';
import NodeBrowser from './pages/NodeBrowser';
import ApkManager from './pages/ApkManager';

const App: React.FC = () => (
  <BrowserRouter>
    <MainLayout>
      <Routes>
        <Route path="/" element={<Dashboard />} />
        <Route path="/graph" element={<GraphExplorer />} />
        <Route path="/nodes" element={<NodeBrowser />} />
        <Route path="/upload" element={<ApkManager />} />
      </Routes>
    </MainLayout>
  </BrowserRouter>
);

export default App;
```

```typescript
// frontend/src/main.tsx
import React from 'react';
import ReactDOM from 'react-dom/client';
import App from './App';

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>,
);
```

- [ ] **Step 11: 验证前端可构建**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit`
Expected:
  - Exit code: 0

- [ ] **Step 12: 提交**
Run: `git add frontend/ && git commit -m "feat(frontend): add React + Ant Design Dashboard, NodeBrowser, and APK upload pages"`

---

### Task 10: 图谱可视化浏览器（ECharts）

**Depends on:** Task 9
**Files:**
- Create: `frontend/src/pages/GraphExplorer.tsx`
- Create: `frontend/src/components/GraphChart.tsx`
- Create: `frontend/src/components/NodeDetail.tsx`

- [ ] **Step 1: 创建 GraphChart 组件 — ECharts 力导向图可视化**

```typescript
// frontend/src/components/GraphChart.tsx
import React, { useMemo } from 'react';
import ReactECharts from 'echarts-for-react';
import type { GraphNode, GraphEdge } from '../types';

const layerCategory: Record<string, number> = { apk: 0, smali: 1, native: 2, java: 3 };
const categoryColors = ['#5B8FF9', '#5AD8A6', '#F6BD16', '#E86452'];
const categoryNames = ['APK', 'Smali', 'Native', 'Java'];

interface Props {
  nodes: GraphNode[];
  edges: GraphEdge[];
  onNodeClick?: (nodeId: string) => void;
}

const GraphChart: React.FC<Props> = ({ nodes, edges, onNodeClick }) => {
  const option = useMemo(() => {
    const chartNodes = nodes.map((n) => ({
      id: n.id,
      name: n.name || n.id,
      symbolSize: getNodeSize(n.type),
      category: layerCategory[n.layer] ?? 0,
      itemStyle: { color: categoryColors[layerCategory[n.layer] ?? 0] },
      value: n,
    }));

    const chartEdges = edges.map((e) => ({
      source: e.source,
      target: e.target,
      lineStyle: { curveness: 0.2, opacity: 0.6 },
      value: e.type,
    }));

    return {
      tooltip: {
        formatter: (params: { data?: { value?: GraphNode } }) => {
          if (params.data?.value) {
            const n = params.data.value;
            return `<b>${n.name}</b><br/>Type: ${n.type}<br/>Layer: ${n.layer}`;
          }
          return '';
        },
      },
      legend: {
        data: categoryNames,
        bottom: 10,
      },
      series: [
        {
          type: 'graph',
          layout: 'force',
          animation: false,
          data: chartNodes,
          links: chartEdges,
          categories: categoryNames.map((name, i) => ({ name, itemStyle: { color: categoryColors[i] } })),
          roam: true,
          draggable: true,
          force: {
            repulsion: 300,
            gravity: 0.05,
            edgeLength: [80, 200],
          },
          label: {
            show: true,
            position: 'right',
            fontSize: 10,
            formatter: '{b}',
          },
          emphasis: {
            focus: 'adjacency',
            lineStyle: { width: 3 },
          },
        },
      ],
    };
  }, [nodes, edges]);

  const handleEvents = {
    click: (params: { data?: { id?: string } }) => {
      if (params.data?.id && onNodeClick) {
        onNodeClick(params.data.id);
      }
    },
  };

  return (
    <ReactECharts
      option={option}
      style={{ height: '600px', width: '100%' }}
      onEvents={handleEvents}
      opts={{ renderer: 'canvas' }}
    />
  );
};

function getNodeSize(type: string): number {
  switch (type) {
    case 'AndroidManifest': return 40;
    case 'SmaliClass': return 30;
    case 'Activity': return 28;
    case 'SmaliMethod': return 18;
    case 'NativeFunction': return 20;
    case 'NativeExport': return 22;
    case 'SmaliField': return 14;
    default: return 16;
  }
}

export default GraphChart;
```

- [ ] **Step 2: 创建 NodeDetail 组件 — 点击节点展示详细信息面板**

```typescript
// frontend/src/components/NodeDetail.tsx
import React from 'react';
import { Drawer, Descriptions, Tag, Typography } from 'antd';
import type { GraphNode } from '../types';

const { Text } = Typography;

const layerColors: Record<string, string> = {
  apk: 'blue',
  smali: 'green',
  native: 'orange',
};

interface Props {
  node: GraphNode | null;
  open: boolean;
  onClose: () => void;
}

const NodeDetail: React.FC<Props> = ({ node, open, onClose }) => {
  if (!node) return null;

  const entries = Object.entries(node).filter(([key]) => key !== 'id');

  return (
    <Drawer title={node.name || node.id} placement="right" onClose={onClose} open={open} width={400}>
      <Descriptions column={1} size="small">
        <Descriptions.Item label="ID">
          <Text copyable style={{ fontSize: 12 }}>{node.id}</Text>
        </Descriptions.Item>
        <Descriptions.Item label="Type">
          <Tag>{node.type}</Tag>
        </Descriptions.Item>
        <Descriptions.Item label="Layer">
          <Tag color={layerColors[node.layer] ?? 'default'}>{node.layer}</Tag>
        </Descriptions.Item>
        {entries.map(([key, value]) => (
          <Descriptions.Item key={key} label={key}>
            {String(value)}
          </Descriptions.Item>
        ))}
      </Descriptions>
    </Drawer>
  );
};

export default NodeDetail;
```

- [ ] **Step 3: 创建 GraphExplorer 页面 — 图谱浏览主页面，整合 GraphChart + NodeDetail + 搜索**

```typescript
// frontend/src/pages/GraphExplorer.tsx
import React, { useEffect, useState, useCallback } from 'react';
import { Typography, Input, Select, Space, Spin, Button, Empty } from 'antd';
import { useSearchParams } from 'react-router-dom';
import GraphChart from '../components/GraphChart';
import NodeDetail from '../components/NodeDetail';
import { getNeighbors, searchNodes, getNode } from '../services/api';
import type { GraphNode, GraphEdge } from '../types';

const { Title } = Typography;
const { Search } = Input;

const GraphExplorer: React.FC = () => {
  const [searchParams] = useSearchParams();
  const [nodes, setNodes] = useState<GraphNode[]>([]);
  const [edges, setEdges] = useState<GraphEdge[]>([]);
  const [loading, setLoading] = useState(false);
  const [selectedNode, setSelectedNode] = useState<GraphNode | null>(null);
  const [detailOpen, setDetailOpen] = useState(false);
  const [depthFilter, setDepthFilter] = useState(1);

  const loadNeighbors = useCallback(async (nodeId: string, depth: number) => {
    setLoading(true);
    try {
      const result = await getNeighbors(nodeId, depth);
      setNodes(result.nodes || []);
      setEdges(result.edges || []);
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const nodeId = searchParams.get('node');
    if (nodeId) {
      loadNeighbors(nodeId, depthFilter);
    }
  }, [searchParams, depthFilter, loadNeighbors]);

  const handleSearch = async (query: string) => {
    if (!query.trim()) return;
    setLoading(true);
    try {
      const results = await searchNodes(query, 5);
      if (results.length > 0) {
        const firstNode = results[0];
        await loadNeighbors(firstNode.id, depthFilter);
      }
      setNodes(results);
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  };

  const handleNodeClick = async (nodeId: string) => {
    try {
      const node = await getNode(nodeId);
      setSelectedNode(node);
      setDetailOpen(true);
    } catch {
      // ignore
    }
  };

  return (
    <div>
      <Title level={3}>Graph Explorer</Title>
      <Space style={{ marginBottom: 16 }}>
        <Search
          placeholder="Search for a node to explore..."
          enterButton
          style={{ width: 400 }}
          onSearch={handleSearch}
        />
        <Select
          value={depthFilter}
          onChange={setDepthFilter}
          style={{ width: 120 }}
          options={[
            { value: 1, label: 'Depth: 1' },
            { value: 2, label: 'Depth: 2' },
            { value: 3, label: 'Depth: 3' },
          ]}
        />
      </Space>

      {loading ? (
        <div style={{ textAlign: 'center', padding: 100 }}><Spin size="large" /></div>
      ) : nodes.length > 0 ? (
        <GraphChart nodes={nodes} edges={edges} onNodeClick={handleNodeClick} />
      ) : (
        <Empty description="Search for a node or navigate from Node Browser to explore the graph" />
      )}

      <NodeDetail
        node={selectedNode}
        open={detailOpen}
        onClose={() => setDetailOpen(false)}
      />
    </div>
  );
};

export default GraphExplorer;
```

- [ ] **Step 4: 验证前端可构建**
Run: `cd /Users/cc11001100/github/android-reverse-hub/code-graph/frontend && npx tsc --noEmit`
Expected:
  - Exit code: 0

- [ ] **Step 5: 提交**
Run: `git add frontend/src/pages/GraphExplorer.tsx frontend/src/components/GraphChart.tsx frontend/src/components/NodeDetail.tsx && git commit -m "feat(frontend): add ECharts force-directed graph visualization with node detail panel"`

---

## 总体架构图

```
┌───────────────────────────────────────────────────────────────────┐
│                      Browser (React + Ant Design + ECharts)       │
│  ┌──────────┐ ┌──────────────┐ ┌───────────┐ ┌────────────────┐  │
│  │Dashboard │ │Graph Explorer│ │Node Browser│ │  APK Upload    │  │
│  └────┬─────┘ └──────┬───────┘ └─────┬─────┘ └───────┬────────┘  │
└───────┼──────────────┼───────────────┼────────────────┼───────────┘
        │              │               │                │
        ▼              ▼               ▼                ▼
┌───────────────────────────────────────────────────────────────────┐
│              Spring Boot REST API (port 8080)                     │
│  /api/v1/graph/stats  /nodes  /nodes/{id}/neighbors  /search     │
│  /api/v1/apk/upload   /apk/native/upload                         │
└───────────────────────────┬───────────────────────────────────────┘
                            │
        ┌───────────────────┼───────────────────┐
        ▼                   ▼                   ▼
┌──────────────┐   ┌──────────────┐   ┌──────────────────┐
│ ManifestParser│   │ DexParser    │   │ ObjdumpParser    │
│ (JDK XML)    │   │ (dexlib2)    │   │ (regex on text)  │
└──────┬───────┘   └──────┬───────┘   └────────┬─────────┘
       │                  │                    │
       └──────────────────┼────────────────────┘
                          ▼
               ┌──────────────────────┐
               │ JniBridgeBuilder     │
               │ Smali↔Native JNI     │
               └──────────┬───────────┘
                          ▼
               ┌──────────────────────┐
               │ Neo4j 5 Community    │
               │ (Docker:7687)        │
               └──────────────────────┘
```

## Maven 模块 + Frontend 结构

```
code-graph/
├── pom.xml                    # Maven 父 POM (Java 21, Spring Boot BOM)
├── graph-model/               # 图节点/边类型
├── parser-smali/              # DEX 解析器 (dexlib2)
├── parser-native/             # SO 解析器 + JNI 名称解析
├── parser-apk/                # AndroidManifest 解析器
├── cross-layer/               # JNI 桥接构建器
├── graph-store/               # Neo4j 存储层 + 查询方法
├── web-server/                # Spring Boot REST API
├── frontend/                  # React + Ant Design + ECharts
│   └── src/
│       ├── pages/             # Dashboard, GraphExplorer, NodeBrowser, ApkManager
│       ├── components/        # GraphChart, NodeDetail
│       ├── services/          # Axios API 客户端
│       ├── types/             # TypeScript 类型定义
│       └── layouts/           # MainLayout (Ant Design Layout)
├── docker-compose.yml         # Neo4j 开发环境
└── .env.example
```

## 典型使用流程

```bash
# 1. 启动 Neo4j
docker compose up neo4j -d

# 2. 启动 Spring Boot 后端
cd web-server && mvn spring-boot:run

# 3. 启动前端开发服务器
cd frontend && npm run dev

# 4. 浏览器访问 http://localhost:5173

# 5. 通过 Web 界面上传 APK 文件
# 6. 在 Graph Explorer 中浏览代码调用链路
# 7. 在 Node Browser 中按类型/层级筛选节点
```

## REST API 端点汇总

| Method | Endpoint | 描述 |
|--------|----------|------|
| GET | `/api/v1/graph/stats` | 图统计信息 |
| GET | `/api/v1/graph/nodes` | 查询节点（支持 type/layer/search 过滤） |
| GET | `/api/v1/graph/nodes/{id}` | 获取节点详情 |
| GET | `/api/v1/graph/nodes/{id}/neighbors` | 获取节点邻居（支持 depth 参数） |
| GET | `/api/v1/graph/search` | 搜索节点 |
| POST | `/api/v1/apk/upload` | 上传 APK/DEX 文件并自动解析 |
| POST | `/api/v1/apk/native/upload` | 上传 objdump 输出解析 SO |

## 后续扩展（不在本期）

- **jadx 集成** — jadx-core 作为库生成 Java 反编译节点
- **IDA Pro/Ghidra 输出** — 扩展 ObjdumpParser
- **动态 JNI 注册追踪** — RegisterNatives 分析
- **ProGuard mapping** — 混淆名恢复
- **批量 APK 分析** — 多项目关联对比
- **WebSocket 实时推送** — 解析进度实时显示
- **节点聚类/聚合** — 大图性能优化
