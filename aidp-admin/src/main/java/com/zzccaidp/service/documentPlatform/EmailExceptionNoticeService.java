package com.zzccaidp.service.documentPlatform;

import com.zzccaidp.vo.documentPlatform.ExcelParseResultVO;

import java.util.List;

/**
 * 解析异常邮件通知服务（移植自原 zylcmanage 工程 FundDataParseServiceImpl#exceptionSendEmailNotice）。
 *
 * @author zhangtiantian
 */
public interface EmailExceptionNoticeService {

    /**
     * 解析异常发邮件：取表头未匹配（错误码 003007）的附件按 mailId 分组，
     * 每组发一封带附件地址的异常通知邮件（通过浙银理财消息中心投递）。
     * 邮件配置（收件人/抄送/标题/正文模板/发送时刻/发件人/别名）取自
     * email_parse_config 表对应 config_code 行的 exception_email_* 字段。
     *
     * @param excelParseResultList 附件解析情况
     * @param configCode           邮件解析配置编码（email_parse_config.config_code，如 SPV_STATEMENT）
     */
    void exceptionSendEmailNotice(List<ExcelParseResultVO> excelParseResultList, String configCode);
}
