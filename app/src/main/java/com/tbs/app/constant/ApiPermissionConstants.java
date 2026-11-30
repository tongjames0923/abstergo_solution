package com.tbs.app.constant;

/**
 * API 权限码常量
 * <p>
 * 集中管理 Controller 层 {@code @PreAuthorize} 使用的 API 权限码，禁止在注解中硬编码权限码字符串。
 * 常量取值须与权限管理功能中登记的 API 权限（type=3）保持一致。
 * </p>
 *
 * @author abstergo
 */
public final class ApiPermissionConstants {

    private ApiPermissionConstants() {
    }

    /**
     * 账号激活状态变更权限
     */
    public static final String ACCOUNT_ACTIVE = "API.ACTIVE.ACCOUNT";

    /**
     * 部门查询权限
     */
    public static final String DEPT_QUERY = "API.QUERY.DEPT";

    /**
     * 部门保存权限
     */
    public static final String DEPT_SAVE = "API.SAVE.DEPT";

    /**
     * 登录操作权限
     */
    public static final String LOGIN_OPERATE = "API.OPERATE.LOGIN";

    /**
     * 登录信息查询权限
     */
    public static final String LOGIN_QUERY = "API.QUERY.LOGIN";

    /**
     * 角色组删除权限
     */
    public static final String ROLE_GROUP_DELETE = "API.DELETE.ROLEGROUP";

    /**
     * 角色组查询权限
     */
    public static final String ROLE_GROUP_QUERY = "API.QUERY.ROLEGROUP";

    /**
     * 角色组保存权限
     */
    public static final String ROLE_GROUP_SAVE = "API.SAVE.ROLEGROUP";

    /**
     * 角色组内用户查询权限
     */
    public static final String ROLE_GROUP_USER_QUERY = "API.QUERY.ROLEGROUP.USER";

    /**
     * 角色列表查询权限
     */
    public static final String ROLES_QUERY = "API.QUERY.ROLES";

    /**
     * 用户查询权限
     */
    public static final String USER_QUERY = "API.QUERY.USER";

    /**
     * 用户保存权限
     */
    public static final String USER_SAVE = "API.SAVE.USER";

    /**
     * 操作日志刷写权限
     */
    public static final String DEV_LOG_FLUSH = "API.DEV.LOG.FLUSH";

    /**
     * 操作日志查询权限
     */
    public static final String DEV_LOG_QUERY = "API.DEV.LOG.QUERY";

    /**
     * 应用版本删除权限
     */
    public static final String VERSION_DELETE = "API.DEV.VERSION.DELETE";

    /**
     * 应用版本查询权限
     */
    public static final String VERSION_QUERY = "API.DEV.VERSION.QUERY";

    /**
     * 应用版本保存权限
     */
    public static final String VERSION_SAVE = "API.DEV.VERSION.SAVE";

    /**
     * 应用安装包删除权限
     */
    public static final String VERSION_PACKAGE_DELETE = "API.DEV.VERSION.PACKAGE.DELETE";

    /**
     * 应用安装包查询权限
     */
    public static final String VERSION_PACKAGE_QUERY = "API.DEV.VERSION.PACKAGE.QUERY";

    /**
     * 应用安装包保存权限
     */
    public static final String VERSION_PACKAGE_SAVE = "API.DEV.VERSION.PACKAGE.SAVE";

    /**
     * 版本兼容策略删除权限
     */
    public static final String VERSION_POLICY_DELETE = "API.DEV.VERSION.POLICY.DELETE";

    /**
     * 版本兼容策略查询权限
     */
    public static final String VERSION_POLICY_QUERY = "API.DEV.VERSION.POLICY.QUERY";

    /**
     * 版本兼容策略保存权限
     */
    public static final String VERSION_POLICY_SAVE = "API.DEV.VERSION.POLICY.SAVE";

    /**
     * 条件规则删除权限
     */
    public static final String CONDITION_RULE_DELETE = "API.DEV.CONDITION.RULE.DELETE";

    /**
     * 条件规则查询权限
     */
    public static final String CONDITION_RULE_QUERY = "API.DEV.CONDITION.RULE.QUERY";

    /**
     * 条件规则保存权限
     */
    public static final String CONDITION_RULE_SAVE = "API.DEV.CONDITION.RULE.SAVE";

    /**
     * 事件动作删除权限
     */
    public static final String EVENT_ACTION_DELETE = "API.DEV.EVENT.ACTION.DELETE";

    /**
     * 事件动作查询权限
     */
    public static final String EVENT_ACTION_QUERY = "API.DEV.EVENT.ACTION.QUERY";

    /**
     * 事件动作保存权限
     */
    public static final String EVENT_ACTION_SAVE = "API.DEV.EVENT.ACTION.SAVE";

    /**
     * 事件订阅删除权限
     */
    public static final String EVENT_SUBSCRIPTION_DELETE = "API.DEV.EVENT.SUBSCRIPTION.DELETE";

    /**
     * 事件订阅查询权限
     */
    public static final String EVENT_SUBSCRIPTION_QUERY = "API.DEV.EVENT.SUBSCRIPTION.QUERY";

    /**
     * 事件订阅保存权限
     */
    public static final String EVENT_SUBSCRIPTION_SAVE = "API.DEV.EVENT.SUBSCRIPTION.SAVE";
}
