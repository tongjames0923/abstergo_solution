-- ----------------------------
-- MQ v2 DB 记录器建表脚本（与 com.tbs.mq.db.entity 注解同步）
-- 主记录 / 消费台账 / 发送记录三表；仅建普通索引，不含唯一约束与非空约束
-- ----------------------------
DROP TABLE IF EXISTS `mq_message_record`;
CREATE TABLE `mq_message_record` (
  `id` bigint NOT NULL COMMENT '主键（雪花算法生成）',
  `context_id` bigint DEFAULT NULL COMMENT '消费上下文ID（队列级作用域）',
  `message_id` varchar(128) DEFAULT NULL COMMENT '消息ID，与发送记录共用',
  `business_id` varchar(128) DEFAULT NULL COMMENT '业务标识',
  `payload` longtext COMMENT '业务负载（JDK序列化后Base64编码）',
  `headers` longtext COMMENT '消息头（JDK序列化后Base64编码）',
  `flag` int DEFAULT NULL COMMENT '主记录状态：0接收 2已处理 3失败（1为已删除中间态空号不复用）',
  `error_message` longtext COMMENT '失败原因摘要',
  `create_time` datetime(6) DEFAULT NULL COMMENT '建档时间',
  `update_time` datetime(6) DEFAULT NULL COMMENT '状态最近更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_context_message` (`context_id`,`message_id`),
  KEY `idx_flag` (`flag`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='MQ消息主记录';

DROP TABLE IF EXISTS `mq_consume_record`;
CREATE TABLE `mq_consume_record` (
  `id` bigint NOT NULL COMMENT '主键（雪花算法生成）',
  `context_id` bigint DEFAULT NULL COMMENT '消费上下文ID（队列级作用域）',
  `message_id` varchar(128) DEFAULT NULL COMMENT '消息ID',
  `consume_id` int DEFAULT NULL COMMENT '消费者ID（IMqConsumer.consumeId）',
  `business_id` varchar(128) DEFAULT NULL COMMENT '业务标识',
  `consume_start_time` datetime(6) DEFAULT NULL COMMENT '消费开始时间',
  `consume_end_time` datetime(6) DEFAULT NULL COMMENT '消费结束时间',
  `flag` int DEFAULT NULL COMMENT '台账状态：1成功 0失败',
  `error_message` longtext COMMENT '消费失败原因摘要',
  PRIMARY KEY (`id`),
  KEY `idx_flag` (`flag`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='MQ消费台账';

DROP TABLE IF EXISTS `mq_send_record`;
CREATE TABLE `mq_send_record` (
  `id` bigint NOT NULL COMMENT '主键（雪花算法生成）',
  `message_id` varchar(128) DEFAULT NULL COMMENT '消息ID，与消费侧主记录共用',
  `business_id` varchar(128) DEFAULT NULL COMMENT '业务标识',
  `topic` varchar(255) DEFAULT NULL COMMENT '目标交换机',
  `route_key` varchar(255) DEFAULT NULL COMMENT '目标路由键',
  `payload_format` varchar(32) DEFAULT NULL COMMENT '负载格式',
  `payload_type` varchar(255) DEFAULT NULL COMMENT '负载类型全限定名',
  `payload` longtext COMMENT '业务负载（JDK序列化后Base64编码）',
  `headers` longtext COMMENT '消息头（JDK序列化后Base64编码）',
  `status` int DEFAULT NULL COMMENT '发送状态：0待发送 1已发送 2发送失败',
  `create_time` datetime(6) DEFAULT NULL COMMENT '建档时间',
  `status_time` datetime(6) DEFAULT NULL COMMENT '状态最近推进时间',
  `send_time` datetime(6) DEFAULT NULL COMMENT '厂商客户端调用正常返回时间',
  `error_message` longtext COMMENT '发送失败原因摘要',
  PRIMARY KEY (`id`),
  KEY `idx_message_id` (`message_id`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='MQ发送记录';
