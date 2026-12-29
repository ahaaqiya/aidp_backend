package com.zzccaidp.service.documentPlatform;

import com.zzccaidp.common.DateCommon;
import com.zzccaidp.common.DateUtil;
import com.zzccaidp.dao.emailparse.EmailParseConfigDO;
import com.zzccaidp.enums.ErrCodeEnum;
import com.zzccaidp.exception.BusinessException;
import com.zzccaidp.vo.documentPlatform.EmailMessage;
import com.zzccaidp.vo.documentPlatform.ExcelParseResultVO;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.collections.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 解析异常邮件通知服务实现（移植自原 zylcmanage 工程 FundDataParseServiceImpl#exceptionSendEmailNotice）。
 * <p>
 * 与原工程逻辑一致，差异点：
 * 1. 邮件配置（收件人/抄送/标题/正文模板/发送时刻/发件人/别名）不再读系统参数表 EMAIL_EXCEPTION_*，
 *    改从邮件解析系统配置表 email_parse_config 的 exception_email_* 列读取（与 Python 侧 email_file_parsing
 *    共用同一配置源，按 config_code 定位配置行）；
 * 2. 过滤错误码 003007（表头未匹配）/ 003008（附件内容提取失败）/ 003009（名称映射失败）
 *    的附件按 mailId 分组，同一封邮件的多个异常附件合并为一封通知；
 * 3. 正文形如「张三于2026-12-14 10:00:00发送的基金邮件邮件的a.xlsx、b.xlsx」，
 *    作为 {exception} 占位符替换进正文模板；
 * 4. 通过浙银理财消息中心投递：服务级开关 exception_email_enabled 关闭时不发送；
 *    实时标志读 exception_email_real_time_flag（0=定时按 exception_email_send_time 生成
 *    orderTime 发送，1=实时发送不带 orderTime），不再写死。
 *
 * @author zhangtiantian
 */
@Service
@Slf4j
public class EmailExceptionNoticeServiceImpl implements EmailExceptionNoticeService {

    /**
     * 表头未匹配异常错误码（对应原工程 ErrCodeEnum.FILE_HEADER_MISMATCH_ERROR）
     */
    private final static String FILE_HEADER_MISMATCH_ERROR_CODE = "003007";

    /**
     * 附件内容提取失败异常错误码（2026-12-15，估值表等附件直存型服务；
     * 该错误码的明细同样触发异常邮件，按 mailId 分组发送）
     */
    private final static String FILE_ATTACHMENT_EXTRACT_ERROR_CODE = "003008";

    /**
     * 行级名称映射失败异常错误码（2026-12-15，Python 侧 mapping_status=failed 行所属附件；
     * 该错误码的明细同样触发异常邮件，与 003007/003008 按 mailId 合并为一封）
     */
    private final static String FILE_NAME_MAPPING_ERROR_CODE = "003009";

    /**
     * 默认发送时刻（HHmmss），配置列未填时使用
     */
    private final static String DEFAULT_SEND_TIME = "080000";

    /**
     * 消息中心实时发送标志：1=实时发送（不带 orderTime）
     */
    private final static String REAL_TIME_FLAG = "1";

    /**
     * 消息中心非实时发送标志：0=定时发送（按 orderTime）
     */
    private final static String SCHEDULED_FLAG = "0";

    /**
     * 表前缀候选（与 Python 侧 email_file_parsing 探测顺序一致：内网 zylcaidp、本地 zzccaidp）
     */
    private final static String[] TABLE_PREFIX_CANDIDATES = {"zylcaidp", "zzccaidp"};

    /**
     * 探测失败时的默认表前缀
     */
    private final static String DEFAULT_TABLE_PREFIX = "zzccaidp";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MessageSendService messageSendService;

    /**
     * 配置表名覆盖（可选，空=按前缀自动探测），对应 Python 侧 EMAIL_PARSING_TABLE_PREFIX
     */
    @Value("${emailParse.configTable:}")
    private String emailParseConfigTable;

    /**
     * 解析后的配置表名缓存（表名在运行期不变）
     */
    private volatile String resolvedConfigTable;

