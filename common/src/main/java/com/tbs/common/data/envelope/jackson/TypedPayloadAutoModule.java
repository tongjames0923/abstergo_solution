package com.tbs.common.data.envelope.jackson;

import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.DeserializationConfig;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.deser.BeanDeserializerBuilder;
import com.fasterxml.jackson.databind.deser.BeanDeserializerModifier;
import com.fasterxml.jackson.databind.deser.SettableBeanProperty;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.BeanPropertyWriter;
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier;
import com.tbs.common.data.envelope.ITypedPayloadPolicy;
import com.tbs.common.data.envelope.NoTypedPayload;
import com.tbs.common.data.envelope.TypedPayloadEnvelope;
import com.tbs.common.data.envelope.TypedPayloadUtils;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 自动类型化载荷信封 Jackson 模块
 * <p>
 * 挂载在内部序列化 profile 的独立 ObjectMapper 上：按策略为所有非 final 类型属性自动套用
 * {@link TypedPayloadEnvelope} 信封；标注 {@link NoTypedPayload} 的类型或字段不处理；
 * 读取侧兼容信封与旧普通 JSON 数据，并具备 Map 兜底能力。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public class TypedPayloadAutoModule extends SimpleModule {

    private static final long serialVersionUID = 1L;

    /**
     * 构建自动信封模块并注册序列化/反序列化修饰器
     */
    public TypedPayloadAutoModule() {
        super("TypedPayloadAutoModule");
        setSerializerModifier(new BeanSerializerModifier() {
            @Override
            public List<BeanPropertyWriter> changeProperties(SerializationConfig config, BeanDescription beanDesc,
                List<BeanPropertyWriter> beanProperties) {
                return changeSerializerProperties(beanDesc, beanProperties);
            }
        });
        setDeserializerModifier(new BeanDeserializerModifier() {
            @Override
            public BeanDeserializerBuilder updateBuilder(DeserializationConfig config, BeanDescription beanDesc,
                BeanDeserializerBuilder builder) {
                return updateDeserializerBuilder(beanDesc, builder);
            }
        });
    }

    /**
     * 初始化序列化属性修饰：非 final 类型属性自动使用信封序列化器
     *
     * @param beanDesc      类描述
     * @param beanProperties 属性列表
     * @return 处理后的属性列表
     */
    private List<BeanPropertyWriter> changeSerializerProperties(BeanDescription beanDesc,
        List<BeanPropertyWriter> beanProperties) {
        Class<?> beanClass = beanDesc.getBeanClass();
        if (beanClass == TypedPayloadEnvelope.class) {
            for (BeanPropertyWriter writer : beanProperties) {
                if (TypedPayloadEnvelope.PAYLOAD_KEY.equals(writer.getName()) && !writer.hasSerializer()) {
                    writer.assignSerializer(new EnvelopePayloadSerializer());
                }
            }
            return beanProperties;
        }
        ITypedPayloadPolicy policy = TypedPayloadUtils.getPolicy();
        if (policy.isExcludedType(beanClass)) {
            return beanProperties;
        }
        for (BeanPropertyWriter writer : beanProperties) {
            if (writer.hasSerializer()) {
                continue;
            }
            if (isExcludedMember(writer.getAnnotation(NoTypedPayload.class), writer.getMember())) {
                continue;
            }
            if (!policy.shouldEnvelope(writer.getType().getRawClass())) {
                continue;
            }
            writer.assignSerializer(new TypedPayloadSerializer());
        }
        return beanProperties;
    }

    /**
     * 初始化反序列化属性修饰：非 final / 显式标记属性使用信封反序列化器
     *
     * @param beanDesc 类描述
     * @param builder  反序列化构建器
     * @return 构建器
     */
    private BeanDeserializerBuilder updateDeserializerBuilder(BeanDescription beanDesc,
        BeanDeserializerBuilder builder) {
        Class<?> beanClass = beanDesc.getBeanClass();
        if (beanClass == TypedPayloadEnvelope.class) {
            return builder;
        }
        ITypedPayloadPolicy policy = TypedPayloadUtils.getPolicy();
        if (policy.isExcludedType(beanClass)) {
            return builder;
        }
        List<SettableBeanProperty> properties = new ArrayList<>();
        Iterator<SettableBeanProperty> iterator = builder.getProperties();
        while (iterator.hasNext()) {
            properties.add(iterator.next());
        }
        for (SettableBeanProperty property : properties) {
            if (isExcludedMember(property.getAnnotation(NoTypedPayload.class), property.getMember())) {
                continue;
            }
            boolean explicit = property.getAnnotation(TypedPayload.class) != null
                || property.getMember() != null && property.getMember().hasAnnotation(TypedPayload.class);
            if (explicit || policy.shouldEnvelope(property.getType().getRawClass())) {
                builder.addOrReplaceProperty(property.withValueDeserializer(new TypedPayloadDeserializer(property.getType())),
                    true);
            }
        }
        return builder;
    }

    /**
     * 判断属性是否被排除
     *
     * @param annotation 属性注解
     * @param member     属性成员
     * @return 被排除返回 {@code true}
     */
    private boolean isExcludedMember(NoTypedPayload annotation,
        com.fasterxml.jackson.databind.introspect.AnnotatedMember member) {
        return annotation != null || (member != null && member.hasAnnotation(NoTypedPayload.class));
    }
}
