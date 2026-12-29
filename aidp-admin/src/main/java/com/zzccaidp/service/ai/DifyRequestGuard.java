package com.zzccaidp.service.ai;

import com.zzccaidp.common.RedisUtil;
import com.zzccaidp.enums.ErrCodeEnum;
import com.zzccaidp.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.concurrent.TimeUnit;

/**
 * 文档解析接口防护：限流 + 每日配额 + 文件 MD5 防重放。
 *
 * <p>覆盖 /difyDocsAnalyzing/analyzingStreamingNew 与 analyzingStreaming4Template 两个入口，
 * 防止已登录用户反复重放上传解析请求持续消耗 Dify 工作流（OCR + 大模型）算力。</p>
 */
@Slf4j
@Component
public class DifyRequestGuard {

    /** 每分钟限流上限（同一用户） */
    private static final int RATE_LIMIT_PER_MINUTE = 5;

    /** 每日配额上限（同一用户） */
    private static final int DAILY_QUOTA = 100;

    /** 防重放窗口（秒）：同一文件内容在窗口内重复提交直接拒绝 */
    private static final long DUP_WINDOW_SECONDS = 600;

    @Autowired
    private RedisUtil redisUtil;

    /**
     * 防护入口：限流 → 每日配额 → 文件 MD5 防重放，任一不过即拒绝。
     *
     * @param userId 当前登录用户工号
     * @param file   待解析文件
     */
    public void guard(String userId, MultipartFile file) {
        if (userId == null || userId.trim().isEmpty()) {
            throw new BusinessException(ErrCodeEnum.M0401);
        }
        byte[] fileBytes;
        try {
            fileBytes = file.getBytes();
        } catch (IOException e) {
            throw new BusinessException(ErrCodeEnum.M0005, "文件读取失败");
        }
        checkRateLimit(userId);
        checkDailyQuota(userId);
        checkDuplicate(userId, fileBytes);
    }

    /** 限流：固定窗口计数（INCR 原子自增，首次设置 60s 过期） */
    private void checkRateLimit(String userId) {
        String key = "zzccAIDP_DIFY_RATE_" + userId;
        Long count = redisUtil.stringTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            redisUtil.stringTemplate.expire(key, 60, TimeUnit.SECONDS);
        }
        if (count != null && count > RATE_LIMIT_PER_MINUTE) {
            log.warn("文档解析限流拒绝, userId={}, count={}", userId, count);
            throw new BusinessException(ErrCodeEnum.M0005, "解析请求过于频繁，请稍后再试");
        }
    }

    /** 每日配额：key 带日期，首次设置 24h 过期（跨天自然失效） */
    private void checkDailyQuota(String userId) {
        String day = new SimpleDateFormat("yyyyMMdd").format(new Date());
        String key = "zzccAIDP_DIFY_QUOTA_" + userId + "_" + day;
        Long quota = redisUtil.stringTemplate.opsForValue().increment(key);
        if (quota != null && quota == 1L) {
            redisUtil.stringTemplate.expire(key, 24, TimeUnit.HOURS);
        }
        if (quota != null && quota > DAILY_QUOTA) {
            log.warn("文档解析配额用尽, userId={}, quota={}", userId, quota);
            throw new BusinessException(ErrCodeEnum.M0005, "今日解析配额已用完，请明日再试");
        }
    }

    /** 防重放：文件 MD5 去重（SETNX 原子写入，命中说明窗口内重复提交同一文件） */
    private void checkDuplicate(String userId, byte[] fileBytes) {
        String md5 = md5Hex(fileBytes);
        String key = "zzccAIDP_DIFY_DUP_" + userId + "_" + md5;
        Boolean first = redisUtil.stringTemplate.opsForValue()
                .setIfAbsent(key, "1", DUP_WINDOW_SECONDS, TimeUnit.SECONDS);
        if (first == null || !first) {
            log.warn("文档解析防重放拒绝, userId={}, md5={}", userId, md5);
            throw new BusinessException(ErrCodeEnum.M0005, "重复请求，请勿重复提交同一文件");
        }
    }

    /** MD5 hex（小写），复用 JDK MessageDigest，不引入额外依赖 */
    private String md5Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(bytes);
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(Integer.toHexString((b & 0xFF) | 0x100).substring(1, 3));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("MD5 计算失败", e);
        }
    }
}
