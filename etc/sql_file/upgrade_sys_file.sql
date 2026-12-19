/*
 OSS 文件登记表增量脚本（存量环境执行，可重复执行）

 全量建表见 app_system_struct.sql；本脚本只做增量创建，不包含 DROP，
 避免在已上线库上误删登记台账。
*/
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `sys_file` (
  `id` bigint NOT NULL COMMENT '主键ID（雪花算法生成）',
  `bucket_name` varchar(255) DEFAULT NULL COMMENT '实际存储桶名称（默认桶已解析）',
  `object_key` varchar(512) DEFAULT NULL COMMENT '存储对象键',
  `original_name` varchar(255) DEFAULT NULL COMMENT '原始文件名',
  `content_type` varchar(255) DEFAULT NULL COMMENT '内容类型',
  `file_size` bigint DEFAULT NULL COMMENT '文件字节数',
  `md5` varchar(32) DEFAULT NULL COMMENT '文件MD5（32位小写，流式计算）',
  `biz_type` varchar(64) DEFAULT NULL COMMENT '业务类型标识（调用方传入）',
  `create_by` bigint DEFAULT NULL COMMENT '创建者用户ID',
  `create_time` datetime(6) DEFAULT NULL COMMENT '创建时间',
  `update_by` bigint DEFAULT NULL COMMENT '更新者用户ID',
  `update_time` datetime(6) DEFAULT NULL COMMENT '更新时间',
  `flag` int DEFAULT NULL COMMENT '数据状态标志：1-正常，0-已删除',
  PRIMARY KEY (`id`),
  KEY `idx_bucket_object` (`bucket_name`,`object_key`),
  KEY `idx_flag` (`flag`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='OSS文件登记表';
