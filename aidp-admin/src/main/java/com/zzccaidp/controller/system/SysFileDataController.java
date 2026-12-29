package com.zzccaidp.controller.system;

import com.amazonaws.services.s3.AmazonS3;
import com.amazonaws.services.s3.model.DeleteObjectsRequest;
import com.amazonaws.services.s3.model.DeleteObjectsResult;
import com.amazonaws.services.s3.model.ObjectMetadata;
import com.amazonaws.services.s3.model.S3Object;
import com.zzccaidp.common.SnowflakeUtil;
import com.zzccaidp.context.UserInfoContextHolder;
import com.zzccaidp.dao.ai.SysFileInfoDO;
import com.zzccaidp.enums.ErrCodeEnum;
import com.zzccaidp.exception.BusinessException;
import com.zzccaidp.mapper.ai.SysFileInfoMapper;
import com.zzccaidp.service.ai.SysFileInfoService;
import com.zzccaidp.vo.ResHeader;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.util.StreamUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.activation.MimetypesFileTypeMap;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

import static com.zzccaidp.enums.ErrCodeEnum.M9995;

/**
 * @author bades
 */
@RequestMapping("/file")
@RestController
@Api(value = "文件上传页面")
@Slf4j
public class SysFileDataController {

    @Autowired
    private SysFileInfoService sysFileInfoService;

    @Autowired
    private SysFileInfoMapper sysFileInfoMapper;

    @Autowired
    private AmazonS3 amazonS3;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Value("${bades.file.aws-s3.bucketName}")
    private String bucketName;

    /**
     * 上传文档类型白名单：与前端合同/条款审查入口及 Python 解析层
     * MaterialDocParser.ALLOWED_EXTS 三端保持一致（PDF 已于 2026-11-11 临时下架，仅允许 docx/txt）。
     * 注意：本接口为通用文件上传，若未来其它业务复用需扩展类型，须同步调整此白名单
     */
    private static final List<String> ALLOWED_FILE_EXTS = Arrays.asList("docx", "txt");

    /**
     * 上传频次限流参数（固定窗口）：每用户 WINDOW 秒内最多 LIMIT 次上传。
     * 目的：防止持合法凭证高频上传造成 S3 存储/带宽及下游审查管线的资源滥用；
     * 计数存 Redis（多实例共享口径），Redis 不可用时降级放行并告警（与 Python AGUI
     * 限流降级口径一致：可用性优先，限流仅作防护不阻断主流程）。
     */
    private static final int UPLOAD_RATE_LIMIT = 10;
    private static final int UPLOAD_RATE_WINDOW_SECONDS = 60;
    private static final String UPLOAD_RATE_KEY_PREFIX = "aidp:upload:rate:";
    /** 审查专用上传（review/upload）的限流 key 前缀：与通用接口计数隔离，互不挤占配额 */
    private static final String REVIEW_UPLOAD_RATE_KEY_PREFIX = "aidp:review-upload:rate:";

    /**
     * 上传频次判定：窗口内计数超限返回 true（拒绝本次上传）。
     * 计数键 TTL 兜底：首次计数设置过期；命中超限时补设过期，避免异常场景下
     * 无 TTL 键残留导致用户被永久锁定（60 秒无上传后自动清零）。
     * keyPrefix 由调用方传入，实现通用接口与审查专用接口的独立计数口径。
     */
    private boolean isUploadRateLimited(String username, String keyPrefix) {
        String identity = (username == null || username.trim().isEmpty()) ? "_anonymous" : username.trim();
        String key = keyPrefix + identity;
        try {
            Long count = stringRedisTemplate.opsForValue().increment(key);
            if (count == null) {
                return false;
            }
            if (count == 1L) {
                stringRedisTemplate.expire(key, UPLOAD_RATE_WINDOW_SECONDS, TimeUnit.SECONDS);
            } else if (count > UPLOAD_RATE_LIMIT) {
                // 超限：确保 TTL 存在，窗口到期自动清零放行
                stringRedisTemplate.expire(key, UPLOAD_RATE_WINDOW_SECONDS, TimeUnit.SECONDS);
                log.warn("上传限流命中：用户[{}] 窗口内第 {} 次 > 上限 {}", identity, count, UPLOAD_RATE_LIMIT);
                return true;
            }
            return false;
        } catch (Exception e) {
            // Redis 不可用：降级放行（限流是防护措施，不能因缓存故障阻断正常上传）
            log.warn("上传限流计数失败（降级放行）：{}", e.getMessage());
            return false;
        }
    }

