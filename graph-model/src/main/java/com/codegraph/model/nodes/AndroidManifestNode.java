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