    @Override
    public void exceptionSendEmailNotice(List<ExcelParseResultVO> excelParseResultList, String configCode) {
        if (CollectionUtils.isEmpty(excelParseResultList)) {
            return;
        }
        // 从 email_parse_config 读取异常邮件配置（服务级开关/实时标志 + 收件人等字段）
        EmailParseConfigDO emailParseConfig = loadEmailParseConfig(configCode);
        // 服务级开关关闭（默认关）：不发送异常邮件
        if (!Boolean.TRUE.equals(emailParseConfig.getExceptionEmailEnabled())) {
            log.info("服务未开启异常邮件提醒，跳过异常邮件通知 configCode={}", configCode);
            return;
        }
        if (StringUtils.isBlank(emailParseConfig.getExceptionEmailReceiver())) {
            log.error("邮件解析配置未配置异常邮件收件人 configCode={}", configCode);
            throw new BusinessException(ErrCodeEnum.M9001,
                    "未配置异常邮件收件人（email_parse_config.exception_email_receiver，config_code=" + configCode + "）");
        }

        // 取表头未匹配/附件内容提取失败/名称映射失败的附件然后根据mailId分组
        Map<String, List<ExcelParseResultVO>> exceptionExcelMap = excelParseResultList.stream()
                .filter(excelParseResult -> StringUtils.isNotBlank(excelParseResult.getErrorCode())
                        && (FILE_HEADER_MISMATCH_ERROR_CODE.equals(excelParseResult.getErrorCode())
                        || FILE_ATTACHMENT_EXTRACT_ERROR_CODE.equals(excelParseResult.getErrorCode())
                        || FILE_NAME_MAPPING_ERROR_CODE.equals(excelParseResult.getErrorCode()))
                        && StringUtils.isNotBlank(excelParseResult.getMailId()))
                .collect(Collectors.groupingBy(ExcelParseResultVO::getMailId));
        if (MapUtils.isEmpty(exceptionExcelMap)) {
            return;
        }
        List<EmailMessage> emailMessageList = new ArrayList<>();
        for (Map.Entry<String, List<ExcelParseResultVO>> entry : exceptionExcelMap.entrySet()) {
            // 发送人 + 发送时间
            ExcelParseResultVO parseResultValue = entry.getValue().get(0);
            String sendUserAndDate = StringUtils.defaultString(parseResultValue.getSendUser()) + "于"
                    + StringUtils.defaultString(parseResultValue.getSendDate()) + "发送的";
            StringBuilder content = new StringBuilder(sendUserAndDate
                    + StringUtils.defaultString(parseResultValue.getFileSubject()) + "邮件的");
            List<String> filePath = new ArrayList<>();
            entry.getValue().forEach(excelParseResult -> {
                content.append(StringUtils.defaultString(excelParseResult.getFileName())).append("、");
                // 附件地址为空（如附件内容提取失败未落位归档）不入随信附件清单
                if (StringUtils.isNotBlank(excelParseResult.getFilePath())) {
                    filePath.add(excelParseResult.getFilePath());
                }
            });
            content.deleteCharAt(content.length() - 1);
            // 构建邮件消息
            emailMessageList.add(buildEmailMessage(emailParseConfig, filePath, content.toString()));
        }
        try {
            // 实时标志按服务配置：1=实时发送（不带 orderTime）；0=定时发送（orderTime=当天日期+发送时刻）
            String realTimeFlag = REAL_TIME_FLAG.equals(
                    StringUtils.trimToEmpty(emailParseConfig.getExceptionEmailRealTimeFlag()))
                    ? REAL_TIME_FLAG : SCHEDULED_FLAG;
            String orderTime = null;
            if (SCHEDULED_FLAG.equals(realTimeFlag)) {
                String sendTime = StringUtils.defaultIfBlank(
                        emailParseConfig.getExceptionEmailSendTime(), DEFAULT_SEND_TIME);
                orderTime = DateUtil.getSysDate(DateCommon.DATE_PATTERN_DIGIT) + sendTime;
            }
            messageSendService.sendMessageToEmail(emailMessageList, realTimeFlag, orderTime);
            log.info("[基金邮件附件解析异常]邮件发送成功! configCode={} realTimeFlag={}", configCode, realTimeFlag);
        } catch (Exception e) {
            log.error("邮件发送失败 {}", e.getMessage());
            throw new BusinessException(ErrCodeEnum.M9998, "异常邮件通知发送失败：" + e.getMessage());
        }
    }

    /**
     * 读取邮件解析系统配置行（按 config_code 定位，与 Python 侧 get_config 口径一致）。
     * 服务级开关关闭时由调用方直接跳过发送；收件人校验在开启后再做。
     *
     * @param configCode 配置编码（email_parse_config.config_code）
     * @return 异常邮件相关配置
     */
    private EmailParseConfigDO loadEmailParseConfig(String configCode) {
        String table = resolveConfigTable();
        EmailParseConfigDO config;
        try {
            config = jdbcTemplate.queryForObject(
                    "SELECT config_code, exception_email_enabled, exception_email_receiver, exception_email_cc, "
                            + "exception_email_title, exception_email_content, exception_email_send_time, "
                            + "exception_email_real_time_flag, exception_email_source, exception_email_nick_name "
                            + "FROM " + table + " WHERE config_code = ?",
                    (rs, rowNum) -> {
                        EmailParseConfigDO row = new EmailParseConfigDO();
                        row.setConfigCode(rs.getString("config_code"));
                        row.setExceptionEmailEnabled(rs.getBoolean("exception_email_enabled"));
                        row.setExceptionEmailReceiver(rs.getString("exception_email_receiver"));
                        row.setExceptionEmailCc(rs.getString("exception_email_cc"));
                        row.setExceptionEmailTitle(rs.getString("exception_email_title"));
                        row.setExceptionEmailContent(rs.getString("exception_email_content"));
                        row.setExceptionEmailSendTime(rs.getString("exception_email_send_time"));
                        row.setExceptionEmailRealTimeFlag(rs.getString("exception_email_real_time_flag"));
                        row.setExceptionEmailSource(rs.getString("exception_email_source"));
                        row.setExceptionEmailNickName(rs.getString("exception_email_nick_name"));
                        return row;
                    }, configCode);
        } catch (Exception e) {
            log.error("读取邮件解析配置失败 table={} configCode={}", table, configCode, e);
            throw new BusinessException(ErrCodeEnum.M9001,
                    "邮件解析配置不存在或读取失败（email_parse_config.config_code=" + configCode + "）");
        }
        if (config == null) {
            log.error("邮件解析配置不存在 configCode={}", configCode);
            throw new BusinessException(ErrCodeEnum.M9001,
                    "邮件解析配置不存在或读取失败（email_parse_config.config_code=" + configCode + "）");
        }
        return config;
    }

