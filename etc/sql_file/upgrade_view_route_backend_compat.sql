-- 视图路由版本兼容后端版本码增量迁移
-- 为存量版本记录新增最低兼容后端版本码列，NULL/0 表示不限制（向后兼容）
ALTER TABLE `view_route_version`
  ADD COLUMN `min_backend_version` bigint DEFAULT NULL COMMENT '最低兼容后端版本码（NULL或0表示不限制）' AFTER `flag`;
