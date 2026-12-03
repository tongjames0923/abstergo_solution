package com.tbs.app.controller.privates;

import com.tbs.app.constant.FileProcessI18nConstant;
import com.tbs.app.data.TableDataHandlerRegistry;
import com.tbs.app.vo.HandlerOptionVO;
import com.tbs.app.vo.HandlerValidateVO;
import com.tbs.common.constant.CommonI18nConstant;
import com.tbs.common.data.ITableDataHandler;
import com.tbs.common.data.impl.CsvTableDataAdapter;
import com.tbs.common.data.structs.TableData;
import com.tbs.common.error.AssertUtil;
import com.tbs.common.error.ErrorLevelEnum;
import com.tbs.common.provider.vo.InstanceProxy;
import com.tbs.common.util.base.StrUtil;
import com.tbs.knife4j.annotation.AjaxResponseType;
import com.tbs.logging.annotation.NoLog;
import com.tbs.web.BaseController;
import com.tbs.web.result.AjaxResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 数据处理控制器
 * <p>
 * 提供 CSV 文件上传、解析与处理能力。解析后的 {@link TableData} 交由 {@link ITableDataHandler} 处理，并返回结构化 JSON 响应。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Slf4j
@Tag(name = "数据处理")
@RestController
@RequestMapping("/private/data")
public class PrivateDataHandleController extends BaseController {

    /**
     * 处理器选择层（按业务 ID 从容器内全部实现中选实例）
     */
    @Resource
    private TableDataHandlerRegistry handlerRegistry;

    /**
     * CSV 适配器
     */
    @Resource
    private CsvTableDataAdapter csvAdapter;

    /**
     * 获取处理器选项列表
     * <p>
     * 返回注册中心内全部 {@link ITableDataHandler} 选项（本地 Bean 与 Dubbo 远程实例），供前端下拉选择。
     * </p>
     *
     * @return 处理器选项列表
     */
    @NoLog
    @AjaxResponseType(value = List.class, genericArgs = {HandlerOptionVO.class})
    @PreAuthorize("@preAuthUtils.accountActived")
    @Operation(summary = "获取处理器选项列表", description = "返回全部可用的数据处理器选项列表")
    @ApiResponse(responseCode = "200", description = "处理器选项列表")
    @GetMapping("/handler/list")
    public AjaxResult listHandlers() {
        List<HandlerOptionVO> options =
            handlerRegistry.getAllHandlers().stream().map(InstanceProxy::getInstance).map(ITableDataHandler.class::cast)
                .map(handler -> new HandlerOptionVO(handler.getId(), handler.getName())).collect(Collectors.toList());
        return successResult(options);
    }

    /**
     * 校验处理器ID有效性
     * <p>
     * 用于前端"可选可输入"模式下校验自定义输入的 handlerId： 经处理器选择层按 ID 查找，返回可用性与命中来源。
     * </p>
     *
     * @param handlerId 处理器ID
     * @return 校验结果（available + source）
     */
    @NoLog
    @AjaxResponseType(HandlerValidateVO.class)
    @PreAuthorize("@preAuthUtils.accountActived")
    @Operation(summary = "校验处理器ID有效性",
        description = "校验自定义输入的处理器ID是否可用，返回可用性与命中来源（spring 本地 / dubbo 远程）")
    @ApiResponse(responseCode = "200", description = "校验结果")
    @GetMapping("/handler/validate/{handlerId}")
    public AjaxResult validateHandler(
        @Parameter(name = "handlerId", description = "处理器ID", required = true) @PathVariable String handlerId) {

        AssertUtil.isTrue(StrUtil.isEmpty(handlerId)).errorLevel(ErrorLevelEnum.USER_INPUT_ERROR)
            .i18n(FileProcessI18nConstant.DATA_HANDLE_HANDLER_ID_EMPTY).throwIt();

        String source = handlerRegistry.getHandlerSource(handlerId);
        return successResult(new HandlerValidateVO(source != null, source));
    }

