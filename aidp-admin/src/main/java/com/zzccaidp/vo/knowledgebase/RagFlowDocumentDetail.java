package com.zzccaidp.vo.knowledgebase;

import lombok.Data;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

@Data
public class RagFlowDocumentDetail {
    private String id;
    private String name;
    private String location;
    private long size;
    private String type;
    private String chunkMethod;
    private String run;
    @JsonProperty("meta_fields")
    private Map<String, Object> metaFields;
}
