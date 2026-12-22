package com.tbs.rabbitmq.config;

import com.tbs.common.data.ITransformer;
import com.tbs.common.error.AssertUtil;
import com.tbs.mq.v2.core.IMqMessagePayloadConverter;
import com.tbs.mq.v2.core.IMqRecorder;
import com.tbs.mq.v2.core.IMqRecorderRegistry;
import com.tbs.mq.v2.core.MqPayloadConverterRegistry;
import com.tbs.mq.v2.core.impl.SimpleMqRecorderRegistry;
import com.tbs.mq.v2.impl.JdkMqPayloadConverter;
import com.tbs.mq.v2.impl.JsonMqPayloadConverter;
import com.tbs.mq.v2.producer.IMqMessageProducer;
import com.tbs.rabbitmq.v2.RabbitMqMessageProducer;
import com.tbs.rabbitmq.v2.RecordingMqMessageProducer;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * RabbitMQ v2 生产段组件装配
 * <p>
 * 为 v2 记录驱动模型的生产/序列化链路提供厂商侧默认实现，全部允许被使用方覆盖：
 * <ul>
 *     <li>{@link JsonMqPayloadConverter} — 默认负载转换器（格式 json，委托公共 ITransformer）；</li>
 *     <li>{@link JdkMqPayloadConverter} — 存量消息兼容转换器（格式 jdk）；</li>
 *     <li>{@link MqPayloadConverterRegistry} — 按 payloadFormat 路由收发两端共用；</li>
 *     <li>{@link RabbitMqMessageProducer} — 信封到厂商消息的 v2 发送实现；</li>
 *     <li>{@link RecordingMqMessageProducer} — 发送记录装饰器，建档后投递并按结果推进发送状态；</li>
 *     <li>{@link SimpleMqRecorderRegistry} — 记录器注册中心，供消费上下文按上下文ID解析记录器。</li>
 * </ul>
 * 与 v1 的 {@code RabbitMqSupportConfig}（统一 IMqProducer / 重投递）分置，互不影响。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
@Configuration
public class RabbitMqV2SupportConfig {

    /**
     * 默认 JSON 负载转换器，委托公共统一序列化入口
     *
     * @param transformer 公共统一序列化入口
     * @return 格式为 json 的负载转换器
     */
    @Bean
    @ConditionalOnMissingBean(name = "jsonMqPayloadConverter")
    public IMqMessagePayloadConverter jsonMqPayloadConverter(
        @Qualifier("jsonTransformer") ITransformer<Object> transformer) {
        return new JsonMqPayloadConverter(transformer);
    }

    /**
     * 存量 JDK 序列化负载转换器，用于兼容旧消息
     *
     * @return 格式为 jdk 的负载转换器
     */
    @Bean
    @ConditionalOnMissingBean(name = "jdkMqPayloadConverter")
    public IMqMessagePayloadConverter jdkMqPayloadConverter() {
        return new JdkMqPayloadConverter();
    }

    /**
     * 负载转换器注册表：汇集容器内全部转换器，按 payloadFormat 路由
     *
     * @param converters 容器内的全部负载转换器
     * @return 转换器注册表
     */
    @Bean
    @ConditionalOnMissingBean(MqPayloadConverterRegistry.class)
    public MqPayloadConverterRegistry mqPayloadConverterRegistry(List<IMqMessagePayloadConverter> converters) {
        return new MqPayloadConverterRegistry(converters);
    }

    /**
     * 消息记录器注册中心：以 {@code @Bean} 显式装配，避免组件扫描期条件求值不确定导致漏注册
     *
     * @return 注册中心，使用方可提供同名 Bean 覆盖
     */
    @Bean
    @ConditionalOnMissingBean(IMqRecorderRegistry.class)
    public IMqRecorderRegistry mqRecorderRegistry() {
        return new SimpleMqRecorderRegistry();
    }

    /**
     * v2 消息发送实现：厂商生产者外包发送记录装饰器，容器内须存在唯一 IMqRecorder Bean，缺失即启动失败
     *
     * @param rabbitTemplate    RabbitMQ 发送模板
     * @param converterRegistry 负载转换器注册表
     * @param recorderProvider  容器内记录器提供者
     * @return v2 消息发送器
     */
    @Bean
    @ConditionalOnMissingBean(IMqMessageProducer.class)
    public IMqMessageProducer mqMessageProducer(RabbitTemplate rabbitTemplate,
        MqPayloadConverterRegistry converterRegistry, ObjectProvider<IMqRecorder> recorderProvider) {
        IMqRecorder recorder = recorderProvider.getIfAvailable();
        AssertUtil.isTrueSystemError(recorder == null).i18n("mq.v2.send.recorder.required").throwIt();
        return new RecordingMqMessageProducer(new RabbitMqMessageProducer(rabbitTemplate, converterRegistry), recorder);
    }
}
