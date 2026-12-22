package com.tbs.broadcast.event.impl;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.tbs.broadcast.event.IEvent;
import com.tbs.common.data.ITransformer;
import com.tbs.common.error.AssertUtil;
import com.tbs.common.util.base.JsonUtils;
import com.tbs.common.util.base.StrUtil;
import com.tbs.common.util.framework.SpringUtil;
import lombok.extern.slf4j.Slf4j;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * 默认事件实现类
 * <p>
 * 该类是IEvent接口的基本实现，提供了事件的基本属性如事件ID、事件名称、事件数据、 事件优先级等的完整实现。支持事件数据的序列化和反序列化操作，方便事件在网络中传输或持久化存储。
 * </p>
 *
 * @author abstergo
 */
@Slf4j
@JsonAutoDetect(fieldVisibility = JsonAutoDetect.Visibility.ANY, getterVisibility = JsonAutoDetect.Visibility.NONE,
    isGetterVisibility = JsonAutoDetect.Visibility.NONE, setterVisibility = JsonAutoDetect.Visibility.NONE)
public class SimpleEvent implements IEvent {
    private static final long serialVersionUID = 1L;

    /**
     * 事件名称
     */
    private String eventName;

    /**
     * 事件数据（字节数组形式）
     */
    private byte[] eventData;

    /**
     * 事件数据的类名（用于反序列化时确定数据类型）
     */
    private String eventDataClass;

    /**
     * 事件优先级，默认为0；数值越小越先被分发，同优先级按入队先后（FIFO）
     */
    private int eventPriority = 0;

    /**
     * 事件唯一标识符
     */
    private String eventId;

    @Override
    public String getEventId() {
        return eventId;
    }

    @Override
    public String getEventName() {
        return eventName;
    }

    /**
     * 构造函数
     *
     * @param eventId   事件唯一标识符，不能为null
     * @param eventName 事件名称，不能为null
     */
    public SimpleEvent(String eventId, String eventName) {
        this.eventName = eventName;
        this.eventId = eventId;
    }

    /**
     * 默认构造函数
     * <p>
     * 创建一个默认的事件实例，事件ID和事件名称都设置为"default"
     */
    public SimpleEvent() {
        this.eventName = "default";
        this.eventId = "default";
    }

    @Override
    public byte[] getEventData() {
        return eventData;
    }

    @Override
    public void setEventData(byte[] eventData, Class<?> clazz) {
        if (eventData == null) {
            this.eventDataClass = null;
            this.eventData = null;
            return;
        }
        AssertUtil.notNull(eventData, "eventData can not be null");
        AssertUtil.notNull(clazz, "class can not be null");
        this.eventData = eventData;
        this.eventDataClass = clazz.getName();
    }

    /**
     * 设置可序列化的事件数据
     * <p>
     * 将指定的对象序列化为字节数组并设置为事件数据，同时记录数据的原始类型信息
     *
     * @param data 要设置的事件数据对象，不能为null
     * @param <T>  事件数据的类型
     */
    public <T> void setDataForSerialization(T data) {
        if (data == null) {
            return;
        }
        ITransformer<Object> transformer = resolveTransformer();
        byte[] bytes = transformer == null ? JsonUtils.toJSONBytes(data) : transformer.transform(data);
        setEventData(bytes, data.getClass());
    }

    /**
     * 获取反序列化的事件数据
     * <p>
     * 将字节数组形式的事件数据反序列化为原始对象并返回
     *
     * @return 反序列化后的事件数据对象
     */
    @SuppressWarnings("unchecked")
    public Object getDeserializedData() {
        ITransformer<Object> transformer = resolveTransformer();
        return getEventDataClass()
            .map(clazz -> transformer == null ? JsonUtils.parseObject(eventData, clazz)
                : transformer.reverseTransform(eventData, (Class<Object>)clazz))
            .orElse(null);
    }

    /**
     * 获取公共默认序列化入口
     *
     * @return 默认 ITransformer，容器不可用或未配置时返回 null
     */
    private static ITransformer<Object> resolveTransformer() {
        try {
            return SpringUtil.getBean("jsonTransformer", ITransformer.class);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 获取事件数据的原始类型信息
     * <p>
     * 返回事件数据原始类型的类名
     *
     * @return 事件数据原始类型的类名
     */
    @Override
    public Optional<Class<?>> getEventDataClass() {
        if (StrUtil.isEmpty(eventDataClass)) {
            return Optional.empty();
        }
        try {
            return Optional.of(Class.forName(eventDataClass));
        } catch (ClassNotFoundException e) {
            log.error("class not found", e);
            return Optional.empty();
        }
    }

    @Override
    public int getEventPriority() {
        return eventPriority;
    }

    /**
     * 设置事件优先级
     * <p>
     * 数值越小越先被分发，同优先级按入队先后（FIFO），默认0
     *
     * @param eventPriority 事件优先级数值
     */
    public void setEventPriority(int eventPriority) {
        this.eventPriority = eventPriority;
    }

    /**
     * 输出可读的事件摘要，事件数据按 UTF-8 解码并截断，避免日志中出现原始字节数组
     *
     * @return 事件摘要字符串
     */
    @Override
    public String toString() {
        String data = eventData == null ? null : new String(eventData, StandardCharsets.UTF_8);
        if (data != null && data.length() > 512) {
            data = data.substring(0, 512) + "...(len=" + eventData.length + ")";
        }
        return "SimpleEvent{eventId='" + eventId + '\''
            + ", eventName='" + eventName + '\''
            + ", eventPriority=" + eventPriority
            + ", eventDataClass='" + eventDataClass + '\''
            + ", eventData=" + data + '}';
    }
}
