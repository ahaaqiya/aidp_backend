package com.czb.zylcmcs.service.in;

import lombok.Data;

import java.io.Serializable;

/**
 * 浙银理财消息中心消息发送请求（本地契约副本，原属 zylcmcs-service-api 模块）。
 * <p>
 * 注意：本类为消息中心 provider 侧入参的本地契约副本，避免跨仓编译依赖；
 * 包路径、字段名与字段类型必须与消息中心侧完全一致，两侧改动需同步。
 * 本类为 Dubbo 传输对象，必须可序列化。
 *
 * @author trae
 */
@Data
public class MessageHandleRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 推送内容（JSON 字符串），结构如：
     * {"pushEmail":{"realTimeFlag":"1","pushEmailList":[...],"orderTime":"yyyyMMddHHmmss"}}
     */
    private String pushCommon;

    /**
     * 请求流水号（唯一值，不能重复）
     */
    private String currentRequestSerialNo;

    /**
     * 渠道（消息中心分配的渠道号）
     */
    private String channel;

    /**
     * 场景号（消息中心分配的场景号）
     */
    private String sceneNo;

    /**
     * 应用ID（消息中心分配的应用标识）
     */
    private String appId;

    /**
     * 消息发布时间（yyyy-MM-dd HH:mm:ss.SSS）
     */
    private String sendTime;
}