    /**
     * 解析配置表名：优先用 emailParse.configTable 覆盖值，否则按前缀候选探测实际存在的表。
     * 结果缓存（表名在运行期不变）。
     *
     * @return 配置表名
     */
    private String resolveConfigTable() {
        if (resolvedConfigTable != null) {
            return resolvedConfigTable;
        }
        synchronized (this) {
            if (resolvedConfigTable == null) {
                resolvedConfigTable = StringUtils.isNotBlank(emailParseConfigTable)
                        ? emailParseConfigTable.trim() : probeConfigTable();
                log.info("邮件解析配置表解析结果：{}", resolvedConfigTable);
            }
            return resolvedConfigTable;
        }
    }

    /**
     * 探测实际存在的 email_parse_config 表（对齐 Python 侧表前缀探测：zylcaidp → zzccaidp）。
     *
     * @return 探测到的表名，探测失败返回默认表名
     */
    private String probeConfigTable() {
        try {
            for (String prefix : TABLE_PREFIX_CANDIDATES) {
                String candidate = prefix + "_email_parse_config";
                Integer count = jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = ?",
                        Integer.class, candidate);
                if (count != null && count > 0) {
                    return candidate;
                }
            }
        } catch (Exception e) {
            log.warn("邮件解析配置表前缀探测失败，使用默认前缀 {}：{}", DEFAULT_TABLE_PREFIX, e.getMessage());
        }
        return DEFAULT_TABLE_PREFIX + "_email_parse_config";
    }

    /**
     * 构建邮件消息（标题/正文模板/发件人/收件人/抄送/别名均取自 email_parse_config）。
     *
     * @param emailParseConfig 邮件解析配置
     * @param filePathList     附件XSKY地址列表
     * @param content          邮件正文（异常附件说明，替换模板中的 {exception} 占位符）
     * @return EmailMessage
     */
    private EmailMessage buildEmailMessage(EmailParseConfigDO emailParseConfig, List<String> filePathList, String content) {
        EmailMessage emailMessage = new EmailMessage();
        emailMessage.setTitle(StringUtils.defaultString(emailParseConfig.getExceptionEmailTitle()));
        String template = emailParseConfig.getExceptionEmailContent();
        emailMessage.setContent(StringUtils.isBlank(template) ? content : template.replace("{exception}", content));
        emailMessage.setSourceEmail(StringUtils.defaultString(emailParseConfig.getExceptionEmailSource()));   // 发件人邮箱需申请
        emailMessage.setEmails(splitEmails(emailParseConfig.getExceptionEmailReceiver()));      // 接收人邮箱，最多200个
        emailMessage.setNickName(StringUtils.defaultString(emailParseConfig.getExceptionEmailNickName()));      // 发件人别名
        emailMessage.setSendtime(DateUtil.getSysDate(DateCommon.DATETIME_PATTERN_DEFAULT));
        emailMessage.setCcEmails(splitEmails(emailParseConfig.getExceptionEmailCc()));
        String[] strs = new String[0];
        if (!filePathList.isEmpty()) {
            strs = filePathList.toArray(new String[filePathList.size()]);
        }
        emailMessage.setFilePath(strs);
        return emailMessage;
    }

    /**
     * 收件人/抄送人按逗号切分（兼容中英文逗号），去空白去空项。
     *
     * @param raw 逗号分隔的邮箱字符串
     * @return 邮箱数组
     */
    private String[] splitEmails(String raw) {
        if (StringUtils.isBlank(raw)) {
            return new String[0];
        }
        List<String> result = new ArrayList<>();
        for (String item : raw.replace("，", ",").split(",")) {
            String value = item.trim();
            if (StringUtils.isNotBlank(value)) {
                result.add(value);
            }
        }
        return result.toArray(new String[0]);
    }
}
