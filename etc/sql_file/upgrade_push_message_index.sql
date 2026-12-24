-- ----------------------------------------------------------------------------
-- 推送消息中心索引增量脚本（存量环境执行）
--
-- 索引来源：
--   1) push_message_receiver.idx_message(message_id)：
--      PushNotifyServiceImpl.querySentMessages 统计接收人数、queryChain 查询投递关系；
--   2) push_message.idx_msg_type_create_time(msg_type, create_time)：
--      PushNotifyServiceImpl.querySentMessages 按 msgType 精确筛选并按 create_time 倒序分页。
-- 与实体 PushMessageReceiverEntity / PushMessageEntity 的 @Table/@Index 声明一一对应。
-- ----------------------------------------------------------------------------

ALTER TABLE `push_message_receiver`
  ADD KEY `idx_message` (`message_id`);

ALTER TABLE `push_message`
  ADD KEY `idx_msg_type_create_time` (`msg_type`,`create_time`);
