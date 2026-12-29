package com.zzccaidp.controller.documentPlatform;

import com.zzccaidp.service.documentPlatform.EmailExceptionNoticeService;
import com.zzccaidp.vo.ResHeader;
import com.zzccaidp.vo.documentPlatform.ExcelParseResultVO;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 解析异常邮件通知开放接口（供 Python 等外部调用方使用）。
 *
 * @author zhangtiantian
 * @date 2026/12/14
 */
@RestController
@RequestMapping("/documentPlatform")
@Slf4j
@Api(value = "解析异常邮件通知")
public class EmailExceptionNoticeController {

    @Autowired
    private EmailExceptionNoticeService emailExceptionNoticeService;

    /**
     * 解析异常发邮件：按 mailId 分组，将表头未匹配（003007）的异常附件以邮件形式通知相关收件人。
     * 邮件配置读取 email_parse_config 表（configCode 定位配置行）。
     *
     * @param configCode          邮件解析配置编码（email_parse_config.config_code，默认 SPV_STATEMENT）
     * @param excelParseResultList 附件解析情况列表（JSON 数组）
     * @return 处理结果（成功/失败及原因）
     */
    @ApiOperation("解析异常发送邮件通知")
    @PostMapping("/exceptionEmailNotice")
    public ResHeader exceptionSendEmailNotice(
            @RequestParam(value = "configCode", required = false, defaultValue = "SPV_STATEMENT") String configCode,
            @RequestBody List<ExcelParseResultVO> excelParseResultList) {
        ResHeader response = new ResHeader();
        emailExceptionNoticeService.exceptionSendEmailNotice(excelParseResultList, configCode);
        response.setSuccessCode();
        return response;
    }
}
