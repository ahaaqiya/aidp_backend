package com.zzccaidp.service.knowledgebase;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** 合并源系统本次同步携带的元数据，保留平台已经识别的知识属性。 */
public final class KnowledgeMetadataMerge {
    private static final Set<String> PLATFORM_FIELDS = new HashSet<>(Arrays.asList(
            "document_title", "issuer_name", "issuer_type", "document_no",
            "norm_type", "business_domains", "published_date", "effective_date",
            "expiry_date", "version_label", "validity_status",
            "reference_documents", "product_code", "contract_type"));
    private static final Set<String> PERMISSION_KEYS = new HashSet<>(Arrays.asList(
            "permission", "permissions", "allowed_users"));

    private KnowledgeMetadataMerge() {
    }

    public static String mergeSource(ObjectMapper mapper, String currentJson, String incomingJson)
            throws JsonProcessingException {
        Map<String, Object> result = readObject(mapper, currentJson);
        Map<String, Object> incoming = readObject(mapper, incomingJson);

        // 授权的显式更新替换原权限及历史别名，不允许合并成权限并集。
        if (incoming.keySet().stream().anyMatch(PERMISSION_KEYS::contains)) {
            String permissionKey = incoming.containsKey("permission") ? "permission"
                    : incoming.containsKey("permissions") ? "permissions" : "allowed_users";
            Object permission = incoming.get(permissionKey);
            PERMISSION_KEYS.forEach(result::remove);
            result.put("permission", permission);
        }
        for (Map.Entry<String, Object> entry : incoming.entrySet()) {
            String key = entry.getKey();
            if (PERMISSION_KEYS.contains(key) || "_kb_control".equals(key)) {
                continue;
            }
            // 已有平台属性不能被源系统重推覆盖；缺失的源属性仍可正常进入。
            if (PLATFORM_FIELDS.contains(key) && result.containsKey(key)) {
                continue;
            }
            result.put(key, entry.getValue());
        }
        return mapper.writeValueAsString(result);
    }

    static Map<String, Object> readObject(ObjectMapper mapper, String json)
            throws JsonProcessingException {
        if (json == null || json.trim().isEmpty()) {
            return new LinkedHashMap<>();
        }
        Map<String, Object> value = mapper.readValue(json, new TypeReference<Map<String, Object>>() {});
        if (value == null) {
            throw new IllegalArgumentException("文档元数据必须为 JSON 对象");
        }
        return new LinkedHashMap<>(value);
    }
}
