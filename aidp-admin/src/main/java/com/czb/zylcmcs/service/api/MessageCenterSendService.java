package com.czb.zylcmcs.service.api;

import com.czb.zylcmcs.service.in.MessageHandleRequest;
import com.czb.zylcmcs.service.out.MessageHandleResponse;

/**
 * 浙银理财消息中心推送消息 Dubbo 接口（本地契约副本，原属 zylcmcs-service-api 模块）。
 * <p>
 * 说明：
 * 1. 原依赖 {@code com.czb.zylcmcs:zylcmcs-service-api:1.0.0-SNAPSHOT} 为浙银理财内部私服构件，
 *    本地无法解析，故按本项目既有「本地契约副本」惯例（同 {@code com.athena.api.PullDocumentToRagFlow}）
 *    在本地复刻接口签名，避免跨仓编译依赖；
 * 2. 包路径、方法签名、入参/出参的包路径与字段名必须与消息中心 provider 侧完全一致，
 *    两侧改动需同步；
 * 3. 消费方通过 {@code appCtx-dubbo.xml} 中的 {@code <dubbo:reference id="messageCenterSendService"/>}
 *    注入本接口代理，注册中心地址由部署环境注入（{@code dubbo.registry.address}）。
 * 内网需要通过注入依赖 ，这里这样写只是为了不报错
 */
public interface MessageCenterSendService {

    /**
     * 批量发送消息通知（邮件/浙银办公等，渠道由请求体 pushCommon 指定）。
     *
     * @param messageHandleRequest 消息发送请求
     * @return 消息中心处理结果（errCode/errMsg）
     */
    MessageHandleResponse batchSendMessageNotice(MessageHandleRequest messageHandleRequest);
}
