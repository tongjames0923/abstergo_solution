package com.tbs.app.service.impl.oss;

import com.tbs.app.config.OssUploadPolicyProperty;
import com.tbs.app.constant.FileProcessI18nConstant;
import com.tbs.app.service.AuditUserResolver;
import com.tbs.app.service.oss.IOssFileService;
import com.tbs.app.service.oss.OssObjectStream;
import com.tbs.app.service.oss.OssUploadRequest;
import com.tbs.app.service.oss.UploadTaskProgressManager;
import com.tbs.app.vo.OssOrphanListingVO;
import com.tbs.app.vo.UploadTaskProgressVO;
import com.tbs.common.error.AssertUtil;
import com.tbs.common.error.ErrorLevelEnum;
import com.tbs.common.i18n.I18nUtil;
import com.tbs.common.util.base.StrUtil;
import com.tbs.common.util.time.TimeUtil;
import com.tbs.oss.core.OssClient;
import com.tbs.oss.core.ProgressListener;
import com.tbs.oss.model.*;
import com.tbs.shared.mapper.oss.SysFileMapper;
import com.tbs.shared.pojo.entity.oss.SysFileEntity;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/**
 * OSS文件服务实现
 * <p>
 * 收敛对象存储的全部业务规则：默认存储键生成（日期目录/UUID.扩展名）、附件下载头策略、
 * 上传进度采集编排、缺省桶解析、预签名类型分发与默认有效期、参数校验；
 * 对{@link OssClient}的直接依赖收敛在本实现内
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Slf4j
@Service
public class OssFileServiceImpl implements IOssFileService {

    /**
     * 预签名地址默认有效期（秒）
     */
    private static final long DEFAULT_PRESIGNED_EXPIRE_SECONDS = 3600L;

    /**
     * 列举对象默认最大条数
     */
    private static final int DEFAULT_LIST_MAX_KEYS = 100;

    /**
     * 文件登记状态：正常
     */
    private static final int FLAG_NORMAL = 1;

    /**
     * 对象存储门面
     */
    @Resource
    private OssClient ossClient;

    /**
     * 上传任务进度管理器
     */
    @Resource
    private UploadTaskProgressManager uploadTaskProgressManager;

    /**
     * OSS文件登记Mapper
     */
    @Resource
    private SysFileMapper sysFileMapper;

    /**
     * 上传治理配置（大小上限、扩展名白名单）
     */
    @Resource
    private OssUploadPolicyProperty ossUploadPolicyProperty;

    /**
     * 上传文件
     * <p>
     * 完成参数校验、上传治理校验（大小与扩展名白名单）、默认键生成、附件头写入与进度采集编排后
     * 委托对象存储门面执行上传，上传过程中流式计算MD5，成功后登记对象归属
     * </p>
     *
     * @param request 上传请求
     * @return 上传结果（含对象键与访问地址）
     */
    @Override
    public PutObjectResult upload(OssUploadRequest request) {
        AssertUtil.isTrue(request == null || request.getInputStream() == null)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).i18n(FileProcessI18nConstant.OSS_FILE_EMPTY).throwIt();
        String key = StrUtil.isEmpty(request.getObjectKey()) ? generateObjectKey(request.getOriginalFilename())
            : request.getObjectKey();
        assertUploadPolicy(request, key);
        boolean trackProgress = !StrUtil.isEmpty(request.getTaskId());
        if (trackProgress) {
            uploadTaskProgressManager.register(request.getTaskId(), request.getContentLength());
        }
        MessageDigest digest = newMd5Digest();
        PutObjectRequest.Builder builder = PutObjectRequest.builder(key)
            .inputStream(new DigestInputStream(request.getInputStream(), digest))
            .contentLength(request.getContentLength()).contentType(request.getContentType());
        applyAttachmentHeader(builder, key, request.getOriginalFilename());
        if (!StrUtil.isEmpty(request.getBucket())) {
            builder.bucketName(request.getBucket());
        }
        if (trackProgress) {
            attachProgressListener(builder, request.getTaskId());
        }
        PutObjectResult result = ossClient.putObject(builder.build());
        registerUpload(request, resolveBucket(request.getBucket()), key, HexFormat.of().formatHex(digest.digest()));
        return result;
    }

    /**
     * 查询上传任务进度
     *
     * @param taskId 上传任务ID
     * @return 任务进度信息，任务不存在时返回RECEIVING状态
     */
    @Override
    public UploadTaskProgressVO getUploadProgress(String taskId) {
        AssertUtil.isTrue(StrUtil.isEmpty(taskId)).errorLevel(ErrorLevelEnum.USER_INPUT_ERROR)
            .i18n(FileProcessI18nConstant.OSS_TASK_ID_EMPTY).throwIt();
        UploadTaskProgressVO progress = uploadTaskProgressManager.get(taskId);
        if (progress == null) {
            progress = new UploadTaskProgressVO();
            progress.setTaskId(taskId);
            progress.setStatus(UploadTaskProgressVO.STATUS_RECEIVING);
        }
        return progress;
    }

    /**
     * 打开对象内容流
     *
     * @param bucket    存储桶名（可选）
     * @param objectKey 存储对象键（必填）
     * @return 对象流（含元数据与内容流）
     */
    @Override
    public OssObjectStream openObject(String bucket, String objectKey) {
        assertObjectKeyNotEmpty(objectKey);
        String resolvedBucket = resolveBucket(bucket);
        ObjectMetadata metadata = ossClient.getObjectMetadata(resolvedBucket, objectKey);
        return new OssObjectStream(metadata, objectKey, ossClient.getObject(resolvedBucket, objectKey));
    }

    /**
     * 获取对象元数据
     *
     * @param bucket    存储桶名（可选，缺省使用默认桶）
     * @param objectKey 存储对象键（必填）
     * @return 对象元数据
     */
    @Override
    public ObjectMetadata getMetadata(String bucket, String objectKey) {
        assertObjectKeyNotEmpty(objectKey);
        return ossClient.getObjectMetadata(resolveBucket(bucket), objectKey);
    }

    /**
     * 判断对象是否存在
     *
     * @param bucket    存储桶名（可选，缺省使用默认桶）
     * @param objectKey 存储对象键（必填）
     * @return 是否存在
     */
    @Override
    public boolean exists(String bucket, String objectKey) {
        assertObjectKeyNotEmpty(objectKey);
        return ossClient.doesObjectExist(resolveBucket(bucket), objectKey);
    }

    /**
     * 按前缀分页列举对象
     *
     * @param prefix 对象键前缀（可选）
     * @param marker 分页游标（可选）
     * @param bucket 存储桶名（可选，缺省使用默认桶）
     * @return 对象列表（含分页信息）
     */
    @Override
    public ObjectListing listObjects(String prefix, String marker, String bucket) {
        ListObjectsRequest.Builder builder = ListObjectsRequest.builder().prefix(prefix).marker(marker)
            .maxKeys(DEFAULT_LIST_MAX_KEYS).delimiter("/");
        if (!StrUtil.isEmpty(bucket)) {
            builder.bucketName(bucket);
        }
        return ossClient.listObjects(builder.build());
    }

    /**
     * 分页查询孤儿对象
     * <p>
     * 按单页列举（不使用分隔符，避免目录被折叠为公共前缀而漏判）后与登记台账做差集，
     * 每页固定一次对象列举与一次IN查询，不做全量扫描；仅返回未登记对象，不触发任何删除
     * </p>
     *
     * @param prefix 对象键前缀（可选）
     * @param marker 分页游标（可选）
     * @param bucket 存储桶名（可选，缺省使用默认桶）
     * @return 孤儿对象分页结果
     */
    @Override
    public OssOrphanListingVO listOrphans(String prefix, String marker, String bucket) {
        ListObjectsRequest.Builder builder = ListObjectsRequest.builder().prefix(prefix).marker(marker)
            .maxKeys(DEFAULT_LIST_MAX_KEYS);
        if (!StrUtil.isEmpty(bucket)) {
            builder.bucketName(bucket);
        }
        ObjectListing listing = ossClient.listObjects(builder.build());
        OssOrphanListingVO result = new OssOrphanListingVO();
        result.setTruncated(listing.isTruncated());
        result.setNextMarker(listing.getNextMarker());
        List<ObjectInfo> objects = listing.getObjects();
        if (objects == null || objects.isEmpty()) {
            return result;
        }
        List<String> objectKeys = new ArrayList<>(objects.size());
        for (ObjectInfo object : objects) {
            objectKeys.add(object.getObjectKey());
        }
        String resolvedBucket = resolveBucket(bucket);
        List<SysFileEntity> registered = sysFileMapper.query().where()
            .equal(SysFileEntity::getBucketName, resolvedBucket).and()
            .in(SysFileEntity::getObjectKey, objectKeys).and()
            .equal(SysFileEntity::getFlag, FLAG_NORMAL).pour().fetch();
        Set<String> registeredKeys = new HashSet<>(registered.size());
        for (SysFileEntity entity : registered) {
            registeredKeys.add(entity.getObjectKey());
        }
        List<OssOrphanListingVO.OssOrphanObjectVO> orphans = new ArrayList<>();
        for (ObjectInfo object : objects) {
            if (registeredKeys.contains(object.getObjectKey())) {
                continue;
            }
            OssOrphanListingVO.OssOrphanObjectVO item = new OssOrphanListingVO.OssOrphanObjectVO();
            item.setObjectKey(object.getObjectKey());
            item.setFileSize(object.getContentLength());
            item.setLastModified(object.getLastModified());
            orphans.add(item);
        }
        result.setObjects(orphans);
        return result;
    }

    /**
     * 生成预签名访问地址
     *
     * @param objectKey         存储对象键（必填）
     * @param type              地址类型：DOWNLOAD / UPLOAD
     * @param expirationSeconds 有效期（秒，可选）
     * @param bucket            存储桶名（可选，缺省使用默认桶）
     * @return 预签名访问地址
     */
    @Override
    public String generatePresignedUrl(String objectKey, String type, Long expirationSeconds, String bucket) {
        assertObjectKeyNotEmpty(objectKey);
        PresignedUrlRequest.Builder builder = "UPLOAD".equalsIgnoreCase(type) ? PresignedUrlRequest.upload(objectKey)
            : PresignedUrlRequest.download(objectKey);
        builder.expirationSeconds(
            expirationSeconds == null || expirationSeconds <= 0 ? DEFAULT_PRESIGNED_EXPIRE_SECONDS : expirationSeconds);
        if (!StrUtil.isEmpty(bucket)) {
            builder.bucketName(bucket);
        }
        return ossClient.generatePresignedUrl(builder.build());
    }

    /**
     * 删除对象
     *
     * @param objectKey 存储对象键（必填）
     * @param bucket    存储桶名（可选，缺省使用默认桶）
     */
    @Override
    public void deleteObject(String objectKey, String bucket) {
        assertObjectKeyNotEmpty(objectKey);
        if (StrUtil.isEmpty(bucket)) {
            ossClient.deleteObject(objectKey);
        } else {
            ossClient.deleteObject(bucket, objectKey);
        }
    }

    /**
     * 批量删除对象
     *
     * @param bucket     存储桶名（可选，缺省使用默认桶）
     * @param objectKeys 存储对象键列表（必填）
     */
    @Override
    public void deleteObjects(String bucket, List<String> objectKeys) {
        AssertUtil.isTrue(objectKeys == null || objectKeys.isEmpty()).errorLevel(ErrorLevelEnum.USER_INPUT_ERROR)
            .i18n(FileProcessI18nConstant.OSS_OBJECT_KEY_EMPTY).throwIt();
        ossClient.deleteObjects(resolveBucket(bucket), objectKeys);
    }

    /**
     * 写入附件下载头
     * <p>
     * 存储时携带Content-Disposition附件元数据，浏览器直接访问对象（如预签名地址）时
     * 触发下载而非内联预览
     * </p>
     *
     * @param builder          上传请求构建器
     * @param key              存储对象键
     * @param originalFilename 原始文件名（可选，缺省使用对象键）
     */
    private void applyAttachmentHeader(PutObjectRequest.Builder builder, String key, String originalFilename) {
        String fileName = StrUtil.isEmpty(originalFilename) ? key : originalFilename;
        builder.userMetadata(Collections.singletonMap("Content-Disposition", "attachment;filename=" + encodeFileName(fileName)));
    }

    /**
     * URL编码文件名
     *
     * @param fileName 原始文件名
     * @return URL编码后的文件名（空格转%20）
     */
    private String encodeFileName(String fileName) {
        return URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
    }

    /**
     * 挂载上传进度监听器
     * <p>
     * 采集写入对象存储的真实字节数（MinIO实现按64KiB步长驱动回调）并回写任务进度
     * </p>
     *
     * @param builder 上传请求构建器
     * @param taskId  上传任务ID
     */
    private void attachProgressListener(PutObjectRequest.Builder builder, String taskId) {
        builder.progressListener(new ProgressListener.Adapter() {

            /**
             * 处理写入进度回调
             *
             * @param transferredBytes 已写入字节数
             * @param totalBytes       总字节数
             */
            @Override
            public void onProgress(long transferredBytes, long totalBytes) {
                uploadTaskProgressManager.updateTransferred(taskId, transferredBytes);
            }

            /**
             * 处理上传成功回调
             */
            @Override
            public void onSuccess() {
                uploadTaskProgressManager.markSuccess(taskId);
            }

            /**
             * 处理上传失败回调
             *
             * @param e 失败原因
             */
            @Override
            public void onError(Exception e) {
                uploadTaskProgressManager.markFailed(taskId);
            }
        });
    }

    /**
     * 生成上传对象的默认存储键
     * <p>
     * 格式为“yyyyMMdd/UUID.扩展名”，保留原始文件扩展名
     * </p>
     *
     * @param originalFilename 原始文件名（可选）
     * @return 存储对象键
     */
    private String generateObjectKey(String originalFilename) {
        String date = TimeUtil.format(new Date(), "yyyyMMdd");
        String suffix = "";
        if (!StrUtil.isEmpty(originalFilename) && originalFilename.lastIndexOf('.') > 0) {
            suffix = originalFilename.substring(originalFilename.lastIndexOf('.'));
        }
        return date + "/" + UUID.randomUUID().toString().replace("-", "") + suffix;
    }

    /**
     * 解析实际使用的存储桶名
     *
     * @param bucket 调用方传入的桶名（可为空）
     * @return 缺省时使用默认桶的最终桶名
     */
    private String resolveBucket(String bucket) {
        return StrUtil.isEmpty(bucket) ? ossClient.getDefaultBucket() : bucket;
    }

    /**
     * 校验上传内容是否满足治理策略
     * <p>
     * 服务层是全部上传入口的必经之路，在此拦截可避免绕过Controller的参数校验；
     * 大小上限小于等于0、扩展名白名单为空均表示不限制
     * </p>
     *
     * @param request 上传请求
     * @param key     最终存储对象键（原始文件名缺失时用于取扩展名）
     */
    private void assertUploadPolicy(OssUploadRequest request, String key) {
        long maxBytes = ossUploadPolicyProperty.getMaxFileSize().toBytes();
        AssertUtil.isTrue(maxBytes > 0 && request.getContentLength() > maxBytes)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR)
            .i18n(FileProcessI18nConstant.OSS_UPLOAD_SIZE_EXCEEDED,
                ossUploadPolicyProperty.getMaxFileSize().toMegabytes() + "MB").throwIt();
        List<String> allowedExtensions = ossUploadPolicyProperty.getAllowedExtensions();
        if (allowedExtensions == null || allowedExtensions.isEmpty()) {
            return;
        }
        String extension = resolveExtension(request.getOriginalFilename(), key);
        boolean allowed = !extension.isEmpty() && allowedExtensions.stream()
            .anyMatch(item -> extension.equals(item.trim().toLowerCase(Locale.ROOT)));
        AssertUtil.isTrue(!allowed).errorLevel(ErrorLevelEnum.USER_INPUT_ERROR)
            .i18n(FileProcessI18nConstant.OSS_UPLOAD_EXTENSION_NOT_ALLOWED, extension).throwIt();
    }

    /**
     * 解析文件扩展名
     *
     * @param originalFilename 原始文件名（可为空）
     * @param key              存储对象键（原始文件名缺失时回退取末段）
     * @return 小写且不含点的扩展名，无法解析时返回空串
     */
    private String resolveExtension(String originalFilename, String key) {
        String fileName = StrUtil.isEmpty(originalFilename) ? key : originalFilename;
        if (StrUtil.isEmpty(fileName)) {
            return "";
        }
        int dotIndex = fileName.lastIndexOf('.');
        return dotIndex < 0 || dotIndex == fileName.length() - 1 ? ""
            : fileName.substring(dotIndex + 1).toLowerCase(Locale.ROOT);
    }

    /**
     * 创建MD5摘要器
     *
     * @return MD5摘要器
     */
    private MessageDigest newMd5Digest() {
        try {
            return MessageDigest.getInstance("MD5");
        } catch (NoSuchAlgorithmException e) {
            IllegalStateException error = new IllegalStateException(
                I18nUtil.get(FileProcessI18nConstant.OSS_MD5_UNAVAILABLE), e);
            AssertUtil.throwError(() -> error);
            throw error;
        }
    }

    /**
     * 登记上传对象
     * <p>
     * 按“桶名+对象键”先查后写，重复上传覆盖同一行；登记失败只记录错误日志、不向上抛出：
     * 此时对象已写入存储，若让调用方误判上传失败并重传，反而会产生真正的孤儿对象，
     * 因此明确容忍登记缺失（可由孤儿查询接口事后发现）
     * </p>
     *
     * @param request   上传请求
     * @param bucket    实际存储桶名
     * @param objectKey 存储对象键
     * @param md5       文件MD5（32位小写）
     */
    private void registerUpload(OssUploadRequest request, String bucket, String objectKey, String md5) {
        try {
            SysFileEntity entity = sysFileMapper.query().where()
                .equal(SysFileEntity::getBucketName, bucket).and()
                .equal(SysFileEntity::getObjectKey, objectKey).pour().fetchOne();
            boolean insert = entity == null;
            if (insert) {
                entity = new SysFileEntity();
                entity.setBucketName(bucket);
                entity.setObjectKey(objectKey);
                entity.setCreateBy(AuditUserResolver.resolveCurrentUserId());
            } else {
                entity.setUpdateBy(AuditUserResolver.resolveCurrentUserId());
            }
            entity.setOriginalName(request.getOriginalFilename());
            entity.setContentType(request.getContentType());
            entity.setFileSize(request.getContentLength());
            entity.setMd5(md5);
            entity.setBizType(request.getBizType());
            entity.setFlag(FLAG_NORMAL);
            if (insert) {
                sysFileMapper.insert(entity);
            } else {
                sysFileMapper.updateByPrimaryKeySelective(entity);
            }
        } catch (RuntimeException e) {
            log.error("OSS对象登记失败，对象已写入存储但台账缺失, bucket={}, objectKey={}", bucket, objectKey, e);
        }
    }

    /**
     * 断言对象键非空
     *
     * @param objectKey 存储对象键
     */
    private void assertObjectKeyNotEmpty(String objectKey) {
        AssertUtil.isTrue(StrUtil.isEmpty(objectKey)).errorLevel(ErrorLevelEnum.USER_INPUT_ERROR)
            .i18n(FileProcessI18nConstant.OSS_OBJECT_KEY_EMPTY).throwIt();
    }
}
