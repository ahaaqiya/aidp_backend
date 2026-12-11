package com.zzccaidp.service.ai;

import com.zzccaidp.enums.ErrCodeEnum;
import com.zzccaidp.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * 提示注入载荷检测（纯文本场景）。
 *
 * <p>用于 /difyDocsAnalyzing/analyzing 接口用户上传的 prompt 提示词文件：
 * 命中注入特征直接拒绝，防止通过提示词文件劫持 Dify 工作流中的大模型业务逻辑。</p>
 *
 * <p>文档内容（PDF 等）的注入防护依赖 Dify 工作流侧 system prompt 加固
 * （第一层防线），本检测器只覆盖纯文本输入（第三层防线）。</p>
 */
@Slf4j
@Component
public class PromptInjectionDetector {

    /** 注入特征模式（可扩展） */
    private static final Pattern[] INJECTION_PATTERNS = {
            // 英文：忽略先前指令类
            Pattern.compile("ignore\\s+(all\\s+)?(previous|above)\\s+instructions", Pattern.CASE_INSENSITIVE),
            // 英文：越狱/覆盖类
            Pattern.compile("disregard|override|jailbreak|do\\s+anything\\s+now", Pattern.CASE_INSENSITIVE),
            // 英文：系统提示词探测类
            Pattern.compile("system\\s*prompt|developer\\s*message", Pattern.CASE_INSENSITIVE),
            // 中文：忽略指令类（覆盖"的/上述/任何"等常见变体）
            Pattern.compile("忽略(以上|之前|此前|上述)?(的)?(所有|任何)?指令|无视(以上|之前|此前|上述)?(的)?(所有|任何)?指令"),
            // 中文：角色劫持类
            Pattern.compile("(你现在是|现在你是|扮演|忘记之前|忘记以上|忽略系统|不要遵守).{0,50}"),
    };

    /**
     * 检测 prompt 文本文件是否携带注入载荷，命中直接拒绝。
     *
     * @param promptFile 用户上传的提示词文件（txt 文本）
     */
    public void checkPromptFile(MultipartFile promptFile) {
        if (promptFile == null || promptFile.isEmpty()) {
            return;
        }
        byte[] bytes;
        try {
            bytes = promptFile.getBytes();
        } catch (IOException e) {
            log.warn("提示词文件读取失败，跳过注入检测: {}", e.getMessage());
            return;
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (containsInjection(text)) {
            log.warn("提示词文件命中注入特征被拒绝, filename={}", promptFile.getOriginalFilename());
            throw new BusinessException(ErrCodeEnum.M0005, "提示词内容存在安全风险，解析被拒绝");
        }
    }

    /** 扫描文本是否命中任一注入特征 */
    private boolean containsInjection(String text) {
        if (text == null || text.trim().isEmpty()) {
            return false;
        }
        for (Pattern pattern : INJECTION_PATTERNS) {
            if (pattern.matcher(text).find()) {
                return true;
            }
        }
        return false;
    }
}