    @ApiOperation(value = "下载")
    @GetMapping(value = "/download")
    public void download(@RequestParam("fileId") String fileId, HttpServletResponse response) throws UnsupportedEncodingException {
        try {
            // 获取文件
            SysFileInfoDO fileInfo = sysFileInfoService.getSysFileInfo(fileId);

            // 拉取桶文件
            S3Object object = amazonS3.getObject(bucketName, fileInfo.getFilePath());

            StreamUtils.copy(object.getObjectContent(), response.getOutputStream());
            response.setCharacterEncoding("UTF-8");
            response.setHeader("Content-Disposition", "attachment;filename=\"" + URLEncoder.encode(fileInfo.getFileName(), "UTF-8") + "\"");
            response.addHeader("Content-Length", String.valueOf(object.getObjectMetadata().getContentLength()));
            response.setContentType(new MimetypesFileTypeMap().getContentType(fileInfo.getFileName()));
        }catch (Exception e){
            throw new BusinessException(M9995);
        }
    }



    @ApiOperation("文件上传")
    @PostMapping("/upload")
    public ResHeader upload(MultipartFile file) throws IOException {
        ResHeader out = new ResHeader();
        // 上传频次限流（每用户固定窗口 Redis 计数）：防高频上传滥用存储与下游解析资源
        if (isUploadRateLimited(UserInfoContextHolder.getUserInfo(), UPLOAD_RATE_KEY_PREFIX)) {
            out.setResResult(ErrCodeEnum.M9020.getErrCode(), ErrCodeEnum.M9020.getErrMsg());
            return out;
        }
        // 文档类型白名单校验：非法后缀（含无后缀/文件名为空）直接拒绝，不写入 S3、不入库；
        // 报错文案由前端原样透传展示，校验不通过立即终止上传流程
        String originalName = file.getOriginalFilename();
        String ext = (originalName != null && originalName.contains("."))
                ? originalName.substring(originalName.lastIndexOf('.') + 1).toLowerCase()
                : "";
        if (!ALLOWED_FILE_EXTS.contains(ext)) {
            out.setResResult(ErrCodeEnum.M9019.getErrCode(), ErrCodeEnum.M9019.getErrMsg());
            return out;
        }
        String id = String.valueOf(SnowflakeUtil.nextId());
        ObjectMetadata metadata = new ObjectMetadata();
        String[] strs = Objects.requireNonNull(file.getOriginalFilename()).split("\\.");
        metadata.setContentLength(file.getSize());
        amazonS3.putObject(bucketName, "chat/" + id+"." + strs[strs.length-1], file.getInputStream(), metadata);
        SysFileInfoDO sysFileInfoDO = new SysFileInfoDO();
        sysFileInfoDO.setFileId(id);
        sysFileInfoDO.setFilePath("chat/" + id+"." + strs[strs.length-1]);
        sysFileInfoDO.setFileSize(String.valueOf(file.getSize()));
        sysFileInfoDO.setFileName(file.getOriginalFilename());
        sysFileInfoDO.setFileStorageTyps("aws");
        sysFileInfoDO.setCreateTime(LocalDateTime.now());
        //文件保存中的文件所属业务类型，用以区分文件是哪些业务的，方便查询用户下文件列表
        sysFileInfoDO.setFileBusinessTyps("chat");
        String fileName = sysFileInfoDO.getFileName();
        int lastDotIndex = fileName.lastIndexOf('.');
        if (lastDotIndex != -1 && lastDotIndex < fileName.length() - 1) {
            String fileExtension = fileName.substring(lastDotIndex + 1);
            sysFileInfoDO.setFileType(fileExtension);
        } else {
            // 处理没有扩展名的情况
            sysFileInfoDO.setFileType("");
        }
        sysFileInfoDO.setCreateUser(UserInfoContextHolder.getUserInfo());
        sysFileInfoDO.setScratchFile(0);
        sysFileInfoService.insertFile(sysFileInfoDO);
        log.info("上传解析文件到aws成功，文件信息[{}]", sysFileInfoDO);
        out.setSuccessCode();
        out.setResultmsg(id);
        return out;
    }

