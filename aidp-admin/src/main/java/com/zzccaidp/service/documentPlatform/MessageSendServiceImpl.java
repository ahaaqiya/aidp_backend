package com.zzccaidp.service.documentPlatform;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.czb.zylcmcs.service.api.MessageCenterSendService;
import com.czb.zylcmcs.service.in.MessageHandleRequest;
import com.czb.zylcmcs.service.out.MessageHandleResponse;
import com.zzccaidp.common.DateCommon;
import com.zzccaidp.common.DateUtil;
import com.zzccaidp.enums.ErrCodeEnum;
import com.zzccaidp.exception.BusinessException;
import com.zzccaidp.vo.documentPlatform.EmailMessage;
import cn.hutool.core.util.IdUtil;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 消息中心发送服务实现（移植自原 zylcmanage 工程 MessageSendServiceImpl，仅保留邮件发送能力）。
 * <p>
 * 邮件实际投递通过浙银理财消息中心 Dubbo 接口 {@link MessageCenterSendService} 完成，
 * 请求结构（pushCommon 中的 pushEmail）与原工程保持完全一致。
 *
 * @author zhangtiantian
 * @date 2025/11/19
 */
@Service
@Slf4j
public class MessageSendServiceImpl implements MessageSendService {

    private final static String REL_TIME_FLAG_KEY = "realTimeFlag";

    private final static String PUSH_EMAIL_LIST = "pushEmailList";

    private final static String PUSH_EMAIL_KEY = "pushEmail";

    private final static String ORDER_TIME = "orderTime";

    /*
    实时消息
     */
    private final static String REAL_TIME = "1";

    private final static String SUCCESS_EMAIL = "000000";

    //@Autowired(required = false)
    @Autowired
    private MessageCenterSendService messageCenterSendService;

    @Value("${sendMcs.sceneNo:ZYLCIMP001}")
    private String sceneNo;

    @Value("${sendMcs.channel:0012}")
    private String channel;

    @Value("${sendMcs.appId:ZYLCIMP}")
    private String appId;

    @Override
    public void sendMessageToEmail(List<EmailMessage> emailMessageList, String realTimeFlag, String orderTime) {
        // 参数校验
        if (CollectionUtils.isEmpty(emailMessageList)) {
            log.warn("发送邮件消息异常 参数为空");
            return;
        }

        log.info("开始发送邮件消息, 参数：{}", JSON.toJSONString(emailMessageList));
        // 请求构建
        MessageHandleRequest messageNoticeRequest = this.buildEmailMessageNoticeRequest(emailMessageList, realTimeFlag, orderTime);

        // 发送消息
        this.sendMessageToMessageCenter(messageNoticeRequest);
    }

    /**
     * 调用消息中心发送消息接口
     *
     * @param messageNoticeRequest 请求
     */
    private void sendMessageToMessageCenter(MessageHandleRequest messageNoticeRequest) {
        // 本地联调桩环境：Dubbo 引用 bean 已被移除（LocalStubDubboReferenceRemover），
        // 未注入提供者时跳过发送仅记日志；生产环境注入真实提供者不受影响
/*        if (messageCenterSendService == null) {
            log.warn("本地未注入消息中心 Dubbo 提供者（messageCenterSendService），跳过邮件发送");
            return;
        }*/
        try {
            log.info("调用浙银理财消息中心发送消息接口，请求参数：{}", JSON.toJSONString(messageNoticeRequest));
            MessageHandleResponse response = messageCenterSendService.batchSendMessageNotice(messageNoticeRequest);
            if (response == null) {
                log.error("调用浙银理财消息中心发送消息接口异常，返回结果为空");
                throw new BusinessException(ErrCodeEnum.M9998, "消息中心返回结果为空");
            }
            if (!SUCCESS_EMAIL.equals(response.getErrCode())) {
                log.error("调用浙银理财消息中心发送消息接口异常，异常码：{}, 异常信息：{}", response.getErrCode(), response.getErrMsg());
                throw new BusinessException(ErrCodeEnum.M9998, response.getErrMsg());
            }
            log.info("调用浙银理财消息中心接口发送消息接口成功，返回结果：{}", JSON.toJSONString(response));
        } catch (BusinessException be) {
            throw be;
        } catch (Exception e) {
            log.error("调用浙银理财消息中心发送消息接口异常", e);
            throw new BusinessException(ErrCodeEnum.M9998, e.getMessage());
        }
    }

    /**
     * 构建邮件消息通知请求
     *
     * @param emailMessageList 请求参数
     * @param realTimeFlag     实时标志，1:实时 0：非实时
     * @param orderTime        定时发送时间（yyyyMMddHHmmss）
     * @return MessageHandleRequest
     */
    private MessageHandleRequest buildEmailMessageNoticeRequest(List<EmailMessage> emailMessageList, String realTimeFlag, String orderTime) {
        MessageHandleRequest messageNoticeRequest = new MessageHandleRequest();
        JSONObject pushCommon = new JSONObject();
        JSONObject pushEmail = new JSONObject();
        // 实时标志按调用方传入（1:实时 0:非实时），未传时保留原默认实时
        String resolvedRealTimeFlag = StringUtils.defaultIfBlank(realTimeFlag, REAL_TIME);
        pushEmail.put(REL_TIME_FLAG_KEY, resolvedRealTimeFlag);
        pushEmail.put(PUSH_EMAIL_LIST, emailMessageList);       // 邮件列表，最多一百条
        if (!REAL_TIME.equals(resolvedRealTimeFlag)) {
            pushEmail.put(ORDER_TIME, orderTime);
        }
        pushCommon.put(PUSH_EMAIL_KEY, pushEmail);
        messageNoticeRequest.setPushCommon(pushCommon.toJSONString());
        messageNoticeRequest.setCurrentRequestSerialNo(IdUtil.simpleUUID());
        messageNoticeRequest.setChannel(channel);
        messageNoticeRequest.setSceneNo(sceneNo);
        messageNoticeRequest.setAppId(appId);
        messageNoticeRequest.setSendTime(DateUtil.getSysDate(DateCommon.MILLISECOND_PATTERN_DIGIT));
        return messageNoticeRequest;
    }
}
