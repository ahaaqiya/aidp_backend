package com.czb.zylcmcs.service.out;

import lombok.Data;

import java.io.Serializable;

/**
 * 浙银理财消息中心消息发送响应（本地契约副本，原属 zylcmcs-service-api 模块）。
 * <p>
 * 注意：本类为消息中心 provider 侧出参的本地契约副本，避免跨仓编译依赖；
 * 包路径、字段名与字段类型必须与消息中心侧完全一致，两侧改动需同步。
 * 本类为 Dubbo 传输对象，必须可序列化。
 *
 * @author trae
 */
@Data
public class MessageHandleResponse implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 处理结果错误码（成功返回成功码，失败返回异常码）
     */
    private String errCode;

    /**
     * 处理结果错误信息
     */
    private String errMsg;
}