    /**
     * 审查专用文件上传（合同审查 / 产品条款审核）：校验口径与存储链路说明——
     * ① 类型白名单 / 频次限流：与审查业务三端约定一致（前端 ContractChat 上传校验、
     *    Python MaterialDocParser.ALLOWED_EXTS 均为 docx/txt + 独立限流计数）；
     * ② S3 对象 key 保持 "chat/{id}.{ext}" 前缀：Python 解析层 xsky.download_file 按
     *    "chat/{file_id}" 前缀检索对象，换前缀会导致审查解析链路找不到文件；
     * ③ fileBusinessTyps 记 "review"：区分审查业务文件（删除按 fileId，无按类型过滤的消费方）。
     */
    @ApiOperation("审查文档上传（合同审查/产品条款审核专用）")
    @PostMapping("/review/upload")
    public ResHeader uploadReview(MultipartFile file) throws IOException {
        ResHeader out = new ResHeader();
        // 审查专用限流：与通用上传接口计数隔离，口径仍为每用户 60 秒 10 次
        if (isUploadRateLimited(UserInfoContextHolder.getUserInfo(), REVIEW_UPLOAD_RATE_KEY_PREFIX)) {
            out.setResResult(ErrCodeEnum.M9020.getErrCode(), ErrCodeEnum.M9020.getErrMsg());
            return out;
        }
        // 文档类型白名单校验：仅 Word(docx) / TXT（PDF 临时下架，与前端及 Python 解析层一致）
        String originalName = file.getOriginalFilename();
        String ext = (originalName != null && originalName.contains("."))
                ? originalName.substring(originalName.lastIndexOf('.') + 1).toLowerCase()
                : "";
        if (!ALLOWED_FILE_EXTS.contains(ext)) {
            out.setResResult(ErrCodeEnum.M9019.getErrCode(), ErrCodeEnum.M9019.getErrMsg());
            return out;
        }
        String id = String.valueOf(SnowflakeUtil.nextId());
        ObjectMetadata metadata = new ObjectMetadata();
        metadata.setContentLength(file.getSize());
        // 存储 key 保持 chat/ 前缀（Python download_file 前缀检索依赖，见方法注释②）
        String objectKey = "chat/" + id + "." + ext;
        amazonS3.putObject(bucketName, objectKey, file.getInputStream(), metadata);
        SysFileInfoDO sysFileInfoDO = new SysFileInfoDO();
        sysFileInfoDO.setFileId(id);
        sysFileInfoDO.setFilePath(objectKey);
        sysFileInfoDO.setFileSize(String.valueOf(file.getSize()));
        sysFileInfoDO.setFileName(file.getOriginalFilename());
        sysFileInfoDO.setFileStorageTyps("aws");
        sysFileInfoDO.setCreateTime(LocalDateTime.now());
        // 审查业务文件标识，区别于通用 chat 上传（按 fileId 删除/下载不受影响）
        sysFileInfoDO.setFileBusinessTyps("review");
        sysFileInfoDO.setFileType(ext);
        sysFileInfoDO.setCreateUser(UserInfoContextHolder.getUserInfo());
        sysFileInfoDO.setScratchFile(0);
        sysFileInfoService.insertFile(sysFileInfoDO);
        log.info("审查文档上传到aws成功，文件信息[{}]", sysFileInfoDO);
        out.setSuccessCode();
        out.setResultmsg(id);
        return out;
    }

    @ApiOperation("文件删除")
    @PostMapping("/delete")
    public ResHeader delete(@RequestParam(value = "fileId") List<String> fileIds) throws IOException {
        ResHeader response = new ResHeader();
        try {
            // 批量查询文件信息
            List<SysFileInfoDO> sysFileInfoList = sysFileInfoMapper.selectByPrimaryKeys(fileIds);

            // 提取需要批量删除的桶文件路径
            String[] keys = sysFileInfoList.stream()
                    .filter(info -> Objects.nonNull(info.getFilePath())
                            && !info.getFilePath().trim().isEmpty())
                    .map(SysFileInfoDO::getFilePath)
                    .filter(key -> !key.trim().isEmpty())
                    .toArray(String[]::new);     // 转换为String数组

            // 批量删除S3对象
            DeleteObjectsRequest deleteObjectsRequest = new DeleteObjectsRequest(bucketName)
                    .withKeys(keys);
            DeleteObjectsResult deleteObjectsResult = amazonS3.deleteObjects(deleteObjectsRequest);
            deleteObjectsResult.getDeletedObjects().forEach(deletedObject -> {
                log.info("删除S3对象成功:" + deletedObject.getKey());
            });
            //删除数据库记录
            sysFileInfoMapper.deleteByPrimaryKeys(fileIds);
            response.setSuccessCode();
        } catch (Exception e) {
            response.setResultcode(ErrCodeEnum.M9017.getErrCode());
            response.setResultmsg(ErrCodeEnum.M9017.getErrMsg());
        }
        return response;
    }

}
