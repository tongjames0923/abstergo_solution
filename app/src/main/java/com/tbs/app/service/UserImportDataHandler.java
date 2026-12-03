package com.tbs.app.service;

import com.tbs.app.service.user.ISystemUserService;
import com.tbs.common.data.ITableDataHandler;
import com.tbs.common.data.structs.TableData;
import com.tbs.common.error.AssertUtil;
import com.tbs.common.error.ErrorLevelEnum;
import com.tbs.common.i18n.I18nUtil;
import com.tbs.common.util.base.CollUtil;
import com.tbs.common.util.base.StrUtil;
import com.tbs.shared.pojo.entity.SystemUserEntity;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 用户 CSV 导入数据处理器
 *
 * <p>解析 CSV 表头映射为用户字段后逐条调用用户服务保存，由服务层完成用户名唯一性校验、
 * 密码加密与初始状态设置；整批导入在同一事务内，任一条失败即全部回滚。</p>
 *
 * <p>CSV 必须包含列：userName、nickName；可选列：password、remark、deptId、flag。
 * 未提供密码时由服务层按默认规则处理。</p>
 *
 * @author abstergo
 */
@Slf4j
@Component
public class UserImportDataHandler implements ITableDataHandler {

    /**
     * 用户服务
     */
    @Resource
    private ISystemUserService userService;

    /**
     * 获取处理器ID
     *
     * @return 处理器ID
     */
    @Override
    public String getId() {
        return "UserImportDataHandler";
    }

    /**
     * 获取处理器名称
     *
     * @return 处理器名称
     */
    @Override
    public String getName() {
        return I18nUtil.get("user.import.handler.name");
    }

    /**
     * 处理表格数据并入库
     *
     * @param table 表格数据
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void handle(TableData table) {
        AssertUtil.isTrue(table == null).i18n("data.handler.table.empty")
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        AssertUtil.isTrue(CollUtil.isEmpty(table.getColumns())).i18n("data.handler.table.noColumns")
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        AssertUtil.isTrue(CollUtil.isEmpty(table.getRows())).i18n("data.handler.table.noRows")
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();

        Map<String, Integer> columnIndex = normalizeColumns(table.getColumns());
        AssertUtil.isTrue(!columnIndex.containsKey("username") || !columnIndex.containsKey("nickname"))
            .i18n("user.import.missingRequired").errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();

        List<SystemUserEntity> users = new ArrayList<>();
        for (TableData.Row row : table.getRows()) {
            users.add(buildUser(row, columnIndex));
        }

        for (SystemUserEntity user : users) {
            userService.save(user);
        }
        log.info("UserImportDataHandler: imported {} users", users.size());
    }

    /**
     * 获取用户导入示例模板
     *
     * @return 包含列名与一行示例数据的表格数据
     */
    @Override
    public TableData getTemplate() {
        return TableData.builder()
            .tableName(getName())
            .addColumn("userName", 0)
            .addColumn("nickName", 1)
            .addColumn("password", 2)
            .addColumn("remark", 3)
            .addColumn("deptId", 4)
            .addColumn("flag", 5)
            .addRow(java.util.Arrays.asList("zhangsan", "张三", "123456", "示例用户", "1", "1"), 0)
            .build();
    }

    /**
     * 将表头规范化为小写无下划线的字段名映射
     *
     * @param columns 列定义列表
     * @return 字段名到列号的映射
     */
    private Map<String, Integer> normalizeColumns(List<TableData.Column> columns) {
        Map<String, Integer> index = new HashMap<>();
        for (TableData.Column column : columns) {
            String name = StrUtil.isBlank(column.getName()) ? "" :
                column.getName().trim().toLowerCase(Locale.ROOT).replace("_", "");
            if (StrUtil.isNotBlank(name) && column.getIndex() != null) {
                index.put(name, column.getIndex());
            }
        }
        return index;
    }

    /**
     * 按列映射构建用户实体
     *
     * @param row         行数据
     * @param columnIndex 列名到列号的映射
     * @return 用户实体
     */
    private SystemUserEntity buildUser(TableData.Row row, Map<String, Integer> columnIndex) {
        SystemUserEntity user = new SystemUserEntity();
        user.setUserName(cell(row, columnIndex, "username"));
        user.setNickName(cell(row, columnIndex, "nickname"));
        user.setRemark(cell(row, columnIndex, "remark"));

        String password = cell(row, columnIndex, "password");
        user.setPassword(StrUtil.isBlank(password) ? defaultPassword() : password);

        String deptId = cell(row, columnIndex, "deptid");
        if (StrUtil.isNotBlank(deptId)) {
            user.setDeptId(Long.valueOf(deptId.trim()));
        }
        String flag = cell(row, columnIndex, "flag");
        if (StrUtil.isNotBlank(flag)) {
            user.setFlag(Integer.valueOf(flag.trim()));
        }
        return user;
    }

    /**
     * 读取单元格值
     *
     * @param row         行数据
     * @param columnIndex 列名到列号的映射
     * @param key         规范化字段名
     * @return 单元格值，不存在或越界返回 null
     */
    private String cell(TableData.Row row, Map<String, Integer> columnIndex, String key) {
        Integer index = columnIndex.get(key);
        if (index == null || index < 0 || index >= row.getCells().size()) {
            return null;
        }
        return row.getCells().get(index);
    }

    /**
     * 生成默认密码
     *
     * @return 默认密码
     */
    private String defaultPassword() {
        return "123456";
    }
}
