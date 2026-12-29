package com.zzccaidp.vo.documentPlatform;

import lombok.Data;

/**
 * 附件解析情况（异常邮件通知接口入参元素，移植自原 zylcmanage 工程 ExcelParseResult）。
 * <p>
 * Python 侧按 JSON 数组传入，本类只保留异常邮件通知（exceptionSendEmailNotice）链路所需的字段。
 *
 * @author zhangtiantian
 */
@Data
public class ExcelParseResultVO {

    /**
     * 文件名称
     */
    private String fileName;

    /**
     * 文件主题（邮件主题）
     */
    private String fileSubject;

    /**
     * 发送人
     */
    private String sendUser;

    /**
     * 文件接收时间（yyyy-MM-dd HH:mm:ss 字符串，直接用于邮件正文展示）
     */
    private String sendDate;

    /**
     * 错误码（FILE_HEADER_MISMATCH_ERROR=003007 表头不匹配 / FILE_ATTACHMENT_EXTRACT_ERROR=003008
     * 附件内容提取失败的附件会触发异常邮件）
     */
    private String errorCode;

    /**
     * 邮件Id（同一邮件的附件按该字段分组，一封邮件只发一封异常通知）
     */
    private String mailId;

    /**
     * 附件XSKY/S3地址
     */
    private String filePath;
}
