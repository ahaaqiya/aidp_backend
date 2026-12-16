package com.zzccaidp.dao.emailparse;

import lombok.Data;

/**
 * 邮件解析系统配置表（{前缀}_email_parse_config）异常邮件通知相关字段。
 * <p>
 * 与 Python 侧 email_file_parsing 共用同一张表（表前缀运行时探测 zylcaidp/zzccaidp），
 * 本类只映射异常邮件通知链路（exceptionSendEmailNotice）所需的 8 个字段。
 *
 * @author zhangtiantian
 */
@Data
public class EmailParseConfigDO {

    /**
     * 配置编码（唯一，如 SPV_STATEMENT）
     */
    private String configCode;

    /**
     * 异常邮件收件人（逗号分隔）
     */
    private String exceptionEmailReceiver;

    /**
     * 异常邮件抄送人（逗号分隔）
     */
    private String exceptionEmailCc;

    /**
     * 异常邮件标题
     */
    private String exceptionEmailTitle;

    /**
     * 异常邮件正文模板（支持 {exception} 占位符）
     */
    private String exceptionEmailContent;

    /**
     * 异常邮件发送时刻（HHmmss）
     */
    private String exceptionEmailSendTime;

    /**
     * 异常邮件发件人邮箱（需消息中心侧申请）
     */
    private String exceptionEmailSource;

    /**
     * 异常邮件发件人别名
     */
    private String exceptionEmailNickName;
}
