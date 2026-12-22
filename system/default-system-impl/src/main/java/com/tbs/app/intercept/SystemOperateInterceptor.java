package com.tbs.app.intercept;

import com.tbs.common.FeatureManager;
import com.tbs.common.data.ValueWrapper;
import com.tbs.common.error.ErrorLevelEnum;
import com.tbs.common.error.IExceptionLevel;
import com.tbs.common.util.base.BeanUtil;
import com.tbs.common.util.base.JsonUtils;
import com.tbs.logging.annotation.NoLog;
import com.tbs.logging.core.ILogRecorder;
import com.tbs.logging.core.ILoggingContextApplier;
import com.tbs.logging.core.ILoggingContextResolver;
import com.tbs.logging.form.LoggingRecordForm;
import com.tbs.shared.pojo.entity.SystemOperateRecordEntity;
import com.tbs.web.BaseController;
import com.tbs.web.context.intercept.IApiInvokeInterceptor;
import jakarta.annotation.Resource;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 系统操作拦截器实现类
 * <p>
 * 该类实现了IApiInvokeInterceptor接口，用于拦截和记录系统API调用的操作信息。 在方法调用前创建操作记录，在方法调用后或异常时更新操作结果、执行时间和错误信息，
 * 实现对系统操作的完整审计跟踪。主要记录操作类型、操作IP、请求方法、请求URL、 操作时间、操作内容、操作用户、参数信息、执行结果和耗时等信息。
 *
 * @author abstergo
 * @see IApiInvokeInterceptor API调用拦截器接口
 * @see SystemOperateRecordEntity 系统操作记录实体类
 * @see ApiInvokeContext API调用上下文类
 */
@Slf4j
public class SystemOperateInterceptor implements IApiInvokeInterceptor {

    @Resource
    ILogRecorder systemOperateLog;

    /**
     * 拦截器是否支持当前API调用
     * <p>
     * 根据API调用上下文信息判断拦截器是否需要处理该调用，返回true则表示支持并执行拦截逻辑，返回false则表示不支持并跳过拦截。
     *
     * @param context API调用上下文，包含目标对象、方法和参数等信息，可能为null
     * @return boolean 拦截器是否支持当前API调用，true表示支持，false表示不支持
     * @see ApiInvokeContext API调用上下文类
     */
    @Override
    public boolean supports(ApiInvokeContext context) {
        if (context == null) {
            log.warn("context is null");
            return false;
        }
        if (context.getMethod() == null) {
            log.warn("context.getMethod() is null");
            return false;
        }
        if (context.getTarget() == null) {
            log.warn("context.getTarget() is null");
            return false;
        }

        boolean mt = context.getMethod().isAnnotationPresent(NoLog.class);
        boolean ty = context.getTarget().getClass().isAnnotationPresent(NoLog.class);
        log.debug("method has no log: {}, class has no log: {}", mt, ty);
        boolean r = !(mt || ty);
        log.debug("system operate interceptor support: {}", r);
        return r;
    }

    /**
     * 系统操作上下文类
     * <p>
     * 扩展自ApiInvokeContext，增加了系统操作记录实体，用于存储和传递操作相关信息。
     *
     * @see ApiInvokeContext API调用上下文类
     * @see SystemOperateRecordEntity 系统操作记录实体类
     * @see Data Lombok数据注解
     */
    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class SystemOperContext extends ApiInvokeContext {
        /**
         * 系统操作记录实体
         * <p>
         * 存储当前操作的详细信息，包括操作类型、操作IP、请求方法、请求URL、操作时间、 操作内容、操作用户、参数信息、执行结果、异常信息和耗时等。
         *
         * @see SystemOperateRecordEntity 系统操作记录实体类
         */
        private LoggingRecordForm operateRecord;
    }

    /**
     * 日志上下文解析门面
     * <p>
     * 获取当前链路的日志上下文快照（链路追踪ID、操作用户、IP、请求URL与方法等
     * 环境维度信息），见 {@link ILoggingContextResolver}。
     */
    @Resource
    private ILoggingContextResolver loggingContextResolver;

    /**
     * 日志上下文回填器
     * <p>
     * 将上下文快照中的环境维度信息回填到日志表单，见 {@link ILoggingContextApplier}。
     */
    @Resource
    private ILoggingContextApplier loggingContextApplier;

    @Resource
    private FeatureManager featureManager;

