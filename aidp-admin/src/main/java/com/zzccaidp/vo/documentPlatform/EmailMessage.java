package com.zzccaidp.vo.documentPlatform;

import lombok.Data;

/**
 * 邮件消息通知数据（消息中心 pushEmailList 中的元素，移植自原 zylcmanage 工程 EmailMessage）。
 *
 * @author jiaokeyou
 */
@Data
public class EmailMessage {

    /**
     * 发件人邮箱（需申请）
     */
    private String sourceEmail;

    /**
     * 发件人别名
     */
    private String nickName;

    /**
     * 收件人邮箱，最多200个
     */
    private String[] emails;

    /**
     * 抄送人邮箱
     */
    private String[] ccEmails;

    /**
     * 标题
     */
    private String title;

    /**
     * 消息发布时间，yyyy-MM-dd HH:mm:ss
     */
    private String sendtime;

    /**
     * 邮件内容
     */
    private String content;

    /**
     * 附件XSKY地址
     */
    private String[] filePath;

    /**
     * 自定义附件名称，没值不传
     */
    private String[] appendixName;
}
