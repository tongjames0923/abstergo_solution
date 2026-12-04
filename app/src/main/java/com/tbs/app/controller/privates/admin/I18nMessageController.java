package com.tbs.app.controller.privates.admin;

import com.tbs.app.service.view.I18nService;
import com.tbs.app.web.AbstractCrudController;
import com.tbs.common.data.PageVO;
import com.tbs.knife4j.annotation.AjaxResponseType;
import com.tbs.shared.pojo.criteria.CommonI18nCriteria;
import com.tbs.shared.pojo.entity.SystemI18nMessageEntity;
import com.tbs.web.result.AjaxResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 国际化消息管理接口
 * <p>
 * 仅登录用户可访问的私有 CRUD 接口，不额外配置权限码。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@RestController
@RequestMapping("private/admin/i18n/message")
@Tag(name = "国际化消息管理接口", description = "系统国际化消息的增删改查接口")
public class I18nMessageController extends AbstractCrudController<SystemI18nMessageEntity, Long, CommonI18nCriteria> {

    @Resource
    private I18nService i18nService;

    @Override
    public I18nService getService() {
        return i18nService;
    }

    /**
     * 根据ID获取消息详情
     *
     * @param id 消息ID
     * @return 消息详情
     */
    @Override
    @GetMapping("get/{id}")
    @AjaxResponseType(SystemI18nMessageEntity.class)
    @Operation(summary = "获取消息详情", description = "根据ID获取国际化消息详情")
    @ApiResponse(responseCode = "200", description = "成功获取消息详情",
        content = @Content(mediaType = "application/json", schema = @Schema(implementation = AjaxResult.class)))
    @PreAuthorize("@preAuthUtils.accountActived")
    public AjaxResult get(@Parameter(name = "id", description = "消息ID", required = true) @PathVariable Long id) {
        return super.get(id);
    }

    /**
     * 保存消息（新建或编辑）
     *
     * @param entity 消息实体
     * @return 保存后的消息实体
     */
    @Override
    @PostMapping("save")
    @AjaxResponseType(SystemI18nMessageEntity.class)
    @Operation(summary = "保存消息", description = "新建或编辑国际化消息")
    @ApiResponse(responseCode = "200", description = "成功保存消息",
        content = @Content(mediaType = "application/json", schema = @Schema(implementation = AjaxResult.class)))
    @PreAuthorize("@preAuthUtils.accountActived")
    public AjaxResult save(@Parameter(name = "entity", description = "消息实体",
        required = true) @RequestBody SystemI18nMessageEntity entity) {
        return super.save(entity);
    }

    /**
     * 逻辑删除消息
     *
     * @param id 消息ID
     * @return 删除结果
     */
    @Override
    @PostMapping("delete/{id}")
    @AjaxResponseType(void.class)
    @Operation(summary = "删除消息", description = "根据ID逻辑删除国际化消息")
    @ApiResponse(responseCode = "200", description = "成功删除消息",
        content = @Content(mediaType = "application/json", schema = @Schema(implementation = AjaxResult.class)))
    @PreAuthorize("@preAuthUtils.accountActived")
    public AjaxResult delete(@Parameter(name = "id", description = "消息ID", required = true) @PathVariable Long id) {
        return super.delete(id);
    }

    /**
     * 分页查询消息列表
     *
     * @param criteria 查询条件
     * @param pageNum  页码
     * @param pageSize 每页大小
     * @return 消息分页列表
     */
    @Override
    @PostMapping("query")
    @AjaxResponseType(value = PageVO.class, genericArgs = {SystemI18nMessageEntity.class})
    @Operation(summary = "查询消息列表", description = "分页查询国际化消息列表")
    @ApiResponse(responseCode = "200", description = "成功查询消息列表",
        content = @Content(mediaType = "application/json", schema = @Schema(implementation = AjaxResult.class)))
    @PreAuthorize("@preAuthUtils.accountActived")
    public AjaxResult query(@Parameter(name = "criteria", description = "查询条件") @RequestBody(
            required = false) CommonI18nCriteria criteria,
        @Parameter(name = "pageNum", description = "页码") @RequestParam(required = false,
            defaultValue = "1") Long pageNum,
        @Parameter(name = "pageSize", description = "每页大小") @RequestParam(required = false,
            defaultValue = "10") Long pageSize) {
        return super.query(criteria == null ? new CommonI18nCriteria() : criteria, pageNum, pageSize);
    }

    /**
     * 手动刷新国际化消息缓存
     *
     * @return 刷新结果
     */
    @PostMapping("refresh")
    @AjaxResponseType(void.class)
    @Operation(summary = "刷新消息缓存", description = "从数据库全量重载国际化消息内存快照")
    @ApiResponse(responseCode = "200", description = "成功刷新消息缓存",
        content = @Content(mediaType = "application/json", schema = @Schema(implementation = AjaxResult.class)))
    @PreAuthorize("@preAuthUtils.accountActived")
    public AjaxResult refresh() {
        i18nService.refreshCache();
        return successResult();
    }

    /**
     * 获取业务名称
     *
     * @return 业务名称
     */
    @Override
    public String getBusinessName() {
        return "国际化消息管理";
    }
}