    /**
     * 脱敏拦截参数
     * <p>
     * 文件、Servlet请求响应与流对象无法安全序列化（会抛异常或写入巨量二进制），
     * 统一降级为可读摘要后记录；其余参数原样保留，保证既有接口日志不受影响
     * </p>
     *
     * @param args 原始方法参数
     * @return 可安全序列化的参数数组
     */
    private Object[] sanitizeArgs(Object[] args) {
        if (args == null) {
            return null;
        }
        Object[] sanitized = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            Object arg = args[i];
            if (arg instanceof MultipartFile) {
                MultipartFile file = (MultipartFile)arg;
                Map<String, Object> summary = new LinkedHashMap<>(4);
                summary.put("fileName", file.getOriginalFilename());
                summary.put("size", file.getSize());
                summary.put("contentType", file.getContentType());
                sanitized[i] = summary;
            } else if (arg instanceof ServletRequest || arg instanceof ServletResponse) {
                sanitized[i] = "[servlet]";
            } else if (arg instanceof InputStream || arg instanceof OutputStream || arg instanceof byte[]) {
                sanitized[i] = "[binary]";
            } else {
                sanitized[i] = arg;
            }
        }
        return sanitized;
    }

    /**
     * 方法调用前拦截处理
     * <p>
     * 在目标方法被调用之前执行，创建系统操作记录并填充相关信息，包括操作类型、操作IP、 请求方法、请求URL、操作时间、操作内容、操作用户和参数信息等。
     *
     * @param context API调用上下文，包含目标对象、方法和参数等信息，可能为null
     * @return 包含操作记录的系统操作上下文，如果输入上下文为null则返回null
     * @see ApiInvokeContext API调用上下文类
     * @see SystemOperContext 系统操作上下文类
     * @see SystemOperateRecordEntity 系统操作记录实体类
     * @see BaseController 基础控制器类
     * @see ILoggingContextResolver 日志上下文解析门面
     * @see JSON JSON处理工具类
     * @see BeanUtil Bean工具类
     */
    @Override
    public ApiInvokeContext beforeInvoke(ApiInvokeContext context) {
        if (context == null) {
            return null;
        }
        SystemOperContext operateContext = new SystemOperContext();
        BeanUtil.copyProperties(context, operateContext, true);
        BaseController baseController = context.getTarget();
        LoggingRecordForm record = new LoggingRecordForm();
        record.setOperateType(context.getTarget().getClass().getTypeName() + "." + context.getMethod().getName());
        record.setOperateTime(new Date());
        record.setOperateDesc(baseController.getBusinessName());
        record.setOperateParam(JsonUtils.toJSONString(sanitizeArgs(context.getArgs())));
        // 环境维度信息（链路追踪ID、操作用户、IP、请求URL与方法）经上下文链路统一回填
        loggingContextApplier.apply(loggingContextResolver.resolveCurrent(), record);
        operateContext.setOperateRecord(record);
        return operateContext;
    }

    /**
     * 方法调用后拦截处理
     * <p>
     * 在目标方法成功执行完成后调用，更新操作记录中的执行结果和耗时信息。 计算方法执行时间，并将执行结果转换为JSON格式存储。
     *
     * @param context API调用上下文，包含操作记录等信息，可能为null
     * @param result  方法执行后的返回结果包装器，不能为null
     * @see ApiInvokeContext API调用上下文类
     * @see SystemOperContext 系统操作上下文类
     * @see ValueWrapper 值包装类
     * @see SystemOperateRecordEntity 系统操作记录实体类
     * @see JSON JSON处理工具类
     */
    @Override
    public void afterInvoke(ApiInvokeContext context, ValueWrapper<Object> result) {
        if (context == null) {
            return;
        }

        if (context instanceof SystemOperContext) {
            SystemOperContext operateContext = (SystemOperContext)context;
            operateContext.getOperateRecord().setOperateFinishTime(new Date());
            result.get().ifPresent(val -> operateContext.getOperateRecord().setOperateResult(JsonUtils.toJSONString(val)));
            try {
                systemOperateLog.record(operateContext.getOperateRecord());
            } catch (Throwable e) {
                log.error("record log error", e);
            }
        }

    }

    /**
     * 异常处理拦截
     * <p>
     * 在目标方法执行过程中发生异常时调用，更新操作记录中的执行时间和异常信息。 计算方法执行时间，并将异常信息转换为JSON格式存储。
     *
     * @param context API调用上下文，包含操作记录等信息，可能为null
     * @param e       方法执行过程中抛出的异常，不能为null
     * @see ApiInvokeContext API调用上下文类
     * @see SystemOperContext 系统操作上下文类
     * @see SystemOperateRecordEntity 系统操作记录实体类
     * @see JSON JSON处理工具类
     */
    @Override
    public void onException(ApiInvokeContext context, Throwable e) {
        if (context == null) {
            return;
        }

        if (context instanceof SystemOperContext) {
            SystemOperContext operateContext = (SystemOperContext)context;
            operateContext.getOperateRecord().setOperateFinishTime(new Date());
            var baos = new ByteArrayOutputStream();
            e.printStackTrace(new PrintStream(baos));

            operateContext.getOperateRecord()
                .setErrorMessage(String.format("%s:%s", e.getClass().getName(), new String(baos.toByteArray())));
            if (e instanceof IExceptionLevel) {
                operateContext.getOperateRecord().setErrorCode(((IExceptionLevel)e).getLevel().getCode());
            } else {
                operateContext.getOperateRecord().setErrorCode(ErrorLevelEnum.SYSTEM_ERROR.getCode());
            }

            try {
                systemOperateLog.record(operateContext.getOperateRecord());
            } catch (Throwable ex) {
                log.error("record log error", ex);
            }
        }
    }
}
