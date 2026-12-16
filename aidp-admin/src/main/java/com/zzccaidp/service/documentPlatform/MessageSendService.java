package com.zzccaidp.service.documentPlatform;

import com.zzccaidp.vo.documentPlatform.EmailMessage;

import java.util.List;

/**
 * 消息中心发送服务（移植自原 zylcmanage 工程 MessageSendService，仅保留邮件发送能力）。
 *
 * @author zhangtiantian
 * @date 2025/11/19
 */
public interface MessageSendService {

    /**
     * 发送邮件消息（调用浙银理财消息中心 Dubbo 接口）。
     *
     * @param emailMessageList 邮件列表，最多一百条
     * @param realTimeFlag     实时标志，1:实时 0：非实时（非实时时按 orderTime 定时发送）
     * @param orderTime        定时发送时间（yyyyMMddHHmmss，realTimeFlag=0 时生效）
     */
    void sendMessageToEmail(List<EmailMessage> emailMessageList, String realTimeFlag, String orderTime);
}