    /**
     * CSV 文件上传与解析
     * <p>
     * 接收 CSV 文件，通过 {@link CsvTableDataAdapter} 解析为 {@link TableData}， 交由 {@code handlerId} 指定的
     * {@link ITableDataHandler} 处理后返回结构化数据。
     * </p>
     *
     * @param handlerId 数据处理器ID
     * @param file      CSV 文件
     * @return 解析后的表格数据
     */
    @NoLog
    @AjaxResponseType(TableData.class)
    @PreAuthorize("@preAuthUtils.accountActived")
    @Operation(summary = "CSV文件上传解析", description = "上传CSV文件，解析为表格数据并交由指定处理器处理")
    @ApiResponse(responseCode = "200", description = "解析后的表格数据")
    @PostMapping("/handle/csv/{handlerId}")
    public AjaxResult handleCsv(
        @Parameter(name = "handlerId", description = "数据处理器ID", required = true) @PathVariable String handlerId,
        @Parameter(name = "file", description = "CSV文件", required = true) @RequestParam("file") MultipartFile file) {

        AssertUtil.isTrue(file == null || file.isEmpty()).errorLevel(ErrorLevelEnum.USER_INPUT_ERROR)
            .i18n(FileProcessI18nConstant.DATA_HANDLE_FILE_EMPTY).throwIt();

        AssertUtil.isTrue(StrUtil.isEmpty(handlerId)).errorLevel(ErrorLevelEnum.USER_INPUT_ERROR)
            .i18n(FileProcessI18nConstant.DATA_HANDLE_HANDLER_ID_EMPTY).throwIt();

        ITableDataHandler handler = handlerRegistry.getHandler(handlerId);
        AssertUtil.isTrue(handler == null).errorLevel(ErrorLevelEnum.USER_INPUT_ERROR)
            .i18n(FileProcessI18nConstant.DATA_HANDLE_HANDLER_NOT_FOUND, handlerId).throwIt();

        try {
            TableData tableData = csvAdapter.adapt(file.getInputStream());
            handler.handle(tableData);
            return successResult(tableData);
        } catch (IOException e) {
            AssertUtil.isTrue(true).errorLevel(ErrorLevelEnum.SYSTEM_ERROR)
                .i18n(CommonI18nConstant.TABLE_ADAPTER_CSV_PARSE_FAILED).cause(e).throwIt();
        }
        return errorResult(null);
    }

    /**
     * 下载指定处理器的导入示例模板
     *
     * @param handlerId 数据处理器ID
     * @param response  HTTP响应
     */
    @NoLog
    @AjaxResponseType(void.class)
    @PreAuthorize("@preAuthUtils.accountActived")
    @Operation(summary = "下载导入示例模板", description = "下载指定数据处理器提供的 CSV 示例模板")
    @ApiResponse(responseCode = "200", description = "CSV 示例模板文件")
    @GetMapping("/handler/template/{handlerId}")
    public void downloadTemplate(
        @Parameter(name = "handlerId", description = "数据处理器ID", required = true) @PathVariable String handlerId,
        HttpServletResponse response) {

        AssertUtil.isTrue(StrUtil.isEmpty(handlerId)).errorLevel(ErrorLevelEnum.USER_INPUT_ERROR)
            .i18n(FileProcessI18nConstant.DATA_HANDLE_HANDLER_ID_EMPTY).throwIt();

        ITableDataHandler handler = handlerRegistry.getHandler(handlerId);
        AssertUtil.isTrue(handler == null).errorLevel(ErrorLevelEnum.USER_INPUT_ERROR)
            .i18n(FileProcessI18nConstant.DATA_HANDLE_HANDLER_NOT_FOUND, handlerId).throwIt();

        TableData template = handler.getTemplate();
        AssertUtil.isTrue(template == null).errorLevel(ErrorLevelEnum.USER_INPUT_ERROR)
            .i18n(FileProcessI18nConstant.DATA_HANDLE_TEMPLATE_NOT_FOUND, handlerId).throwIt();

        byte[] bytes = csvAdapter.write(template);
        String fileName = URLEncoder.encode(handlerId + "-template.csv", StandardCharsets.UTF_8).replace("+", "%20");
        response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Content-Disposition", "attachment;filename=" + fileName);
        response.setContentLength(bytes.length);
        try (OutputStream out = response.getOutputStream()) {
            out.write(bytes);
        } catch (IOException e) {
            AssertUtil.isTrue(true).errorLevel(ErrorLevelEnum.SYSTEM_ERROR)
                .i18n(CommonI18nConstant.TABLE_ADAPTER_WRITE_FAILED).cause(e).throwIt();
        }
    }

    /**
     * 获取当前控制器的业务名称
     *
     * @return 业务名称，用于日志/审计标识
     */
    @Override
    public String getBusinessName() {
        return "数据处理操作";
    }
}
